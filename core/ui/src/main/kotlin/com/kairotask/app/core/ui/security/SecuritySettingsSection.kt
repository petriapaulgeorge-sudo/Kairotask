package com.kairotask.app.core.ui.security

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kairotask.app.core.security.AutoLockTimeout
import com.kairotask.app.core.security.SecurityUiState
import com.kairotask.app.core.security.VaultMode
import com.kairotask.app.core.ui.theme.KairotaskColors

/**
 * Privacy & App Lock (Optional) section displayed inside Tab 4 ("Vault & System").
 * - App Lock is OFF by default while SQLCipher + Android Keystore remain always active.
 * - Enabling launches Set App PIN dialog; disabling requires verifying current Biometric or PIN.
 * - Supports Biometric toggle, Auto-Lock timeout, optional Decoy PIN (Pro), and Lock Now.
 */
@Composable
fun SecuritySettingsSection(
    securityState: SecurityUiState,
    isProUnlocked: Boolean,
    biometricAvailable: Boolean,
    onToggleAppLockRequested: (enable: Boolean) -> Unit,
    onToggleBiometrics: (Boolean) -> Unit,
    onSelectAutoLockTimeout: (AutoLockTimeout) -> Unit,
    onConfigureDecoyPin: () -> Unit,
    onClearDecoyPin: () -> Unit,
    onLockNow: () -> Unit,
    onOpenProPaywall: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = KairotaskColors.EmeraldMint
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Privacy & App Lock (Optional)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "SQLCipher AES-256 & Keystore File Vault are always active.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (securityState.activeVaultMode == VaultMode.DECOY) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "Standard Vault Session Active",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            HorizontalDivider()

            // Opt-in master toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Require PIN / Biometrics",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (securityState.isAppLockEnabled) {
                            "Enabled • Confirmation required to disable"
                        } else {
                            "Off by default for frictionless launch"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = securityState.isAppLockEnabled,
                    onCheckedChange = { onToggleAppLockRequested(it) }
                )
            }

            if (securityState.isAppLockEnabled) {
                // Biometric unlock toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Biometric Unlock (BIOMETRIC_STRONG)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (biometricAvailable) "Hardware enrolled & ready" else "No strong biometrics enrolled on device",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = securityState.isBiometricEnabled && biometricAvailable,
                        enabled = biometricAvailable,
                        onCheckedChange = onToggleBiometrics
                    )
                }

                // Auto-lock timeout selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Auto-Lock Timeout", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutoLockTimeout.entries.forEach { timeout ->
                            FilterChip(
                                selected = securityState.autoLockTimeout == timeout,
                                onClick = { onSelectAutoLockTimeout(timeout) },
                                label = {
                                    Text(
                                        when (timeout) {
                                            AutoLockTimeout.IMMEDIATE -> "Now"
                                            AutoLockTimeout.SECONDS_30 -> "30s"
                                            AutoLockTimeout.MINUTE_1 -> "1m"
                                            AutoLockTimeout.MINUTES_5 -> "5m"
                                        }
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Decoy PIN (Duress Mode)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.PrivacyTip,
                            contentDescription = null,
                            tint = KairotaskColors.KairosAmber,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Decoy PIN (Duress Mode)", style = MaterialTheme.typography.labelLarge)
                                if (!isProUnlocked) {
                                    Badge(containerColor = KairotaskColors.KairosAmber) {
                                        Text("PRO", color = KairotaskColors.VaultObsidian)
                                    }
                                }
                            }
                            Text(
                                text = if (securityState.hasDecoyPin) {
                                    "Configured • Opens isolated decoy_vault.db"
                                } else {
                                    "Secondary PIN shows benign tasks while hiding primary vault"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isProUnlocked) {
                            TextButton(onClick = onOpenProPaywall) { Text("Unlock") }
                        } else if (securityState.hasDecoyPin) {
                            TextButton(onClick = onClearDecoyPin) { Text("Remove") }
                        } else {
                            FilledTonalButton(onClick = onConfigureDecoyPin) { Text("Set") }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onLockNow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Lock Vault Now")
                }
            }
        }
    }
}
