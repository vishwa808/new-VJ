package com.example.data.drive

import android.content.Context

object GoogleDriveConfig {
    const val DRIVE_FULL_SCOPE = "https://www.googleapis.com/auth/drive"
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    val ALL_DRIVE_SCOPES = listOf(DRIVE_FULL_SCOPE, DRIVE_FILE_SCOPE)

    const val DEFAULT_BACKUP_FOLDER_NAME = "VJ Agency Backups"
    const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
    const val JSON_MIME_TYPE = "application/json"
    const val CSV_MIME_TYPE = "text/csv"
    const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
    const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"
    const val DRIVE_ABOUT_URL = "https://www.googleapis.com/drive/v3/about"
    const val MAX_RETAINED_REVISIONS = 25
}

data class DriveAccountInfo(
    val emailAddress: String = "",
    val displayName: String = "",
    val storageUsedBytes: Long = 0L,
    val storageLimitBytes: Long = 0L,
    val grantedScope: String = GoogleDriveConfig.DRIVE_FULL_SCOPE
)

data class DriveFolderInfo(
    val folderId: String,
    val folderName: String = GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME,
    val folderUrl: String = "https://drive.google.com/drive/folders/$folderId",
    val connectedEmail: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val grantedScope: String = GoogleDriveConfig.DRIVE_FULL_SCOPE
)

data class DriveBackupRevision(
    val fileId: String,
    val fileName: String,
    val modifiedTimeMs: Long,
    val sizeBytes: Long,
    val sha256Checksum: String = "",
    val recordCount: Int = 0,
    val webViewLink: String = "https://drive.google.com/file/d/$fileId/view"
)

data class BackupRestoreReport(
    val fileId: String,
    val fileName: String,
    val schemaVersion: Int,
    val restoredRecords: Int,
    val ordersRestored: Int,
    val productsRestored: Int,
    val shopsRestored: Int,
    val suppliersRestored: Int,
    val closingsRestored: Int,
    val checksumVerified: Boolean,
    val restoredAtMs: Long = System.currentTimeMillis()
)

sealed class GoogleDriveBackupState {
    data object NeedsSetup : GoogleDriveBackupState()
    data object Connecting : GoogleDriveBackupState()
    data class IdleBackedUp(
        val folder: DriveFolderInfo,
        val lastBackupAt: Long,
        val lastFileName: String,
        val lastChecksum: String,
        val recordCount: Int,
        val autoBackupEnabled: Boolean,
        val latencyMs: Long = 0L
    ) : GoogleDriveBackupState()

    data class BackingUp(val folder: DriveFolderInfo? = null) : GoogleDriveBackupState()
    data class Restoring(val fileName: String) : GoogleDriveBackupState()
    data class Error(
        val message: String,
        val folder: DriveFolderInfo? = null,
        val timestamp: Long = System.currentTimeMillis()
    ) : GoogleDriveBackupState()
}

class GoogleDrivePreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getFolderInfo(): DriveFolderInfo? {
        val id = prefs.getString(KEY_FOLDER_ID, null)?.trim().orEmpty()
        if (id.isEmpty()) return null
        val name = prefs.getString(KEY_FOLDER_NAME, GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME)
            ?: GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME
        val url = prefs.getString(KEY_FOLDER_URL, "https://drive.google.com/drive/folders/$id")
            ?: "https://drive.google.com/drive/folders/$id"
        val email = prefs.getString(KEY_CONNECTED_EMAIL, "") ?: ""
        val updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L)
        val grantedScope = prefs.getString(KEY_GRANTED_SCOPE, GoogleDriveConfig.DRIVE_FULL_SCOPE)
            ?: GoogleDriveConfig.DRIVE_FULL_SCOPE
        return DriveFolderInfo(
            folderId = id,
            folderName = name,
            folderUrl = url,
            connectedEmail = email,
            updatedAt = updatedAt,
            grantedScope = grantedScope
        )
    }

    fun saveFolderInfo(info: DriveFolderInfo) {
        prefs.edit()
            .putString(KEY_FOLDER_ID, info.folderId)
            .putString(KEY_FOLDER_NAME, info.folderName)
            .putString(KEY_FOLDER_URL, info.folderUrl)
            .putString(KEY_CONNECTED_EMAIL, info.connectedEmail)
            .putLong(KEY_UPDATED_AT, info.updatedAt)
            .putString(KEY_GRANTED_SCOPE, info.grantedScope)
            .apply()
    }

    fun saveLastBackupMetadata(
        fileId: String,
        fileName: String,
        checksum: String,
        recordCount: Int,
        backedUpAt: Long
    ) {
        prefs.edit()
            .putString(KEY_LAST_FILE_ID, fileId)
            .putString(KEY_LAST_FILE_NAME, fileName)
            .putString(KEY_LAST_CHECKSUM, checksum)
            .putInt(KEY_LAST_RECORD_COUNT, recordCount)
            .putLong(KEY_LAST_BACKUP_AT, backedUpAt)
            .putBoolean(KEY_IS_DIRTY, false)
            .apply()
    }

    fun getLastBackupAt(): Long = prefs.getLong(KEY_LAST_BACKUP_AT, 0L)
    fun getLastBackupFileName(): String = prefs.getString(KEY_LAST_FILE_NAME, "") ?: ""
    fun getLastBackupChecksum(): String = prefs.getString(KEY_LAST_CHECKSUM, "") ?: ""
    fun getLastRecordCount(): Int = prefs.getInt(KEY_LAST_RECORD_COUNT, 0)

    fun isAutoBackupEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, true)

    fun setAutoBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled).apply()
    }

    fun isDirty(): Boolean = prefs.getBoolean(KEY_IS_DIRTY, false)

    fun setDirty(dirty: Boolean) {
        prefs.edit().putBoolean(KEY_IS_DIRTY, dirty).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "vj_google_drive_cloud_prefs"
        private const val KEY_FOLDER_ID = "drive_folder_id"
        private const val KEY_FOLDER_NAME = "drive_folder_name"
        private const val KEY_FOLDER_URL = "drive_folder_url"
        private const val KEY_CONNECTED_EMAIL = "drive_connected_email"
        private const val KEY_UPDATED_AT = "drive_updated_at"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_LAST_FILE_ID = "last_backup_file_id"
        private const val KEY_LAST_FILE_NAME = "last_backup_file_name"
        private const val KEY_LAST_CHECKSUM = "last_backup_checksum"
        private const val KEY_LAST_RECORD_COUNT = "last_backup_record_count"
        private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        private const val KEY_IS_DIRTY = "drive_backup_dirty"
        private const val KEY_GRANTED_SCOPE = "drive_granted_scope"
    }
}
