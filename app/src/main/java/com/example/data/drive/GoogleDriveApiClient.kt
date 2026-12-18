package com.example.data.drive

import com.example.util.IsoTimestampParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class DriveHttpResponse(
    val statusCode: Int,
    val body: String
)

interface GoogleDriveTransport {
    suspend fun execute(
        method: String,
        url: String,
        accessToken: String,
        contentType: String = "application/json; charset=utf-8",
        rawBody: String? = null
    ): DriveHttpResponse
}

class OkHttpGoogleDriveTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) : GoogleDriveTransport {

    override suspend fun execute(
        method: String,
        url: String,
        accessToken: String,
        contentType: String,
        rawBody: String?
    ): DriveHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")

        val mediaType = contentType.toMediaType()
        when (method.uppercase(Locale.US)) {
            "GET" -> builder.get()
            "POST" -> builder.post((rawBody ?: "{}").toRequestBody(mediaType))
            "PUT" -> builder.put((rawBody ?: "{}").toRequestBody(mediaType))
            "PATCH" -> builder.patch((rawBody ?: "{}").toRequestBody(mediaType))
            "DELETE" -> if (rawBody != null) builder.delete(rawBody.toRequestBody(mediaType)) else builder.delete()
            else -> builder.method(method, rawBody?.toRequestBody(mediaType))
        }

        client.newCall(builder.build()).execute().use { resp ->
            DriveHttpResponse(
                statusCode = resp.code,
                body = resp.body?.string().orEmpty()
            )
        }
    }
}

class GoogleDriveApiException(
    val statusCode: Int,
    override val message: String,
    val errorReason: String? = null
) : Exception(message)

