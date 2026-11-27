package com.kairotask.app.feature.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.model.PlaceCategory
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.core.ui.components.KairotaskEmblem
import com.kairotask.app.core.ui.theme.KairotaskColors

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    Scaffold(
        containerColor = KairotaskColors.VaultObsidian
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(KairotaskColors.VaultObsidian, Color(0xFF101933), KairotaskColors.VaultObsidian)
                    )
                )
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top stepper + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OnboardingStep.entries.forEach { step ->
                        val active = step.ordinal <= state.currentStep.ordinal
                        Box(
                            modifier = Modifier
                                .height(5.dp)
                                .width(if (step == state.currentStep) 28.dp else 14.dp)
                                .background(
                                    color = if (active) KairotaskColors.KairosAmber else KairotaskColors.SlateBorderDark,
                                    shape = RoundedCornerShape(999.dp)
                                )
                        )
                    }
                }
                TextButton(
                    enabled = !state.isFinishing,
                    onClick = { viewModel.completeOnboarding(skipped = true, onDone = onFinished) }
                ) {
                    Text(stringResource(UiR.string.onboarding_skip), color = KairotaskColors.SoftIndigo)
                }
            }

            // Main step content
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                when (state.currentStep) {
                    OnboardingStep.WELCOME -> WelcomeStep(
                        loadDemoData = state.loadDemoData,
                        onToggleDemo = viewModel::toggleLoadDemoData
                    )

                    OnboardingStep.SMART_PLACES -> SmartPlacesStep(
                        selectedCategories = state.selectedCategories,
                        homeWifiSsid = state.wifiSsidForHome,
                        onToggleCategory = viewModel::toggleCategory,
                        onHomeWifiChanged = viewModel::updateHomeWifi
                    )

                    OnboardingStep.HARDWARE_ANCHORS -> HardwareAnchorsStep(
                        carName = state.carName,
                        carMac = state.carMacAddress,
                        exitDelaySec = state.carExitDelaySeconds,
                        onCarNameChange = viewModel::updateCarName,
                        onCarMacChange = viewModel::updateCarMac,
                        onDelayChange = viewModel::updateCarExitDelay
                    )

                    OnboardingStep.PERMISSIONS -> PermissionsWizardStep(
                        onRequestLocationAndActivity = {
                            val perms = mutableListOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                perms += Manifest.permission.ACTIVITY_RECOGNITION
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                perms += Manifest.permission.POST_NOTIFICATIONS
                            }
                            runtimePermissionLauncher.launch(perms.toTypedArray())
                        },
                        onRequestBackgroundLocation = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                runtimePermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                            }
                        },
                        onRequestBluetoothAndPhone = {
                            val perms = mutableListOf(Manifest.permission.READ_PHONE_STATE)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                perms += Manifest.permission.BLUETOOTH_CONNECT
                            }
                            runtimePermissionLauncher.launch(perms.toTypedArray())
                        },
                        onOpenNotificationListener = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                        },
                        onOpenOverlaySettings = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        },
                        onOpenBatterySettings = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                )
                            }
                        }
                    )
                }
            }

            // Navigation buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.currentStep != OnboardingStep.WELCOME) {
                    OutlinedButton(
                        onClick = viewModel::previousStep,
                        modifier = Modifier
                            .weight(0.4f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(stringResource(UiR.string.onboarding_back), color = Color.White)
                    }
                }
                Button(
                    enabled = !state.isFinishing,
                    onClick = {
                        if (state.currentStep == OnboardingStep.PERMISSIONS) {
                            viewModel.completeOnboarding(skipped = false, onDone = onFinished)
                        } else {
                            viewModel.nextStep()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.currentStep == OnboardingStep.PERMISSIONS) {
                            KairotaskColors.EmeraldMint
                        } else {
                            KairotaskColors.ElectricIndigo
                        }
                    )
                ) {
                    Text(
                        text = if (state.currentStep == OnboardingStep.PERMISSIONS) {
                            stringResource(UiR.string.onboarding_finish)
                        } else {
                            stringResource(UiR.string.onboarding_continue)
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep(
    loadDemoData: Boolean,
    onToggleDemo: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        KairotaskEmblem(size = 96.dp)
        Text(
            text = "Welcome to Kairotask",
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Zero-cloud, privacy-first personal task manager & context automation engine. Your location, calls, messages, and encrypted vault never leave this phone.",
            style = MaterialTheme.typography.bodyLarge,
            color = KairotaskColors.SlateTextMuted,
            textAlign = TextAlign.Center
        )

        SecurityHighlightRow(
            icon = Icons.Rounded.EnhancedEncryption,
            title = "Always-On SQLCipher AES-256",
            desc = "Database & file vault are encrypted with Android Keystore from first launch—no account or mandatory PIN required."
        )
        SecurityHighlightRow(
            icon = Icons.Rounded.MyLocation,
            title = "Anti-Drift Smart Contexts",
            desc = "Combine Smart Places, Wi-Fi BSSID anchors, Car Bluetooth, NFC tags, calls, and sunrise/sunset rules."
        )
        SecurityHighlightRow(
            icon = Icons.Rounded.AirplanemodeActive,
            title = "Zero Network Permissions",
            desc = "Built to work identically in underground garages, airplane mode, and roaming—with zero cloud tracking."
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = KairotaskColors.ObsidianSurface,
            border = BorderStroke(1.dp, KairotaskColors.SlateBorderDark)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Load Interactive Demo Data", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        "Explore compound rules, Auto-Parking Pin, and audit logs immediately (can be cleared anytime).",
                        style = MaterialTheme.typography.bodySmall,
                        color = KairotaskColors.SlateTextMuted
                    )
                }
                Switch(checked = loadDemoData, onCheckedChange = onToggleDemo)
            }
        }
    }
}

