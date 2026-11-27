package com.kairotask.app.core.billing

import kotlinx.serialization.Serializable

@Serializable
enum class ProPlan(val displayName: String, val productId: String?) {
    FREE("Free Tier", null),
    ANNUAL("Pro Annual", BillingProducts.PRODUCT_PRO_ANNUAL),
    LIFETIME("Pro Lifetime", BillingProducts.PRODUCT_PRO_LIFETIME),
    FOUNDER_LIFETIME("Founder's Lifetime", BillingProducts.PRODUCT_PRO_FOUNDER_LIFETIME)
}

enum class ProFeature(val displayName: String, val summary: String) {
    UNLIMITED_SMART_PLACES("Unlimited Smart Places", "Save more than 2 Smart Places with custom radii & icons."),
    WIFI_BSSID_ANCHORING("Wi-Fi BSSID Anchoring", "Pin arrival accuracy indoors and prevent GPS drift loops."),
    EN_ROUTE_CORRIDOR("En-Route Corridor Alerts", "Notify when driving within 500m of a place with pending tasks."),
    CAR_BLUETOOTH_AND_PARKING("Car BT & Auto-Parking Pin", "Trigger on enter/exit car with automatic parking pin & meter timer."),
    IN_CALL_OVERLAY("In-Call Floating Overlay", "Compact draggable Compose card with talking points during calls."),
    MESSAGING_KEYWORDS("Messaging Keyword Triggers", "100% on-device SMS, WhatsApp, Telegram & Signal keyword triggers."),
    NFC_TRIGGERS("NFC Tag Anchors", "Tap physical NDEF stickers to trigger or complete tasks."),
    COMPOUND_RULES("Compound AND/OR/NOT Rules", "Chain multi-dimensional triggers with time windows & negations."),
    UNLIMITED_VAULT_ATTACHMENTS("Unlimited Encrypted Vault", "Store more than 5 AES-256-GCM encrypted photos, PDFs & memos."),
    DECOY_PIN("Decoy PIN (Duress Mode)", "Secondary PIN opens an isolated benign SQLCipher database."),
    ENCRYPTED_BACKUP_AND_P2P("Encrypted Backup & P2P Share", "Export .kairotask archives and share encrypted QR / .ktask snippets."),
    GOOGLE_DRIVE_ZERO_KNOWLEDGE_SYNC("Zero-Knowledge Google Drive Sync", "Client-side AES-256-GCM encrypted backup to your hidden drive.appdata folder.")
}

object BillingProducts {
    const val PRODUCT_PRO_LIFETIME = "kairotask_pro_lifetime"
    const val PRODUCT_PRO_FOUNDER_LIFETIME = "kairotask_pro_founder_lifetime"
    const val PRODUCT_PRO_ANNUAL = "kairotask_pro_annual"

    const val FALLBACK_PRICE_LIFETIME = "$21.99"
    const val FALLBACK_PRICE_FOUNDER = "$14.99"
    const val FALLBACK_PRICE_ANNUAL = "$8.99/year"

    const val MAX_FREE_SMART_PLACES = 2
    const val MAX_FREE_VAULT_ATTACHMENTS = 5
    const val FOUNDER_OFFER_WINDOW_MS = 48L * 60L * 60L * 1000L // 48 hours
}

data class ProductOffering(
    val productId: String,
    val title: String,
    val formattedPrice: String,
    val badge: String?,
    val isSubscription: Boolean,
    val freeTrialLabel: String? = null
)

data class BillingState(
    val activePlan: ProPlan = ProPlan.FREE,
    val isProUnlocked: Boolean = false,
    val isDebugOverrideActive: Boolean = false,
    val isDebugBuild: Boolean = false,
    val isFounderOfferEligible: Boolean = true,
    val founderOfferRemainingMs: Long = BillingProducts.FOUNDER_OFFER_WINDOW_MS,
    val lifetimePrice: String = BillingProducts.FALLBACK_PRICE_LIFETIME,
    val founderPrice: String = BillingProducts.FALLBACK_PRICE_FOUNDER,
    val annualPrice: String = BillingProducts.FALLBACK_PRICE_ANNUAL,
    val isStoreConnected: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null,
    val statusMessage: String? = null
) {
    val isPro: Boolean
        get() = isProUnlocked
}
