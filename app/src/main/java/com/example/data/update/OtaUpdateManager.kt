package com.example.data.update

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class OtaReleaseInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val apkUrl: String,
    val releaseNotes: String,
    val isMandatory: Boolean = false
) {
    val displayVersionLabel: String
        get() = latestVersionName.ifBlank { "1.0.$latestVersionCode" }

    companion object {
        fun parseJson(rawJson: String): Result<OtaReleaseInfo> {
            return try {
                val obj = JSONObject(rawJson)
                val versionCode = when {
                    obj.has("latestVersionCode") -> obj.optInt("latestVersionCode", 0)
                    obj.has("latest_version_code") -> obj.optInt("latest_version_code", 0)
                    obj.has("versionCode") -> obj.optInt("versionCode", 0)
                    obj.has("version_code") -> obj.optInt("version_code", 0)
                    else -> 0
                }
                val apkUrl = listOf(
                    "apkDownloadUrl",
                    "apk_download_url",
                    "apk_url",
                    "apkUrl",
                    "download_url",
                    "downloadUrl"
                )
                    .firstNotNullOfOrNull { key -> obj.optString(key).trim().takeIf { it.isNotEmpty() } }
                    .orEmpty()
                val versionName = listOf("latestVersionName", "latest_version_name", "versionName", "version_name")
                    .firstNotNullOfOrNull { key -> obj.optString(key).trim().takeIf { it.isNotEmpty() } }
                    ?: "v$versionCode"
                val releaseNotes = listOf("releaseNotes", "release_notes", "changelog", "notes")
                    .firstNotNullOfOrNull { key -> obj.optString(key).trim().takeIf { it.isNotEmpty() } }
                    ?: "Bug fixes, live sync reliability, and performance improvements."
                val mandatory = when {
                    obj.has("forceUpdate") -> obj.optBoolean("forceUpdate", false)
                    obj.has("force_update") -> obj.optBoolean("force_update", false)
                    else -> obj.optBoolean("mandatory", false)
                }

                if (versionCode <= 0) {
                    Result.failure(IllegalArgumentException("Invalid remote version code in version.json"))
                } else if (!apkUrl.startsWith("https://", ignoreCase = true)) {
                    Result.failure(IllegalArgumentException("Invalid or non-HTTPS apkDownloadUrl in version.json"))
                } else {
                    Result.success(
                        OtaReleaseInfo(
                            latestVersionCode = versionCode,
                            latestVersionName = versionName,
                            apkUrl = apkUrl,
                            releaseNotes = releaseNotes,
                            isMandatory = mandatory
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}

sealed interface OtaUpdateUiState {
    data object Hidden : OtaUpdateUiState
    data class Available(val info: OtaReleaseInfo) : OtaUpdateUiState
    data class Downloading(
        val info: OtaReleaseInfo,
        val downloadId: Long,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : OtaUpdateUiState

    data class PermissionRequired(
        val info: OtaReleaseInfo,
        val apkFile: File
    ) : OtaUpdateUiState

    data class ReadyToInstall(
        val info: OtaReleaseInfo,
        val apkFile: File
    ) : OtaUpdateUiState

    data class Failed(
        val info: OtaReleaseInfo,
        val message: String
    ) : OtaUpdateUiState
}

interface OtaVersionTransport {
    suspend fun fetchVersionJson(url: String): String
}

class OkHttpOtaVersionTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) : OtaVersionTransport {
    override suspend fun fetchVersionJson(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} fetching update metadata")
            }
            response.body?.string()?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Empty version.json response")
        }
    }
}

class OtaUpdateManager(
    private val context: Context,
    private val transport: OtaVersionTransport = OkHttpOtaVersionTransport(),
    private val currentVersionCodeProvider: () -> Int = { BuildConfig.VERSION_CODE },
    private val versionJsonUrl: String = DEFAULT_VERSION_JSON_URL
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow<OtaUpdateUiState>(OtaUpdateUiState.Hidden)
    val uiState: StateFlow<OtaUpdateUiState> = _uiState.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    private var lastCheckEpochMs: Long = 0L
    private var dismissedVersionCode: Int? = null
    private var activeDownloadId: Long = -1L
    private var progressJob: Job? = null
    private var downloadReceiver: BroadcastReceiver? = null
    private var pendingApkFile: File? = null

    fun isUpdateAvailable(remote: OtaReleaseInfo, installedCode: Int = currentVersionCodeProvider()): Boolean =
        remote.latestVersionCode > installedCode

    suspend fun fetchRemoteReleaseMetadata(): Result<OtaReleaseInfo> {
        val primary = runCatching {
            val raw = transport.fetchVersionJson(versionJsonUrl)
            OtaReleaseInfo.parseJson(raw).getOrThrow()
        }
        if (primary.isSuccess) return primary

        // Fallback to Firestore agency_config/app_release if Firebase is initialized
        val firestoreFallback = fetchFromFirestoreFallback()
        return if (firestoreFallback != null) {
            Result.success(firestoreFallback)
        } else {
            primary
        }
    }

    private suspend fun fetchFromFirestoreFallback(): OtaReleaseInfo? = withContext(Dispatchers.IO) {
        if (FirebaseApp.getApps(appContext).isEmpty()) return@withContext null
        withTimeoutOrNull(3_500L) {
            runCatching {
                val doc = Firebase.firestore
                    .collection("agency_config")
                    .document("app_release")
                    .get()
                    .await()
                if (!doc.exists()) return@runCatching null
                val code = (doc.get("latestVersionCode") as? Number)?.toInt()
                    ?: (doc.get("latest_version_code") as? Number)?.toInt()
                    ?: 0
                val apkUrl = doc.getString("apkDownloadUrl")?.trim()
                    ?: doc.getString("apk_url")?.trim()
                    ?: doc.getString("apkUrl")?.trim().orEmpty()
                val versionName = doc.getString("latestVersionName")?.trim()
                    ?: doc.getString("latest_version_name")?.trim()
                    ?: doc.getString("version_name")?.trim()
                    ?: "v$code"
                val notes = doc.getString("releaseNotes")?.trim()
                    ?: doc.getString("release_notes")?.trim()
                    ?: "New release available."
                val mandatory = doc.getBoolean("forceUpdate")
                    ?: doc.getBoolean("force_update")
                    ?: doc.getBoolean("mandatory")
                    ?: false
                if (code > 0 && apkUrl.startsWith("https://", ignoreCase = true)) {
                    OtaReleaseInfo(
                        latestVersionCode = code,
                        latestVersionName = versionName,
                        apkUrl = apkUrl,
                        releaseNotes = notes,
                        isMandatory = mandatory
                    )
                } else {
                    null
                }
            }.getOrNull()
        }
    }

    suspend fun checkForUpdates(force: Boolean = false): Result<Boolean> {
        val now = System.currentTimeMillis()
        if (!force) {
            if (_isChecking.value) return Result.success(false)
            if (lastCheckEpochMs > 0L && (now - lastCheckEpochMs) < CHECK_THROTTLE_MS) {
                return Result.success(false)
            }
            if (_uiState.value !is OtaUpdateUiState.Hidden) {
                return Result.success(true)
            }
        }

        _isChecking.value = true
        lastCheckEpochMs = now
        return try {
            val remoteResult = fetchRemoteReleaseMetadata()
            remoteResult.fold(
                onSuccess = { remote ->
                    val installedCode = currentVersionCodeProvider()
                    if (isUpdateAvailable(remote, installedCode)) {
                        if (force || dismissedVersionCode != remote.latestVersionCode || remote.isMandatory) {
                            _uiState.value = OtaUpdateUiState.Available(remote)
                        }
                        Result.success(true)
                    } else {
                        if (_uiState.value is OtaUpdateUiState.Available) {
                            _uiState.value = OtaUpdateUiState.Hidden
                        }
                        Result.success(false)
                    }
                },
                onFailure = { error ->
                    Log.d(TAG, "OTA version check skipped/failed: ${error.message}")
                    Result.failure(error)
                }
            )
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            _isChecking.value = false
        }
    }

    fun dismissDialog() {
        val current = _uiState.value
        val info = when (current) {
            is OtaUpdateUiState.Available -> current.info
            is OtaUpdateUiState.PermissionRequired -> current.info
            is OtaUpdateUiState.ReadyToInstall -> current.info
            is OtaUpdateUiState.Failed -> current.info
            is OtaUpdateUiState.Downloading -> current.info
            OtaUpdateUiState.Hidden -> null
        }
        if (info?.isMandatory == true) return
        if (info != null) {
            dismissedVersionCode = info.latestVersionCode
        }
        _uiState.value = OtaUpdateUiState.Hidden
    }

    fun cancelDownload() {
        if (activeDownloadId > 0L) {
            runCatching {
                val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                dm?.remove(activeDownloadId)
            }
        }
        cleanupDownloadObservers()
        val info = (_uiState.value as? OtaUpdateUiState.Downloading)?.info
        if (info != null && !info.isMandatory) {
            dismissedVersionCode = info.latestVersionCode
            _uiState.value = OtaUpdateUiState.Hidden
        } else if (info != null) {
            _uiState.value = OtaUpdateUiState.Available(info)
        }
    }

    fun startDownloadAndInstall(info: OtaReleaseInfo) {
        if (!info.apkUrl.startsWith("https://", ignoreCase = true)) {
            _uiState.value = OtaUpdateUiState.Failed(info, "Blocked insecure APK download URL.")
            return
        }

        cleanupDownloadObservers()

        val downloadsDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (downloadsDir == null) {
            _uiState.value = OtaUpdateUiState.Failed(info, "App download storage directory is unavailable.")
            return
        }
        if (!downloadsDir.exists()) {
            downloadsDir.mkdirs()
        }

        // Remove stale update APKs so downloads write cleanly to the exact target filename
        downloadsDir.listFiles()
            ?.filter { it.name.startsWith("vj-agency-v") && it.name.endsWith(".apk") }
            ?.forEach { runCatching { it.delete() } }

        val targetFileName = "vj-agency-v${info.latestVersionCode}.apk"
        val targetFile = File(downloadsDir, targetFileName)
        pendingApkFile = targetFile

        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        if (dm == null) {
            startOkHttpFallbackDownload(info, targetFile)
            return
        }

        try {
            val request = DownloadManager.Request(Uri.parse(info.apkUrl)).apply {
                setTitle("VJ Agency Update (${info.displayVersionLabel})")
                setDescription("Downloading latest app release...")
                setMimeType(APK_MIME_TYPE)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, targetFileName)
            }

            val downloadId = dm.enqueue(request)
            activeDownloadId = downloadId
            _uiState.value = OtaUpdateUiState.Downloading(
                info = info,
                downloadId = downloadId,
                progressPercent = 0,
                downloadedBytes = 0L,
                totalBytes = 0L
            )

            registerCompletionReceiver(dm, downloadId, info, targetFile)
            startProgressPolling(dm, downloadId, info, targetFile)
        } catch (e: Exception) {
            Log.w(TAG, "DownloadManager enqueue failed (${e.message}); falling back to OkHttp stream")
            startOkHttpFallbackDownload(info, targetFile)
        }
    }

    private fun startOkHttpFallbackDownload(info: OtaReleaseInfo, targetFile: File) {
        progressJob = scope.launch {
            _uiState.value = OtaUpdateUiState.Downloading(
                info = info,
                downloadId = -1L,
                progressPercent = 0,
                downloadedBytes = 0L,
                totalBytes = -1L
            )
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val client = OkHttpClient.Builder()
                        .connectTimeout(15, TimeUnit.SECONDS)
                        .readTimeout(60, TimeUnit.SECONDS)
                        .followRedirects(true)
                        .followSslRedirects(true)
                        .build()
                    val req = Request.Builder()
                        .url(info.apkUrl)
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .get()
                        .build()
                    client.newCall(req).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("HTTP ${response.code} downloading update APK")
                        }
                        val body = response.body ?: throw IllegalStateException("Empty APK response body")
                        val totalBytes = body.contentLength()
                        var downloaded = 0L
                        var lastEmitMs = 0L
                        body.byteStream().use { input ->
                            targetFile.outputStream().use { output ->
                                val buffer = ByteArray(16 * 1024)
                                while (isActive) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmitMs >= 200L) {
                                        lastEmitMs = now
                                        val pct = if (totalBytes > 0L) {
                                            ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                        } else {
                                            0
                                        }
                                        _uiState.value = OtaUpdateUiState.Downloading(
                                            info = info,
                                            downloadId = -1L,
                                            progressPercent = pct,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes
                                        )
                                    }
                                }
                                output.flush()
                            }
                        }
                    }
                    targetFile
                }
            }

            result.fold(
                onSuccess = { file ->
                    if (!file.exists() || file.length() <= 0L) {
                        _uiState.value = OtaUpdateUiState.Failed(info, "Downloaded APK file is incomplete.")
                    } else {
                        launchPackageInstaller(info, file)
                    }
                },
                onFailure = { err ->
                    if (err !is CancellationException) {
                        runCatching { targetFile.delete() }
                        _uiState.value = OtaUpdateUiState.Failed(
                            info = info,
                            message = err.message ?: "APK download failed. Please check your connection and retry."
                        )
                    }
                }
            )
        }
    }

    private fun registerCompletionReceiver(
        dm: DownloadManager,
        downloadId: Long,
        info: OtaReleaseInfo,
        fallbackFile: File
    ) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                val completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (completedId != downloadId) return
                handleDownloadQueryOnce(dm, downloadId, info, fallbackFile)
            }
        }
        downloadReceiver = receiver
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    private fun startProgressPolling(
        dm: DownloadManager,
        downloadId: Long,
        info: OtaReleaseInfo,
        fallbackFile: File
    ) {
        progressJob = scope.launch {
            while (isActive && activeDownloadId == downloadId) {
                val finished = handleDownloadQueryOnce(dm, downloadId, info, fallbackFile)
                if (finished) break
                delay(350L)
            }
        }
    }

    private fun handleDownloadQueryOnce(
        dm: DownloadManager,
        downloadId: Long,
        info: OtaReleaseInfo,
        fallbackFile: File
    ): Boolean {
        val query = DownloadManager.Query().setFilterById(downloadId)
        val cursor = try {
            dm.query(query)
        } catch (e: Exception) {
            Log.w(TAG, "DownloadManager query failed: ${e.message}")
            return false
        } ?: return false

        cursor.use { c ->
            if (!c.moveToFirst()) return false
            val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val downloadedIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val localUriIdx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
            val reasonIdx = c.getColumnIndex(DownloadManager.COLUMN_REASON)

            val status = if (statusIdx >= 0) c.getInt(statusIdx) else DownloadManager.STATUS_PENDING
            val downloaded = if (downloadedIdx >= 0) c.getLong(downloadedIdx).coerceAtLeast(0L) else 0L
            val total = if (totalIdx >= 0) c.getLong(totalIdx) else -1L
            val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0

            when (status) {
                DownloadManager.STATUS_PENDING,
                DownloadManager.STATUS_PAUSED,
                DownloadManager.STATUS_RUNNING -> {
                    _uiState.value = OtaUpdateUiState.Downloading(
                        info = info,
                        downloadId = downloadId,
                        progressPercent = pct,
                        downloadedBytes = downloaded,
                        totalBytes = total
                    )
                    return false
                }

                DownloadManager.STATUS_SUCCESSFUL -> {
                    cleanupDownloadObservers()
                    val resolvedFile = (if (localUriIdx >= 0) c.getString(localUriIdx) else null)
                        ?.let { uriStr -> runCatching { Uri.parse(uriStr).path?.let(::File) }.getOrNull() }
                        ?.takeIf { it.exists() }
                        ?: fallbackFile

                    pendingApkFile = resolvedFile
                    if (!resolvedFile.exists() || resolvedFile.length() <= 0L) {
                        _uiState.value = OtaUpdateUiState.Failed(
                            info = info,
                            message = "Downloaded APK file is missing or incomplete."
                        )
                    } else {
                        launchPackageInstaller(info, resolvedFile)
                    }
                    return true
                }

                DownloadManager.STATUS_FAILED -> {
                    cleanupDownloadObservers()
                    val reason = if (reasonIdx >= 0) c.getInt(reasonIdx) else -1
                    _uiState.value = OtaUpdateUiState.Failed(
                        info = info,
                        message = "Download failed (code $reason). Please check your connection and retry."
                    )
                    return true
                }

                else -> return false
            }
        }
    }

    fun launchPackageInstaller(info: OtaReleaseInfo, apkFile: File) {
        if (!apkFile.exists()) {
            _uiState.value = OtaUpdateUiState.Failed(info, "Update APK file not found. Tap Retry to download again.")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canInstall = runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            if (!canInstall) {
                _uiState.value = OtaUpdateUiState.PermissionRequired(info, apkFile)
                return
            }
        }

        try {
            val contentUri = buildFileProviderApkUri(appContext, apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(installIntent)
            _uiState.value = OtaUpdateUiState.ReadyToInstall(info, apkFile)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch Android package installer", e)
            _uiState.value = OtaUpdateUiState.Failed(
                info = info,
                message = "Could not open installer: ${e.message ?: "Unknown error"}"
            )
        }
    }

    fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(intent)
            }
        }
    }

    fun onHostResume() {
        val current = _uiState.value
        if (current is OtaUpdateUiState.PermissionRequired) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            ) {
                launchPackageInstaller(current.info, current.apkFile)
            }
        }
    }

    fun release() {
        cleanupDownloadObservers()
    }

    private fun cleanupDownloadObservers() {
        activeDownloadId = -1L
        progressJob?.cancel()
        progressJob = null
        downloadReceiver?.let { receiver ->
            runCatching { appContext.unregisterReceiver(receiver) }
        }
        downloadReceiver = null
    }

    companion object {
        private const val TAG = "OtaUpdateManager"
        const val DEFAULT_VERSION_JSON_URL =
            "https://vishwa808.pythonanywhere.com/version.json"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val CHECK_THROTTLE_MS = 5 * 60 * 1000L

        fun buildFileProviderApkUri(context: Context, apkFile: File): Uri {
            val authority = "${context.packageName}.fileprovider"
            return FileProvider.getUriForFile(context, authority, apkFile)
        }
    }
}