@Composable
private fun SecurityHighlightRow(icon: ImageVector, title: String, desc: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = KairotaskColors.ObsidianSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = KairotaskColors.KairosAmber)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = KairotaskColors.SlateTextMuted)
            }
        }
    }
}

@Composable
private fun SmartPlacesStep(
    selectedCategories: Set<PlaceCategory>,
    homeWifiSsid: String,
    onToggleCategory: (PlaceCategory) -> Unit,
    onHomeWifiChanged: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Choose Your Smart Places", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Text(
            "Free tier includes 2 Smart Places (Pro unlocks unlimited). Every place includes an automatic +50m hysteresis buffer to stop indoor GPS jitter.",
            style = MaterialTheme.typography.bodyMedium,
            color = KairotaskColors.SlateTextMuted
        )

        OutlinedTextField(
            value = homeWifiSsid,
            onValueChange = onHomeWifiChanged,
            label = { Text("Home Wi-Fi SSID (Optional Anti-Drift Anchor)") },
            placeholder = { Text("e.g., Home_Mesh_5G") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(PlaceCategory.entries.filter { it != PlaceCategory.CUSTOM }) { category ->
                val selected = category in selectedCategories
                Surface(
                    onClick = { onToggleCategory(category) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) KairotaskColors.DeepSapphire.copy(alpha = 0.55f) else KairotaskColors.ObsidianSurface,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) KairotaskColors.KairosAmber else KairotaskColors.SlateBorderDark
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.AddLocationAlt,
                            contentDescription = null,
                            tint = if (selected) KairotaskColors.EmeraldMint else KairotaskColors.SlateTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(category.displayName, style = MaterialTheme.typography.labelLarge, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareAnchorsStep(
    carName: String,
    carMac: String,
    exitDelaySec: Int,
    onCarNameChange: (String) -> Unit,
    onCarMacChange: (String) -> Unit,
    onDelayChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Vehicle & Physical Anchors", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Text(
            "Pair your Car Bluetooth head-unit (separate from headphones) for Enter/Exit Car triggers and automatic Parking Pins.",
            style = MaterialTheme.typography.bodyMedium,
            color = KairotaskColors.SlateTextMuted
        )

        OutlinedTextField(
            value = carName,
            onValueChange = onCarNameChange,
            label = { Text("Vehicle Bluetooth Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = carMac,
            onValueChange = onCarMacChange,
            label = { Text("Car Head-Unit MAC Address (Optional)") },
            placeholder = { Text("00:1A:7D:DA:71:13") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = KairotaskColors.ObsidianSurface
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Post-Disconnect Delay: ${exitDelaySec}s", style = MaterialTheme.typography.labelLarge, color = Color.White)
                Text(
                    "Waits ${exitDelaySec}s after engine off (when walking starts) so trunk/bag reminders arrive right on time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = KairotaskColors.SlateTextMuted
                )
                Slider(
                    value = exitDelaySec.toFloat(),
                    onValueChange = { onDelayChange(it.toInt()) },
                    valueRange = 0f..120f,
                    steps = 7
                )
            }
        }

        SecurityHighlightRow(
            icon = Icons.Rounded.Nfc,
            title = "NFC Sticker Anchors Ready",
            desc = "Tap any NDEF sticker on your front door, dashboard, washing machine, or medicine cabinet inside Tab 3 (Map & Places) to pair."
        )
    }
}

@Composable
private fun PermissionsWizardStep(
    onRequestLocationAndActivity: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestBluetoothAndPhone: () -> Unit,
    onOpenNotificationListener: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Transparent Permissions", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Text(
            "Every permission is strictly optional and processed 100% locally. Features degrade gracefully if skipped.",
            style = MaterialTheme.typography.bodyMedium,
            color = KairotaskColors.SlateTextMuted
        )

        PermissionActionCard(
            title = "Location & Activity Recognition",
            rationale = "Detects Smart Place arrivals and prevents drive-by triggers when driving > 15 km/h.",
            actionLabel = "Grant",
            onClick = onRequestLocationAndActivity
        )
        PermissionActionCard(
            title = "Background Location (All the time)",
            rationale = "Allows geofences and En-Route Corridor alerts to fire while your screen is locked.",
            actionLabel = "Allow",
            onClick = onRequestBackgroundLocation
        )
        PermissionActionCard(
            title = "Bluetooth & Phone State",
            rationale = "Detects Car Head-Unit connect/disconnect (Auto-Parking Pin) and active calls for talking-point cards.",
            actionLabel = "Grant",
            onClick = onRequestBluetoothAndPhone
        )
        PermissionActionCard(
            title = "Local Notification Listener",
            rationale = "Matches SMS/WhatsApp/Telegram/Signal keywords strictly in RAM with zero network access.",
            actionLabel = "Open",
            onClick = onOpenNotificationListener
        )
        PermissionActionCard(
            title = "In-Call Floating Overlay",
            rationale = "Displays your compact draggable checklist card during active phone calls.",
            actionLabel = "Open",
            onClick = onOpenOverlaySettings
        )
        PermissionActionCard(
            title = "Battery Optimization Exemption",
            rationale = "Prevents OEM task-killers from pausing background geofence and car triggers.",
            actionLabel = "Open",
            onClick = onOpenBatterySettings
        )
    }
}

@Composable
private fun PermissionActionCard(
    title: String,
    rationale: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = KairotaskColors.ObsidianSurface,
        border = BorderStroke(1.dp, KairotaskColors.SlateBorderDark)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = Color.White)
                Text(rationale, style = MaterialTheme.typography.bodySmall, color = KairotaskColors.SlateTextMuted)
            }
            FilledTonalButton(onClick = onClick) { Text(actionLabel) }
        }
    }
}
