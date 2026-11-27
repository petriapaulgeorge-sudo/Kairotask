package com.kairotask.app.core.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

data class RemoteDriveSnapshot(
    val vaultFileId: String,
    val manifest: DriveSyncManifest?,
    val encryptedVaultBytes: ByteArray? = null
)

/**
 * Abstraction over Google Drive REST API v3 `appDataFolder` operations so
 * [DriveEncryptedSyncManager] can be cleanly unit-tested without live network access.
 */
interface DriveAppDataClient {
    suspend fun fetchRemoteManifest(accessToken: String): DriveSyncManifest?
    suspend fun downloadEncryptedVault(accessToken: String): ByteArray?
    suspend fun uploadEncryptedVaultAndManifest(
        accessToken: String,
        manifest: DriveSyncManifest,
        encryptedVaultBytes: ByteArray
    )
}

/**
 * Minimal zero-dependency HTTPS client talking strictly to Google Drive REST API v3
 * `spaces=appDataFolder` (zero developer servers, zero access to user's visible Drive files).
 */
@Singleton
class HttpsDriveAppDataClient @Inject constructor() : DriveAppDataClient {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun fetchRemoteManifest(accessToken: String): DriveSyncManifest? =
        withContext(Dispatchers.IO) {
            val fileId = findAppDataFileId(accessToken, MANIFEST_FILE_NAME) ?: return@withContext null
            val bytes = downloadFileById(accessToken, fileId) ?: return@withContext null
            runCatching { json.decodeFromString<DriveSyncManifest>(String(bytes, Charsets.UTF_8)) }.getOrNull()
        }

    override suspend fun downloadEncryptedVault(accessToken: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val fileId = findAppDataFileId(accessToken, ENCRYPTED_VAULT_FILE_NAME) ?: return@withContext null
            downloadFileById(accessToken, fileId)
        }

    override suspend fun uploadEncryptedVaultAndManifest(
        accessToken: String,
        manifest: DriveSyncManifest,
        encryptedVaultBytes: ByteArray
    ) = withContext(Dispatchers.IO) {
        upsertAppDataFile(
            accessToken = accessToken,
            fileName = ENCRYPTED_VAULT_FILE_NAME,
            mimeType = "application/octet-stream",
            content = encryptedVaultBytes
        )
        upsertAppDataFile(
            accessToken = accessToken,
            fileName = MANIFEST_FILE_NAME,
            mimeType = "application/json",
            content = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)
        )
    }

    private fun findAppDataFileId(accessToken: String, fileName: String): String? {
        val q = URLEncoder.encode("name='$fileName' and trashed=false", "UTF-8")
        val url = URL("$DRIVE_FILES_API?spaces=appDataFolder&fields=files(id,name)&q=$q")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $accessToken")
            connectTimeout = 15_000
            readTimeout = 20_000
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = json.parseToJsonElement(body).jsonObject
            val files = root["files"]?.jsonArray ?: return null
            files.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadFileById(accessToken: String, fileId: String): ByteArray? {
        val url = URL("$DRIVE_FILES_API/$fileId?alt=media")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $accessToken")
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun upsertAppDataFile(
        accessToken: String,
        fileName: String,
        mimeType: String,
        content: ByteArray
    ) {
        val existingId = findAppDataFileId(accessToken, fileName)
        val boundary = "kairotask_drive_boundary_${System.currentTimeMillis()}"
        val metadataJson = if (existingId == null) {
            """{"name":"$fileName","parents":["appDataFolder"]}"""
        } else {
            """{"name":"$fileName"}"""
        }

        val bodyBytes = ByteArrayOutputStream().apply {
            write("--$boundary\r\n".toByteArray())
            write("Content-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
            write(metadataJson.toByteArray(Charsets.UTF_8))
            write("\r\n--$boundary\r\n".toByteArray())
            write("Content-Type: $mimeType\r\n\r\n".toByteArray())
            write(content)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()

        val endpoint = if (existingId == null) {
            "$DRIVE_UPLOAD_API?uploadType=multipart"
        } else {
            "$DRIVE_UPLOAD_API/$existingId?uploadType=multipart"
        }
        val method = if (existingId == null) "POST" else "PATCH"

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            doOutput = true
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        try {
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                error("Google Drive upload HTTP $code: ${err.take(200)}")
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val ENCRYPTED_VAULT_FILE_NAME = "kairotask_sync_vault.enc"
        const val MANIFEST_FILE_NAME = "manifest.json"
        private const val DRIVE_FILES_API = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_API = "https://www.googleapis.com/upload/drive/v3/files"
    }
}
