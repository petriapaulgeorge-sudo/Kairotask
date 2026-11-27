package com.kairotask.app.core.billing

import android.app.Activity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IsDebugBuild

/**
 * Coordinates Google Play Billing v7, Encrypted Offline Entitlement Cache (`kt_entitlement_cache`),
 * Free Tier quota checks (2 Smart Places, 5 Vault Attachments), Founder's 48h Early Adopter Offer,
 * and Debug Pro Override (strictly gated by BuildConfig.DEBUG).
 */
@Singleton
class BillingManager(
    private val cacheStore: EntitlementCacheStore,
    private val gateway: PlayBillingGateway,
    private val isDebugBuild: Boolean,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    @Inject
    constructor(
        cacheStore: EntitlementCacheStore,
        gateway: PlayBillingGateway,
        @IsDebugBuild isDebugBuild: Boolean
    ) : this(cacheStore, gateway, isDebugBuild, { System.currentTimeMillis() })

    private val _state = MutableStateFlow(hydrateFromOfflineCache())
    val state: StateFlow<BillingState> = _state.asStateFlow()
    val entitlementState: StateFlow<BillingState> = state

    private fun hydrateFromOfflineCache(): BillingState {
        val now = clock()
        var cached = cacheStore.read()
        if (cached.installTimestampEpochMs == 0L) {
            cached = cached.copy(installTimestampEpochMs = now)
            cacheStore.write(cached)
        }

        val founderDeadline = cached.installTimestampEpochMs + BillingProducts.FOUNDER_OFFER_WINDOW_MS
        val founderRemaining = (founderDeadline - now).coerceAtLeast(0L)
        val founderEligible = founderRemaining > 0L

        val effectiveDebugOverride = isDebugBuild && cached.debugProOverride
        val resolvedPlan = resolveEffectivePlan(cached, now, effectiveDebugOverride)

        return BillingState(
            activePlan = resolvedPlan,
            isProUnlocked = resolvedPlan != ProPlan.FREE,
            isDebugOverrideActive = effectiveDebugOverride,
            isDebugBuild = isDebugBuild,
            isFounderOfferEligible = founderEligible && resolvedPlan == ProPlan.FREE,
            founderOfferRemainingMs = founderRemaining,
            lastSyncedAtEpochMs = cached.verifiedAtEpochMs.takeIf { it > 0L }
        )
    }

    private fun resolveEffectivePlan(
        cached: CachedEntitlement,
        nowMs: Long,
        debugOverride: Boolean
    ): ProPlan {
        if (debugOverride) return ProPlan.LIFETIME
        return when (cached.plan) {
            ProPlan.LIFETIME, ProPlan.FOUNDER_LIFETIME -> cached.plan
            ProPlan.ANNUAL -> {
                // Offline grace: honor cached annual license even when offline until grace window expires
                val grace = cached.subscriptionGraceUntilEpochMs
                if (grace == null || nowMs <= grace) ProPlan.ANNUAL else ProPlan.FREE
            }
            ProPlan.FREE -> ProPlan.FREE
        }
    }

    fun startConnection() {
        gateway.initialize(
            onConnected = {
                _state.value = _state.value.copy(isStoreConnected = true)
            },
            onDisconnected = {
                // Offline cache stays intact; never revoke entitlement on disconnect!
                _state.value = _state.value.copy(isStoreConnected = false)
            },
            onPurchasesReceived = { purchases ->
                applyVerifiedPurchases(purchases)
            },
            onPricesUpdated = { prices ->
                _state.value = _state.value.copy(
                    lifetimePrice = prices.lifetimePrice,
                    founderPrice = prices.founderPrice,
                    annualPrice = prices.annualPrice
                )
            },
            onError = { err ->
                _state.value = _state.value.copy(statusMessage = err)
            }
        )
    }

    fun refreshFounderWindow() {
        _state.value = hydrateFromOfflineCache().copy(
            lifetimePrice = _state.value.lifetimePrice,
            founderPrice = _state.value.founderPrice,
            annualPrice = _state.value.annualPrice,
            isStoreConnected = _state.value.isStoreConnected
        )
    }

    fun applyVerifiedPurchases(purchases: List<VerifiedPurchaseRecord>) {
        val now = clock()
        val cached = cacheStore.read()

        val highestPlanRecord = purchases
            .mapNotNull { rec ->
                val plan = when (rec.productId) {
                    BillingProducts.PRODUCT_PRO_FOUNDER_LIFETIME -> ProPlan.FOUNDER_LIFETIME
                    BillingProducts.PRODUCT_PRO_LIFETIME -> ProPlan.LIFETIME
                    BillingProducts.PRODUCT_PRO_ANNUAL -> ProPlan.ANNUAL
                    else -> null
                }
                plan?.let { it to rec }
            }
            .maxByOrNull { (plan, _) ->
                when (plan) {
                    ProPlan.LIFETIME -> 3
                    ProPlan.FOUNDER_LIFETIME -> 3
                    ProPlan.ANNUAL -> 2
                    ProPlan.FREE -> 0
                }
            }

        val updated = if (highestPlanRecord != null) {
            val (plan, record) = highestPlanRecord
            cached.copy(
                plan = plan,
                purchaseTokenHash = sha256Hex(record.purchaseToken),
                verifiedAtEpochMs = now,
                subscriptionGraceUntilEpochMs = if (plan == ProPlan.ANNUAL) {
                    now + ANNUAL_OFFLINE_GRACE_MS
                } else {
                    null
                }
            )
        } else {
            // Only downgrade ANNUAL if Play Store explicitly returned empty while online
            // Keep LIFETIME/FOUNDER untouched unless explicitly absent when synced online
            cached.copy(
                plan = if (cached.plan == ProPlan.ANNUAL) ProPlan.FREE else cached.plan,
                verifiedAtEpochMs = now
            )
        }

        cacheStore.write(updated)
        val refreshed = hydrateFromOfflineCache()
        _state.value = refreshed.copy(
            lifetimePrice = _state.value.lifetimePrice,
            founderPrice = _state.value.founderPrice,
            annualPrice = _state.value.annualPrice,
            isStoreConnected = _state.value.isStoreConnected,
            statusMessage = if (refreshed.isProUnlocked) "Kairotask Pro active (${refreshed.activePlan.displayName})" else "Purchases checked"
        )
    }

    fun launchPurchase(activity: Activity, productId: String): Boolean =
        gateway.launchPurchase(activity, productId)

    fun restorePurchases() {
        gateway.queryExistingPurchases()
    }

    /**
     * Developer-only Debug Pro Toggle (Tab 4 Vault & System). Ignored in release builds.
     */
    fun setDebugProOverride(enabled: Boolean) {
        if (!isDebugBuild) return
        val updated = cacheStore.read().copy(debugProOverride = enabled)
        cacheStore.write(updated)
        val refreshed = hydrateFromOfflineCache()
        _state.value = refreshed.copy(
            lifetimePrice = _state.value.lifetimePrice,
            founderPrice = _state.value.founderPrice,
            annualPrice = _state.value.annualPrice,
            isStoreConnected = _state.value.isStoreConnected,
            statusMessage = if (enabled) "Debug Pro override enabled" else "Debug Pro override disabled"
        )
    }

    fun isFeatureUnlocked(feature: ProFeature): Boolean = _state.value.isProUnlocked

    fun canAddSmartPlace(currentPlaceCount: Int): Boolean =
        _state.value.isProUnlocked || currentPlaceCount < BillingProducts.MAX_FREE_SMART_PLACES

    fun canAddVaultAttachment(currentAttachmentCount: Int): Boolean =
        _state.value.isProUnlocked || currentAttachmentCount < BillingProducts.MAX_FREE_VAULT_ATTACHMENTS

    fun clearStatusMessage() {
        _state.value = _state.value.copy(statusMessage = null)
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val ANNUAL_OFFLINE_GRACE_MS = 30L * 24L * 60L * 60L * 1000L // 30-day offline grace
    }
}