class GoogleDriveApiClient(
    private val transport: GoogleDriveTransport = OkHttpGoogleDriveTransport()
) {

    suspend fun getDriveAccountInfo(
        accessToken: String
    ): Result<DriveAccountInfo> = runCatching {
        val aboutUrl = "${GoogleDriveConfig.DRIVE_ABOUT_URL}?fields=user(emailAddress,displayName),storageQuota(limit,usage)"
        val resp = transport.execute("GET", aboutUrl, accessToken)
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleDriveApiException(resp.statusCode, msg, reason)
        }
        val json = JSONObject(resp.body)
        val user = json.optJSONObject("user")
        val quota = json.optJSONObject("storageQuota")
        DriveAccountInfo(
            emailAddress = user?.optString("emailAddress", "").orEmpty(),
            displayName = user?.optString("displayName", "").orEmpty(),
            storageUsedBytes = quota?.optString("usage", "")?.toLongOrNull() ?: quota?.optLong("usage", 0L) ?: 0L,
            storageLimitBytes = quota?.optString("limit", "")?.toLongOrNull() ?: quota?.optLong("limit", 0L) ?: 0L,
            grantedScope = GoogleDriveConfig.DRIVE_FILE_SCOPE
        )
    }

    suspend fun ensureBackupFolder(
        accessToken: String,
        folderName: String = GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME,
        connectedEmail: String = ""
    ): Result<DriveFolderInfo> = runCatching {
        val escapedName = folderName.replace("'", "\\'")
        val query = "name = '$escapedName' and mimeType = '${GoogleDriveConfig.FOLDER_MIME_TYPE}' and trashed = false"
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val searchUrl = "${GoogleDriveConfig.DRIVE_FILES_URL}?q=$encodedQ&spaces=drive&supportsAllDrives=true&includeItemsFromAllDrives=true&fields=files(id,name,webViewLink)"

        val searchResp = transport.execute("GET", searchUrl, accessToken)
        if (searchResp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(searchResp)
            throw GoogleDriveApiException(searchResp.statusCode, msg, reason)
        }

        val existingFiles = JSONObject(searchResp.body).optJSONArray("files")
        if (existingFiles != null && existingFiles.length() > 0) {
            val first = existingFiles.getJSONObject(0)
            val id = first.getString("id")
            val name = first.optString("name", folderName).ifBlank { folderName }
            val url = first.optString("webViewLink", "https://drive.google.com/drive/folders/$id")
                .ifBlank { "https://drive.google.com/drive/folders/$id" }
            return@runCatching DriveFolderInfo(
                folderId = id,
                folderName = name,
                folderUrl = url,
                connectedEmail = connectedEmail,
                updatedAt = System.currentTimeMillis(),
                grantedScope = GoogleDriveConfig.DRIVE_FILE_SCOPE
            )
        }

        val createBody = JSONObject().apply {
            put("name", folderName)
            put("mimeType", GoogleDriveConfig.FOLDER_MIME_TYPE)
        }.toString()

        val createResp = transport.execute(
            method = "POST",
            url = "${GoogleDriveConfig.DRIVE_FILES_URL}?fields=id,name,webViewLink&supportsAllDrives=true",
            accessToken = accessToken,
            rawBody = createBody
        )
        if (createResp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(createResp)
            throw GoogleDriveApiException(createResp.statusCode, msg, reason)
        }

        val createdJson = JSONObject(createResp.body)
        val createdId = createdJson.getString("id")
        val createdName = createdJson.optString("name", folderName).ifBlank { folderName }
        val createdUrl = createdJson.optString(
            "webViewLink",
            "https://drive.google.com/drive/folders/$createdId"
        ).ifBlank { "https://drive.google.com/drive/folders/$createdId" }

        DriveFolderInfo(
            folderId = createdId,
            folderName = createdName,
            folderUrl = createdUrl,
            connectedEmail = connectedEmail,
            updatedAt = System.currentTimeMillis(),
            grantedScope = GoogleDriveConfig.DRIVE_FILE_SCOPE
        )
    }

    suspend fun uploadMultipartFile(
        accessToken: String,
        folderId: String,
        fileName: String,
        mimeType: String,
        content: String,
        appProperties: Map<String, String> = emptyMap()
    ): Result<DriveBackupRevision> = runCatching {
        val boundary = "vj_drive_boundary_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("mimeType", mimeType)
            put("parents", JSONArray().put(folderId))
            if (appProperties.isNotEmpty()) {
                val propsObj = JSONObject()
                appProperties.forEach { (k, v) -> propsObj.put(k, v) }
                put("appProperties", propsObj)
            }
        }.toString()

        val multipartPayload = buildMultipartPayload(boundary, metadataJson, mimeType, content)

        val uploadUrl = "${GoogleDriveConfig.DRIVE_UPLOAD_URL}?uploadType=multipart&supportsAllDrives=true&fields=id,name,modifiedTime,size,webViewLink,appProperties"
        val resp = transport.execute(
            method = "POST",
            url = uploadUrl,
            accessToken = accessToken,
            contentType = "multipart/related; boundary=$boundary",
            rawBody = multipartPayload
        )
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleDriveApiException(resp.statusCode, msg, reason)
        }
        parseFileRevision(JSONObject(resp.body), fallbackSize = content.toByteArray(Charsets.UTF_8).size.toLong())
    }

    suspend fun updateMultipartFile(
        accessToken: String,
        fileId: String,
        fileName: String,
        mimeType: String,
        content: String,
        appProperties: Map<String, String> = emptyMap()
    ): Result<DriveBackupRevision> = runCatching {
        val boundary = "vj_drive_boundary_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("mimeType", mimeType)
            if (appProperties.isNotEmpty()) {
                val propsObj = JSONObject()
                appProperties.forEach { (k, v) -> propsObj.put(k, v) }
                put("appProperties", propsObj)
            }
        }.toString()

        val multipartPayload = buildMultipartPayload(boundary, metadataJson, mimeType, content)

        val updateUrl = "${GoogleDriveConfig.DRIVE_UPLOAD_URL}/$fileId?uploadType=multipart&supportsAllDrives=true&fields=id,name,modifiedTime,size,webViewLink,appProperties"
        val resp = transport.execute(
            method = "PATCH",
            url = updateUrl,
            accessToken = accessToken,
            contentType = "multipart/related; boundary=$boundary",
            rawBody = multipartPayload
        )
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleDriveApiException(resp.statusCode, msg, reason)
        }
        parseFileRevision(JSONObject(resp.body), fallbackSize = content.toByteArray(Charsets.UTF_8).size.toLong())
    }

    suspend fun deleteFile(
        accessToken: String,
        fileId: String,
        permanentDelete: Boolean = false
    ): Result<Unit> = runCatching {
        val resp = if (permanentDelete) {
            val url = "${GoogleDriveConfig.DRIVE_FILES_URL}/$fileId?supportsAllDrives=true"
            transport.execute("DELETE", url, accessToken)
        } else {
            val url = "${GoogleDriveConfig.DRIVE_FILES_URL}/$fileId?supportsAllDrives=true"
            val trashBody = JSONObject().put("trashed", true).toString()
            transport.execute("PATCH", url, accessToken, rawBody = trashBody)
        }
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleDriveApiException(resp.statusCode, msg, reason)
        }
    }

    suspend fun listBackupFiles(
        accessToken: String,
        folderId: String,
        pageSize: Int = 20,
        jsonOnly: Boolean = true
    ): Result<List<DriveBackupRevision>> = runCatching {
        val query = if (jsonOnly) {
            "'$folderId' in parents and mimeType = '${GoogleDriveConfig.JSON_MIME_TYPE}' and trashed = false"
        } else {
            "'$folderId' in parents and trashed = false"
        }
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val orderBy = URLEncoder.encode("modifiedTime desc", "UTF-8")
        val url = "${GoogleDriveConfig.DRIVE_FILES_URL}?q=$encodedQ&orderBy=$orderBy&pageSize=$pageSize&supportsAllDrives=true&includeItemsFromAllDrives=true&fields=files(id,name,mimeType,modifiedTime,size,webViewLink,appProperties)"

        val resp = transport.execute("GET", url, accessToken)
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleDriveApiException(resp.statusCode, msg, reason)
        }
        val files = JSONObject(resp.body).optJSONArray("files") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until files.length()) {
                val obj = files.optJSONObject(i) ?: continue
                add(parseFileRevision(obj))
            }
        }
    }

    suspend fun downloadFileContent(
        accessToken: String,
        fileId: String
    ): Result<String> = runCatching {
        val url = "${GoogleDriveConfig.DRIVE_FILES_URL}/$fileId?alt=media&supportsAllDrives=true"
        val resp = transport.execute("GET", url, accessToken)
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleDriveApiException(resp.statusCode, msg, reason)
        }
        resp.body
    }

    private fun buildMultipartPayload(
        boundary: String,
        metadataJson: String,
        mimeType: String,
        content: String
    ): String = buildString {
        append("--").append(boundary).append("\r\n")
        append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
        append(metadataJson).append("\r\n")
        append("--").append(boundary).append("\r\n")
        append("Content-Type: ").append(mimeType).append("; charset=UTF-8\r\n\r\n")
        append(content).append("\r\n")
        append("--").append(boundary).append("--")
    }

    private fun parseFileRevision(obj: JSONObject, fallbackSize: Long = 0L): DriveBackupRevision {
        val fileId = obj.getString("id")
        val name = obj.optString("name", "backup.json")
        val modRaw = obj.optString("modifiedTime", "")
        val modMs = if (modRaw.isNotBlank()) {
            IsoTimestampParser.parseToEpochMillis(modRaw, System.currentTimeMillis())
        } else {
            System.currentTimeMillis()
        }
        val sizeBytes = obj.optString("size", "").toLongOrNull() ?: obj.optLong("size", fallbackSize)
        val props = obj.optJSONObject("appProperties")
        val checksum = props?.optString("sha256Checksum", "").orEmpty()
        val recordCount = props?.optString("recordCount", "0")?.toIntOrNull() ?: 0
        val webViewLink = obj.optString("webViewLink", "https://drive.google.com/file/d/$fileId/view")
            .ifBlank { "https://drive.google.com/file/d/$fileId/view" }

        return DriveBackupRevision(
            fileId = fileId,
            fileName = name,
            modifiedTimeMs = modMs,
            sizeBytes = sizeBytes,
            sha256Checksum = checksum,
            recordCount = recordCount,
            webViewLink = webViewLink
        )
    }

    private fun extractErrorDetails(resp: DriveHttpResponse): Pair<String, String?> {
        return try {
            val json = JSONObject(resp.body)
            val errObj = json.optJSONObject("error")
            val rawMsg = errObj?.optString("message", "").orEmpty()
            val safeMsg = com.example.data.sheets.GoogleSheetsOAuthHelper.redactSensitiveText(rawMsg)
            val reason = errObj?.optJSONArray("errors")
                ?.optJSONObject(0)
                ?.optString("reason", "")
                ?.takeIf { it.isNotBlank() }
                ?: errObj?.optString("status", "")?.takeIf { it.isNotBlank() }
            val formatted = when {
                reason.equals("accessNotConfigured", ignoreCase = true) ->
                    "Drive API (${resp.statusCode}, $reason): Google Drive API is not enabled for this Google Cloud project."
                resp.statusCode == 401 ->
                    "Drive API (401${reason?.let { ", $it" } ?: ""}): Authorization expired or revoked. Please reconnect Google Drive."
                resp.statusCode == 403 && reason.equals("insufficientPermissions", ignoreCase = true) ->
                    "Drive API (403, insufficientPermissions): Missing required drive.file permission."
                resp.statusCode == 403 ->
                    "Drive API (403${reason?.let { ", $it" } ?: ""}): Access restricted. ${safeMsg.ifBlank { "Verify Drive API & account permissions." }}"
                safeMsg.isNotBlank() && reason != null ->
                    "Drive API (${resp.statusCode}, $reason): $safeMsg"
                safeMsg.isNotBlank() ->
                    "Drive API (${resp.statusCode}): $safeMsg"
                reason != null ->
                    "Drive API HTTP ${resp.statusCode} ($reason)"
                else ->
                    "Drive API HTTP ${resp.statusCode}"
            }
            formatted to reason
        } catch (_: Exception) {
            val safeBody = com.example.data.sheets.GoogleSheetsOAuthHelper.redactSensitiveText(resp.body.take(120))
            "Drive API HTTP ${resp.statusCode}${if (safeBody.isNotBlank()) ": $safeBody" else ""}" to null
        }
    }

    private fun extractErrorMessage(resp: DriveHttpResponse): String = extractErrorDetails(resp).first
}
