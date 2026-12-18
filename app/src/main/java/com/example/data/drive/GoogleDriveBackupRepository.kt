package com.example.data.drive

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.sheets.GoogleSheetsOAuthHelper
import com.example.util.GoogleDriveExportManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GoogleDriveBackupRepository(
    context: Context,
    private val apiClient: GoogleDriveApiClient = GoogleDriveApiClient(),
    private val preferences: GoogleDrivePreferences = GoogleDrivePreferences(context)
) {
    private val appContext = context.applicationContext

    fun getSavedFolder(): DriveFolderInfo? = preferences.getFolderInfo()

    fun saveSharedFolderInfo(info: DriveFolderInfo) {
        preferences.saveFolderInfo(info)
        GoogleDriveExportManager.saveGoogleDriveFolderUrl(appContext, info.folderUrl)
    }

    fun isAutoBackupEnabled(): Boolean = preferences.isAutoBackupEnabled()

    fun setAutoBackupEnabled(enabled: Boolean) {
        preferences.setAutoBackupEnabled(enabled)
    }

    fun markDirty() {
        preferences.setDirty(true)
    }

    fun isDirty(): Boolean = preferences.isDirty()

    fun buildRestoredInitialState(): GoogleDriveBackupState {
        val folder = preferences.getFolderInfo() ?: return GoogleDriveBackupState.NeedsSetup
        return GoogleDriveBackupState.IdleBackedUp(
            folder = folder,
            lastBackupAt = preferences.getLastBackupAt(),
            lastFileName = preferences.getLastBackupFileName(),
            lastChecksum = preferences.getLastBackupChecksum(),
            recordCount = preferences.getLastRecordCount(),
            autoBackupEnabled = preferences.isAutoBackupEnabled()
        )
    }

    suspend fun verifyDriveAccount(
        context: Context,
        explicitAccessToken: String? = null
    ): Result<DriveAccountInfo> {
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(context)
            ?: return Result.failure(IllegalStateException("Google Drive authorization required"))

        val res = apiClient.getDriveAccountInfo(token)
        res.onSuccess { info ->
            if (info.emailAddress.isNotBlank()) {
                preferences.getFolderInfo()?.let { existing ->
                    if (existing.connectedEmail != info.emailAddress ||
                        existing.grantedScope.isBlank()
                    ) {
                        saveSharedFolderInfo(
                            existing.copy(
                                connectedEmail = info.emailAddress,
                                grantedScope = existing.grantedScope.ifBlank { GoogleDriveConfig.DRIVE_FILE_SCOPE },
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }
        res.onFailure { handleAuthFailureIf401(it) }
        return res
    }

    suspend fun ensureBackupFolder(
        accessToken: String,
        connectedEmail: String = "",
        existingFolder: DriveFolderInfo? = preferences.getFolderInfo()
    ): Result<DriveFolderInfo> {
        val resolvedEmail = connectedEmail.ifBlank {
            apiClient.getDriveAccountInfo(accessToken).getOrNull()?.emailAddress.orEmpty()
        }
        if (existingFolder != null && existingFolder.folderId.isNotBlank()) {
            val updated = existingFolder.copy(
                connectedEmail = existingFolder.connectedEmail.ifBlank { resolvedEmail },
                grantedScope = existingFolder.grantedScope.ifBlank { GoogleDriveConfig.DRIVE_FILE_SCOPE },
                updatedAt = System.currentTimeMillis()
            )
            saveSharedFolderInfo(updated)
            return Result.success(updated)
        }
        val res = apiClient.ensureBackupFolder(
            accessToken = accessToken,
            folderName = GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME,
            connectedEmail = resolvedEmail
        )
        res.onSuccess { saveSharedFolderInfo(it) }
        res.onFailure { handleAuthFailureIf401(it) }
        return res
    }

    suspend fun performFullBackup(
        context: Context,
        database: AppDatabase,
        connectedEmail: String = "",
        appVersionName: String = "2.0.0",
        explicitAccessToken: String? = null
    ): Result<GoogleDriveBackupState.IdleBackedUp> {
        val start = System.currentTimeMillis()
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(context)
            ?: return Result.failure(IllegalStateException("Google Drive authorization required"))

        val folderRes = ensureBackupFolder(token, connectedEmail)
        if (folderRes.isFailure) {
            return Result.failure(folderRes.exceptionOrNull() ?: IllegalStateException("Google Drive backup folder setup failed"))
        }
        val folder = folderRes.getOrThrow()

        val bundle = AgencyBackupSerializer.serializeSnapshot(
            database = database,
            appVersionName = appVersionName
        )

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val jsonName = "vj_agency_backup_$stamp.json"
        val csvName = "vj_agency_orders_$stamp.csv"

        val jsonUploadRes = apiClient.uploadMultipartFile(
            accessToken = token,
            folderId = folder.folderId,
            fileName = jsonName,
            mimeType = GoogleDriveConfig.JSON_MIME_TYPE,
            content = bundle.jsonContent,
            appProperties = mapOf(
                "sha256Checksum" to bundle.sha256Checksum,
                "recordCount" to bundle.totalRecords.toString(),
                "appVersion" to appVersionName
            )
        )
        if (jsonUploadRes.isFailure) {
            val err = jsonUploadRes.exceptionOrNull() ?: IllegalStateException("Google Drive backup upload failed")
            handleAuthFailureIf401(err)
            return Result.failure(err)
        }

        // Companion human-readable CSV backup for Excel / Drive preview
        apiClient.uploadMultipartFile(
            accessToken = token,
            folderId = folder.folderId,
            fileName = csvName,
            mimeType = GoogleDriveConfig.CSV_MIME_TYPE,
            content = bundle.ordersCsv
        )

        val uploaded = jsonUploadRes.getOrThrow()
        val backedUpAt = System.currentTimeMillis()
        preferences.saveLastBackupMetadata(
            fileId = uploaded.fileId,
            fileName = uploaded.fileName,
            checksum = bundle.sha256Checksum,
            recordCount = bundle.totalRecords,
            backedUpAt = backedUpAt
        )

        val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
        return Result.success(
            GoogleDriveBackupState.IdleBackedUp(
                folder = folder,
                lastBackupAt = backedUpAt,
                lastFileName = uploaded.fileName,
                lastChecksum = bundle.sha256Checksum,
                recordCount = bundle.totalRecords,
                autoBackupEnabled = preferences.isAutoBackupEnabled(),
                latencyMs = latency
            )
        )
    }

    suspend fun listBackupRevisions(
        context: Context,
        explicitAccessToken: String? = null
    ): Result<List<DriveBackupRevision>> {
        val folder = preferences.getFolderInfo()
            ?: return Result.failure(IllegalStateException("Google Drive backup folder not linked yet"))
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(context)
            ?: return Result.failure(IllegalStateException("Google Drive authorization required"))

        val res = apiClient.listBackupFiles(token, folder.folderId, pageSize = 20, jsonOnly = true)
        res.onFailure { handleAuthFailureIf401(it) }
        return res
    }

    suspend fun restoreFromBackupRevision(
        context: Context,
        database: AppDatabase,
        fileId: String,
        fileName: String,
        actorId: String = "USR-ADMIN-01",
        actorName: String = "Admin",
        explicitAccessToken: String? = null
    ): Result<BackupRestoreReport> {
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(context)
            ?: return Result.failure(IllegalStateException("Google Drive authorization required"))

        val downloadRes = apiClient.downloadFileContent(token, fileId)
        if (downloadRes.isFailure) {
            val err = downloadRes.exceptionOrNull() ?: IllegalStateException("Failed to download Drive backup file")
            handleAuthFailureIf401(err)
            return Result.failure(err)
        }

        return runCatching {
            AgencyBackupSerializer.restoreSnapshotAtomically(
                database = database,
                rawJson = downloadRes.getOrThrow(),
                fileId = fileId,
                fileName = fileName,
                actorId = actorId,
                actorName = actorName
            )
        }
    }

    suspend fun deleteBackupRevision(
        context: Context,
        fileId: String,
        permanentDelete: Boolean = false,
        explicitAccessToken: String? = null
    ): Result<Unit> {
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(context)
            ?: return Result.failure(IllegalStateException("Google Drive authorization required"))

        val res = apiClient.deleteFile(
            accessToken = token,
            fileId = fileId,
            permanentDelete = permanentDelete
        )
        res.onFailure { handleAuthFailureIf401(it) }
        return res
    }

    suspend fun pruneOldBackupRevisions(
        context: Context,
        maxRetained: Int = GoogleDriveConfig.MAX_RETAINED_REVISIONS,
        explicitAccessToken: String? = null
    ): Result<Int> {
        val folder = preferences.getFolderInfo()
            ?: return Result.success(0)
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(context)
            ?: return Result.failure(IllegalStateException("Google Drive authorization required"))

        val revisionsRes = apiClient.listBackupFiles(
            accessToken = token,
            folderId = folder.folderId,
            pageSize = maxRetained + 20,
            jsonOnly = true
        )
        if (revisionsRes.isFailure) {
            val err = revisionsRes.exceptionOrNull() ?: IllegalStateException("Failed to list Drive backup revisions")
            handleAuthFailureIf401(err)
            return Result.failure(err)
        }
        val toDelete = revisionsRes.getOrThrow().drop(maxRetained.coerceAtLeast(1))
        var deletedCount = 0
        for (rev in toDelete) {
            if (apiClient.deleteFile(token, rev.fileId, permanentDelete = false).isSuccess) {
                deletedCount++
            }
        }
        return Result.success(deletedCount)
    }

    private fun handleAuthFailureIf401(error: Throwable?) {
        // Only clear the Drive token on 401 (expired/revoked token).
        // Never clear on 403, which may indicate a disabled API, insufficient scope, or permission restriction.
        if (error is GoogleDriveApiException && error.statusCode == 401) {
            GoogleSheetsOAuthHelper.clearDriveCachedToken()
        }
    }
}
