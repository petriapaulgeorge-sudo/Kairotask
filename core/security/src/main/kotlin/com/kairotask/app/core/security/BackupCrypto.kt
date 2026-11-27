package com.kairotask.app.core.security

import com.kairotask.app.core.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class VaultBackupPayload(
    val schemaVersion: Int = 2,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val tasks: List<Task>,
    val places: List<SmartPlace>,
    val carProfiles: List<CarBluetoothProfile>,
    val nfcTags: List<NfcTagAnchor>,
    val birthdays: List<Birthday> = emptyList(),
    val settings: GlobalAutomationSettings
)

@Serializable
data class SharedTaskSnippet(
    val title: String,
    val notes: String = "",
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val checklistItems: List<String> = emptyList(),
    val placeName: String? = null,
    val placeLatitude: Double? = null,
    val placeLongitude: Double? = null,
    val placeRadiusMeters: Float = 100f
)

/**
 * Handles password-protected AES-256-GCM encryption for:
 * 1) Full `.kairotask` offline vault backups
 * 2) Compact `.ktask` / QR-code P2P task & place sharing snippets (zero-cloud)
 */
object BackupCrypto {

    private val MAGIC_BACKUP = byteArrayOf('K'.code.toByte(), 'T'.code.toByte(), 'K'.code.toByte(), 'P'.code.toByte())
    private const val VERSION: Byte = 0x01
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    const val QR_PREFIX = "KAIROTASK1:"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encryptBackup(payload: VaultBackupPayload, password: String): ByteArray {
        require(password.length >= 6) { "Backup password must be at least 6 characters." }
        val plaintext = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        return encryptEnvelope(plaintext, password)
    }

    fun decryptBackup(encryptedBytes: ByteArray, password: String): VaultBackupPayload {
        val plaintext = decryptEnvelope(encryptedBytes, password)
        return json.decodeFromString(String(plaintext, Charsets.UTF_8))
    }

    /**
     * Encrypts a P2P shared task snippet into a compact QR-safe string (`KAIROTASK1:...`).
     */
    fun encryptSnippetForQr(snippet: SharedTaskSnippet, sharePassphrase: String): String {
        require(sharePassphrase.isNotBlank()) { "Share passphrase cannot be empty." }
        val plaintext = json.encodeToString(snippet).toByteArray(Charsets.UTF_8)
        val encrypted = encryptEnvelope(plaintext, sharePassphrase)
        return QR_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(encrypted)
    }

    fun decryptSnippetFromQr(qrContent: String, sharePassphrase: String): SharedTaskSnippet {
        require(qrContent.startsWith(QR_PREFIX)) { "Not a valid Kairotask encrypted snippet." }
        val raw = Base64.getUrlDecoder().decode(qrContent.removePrefix(QR_PREFIX))
        val plaintext = decryptEnvelope(raw, sharePassphrase)
        return json.decodeFromString(String(plaintext, Charsets.UTF_8))
    }

    private fun encryptEnvelope(plaintext: ByteArray, password: String): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        val ciphertext = cipher.doFinal(plaintext)

        return ByteArrayOutputStream().apply {
            write(MAGIC_BACKUP)
            write(VERSION.toInt())
            write(salt)
            write(iv)
            write(ciphertext)
        }.toByteArray()
    }

    private fun decryptEnvelope(data: ByteArray, password: String): ByteArray {
        val headerSize = MAGIC_BACKUP.size + 1 + SALT_LEN + IV_LEN
        require(data.size > headerSize + 16) { "Corrupted or truncated encrypted Kairotask file." }
        for (i in MAGIC_BACKUP.indices) {
            require(data[i] == MAGIC_BACKUP[i]) { "Invalid Kairotask file signature." }
        }
        require(data[MAGIC_BACKUP.size] == VERSION) { "Unsupported Kairotask archive version." }

        var cursor = MAGIC_BACKUP.size + 1
        val salt = data.copyOfRange(cursor, cursor + SALT_LEN)
        cursor += SALT_LEN
        val iv = data.copyOfRange(cursor, cursor + IV_LEN)
        cursor += IV_LEN
        val ciphertext = data.copyOfRange(cursor, data.size)

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
