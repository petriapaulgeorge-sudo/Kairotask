package com.kairotask.app.core.billing

import android.app.Activity
import com.google.common.truth.Truth.assertThat
import org.junit.Test

private class InMemoryEntitlementCacheStore(
    private var current: CachedEntitlement = CachedEntitlement()
) : EntitlementCacheStore {
    override fun read(): CachedEntitlement = current
    override fun write(entitlement: CachedEntitlement) {
        current = entitlement
    }
}

private class FakePlayBillingGateway : PlayBillingGateway {
    override fun initialize(
        onConnected: () -> Unit,
        onDisconnected: () -> Unit,
        onPurchasesReceived: (List<VerifiedPurchaseRecord>) -> Unit,
        onPricesUpdated: (StorePriceMap) -> Unit,
        onError: (String) -> Unit
    ) {
        onDisconnected() // Simulate offline underground garage!
    }
    override fun queryExistingPurchases() = Unit
    override fun launchPurchase(activity: Activity, productId: String): Boolean = true
    override fun endConnection() = Unit
}

class BillingManagerTest {

    @Test
    fun `free tier enforces 2 Smart Places and 5 Vault Attachments quotas`() {
        val cache = InMemoryEntitlementCacheStore()
        val manager = BillingManager(cache, FakePlayBillingGateway(), isDebugBuild = false, clock = { 1_000_000L })

        assertThat(manager.state.value.isProUnlocked).isFalse()
        assertThat(manager.canAddSmartPlace(0)).isTrue()
        assertThat(manager.canAddSmartPlace(1)).isTrue()
        assertThat(manager.canAddSmartPlace(2)).isFalse()

        assertThat(manager.canAddVaultAttachment(4)).isTrue()
        assertThat(manager.canAddVaultAttachment(5)).isFalse()
        assertThat(manager.isFeatureUnlocked(ProFeature.COMPOUND_RULES)).isFalse()
    }

    @Test
    fun `offline entitlement cache preserves Pro Lifetime unlock across cold restart with no Play connection`() {
        var now = 10_000_000L
        val cache = InMemoryEntitlementCacheStore()
        val manager1 = BillingManager(cache, FakePlayBillingGateway(), isDebugBuild = false, clock = { now })

        manager1.applyVerifiedPurchases(
            listOf(
                VerifiedPurchaseRecord(
                    productId = BillingProducts.PRODUCT_PRO_LIFETIME,
                    purchaseToken = "tok_lifetime_abc123",
                    isAcknowledged = true,
                    purchaseTimeMs = now
                )
            )
        )
        assertThat(manager1.state.value.isProUnlocked).isTrue()
        assertThat(manager1.state.value.activePlan).isEqualTo(ProPlan.LIFETIME)
        assertThat(manager1.canAddSmartPlace(10)).isTrue()
        assertThat(manager1.canAddVaultAttachment(50)).isTrue()

        // Cold restart 60 days later completely offline (FakePlayBillingGateway calls onDisconnected)
        now += 60L * 24L * 3_600_000L
        val manager2Offline = BillingManager(cache, FakePlayBillingGateway(), isDebugBuild = false, clock = { now })
        manager2Offline.startConnection()

        assertThat(manager2Offline.state.value.isStoreConnected).isFalse()
        assertThat(manager2Offline.state.value.isProUnlocked).isTrue()
        assertThat(manager2Offline.state.value.activePlan).isEqualTo(ProPlan.LIFETIME)
    }

    @Test
    fun `founder early adopter 48 hour window is active after install and expires after 48 hours`() {
        var now = 5_000_000L
        val cache = InMemoryEntitlementCacheStore()
        val manager = BillingManager(cache, FakePlayBillingGateway(), isDebugBuild = false, clock = { now })

        assertThat(manager.state.value.isFounderOfferEligible).isTrue()
        assertThat(manager.state.value.founderOfferRemainingMs).isEqualTo(BillingProducts.FOUNDER_OFFER_WINDOW_MS)

        // 24h later -> still eligible
        now += 24L * 3_600_000L
        manager.refreshFounderWindow()
        assertThat(manager.state.value.isFounderOfferEligible).isTrue()

        // 49h after install -> expired
        now += 25L * 3_600_000L
        manager.refreshFounderWindow()
        assertThat(manager.state.value.isFounderOfferEligible).isFalse()
        assertThat(manager.state.value.founderOfferRemainingMs).isEqualTo(0L)
    }

    @Test
    fun `debug pro override works strictly in debug builds and is ignored in release builds`() {
        val releaseManager = BillingManager(InMemoryEntitlementCacheStore(), FakePlayBillingGateway(), isDebugBuild = false)
        releaseManager.setDebugProOverride(true)
        assertThat(releaseManager.state.value.isProUnlocked).isFalse()
        assertThat(releaseManager.state.value.isDebugOverrideActive).isFalse()

        val debugManager = BillingManager(InMemoryEntitlementCacheStore(), FakePlayBillingGateway(), isDebugBuild = true)
        debugManager.setDebugProOverride(true)
        assertThat(debugManager.state.value.isProUnlocked).isTrue()
        assertThat(debugManager.state.value.isDebugOverrideActive).isTrue()

        debugManager.setDebugProOverride(false)
        assertThat(debugManager.state.value.isProUnlocked).isFalse()
    }
}
