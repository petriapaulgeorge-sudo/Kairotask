package com.kairotask.app.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides hardware-backed EncryptedSharedPreferences (`kt_secure_meta`)
 * wrapped with Android Keystore key alias `kairotask_sqlcipher_passphrase_key`.
 */
@Singleton
class SecureMetaStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val masterKey: MasterKey by lazy {
        MasterKey.Builder(context, SQLCIPHER_KEYSTORE_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    val prefs: SharedPreferences by lazy {
        EncryptedSharedPreferences.create(
            context,
            SECURE_META_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /**
     * Returns or generates a 256-bit random passphrase for the requested SQLCipher vault.
     */
    fun getOrCreateDatabasePassphrase(mode: VaultMode): ByteArray {
        val key = when (mode) {
            VaultMode.PRIMARY -> KEY_PRIMARY_DB_PASSPHRASE
            VaultMode.DECOY -> KEY_DECOY_DB_PASSPHRASE
        }
        val existing = prefs.getString(key, null)
        if (existing != null) {
            return Base64.getDecoder().decode(existing)
        }
        val rawBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val encoded = Base64.getEncoder().encodeToString(rawBytes)
        prefs.edit().putString(key, encoded).apply()
        return rawBytes
    }

    companion object {
        const val SECURE_META_PREFS_NAME = "kt_secure_meta"
        const val SQLCIPHER_KEYSTORE_ALIAS = "kairotask_sqlcipher_passphrase_key"
        private const val KEY_PRIMARY_DB_PASSPHRASE = "sqlcipher_passphrase_primary_v1"
        private const val KEY_DECOY_DB_PASSPHRASE = "sqlcipher_passphrase_decoy_v1"
    }
}
