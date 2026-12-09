package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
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
 * Monitors OS-level network transitions (Offline -> Online, 4G/5G <-> Wi-Fi)
 * using [ConnectivityManager.registerDefaultNetworkCallback] (API 24+) and
 * triggers debounced reconnection callbacks so cloud databases and pending outbox queues
 * recover automatically as staff phones move along delivery routes.
 */
class NetworkConnectivityMonitor(
    context: Context,
    private val debounceMs: Long = 500L,
    private val onNetworkReconnectOrSwitch: suspend (transportLabel: String) -> Unit = {}
) {
    companion object {
        private const val TAG = "NetConnectivityMonitor"
    }

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var debounceJob: Job? = null

    @Volatile
    private var lastTransport: String? = null

    @Volatile
    private var wasOnline: Boolean = false

    @Volatile
    private var registeredCallback: ConnectivityManager.NetworkCallback? = null

    private val _isNetworkOnline = MutableStateFlow(readCurrentOnlineState())
    val isNetworkOnline: StateFlow<Boolean> = _isNetworkAvailableFlow()

    private val _transportLabel = MutableStateFlow(readCurrentTransportLabel())
    val transportLabel: StateFlow<String> = _transportLabel.asStateFlow()

    private fun _isNetworkAvailableFlow(): StateFlow<Boolean> = _isNetworkOnline.asStateFlow()

    fun start() {
        refreshSnapshot()
        if (registeredCallback != null) return
        val cm = connectivityManager ?: return

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                handleNetworkTransition(cm.getNetworkCapabilities(network), forceTrigger = true)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                handleNetworkTransition(networkCapabilities, forceTrigger = false)
            }

            override fun onLost(network: Network) {
                refreshSnapshot()
                if (!_isNetworkOnline.value) {
                    wasOnline = false
                    lastTransport = "Offline"
                    _transportLabel.value = "Offline"
                    Log.w(TAG, "Default network lost; device offline (Room queue active)")
                } else {
                    // Switched immediately to another active interface (e.g., Wi-Fi -> 4G)
                    scheduleReconnectTrigger(_transportLabel.value)
                }
            }
        }

        try {
            cm.registerDefaultNetworkCallback(callback)
            registeredCallback = callback
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register default network callback: ${t.message}")
        }
    }

    fun stop() {
        debounceJob?.cancel()
        debounceJob = null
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

    private fun handleNetworkTransition(caps: NetworkCapabilities?, forceTrigger: Boolean) {
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val newTransport = resolveTransportName(caps, online)
        _isNetworkOnline.value = online
        _transportLabel.value = newTransport

        val transitioned = online && (forceTrigger || !wasOnline || (lastTransport != null && lastTransport != newTransport))
        wasOnline = online
        lastTransport = newTransport

        if (transitioned) {
            scheduleReconnectTrigger(newTransport)
        }
    }

    private fun scheduleReconnectTrigger(transport: String) {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            Log.i(TAG, "Network transition detected ($transport) — triggering cloud reconnect & outbox flush")
            runCatching { onNetworkReconnectOrSwitch(transport) }
                .onFailure { Log.w(TAG, "Reconnect callback warning: ${it.message}") }
        }
    }

    fun refreshSnapshot() {
        val online = readCurrentOnlineState()
        val transport = readCurrentTransportLabel()
        _isNetworkOnline.value = online
        _transportLabel.value = transport
        wasOnline = online
        lastTransport = transport
    }

    private fun readCurrentOnlineState(): Boolean {
        val cm = connectivityManager ?: return true
        val network = try { cm.activeNetwork } catch (_: Throwable) { null } ?: return false
        val caps = try { cm.getNetworkCapabilities(network) } catch (_: Throwable) { null } ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun readCurrentTransportLabel(): String {
        val cm = connectivityManager ?: return "Online"
        val network = try { cm.activeNetwork } catch (_: Throwable) { null } ?: return "Offline"
        val caps = try { cm.getNetworkCapabilities(network) } catch (_: Throwable) { null }
            ?: return "Offline"
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        return resolveTransportName(caps, hasInternet)
    }

    private fun resolveTransportName(caps: NetworkCapabilities?, isOnline: Boolean): String {
        if (!isOnline || caps == null) return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile 4G/5G"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Online"
        }
    }
}
