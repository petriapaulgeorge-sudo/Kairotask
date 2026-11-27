package com.kairotask.app.core.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class VerifiedPurchaseRecord(
    val productId: String,
    val purchaseToken: String,
    val isAcknowledged: Boolean,
    val purchaseTimeMs: Long
)

data class StorePriceMap(
    val lifetimePrice: String = BillingProducts.FALLBACK_PRICE_LIFETIME,
    val founderPrice: String = BillingProducts.FALLBACK_PRICE_FOUNDER,
    val annualPrice: String = BillingProducts.FALLBACK_PRICE_ANNUAL
)

interface PlayBillingGateway {
    fun initialize(
        onConnected: () -> Unit,
        onDisconnected: () -> Unit,
        onPurchasesReceived: (List<VerifiedPurchaseRecord>) -> Unit,
        onPricesUpdated: (StorePriceMap) -> Unit,
        onError: (String) -> Unit
    )
    fun queryExistingPurchases()
    fun launchPurchase(activity: Activity, productId: String): Boolean
    fun endConnection()
}

/**
 * Production Google Play Billing Library v7.1.1 gateway.
 * Communicates with Google Play via Binder IPC (requires zero INTERNET permission in Kairotask).
 */
@Singleton
class GooglePlayBillingGateway @Inject constructor(
    @ApplicationContext private val context: Context
) : PlayBillingGateway, PurchasesUpdatedListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var billingClient: BillingClient? = null
    private val productDetailsCache = mutableMapOf<String, ProductDetails>()

    private var onPurchasesCb: ((List<VerifiedPurchaseRecord>) -> Unit)? = null
    private var onPricesCb: ((StorePriceMap) -> Unit)? = null
    private var onErrorCb: ((String) -> Unit)? = null
    private var onConnectedCb: (() -> Unit)? = null
    private var onDisconnectedCb: (() -> Unit)? = null

    override fun initialize(
        onConnected: () -> Unit,
        onDisconnected: () -> Unit,
        onPurchasesReceived: (List<VerifiedPurchaseRecord>) -> Unit,
        onPricesUpdated: (StorePriceMap) -> Unit,
        onError: (String) -> Unit
    ) {
        onConnectedCb = onConnected
        onDisconnectedCb = onDisconnected
        onPurchasesCb = onPurchasesReceived
        onPricesCb = onPricesUpdated
        onErrorCb = onError

        if (billingClient == null) {
            billingClient = BillingClient.newBuilder(context)
                .setListener(this)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build()
                )
                .build()
        }

        val client = billingClient ?: return
        if (client.isReady) {
            onConnected()
            queryProducts()
            queryExistingPurchases()
            return
        }

        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    onConnectedCb?.invoke()
                    queryProducts()
                    queryExistingPurchases()
                } else {
                    onDisconnectedCb?.invoke()
                }
            }

            override fun onBillingServiceDisconnected() {
                onDisconnectedCb?.invoke()
            }
        })
    }

    private fun queryProducts() {
        val client = billingClient ?: return
        if (!client.isReady) return

        val inAppProducts = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.PRODUCT_PRO_LIFETIME)
                .setProductType(BillingClient.ProductType.INAPP)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.PRODUCT_PRO_FOUNDER_LIFETIME)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )
        val inAppParams = QueryProductDetailsParams.newBuilder()
            .setProductList(inAppProducts)
            .build()

        val subsProducts = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.PRODUCT_PRO_ANNUAL)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )
        val subsParams = QueryProductDetailsParams.newBuilder()
            .setProductList(subsProducts)
            .build()

        client.queryProductDetailsAsync(inAppParams) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                detailsList.forEach { productDetailsCache[it.productId] = it }
                emitUpdatedPrices()
            }
        }

        client.queryProductDetailsAsync(subsParams) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                detailsList.forEach { productDetailsCache[it.productId] = it }
                emitUpdatedPrices()
            }
        }
    }

    private fun emitUpdatedPrices() {
        val lifetime = productDetailsCache[BillingProducts.PRODUCT_PRO_LIFETIME]
            ?.oneTimePurchaseOfferDetails?.formattedPrice
            ?: BillingProducts.FALLBACK_PRICE_LIFETIME
        val founder = productDetailsCache[BillingProducts.PRODUCT_PRO_FOUNDER_LIFETIME]
            ?.oneTimePurchaseOfferDetails?.formattedPrice
            ?: BillingProducts.FALLBACK_PRICE_FOUNDER
        val annual = productDetailsCache[BillingProducts.PRODUCT_PRO_ANNUAL]
            ?.subscriptionOfferDetails
            ?.firstOrNull()
            ?.pricingPhases
            ?.pricingPhaseList
            ?.lastOrNull()
            ?.formattedPrice
            ?.let { "$it/year" }
            ?: BillingProducts.FALLBACK_PRICE_ANNUAL

        onPricesCb?.invoke(StorePriceMap(lifetime, founder, annual))
    }

    override fun queryExistingPurchases() {
        val client = billingClient ?: return
        if (!client.isReady) return

        val collected = mutableListOf<VerifiedPurchaseRecord>()
        val inAppParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val subsParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(inAppParams) { inAppResult, inAppList ->
            if (inAppResult.responseCode == BillingClient.BillingResponseCode.OK) {
                collected += handleAndAcknowledge(inAppList)
            }
            client.queryPurchasesAsync(subsParams) { subsResult, subsList ->
                if (subsResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    collected += handleAndAcknowledge(subsList)
                }
                onPurchasesCb?.invoke(collected)
            }
        }
    }

    override fun launchPurchase(activity: Activity, productId: String): Boolean {
        val client = billingClient ?: return false
        if (!client.isReady) {
            onErrorCb?.invoke("Google Play Billing unavailable offline. Cached entitlements remain active.")
            return false
        }
        val details = productDetailsCache[productId]
        if (details == null) {
            onErrorCb?.invoke("Product $productId not yet loaded from Play Store.")
            return false
        }

        val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)

        if (details.productType == BillingClient.ProductType.SUBS) {
            val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken
            if (offerToken != null) {
                productParamsBuilder.setOfferToken(offerToken)
            }
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
            .build()

        val result = client.launchBillingFlow(activity, flowParams)
        return result.responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases != null) {
                    val verified = handleAndAcknowledge(purchases)
                    onPurchasesCb?.invoke(verified)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                onErrorCb?.invoke("Purchase canceled.")
            }
            else -> {
                onErrorCb?.invoke("Billing error (${billingResult.responseCode}): ${billingResult.debugMessage}")
            }
        }
    }

    private fun handleAndAcknowledge(purchases: List<Purchase>): List<VerifiedPurchaseRecord> {
        val records = mutableListOf<VerifiedPurchaseRecord>()
        val client = billingClient
        for (purchase in purchases) {
            if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            if (!purchase.isAcknowledged && client != null && client.isReady) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                scope.launch {
                    client.acknowledgePurchase(ackParams) {}
                }
            }
            for (productId in purchase.products) {
                records += VerifiedPurchaseRecord(
                    productId = productId,
                    purchaseToken = purchase.purchaseToken,
                    isAcknowledged = true,
                    purchaseTimeMs = purchase.purchaseTime
                )
            }
        }
        return records
    }

    override fun endConnection() {
        billingClient?.endConnection()
        billingClient = null
    }
}
