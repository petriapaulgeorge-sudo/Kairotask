package com.kairotask.app.core.ui.billing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.kairotask.app.core.billing.BillingProducts
import com.kairotask.app.core.billing.BillingState
import com.kairotask.app.core.billing.ProFeature
import com.kairotask.app.core.ui.components.KairotaskEmblem
import com.kairotask.app.core.ui.theme.KairotaskColors

/**
 * Dual-Option Paywall on One Screen:
 * 1) Lifetime License ($21.99 one-time — or Founder's Early Adopter Offer $14.99 during first 48h)
 *    highlighted as "Best Value • Pay Once, Own Forever"
 * 2) Annual Subscription ($8.99/year with 7-day free trial)
 */
@Composable
fun ProPaywallScreen(
    billingState: BillingState,
    onPurchaseProduct: (productId: String) -> Unit,
    onRestorePurchases: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lifetimeProductId = if (billingState.isFounderOfferEligible) {
        BillingProducts.PRODUCT_PRO_FOUNDER_LIFETIME
    } else {
        BillingProducts.PRODUCT_PRO_LIFETIME
    }
    var selectedProductId by remember(lifetimeProductId) { mutableStateOf(lifetimeProductId) }

    val founderHoursLeft = (billingState.founderOfferRemainingMs / 3_600_000L).coerceAtLeast(0L)
    val founderMinutesLeft = ((billingState.founderOfferRemainingMs % 3_600_000L) / 60_000L).coerceAtLeast(0L)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = KairotaskColors.VaultObsidian
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onRestorePurchases) {
                    Text("Restore Purchases", color = KairotaskColors.SoftIndigo)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            // Hero with Kairotask Emblem
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KairotaskEmblem(size = 80.dp)
                Text(
                    text = "Unlock Kairotask Pro",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = "100% on-device automation. Zero cloud accounts, zero telemetry, offline license cache.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KairotaskColors.SlateTextMuted
                )

                if (billingState.isFounderOfferEligible) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = KairotaskColors.KairosAmber.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, KairotaskColors.KairosAmber)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = KairotaskColors.KairosAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Founder's 48h Offer • ${founderHoursLeft}h ${founderMinutesLeft}m left",
                                style = MaterialTheme.typography.labelMedium,
                                color = KairotaskColors.KairosAmber
                            )
                        }
                    }
                }
            }

            // Dual-Option Plan Cards on ONE Screen
            val isLifetimeSelected = selectedProductId == lifetimeProductId
            Surface(
                onClick = { selectedProductId = lifetimeProductId },
                shape = RoundedCornerShape(20.dp),
                color = if (isLifetimeSelected) KairotaskColors.DeepSapphire.copy(alpha = 0.45f) else KairotaskColors.ObsidianSurface,
                border = BorderStroke(
                    width = if (isLifetimeSelected) 2.dp else 1.dp,
                    brush = Brush.linearGradient(
                        if (isLifetimeSelected) {
                            listOf(KairotaskColors.KairosAmber, KairotaskColors.ElectricIndigo)
                        } else {
                            listOf(KairotaskColors.SlateBorderDark, KairotaskColors.SlateBorderDark)
                        }
                    )
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = KairotaskColors.KairosAmber
                        ) {
                            Text(
                                text = "Best Value • Pay Once, Own Forever",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KairotaskColors.VaultObsidian,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        RadioButton(
                            selected = isLifetimeSelected,
                            onClick = { selectedProductId = lifetimeProductId },
                            colors = RadioButtonDefaults.colors(selectedColor = KairotaskColors.KairosAmber)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (billingState.isFounderOfferEligible) billingState.founderPrice else billingState.lifetimePrice,
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White
                        )
                        if (billingState.isFounderOfferEligible) {
                            Text(
                                text = billingState.lifetimePrice,
                                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = TextDecoration.LineThrough),
                                color = KairotaskColors.SlateTextMuted,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        Text(
                            text = "one-time",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KairotaskColors.SlateTextMuted,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Text(
                        text = if (billingState.isFounderOfferEligible) {
                            "Founder's Early Adopter Lifetime License — cached offline forever."
                        } else {
                            "Lifetime Pro License — never pay a subscription, works offline."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }

            // Option 2: Annual Subscription with 7-day free trial
            val isAnnualSelected = selectedProductId == BillingProducts.PRODUCT_PRO_ANNUAL
            Surface(
                onClick = { selectedProductId = BillingProducts.PRODUCT_PRO_ANNUAL },
                shape = RoundedCornerShape(20.dp),
                color = if (isAnnualSelected) KairotaskColors.DeepSapphire.copy(alpha = 0.35f) else KairotaskColors.ObsidianSurface,
                border = BorderStroke(
                    width = if (isAnnualSelected) 2.dp else 1.dp,
                    color = if (isAnnualSelected) KairotaskColors.ElectricIndigo else KairotaskColors.SlateBorderDark
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Annual Pro", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = KairotaskColors.EmeraldMint.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    "7-Day Free Trial",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KairotaskColors.EmeraldMint,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = "${billingState.annualPrice} after free trial • Cancel anytime",
                            style = MaterialTheme.typography.bodySmall,
                            color = KairotaskColors.SlateTextMuted
                        )
                    }
                    RadioButton(
                        selected = isAnnualSelected,
                        onClick = { selectedProductId = BillingProducts.PRODUCT_PRO_ANNUAL },
                        colors = RadioButtonDefaults.colors(selectedColor = KairotaskColors.ElectricIndigo)
                    )
                }
            }

            // CTA Button
            Button(
                onClick = { onPurchaseProduct(selectedProductId) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLifetimeSelected) KairotaskColors.KairosAmber else KairotaskColors.ElectricIndigo,
                    contentColor = if (isLifetimeSelected) KairotaskColors.VaultObsidian else Color.White
                )
            ) {
                Text(
                    text = if (isLifetimeSelected) {
                        val price = if (billingState.isFounderOfferEligible) billingState.founderPrice else billingState.lifetimePrice
                        "Own Kairotask Pro Forever • $price"
                    } else {
                        "Start 7-Day Free Trial • ${billingState.annualPrice}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            // Pro Capabilities Breakdown
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = KairotaskColors.ObsidianSurface
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Everything Included in Pro",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    ProFeature.entries.forEach { feature ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = KairotaskColors.EmeraldMint,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Column {
                                Text(feature.displayName, style = MaterialTheme.typography.labelLarge, color = Color.White)
                                Text(feature.summary, style = MaterialTheme.typography.bodySmall, color = KairotaskColors.SlateTextMuted)
                            }
                        }
                    }
                }
            }

            // Free tier transparency footer
            Text(
                text = "Generous Free Tier always stays free: unlimited tasks, checklists, calendar, up to 2 Smart Places, 5 encrypted vault attachments, and full SQLCipher AES-256 encryption.",
                style = MaterialTheme.typography.bodySmall,
                color = KairotaskColors.SlateTextMuted,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}
