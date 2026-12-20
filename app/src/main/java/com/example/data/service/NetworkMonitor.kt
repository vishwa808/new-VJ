package com.example.data.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Layer 2: Network Change Watchdog & Zombie-Socket Prevention.
 *
 * Registers with [ConnectivityManager.registerDefaultNetworkCallback] so every transition from
 * offline to online or between Wi-Fi and Mobile Data immediately flushes the local Room outbox
 * queue AND re-binds real-time Firestore SnapshotListeners.
 */
class NetworkMonitor(
    context: Context,
    private val debounceMs: Long = 350L,
    private val onNetworkReconnectOrSwitch: suspend (transportLabel: String) -> Unit = {},
    private val onNetworkLostCallback: suspend () -> Unit = {}
) {
    companion object {
        private const val TAG = "NetworkMonitor"

        fun isCurrentlyOnline(context: Context): Boolean {
            return runCatching {
                val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return false
                val active = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(active) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }.getOrDefault(false)
        }

        fun currentTransportLabel(context: Context): String {
            return runCatching {
                val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return "Online"
                val active = cm.activeNetwork ?: return "Offline"
                val caps = cm.getNetworkCapabilities(active) ?: return "Offline"
                val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                resolveTransportName(caps, online)
            }.getOrDefault("Offline")
        }

        internal fun resolveTransportName(caps: NetworkCapabilities?, isOnline: Boolean): String {
            if (!isOnline || caps == null) return "Offline"
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Online"
            }
        }
    }

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var transitionJob: Job? = null

    @Volatile
    private var registeredCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var lastNetworkHandle: Long? = null

    @Volatile
    private var lastTransport: String? = null

    @Volatile
    private var wasOnline: Boolean = false

    private val _isOnline = MutableStateFlow(readCurrentOnlineState())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _transportLabel = MutableStateFlow(readCurrentTransport())
    val transportLabel: StateFlow<String> = _transportLabel.asStateFlow()

    fun start() {
        refreshSnapshot()
        if (registeredCallback != null) return
        val cm = connectivityManager ?: return

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val handle = runCatching { network.networkHandle }.getOrNull()
                val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                handleCapabilityChange(
                    networkHandle = handle,
                    caps = caps,
                    forceFlushAndRebind = false,
                    reason = "onAvailable"
                )
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val handle = runCatching { network.networkHandle }.getOrNull()
                handleCapabilityChange(
                    networkHandle = handle,
                    caps = networkCapabilities,
                    forceFlushAndRebind = false,
                    reason = "onCapabilitiesChanged"
                )
            }

            override fun onLost(network: Network) {
                refreshSnapshot()
                if (!_isOnline.value) {
                    wasOnline = false
                    lastTransport = "Offline"
                    _transportLabel.value = "Offline"
                    Log.w(TAG, "Default network lost; device offline (local Room outbox armed)")
                    scope.launch {
                        runCatching { onNetworkLostCallback() }
                    }
                } else {
                    // Hand-off to another live network (e.g., Wi-Fi -> 4G)
                    triggerFlushAndRebind(_transportLabel.value, "onLost_handoff")
                }
            }
        }

        try {
            cm.registerDefaultNetworkCallback(callback)
            registeredCallback = callback
            Log.i(TAG, "Registered ConnectivityManager.registerDefaultNetworkCallback")
        } catch (t: Throwable) {
            Log.w(TAG, "Failed registering default network callback: ${t.message}")
        }
    }

    fun stop() {
        transitionJob?.cancel()
        transitionJob = null
        val cb = registeredCallback
        if (cb != null) {
            try {
                connectivityManager?.unregisterNetworkCallback(cb)
            } catch (t: Throwable) {
                Log.w(TAG, "Unregister network callback warning: ${t.message}")
            }
            registeredCallback = null
        }
        scope.cancel()
    }

    fun refreshSnapshot() {
        val online = readCurrentOnlineState()
        val transport = readCurrentTransport()
        _isOnline.value = online
        _transportLabel.value = transport
        wasOnline = online
        lastTransport = transport
    }

    internal fun handleCapabilityChange(
        networkHandle: Long?,
        caps: NetworkCapabilities?,
        forceFlushAndRebind: Boolean,
        reason: String
    ) {
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val newTransport = resolveTransportName(caps, hasInternet)

        _isOnline.value = hasInternet
        _transportLabel.value = newTransport

        val interfaceChanged = networkHandle != null && lastNetworkHandle != null && networkHandle != lastNetworkHandle
        val transportChanged = lastTransport != null && lastTransport != newTransport
        val cameOnline = hasInternet && !wasOnline

        if (networkHandle != null) {
            lastNetworkHandle = networkHandle
        }
        wasOnline = hasInternet
        lastTransport = newTransport

        if (hasInternet && (forceFlushAndRebind || cameOnline || interfaceChanged || transportChanged)) {
            triggerFlushAndRebind(newTransport, reason)
        }
    }

    private fun triggerFlushAndRebind(transport: String, reason: String) {
        transitionJob?.cancel()
        transitionJob = scope.launch {
            delay(debounceMs)
            Log.i(TAG, "Network transition ($reason -> $transport): flushing outbox & rebinding listeners")
            try {
                onNetworkReconnectOrSwitch(transport)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Network reconnect handler error: ${e.message}")
            }
        }
    }

    private fun readCurrentOnlineState(): Boolean = isCurrentlyOnline(appContext)

    private fun readCurrentTransport(): String = currentTransportLabel(appContext)
}
