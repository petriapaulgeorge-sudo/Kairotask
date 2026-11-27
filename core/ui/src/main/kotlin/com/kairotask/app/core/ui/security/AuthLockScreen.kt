package com.kairotask.app.core.ui.security

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.security.PinSecurityManager
import com.kairotask.app.core.security.PinVerificationResult
import com.kairotask.app.core.security.SecurityUiState
import com.kairotask.app.core.ui.components.KairotaskEmblem
import com.kairotask.app.core.ui.theme.KairotaskColors
import kotlinx.coroutines.delay

@Composable
fun AuthLockScreen(
    securityState: SecurityUiState,
    biometricAvailable: Boolean,
    title: String = "Kairotask Vault",
    subtitle: String = "Enter your 4–6 digit PIN or authenticate with biometrics",
    onSubmitPin: (String) -> PinVerificationResult,
    onRequestBiometric: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var enteredPin by remember { mutableStateOf("") }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val lockoutRemainingSec = ((securityState.lockoutUntilEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
    val isLockedOut = lockoutRemainingSec > 0L

    LaunchedEffect(securityState.lockoutUntilEpochMs) {
        while (System.currentTimeMillis() < securityState.lockoutUntilEpochMs) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
        nowMs = System.currentTimeMillis()
    }

    LaunchedEffect(securityState.isBiometricEnabled, biometricAvailable) {
        if (securityState.isBiometricEnabled && biometricAvailable && !isLockedOut) {
            onRequestBiometric()
        }
    }

    fun attemptUnlock() {
        if (enteredPin.length < PinSecurityManager.MIN_PIN_LENGTH || isLockedOut) return
        when (val result = onSubmitPin(enteredPin)) {
            is PinVerificationResult.Success -> {
                enteredPin = ""
                feedbackMessage = null
            }
            is PinVerificationResult.Invalid -> {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                enteredPin = ""
                feedbackMessage = "Incorrect PIN. ${result.remainingAttemptsBeforeLockout} attempt(s) before temporary lockout."
            }
            is PinVerificationResult.LockedOut -> {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                enteredPin = ""
                val secs = (result.lockoutRemainingMs / 1000L).coerceAtLeast(1L)
                feedbackMessage = "Too many failed attempts. Try again in ${secs}s."
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(KairotaskColors.VaultObsidian, Color(0xFF131B36), KairotaskColors.VaultObsidian)
                )
            )
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(12.dp))
                KairotaskEmblem(size = 84.dp)
                Spacer(Modifier.height(18.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = KairotaskColors.SlateTextMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = KairotaskColors.DeepSapphire.copy(alpha = 0.4f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = KairotaskColors.EmeraldMint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "SQLCipher AES-256 • Zero-Cloud",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE0E7FF)
                        )
                    }
                }
            }

            // PIN dots + status message
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(PinSecurityManager.MAX_PIN_LENGTH) { idx ->
                        val filled = idx < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(if (filled) 16.dp else 13.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isLockedOut -> KairotaskColors.DangerRed.copy(alpha = 0.4f)
                                        filled -> KairotaskColors.KairosAmber
                                        else -> Color.White.copy(alpha = 0.16f)
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (filled) KairotaskColors.KairosAmber else Color.White.copy(alpha = 0.25f),
                                    CircleShape
                                )
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                val msg = if (isLockedOut) {
                    "Vault temporarily locked • ${lockoutRemainingSec}s remaining"
                } else {
                    feedbackMessage
                }
                if (msg != null) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = KairotaskColors.DangerRed,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        text = "${enteredPin.length} / 4–6 digits",
                        style = MaterialTheme.typography.labelSmall,
                        color = KairotaskColors.SlateTextMuted
                    )
                }
            }

            // Numeric Keypad
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        row.forEach { digit ->
                            PinPadKey(
                                label = digit,
                                enabled = !isLockedOut && enteredPin.length < PinSecurityManager.MAX_PIN_LENGTH,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    enteredPin += digit
                                    feedbackMessage = null
                                }
                            )
                        }
                    }
                }

                // Bottom row: Biometric/Clear | 0 | Backspace/Submit
                Row(
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (securityState.isBiometricEnabled && biometricAvailable) {
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(KairotaskColors.DeepSapphire.copy(alpha = 0.45f))
                                .clickable(enabled = !isLockedOut) { onRequestBiometric() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Fingerprint,
                                contentDescription = "Unlock with Biometrics",
                                tint = KairotaskColors.KairosAmber,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .clickable(enabled = enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Delete",
                                tint = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }

                    PinPadKey(
                        label = "0",
                        enabled = !isLockedOut && enteredPin.length < PinSecurityManager.MAX_PIN_LENGTH,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            enteredPin += "0"
                            feedbackMessage = null
                        }
                    )

                    if (enteredPin.length >= PinSecurityManager.MIN_PIN_LENGTH) {
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(KairotaskColors.EmeraldMint)
                                .clickable(enabled = !isLockedOut) { attemptUnlock() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = "Unlock",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .clickable(enabled = enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Backspace",
                                tint = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinPadKey(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(70.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.10f else 0.04f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.35f)
        )
    }
}
