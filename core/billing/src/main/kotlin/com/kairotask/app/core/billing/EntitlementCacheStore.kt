package com.kairotask.app.core.billing

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class CachedEntitlement(
    val plan: ProPlan = ProPlan.FREE,
    val purchaseTokenHash: String? = null,
    val verifiedAtEpochMs: Long = 0L,
    val subscriptionGraceUntilEpochMs: Long? = null,
    val installTimestampEpochMs: Long = 0L,
    val debugProOverride: Boolean = false
)

interface EntitlementCacheStore {
    fun read(): CachedEntitlement
    fun write(entitlement: CachedEntitlement)
}

/**
 * Hardware-backed Encrypted Offline Entitlement Cache (`kt_entitlement_cache`) so Pro licenses
 * never lock out users when offline (e.g., underground parking garages or airplane mode).
 */
@Singleton
class EncryptedEntitlementCacheStore @Inject constructor(
    @ApplicationContext private val context: Context
) : EntitlementCacheStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val masterKey: MasterKey by lazy {
        MasterKey.Builder(context, ENTITLEMENT_KEYSTORE_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    private val prefs: SharedPreferences by lazy {
        EncryptedSharedPreferences.create(
            context,
            ENTITLEMENT_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    override fun read(): CachedEntitlement {
        val raw = prefs.getString(KEY_CACHED_JSON, null) ?: return CachedEntitlement()
        return runCatching { json.decodeFromString<CachedEntitlement>(raw) }
            .getOrElse { CachedEntitlement() }
    }

    override fun write(entitlement: CachedEntitlement) {
        prefs.edit().putString(KEY_CACHED_JSON, json.encodeToString(entitlement)).apply()
    }

    companion object {
        const val ENTITLEMENT_PREFS_NAME = "kt_entitlement_cache"
        const val ENTITLEMENT_KEYSTORE_ALIAS = "kairotask_entitlement_cache_key"
        private const val KEY_CACHED_JSON = "entitlement_payload_v1"
    }
}
