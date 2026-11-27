package com.kairotask.app.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class EncryptedVaultFile(
    val vaultFileName: String,
    val plainSizeBytes: Long
)

/**
 * Hardware-backed Android Keystore AES-256-GCM Encrypted File Vault (`context.filesDir/vault`).
 *
 * File binary format:
 *   [1 byte: format version = 0x01]
 *   [12 bytes: per-file random GCM IV]
 *   [N bytes: AES-256-GCM ciphertext + 16-byte authentication tag]
 *
 * Attachments are NEVER stored in public MediaStore/Gallery and are decrypted strictly in-memory
 * via CipherInputStream when viewing or playing.
 */
@Singleton
class VaultEncryptionManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val vaultDir: File
        get() = File(context.filesDir, VAULT_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    private val secureTempDir: File
        get() = File(context.cacheDir, SECURE_CAPTURE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(VAULT_MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            VAULT_MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encryptStreamToVault(input: InputStream, extensionHint: String = "bin"): EncryptedVaultFile {
        val fileName = "${UUID.randomUUID()}.${extensionHint.filter { it.isLetterOrDigit() }.ifBlank { "bin" }}.ktenc"
        val targetFile = File(vaultDir, fileName)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        }
        val iv = cipher.iv
        require(iv.size == GCM_IV_LENGTH_BYTES) { "Unexpected GCM IV length: ${iv.size}" }

        var totalPlainBytes = 0L
        FileOutputStream(targetFile).use { fos ->
            fos.write(FORMAT_VERSION.toInt())
            fos.write(iv)
            CipherOutputStream(fos, cipher).use { cos ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    cos.write(buffer, 0, read)
                    totalPlainBytes += read
                }
            }
        }
        return EncryptedVaultFile(vaultFileName = fileName, plainSizeBytes = totalPlainBytes)
    }

    fun encryptBytesToVault(bytes: ByteArray, extensionHint: String = "bin"): EncryptedVaultFile {
        return bytes.inputStream().use { encryptStreamToVault(it, extensionHint) }
    }

    /**
     * Opens a strictly in-memory decrypting CipherInputStream for the encrypted vault file.
     * Caller MUST close the returned stream.
     */
    fun openDecryptedInputStream(vaultFileName: String): CipherInputStream {
        val file = resolveVaultFile(vaultFileName)
        val fis = FileInputStream(file)
        try {
            val version = fis.read()
            require(version == FORMAT_VERSION.toInt()) { "Unsupported vault file format version: $version" }
            val iv = ByteArray(GCM_IV_LENGTH_BYTES)
            var offset = 0
            while (offset < iv.size) {
                val r = fis.read(iv, offset, iv.size - offset)
                require(r > 0) { "Truncated vault IV header" }
                offset += r
            }
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(
                    Cipher.DECRYPT_MODE,
                    getOrCreateMasterKey(),
                    GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
                )
            }
            return CipherInputStream(fis, cipher)
        } catch (t: Throwable) {
            fis.close()
            throw t
        }
    }

    /**
     * Decrypts a vault attachment completely in-memory (RAM only) for preview/playback.
     */
    fun decryptToMemory(vaultFileName: String): ByteArray {
        return openDecryptedInputStream(vaultFileName).use { cis ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val read = cis.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    /**
     * Creates a private staging file inside app cache for in-app camera capture (never public MediaStore).
     * Must be passed to [ingestAndWipeTempFile] immediately after capture.
     */
    fun createPrivateCaptureTempFile(extension: String = "jpg"): File {
        return File(secureTempDir, "capture_${UUID.randomUUID()}.$extension")
    }

    /**
     * Encrypts a private temp capture file into the vault and overwrites + deletes the staging file.
     */
    fun ingestAndWipeTempFile(tempFile: File, extensionHint: String = "jpg"): EncryptedVaultFile {
        return try {
            FileInputStream(tempFile).use { fis ->
                encryptStreamToVault(fis, extensionHint)
            }
        } finally {
            secureWipeAndDelete(tempFile)
        }
    }

    fun secureDeleteVaultFile(vaultFileName: String): Boolean {
        val file = File(vaultDir, vaultFileName)
        if (!file.exists()) return false
        return secureWipeAndDelete(file)
    }

    fun countVaultFiles(): Int = vaultDir.listFiles()?.count { it.isFile } ?: 0

    fun totalVaultSizeBytes(): Long = vaultDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    /**
     * Reads raw encrypted `.ktenc` files from `filesDir/vault` (already AES-256-GCM encrypted)
     * for client-side zero-knowledge packaging.
     */
    fun readEncryptedVaultFiles(): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        vaultDir.listFiles()?.filter { it.isFile }?.forEach { file ->
            result[file.name] = file.readBytes()
        }
        return result
    }

    fun writeEncryptedVaultFiles(files: Map<String, ByteArray>) {
        files.forEach { (rawName, bytes) ->
            val safeName = File(rawName).name
            File(vaultDir, safeName).writeBytes(bytes)
        }
    }

    private fun resolveVaultFile(vaultFileName: String): File {
        val safeName = File(vaultFileName).name
        val file = File(vaultDir, safeName)
        require(file.exists() && file.isFile) { "Vault attachment missing: $safeName" }
        return file
    }

    private fun secureWipeAndDelete(file: File): Boolean {
        runCatching {
            if (file.exists() && file.length() > 0) {
                val length = file.length()
                val random = SecureRandom()
                val chunk = ByteArray(4096)
                FileOutputStream(file).use { fos ->
                    var remaining = length
                    while (remaining > 0) {
                        random.nextBytes(chunk)
                        val toWrite = minOf(remaining, chunk.size.toLong()).toInt()
                        fos.write(chunk, 0, toWrite)
                        remaining -= toWrite
                    }
                    fos.fd.sync()
                }
            }
        }
        return file.delete()
    }

    companion object {
        const val VAULT_MASTER_KEY_ALIAS = "kairotask_vault_aes256_master_key"
        const val VAULT_DIR_NAME = "vault"
        const val SECURE_CAPTURE_DIR_NAME = "secure_capture"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT_VERSION: Byte = 0x01
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}
