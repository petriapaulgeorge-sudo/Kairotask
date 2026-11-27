package com.kairotask.app.core.ui.security

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kairotask.app.core.security.PinSecurityManager

enum class PinDialogMode {
    SET_PRIMARY_PIN,
    SET_DECOY_PIN,
    VERIFY_TO_DISABLE,
    STEP_UP_VERIFY
}

@Composable
fun PinEntryDialog(
    mode: PinDialogMode,
    stepUpReason: String = "Confirm your PIN to access protected vault data.",
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onConfirmPin: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val needsConfirmation = mode == PinDialogMode.SET_PRIMARY_PIN || mode == PinDialogMode.SET_DECOY_PIN
    val title = when (mode) {
        PinDialogMode.SET_PRIMARY_PIN -> "Set App PIN"
        PinDialogMode.SET_DECOY_PIN -> "Configure Decoy PIN (Duress Mode)"
        PinDialogMode.VERIFY_TO_DISABLE -> "Confirm PIN to Disable Lock"
        PinDialogMode.STEP_UP_VERIFY -> "Step-Up Verification"
    }
    val subtitle = when (mode) {
        PinDialogMode.SET_PRIMARY_PIN ->
            "Choose a 4–6 digit PIN. Hashed locally with PBKDF2-HMAC-SHA256 (120,000 iterations). Biometrics will enable automatically if enrolled."
        PinDialogMode.SET_DECOY_PIN ->
            "Choose a different 4–6 digit PIN. Entering this PIN unlocks an isolated decoy SQLCipher database (`decoy_vault.db`) while hiding primary tasks."
        PinDialogMode.VERIFY_TO_DISABLE ->
            "Enter your current Primary PIN to turn off App Lock."
        PinDialogMode.STEP_UP_VERIFY -> stepUpReason
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { input ->
                        if (input.length <= PinSecurityManager.MAX_PIN_LENGTH && input.all { it.isDigit() }) {
                            pin = input
                            localError = null
                        }
                    },
                    label = { Text("4–6 digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )

                if (needsConfirmation) {
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { input ->
                            if (input.length <= PinSecurityManager.MAX_PIN_LENGTH && input.all { it.isDigit() }) {
                                confirmPin = input
                                localError = null
                            }
                        },
                        label = { Text("Confirm PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val displayError = localError ?: errorMessage
                if (!displayError.isNullOrBlank()) {
                    Text(
                        text = displayError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pin.length !in PinSecurityManager.MIN_PIN_LENGTH..PinSecurityManager.MAX_PIN_LENGTH) {
                        localError = "PIN must be 4 to 6 digits."
                        return@Button
                    }
                    if (needsConfirmation && pin != confirmPin) {
                        localError = "PIN entries do not match."
                        return@Button
                    }
                    onConfirmPin(pin)
                }
            ) {
                Text(if (needsConfirmation) "Save PIN" else "Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
