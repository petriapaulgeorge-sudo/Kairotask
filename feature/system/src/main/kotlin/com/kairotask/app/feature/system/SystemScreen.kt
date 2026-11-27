package com.kairotask.app.feature.system

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.engine.DetectedActivityType
import com.kairotask.app.core.model.AppThemeMode
import com.kairotask.app.core.model.AuditOutcome
import com.kairotask.app.core.model.SupportedLanguage
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.security.PinSetupResult
import com.kairotask.app.core.security.PinVerificationResult
import com.kairotask.app.core.sync.DriveAuthOutcome
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.core.ui.components.OfflineQrCodeView
import com.kairotask.app.core.ui.security.PinDialogMode
import com.kairotask.app.core.ui.security.PinEntryDialog
import com.kairotask.app.core.ui.security.SecuritySettingsSection
import com.kairotask.app.core.ui.theme.KairotaskColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SystemScreen(
    onOpenProPaywall: () -> Unit,
    onSensitiveScreenChanged: (Boolean) -> Unit,
    viewModel: SystemViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var pinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }
    var pinDialogError by remember { mutableStateOf<String?>(null) }
    var pendingBackupExport by remember { mutableStateOf(false) }

    var showExportPasswordDialog by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var showImportPasswordDialog by remember { mutableStateOf<Uri?>(null) }

    var showDrivePassphraseDialog by remember { mutableStateOf(false) }
    var showP2pShareDialog by remember { mutableStateOf(false) }
    var showP2pImportDialog by remember { mutableStateOf(false) }
    var showDryRunDialog by remember { mutableStateOf(false) }
    var showLanguagePickerDialog by remember { mutableStateOf(false) }

    val driveAuthConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        when (val parsed = viewModel.driveAuthManager.parseAuthorizationActivityResult(activityResult.data)) {
            is DriveAuthOutcome.Authorized -> {
                viewModel.driveSyncManager.saveAuthorization(parsed.accessToken, parsed.accountEmail)
                viewModel.setDriveSyncEnabled(true)
            }
            is DriveAuthOutcome.Failure -> viewModel.setStatus(parsed.reason)
            else -> Unit
        }
    }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && exportPassword.length >= 6) {
            viewModel.exportEncryptedBackupToUri(uri, exportPassword)
            exportPassword = ""
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showImportPasswordDialog = uri
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshHealthChecks()
    }

    LaunchedEffect(state.statusMessage) {
        val m = state.statusMessage
        if (m != null) {
            snackbarHostState.showSnackbar(m)
            viewModel.clearStatus()
        }
    }

    DisposableEffect(showExportPasswordDialog, showP2pShareDialog, pinDialogMode) {
        onSensitiveScreenChanged(showExportPasswordDialog || showP2pShareDialog || pinDialogMode != null)
        onDispose { onSensitiveScreenChanged(false) }
    }

    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current

    Scaffold(
        containerColor = surfaces.canvas,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.ScreenHorizontalMargin,
                end = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.ScreenHorizontalMargin,
                top = 12.dp,
                bottom = 104.dp
            ),
            verticalArrangement = Arrangement.spacedBy(com.kairotask.app.core.ui.theme.KairotaskDesignTokens.BentoGridGap)
        ) {
            item {
                Text(stringResource(UiR.string.settings_vault_title), style = MaterialTheme.typography.headlineMedium)
            }

            // 1. Kairotask Pro Status Card + Debug Pro Toggle (DEBUG builds only)
            item {
                ElevatedCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(stringResource(UiR.string.paywall_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = state.billingState.activePlan.displayName +
                                        if (state.billingState.isDebugOverrideActive) " (Debug Override)" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (state.billingState.isProUnlocked) KairotaskColors.EmeraldMint else KairotaskColors.KairosAmber,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (state.billingState.isProUnlocked) {
                                    KairotaskColors.EmeraldMint.copy(alpha = 0.2f)
                                } else {
                                    KairotaskColors.ElectricIndigo.copy(alpha = 0.2f)
                                }
                            ) {
                                Text(
                                    text = if (state.billingState.isProUnlocked) "PRO ACTIVE" else "FREE TIER",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Text(
                            text = "Encrypted Offline Entitlement Cache (`kt_entitlement_cache`) ensures licenses stay active in underground garages & airplane mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!state.billingState.isProUnlocked) {
                                Button(onClick = onOpenProPaywall, modifier = Modifier.weight(1f)) {
                                    Text("Upgrade to Pro")
                                }
                            }
                            OutlinedButton(
                                onClick = { viewModel.billingManager.restorePurchases() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(UiR.string.paywall_restore))
                            }
                        }

                        // Debug Pro Toggle visible ONLY when BuildConfig.DEBUG == true
                        if (state.billingState.isDebugBuild) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Debug Pro Override (DEBUG Build Only)", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        "Test Free vs. Pro states without Play Console sandbox",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.billingState.isDebugOverrideActive,
                                    onCheckedChange = { viewModel.billingManager.setDebugProOverride(it) }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Privacy & App Lock (Optional)
            item {
                SecuritySettingsSection(
                    securityState = state.securityState,
                    isProUnlocked = state.billingState.isProUnlocked,
                    biometricAvailable = state.biometricAvailable,
                    onToggleAppLockRequested = { enable ->
                        pinDialogError = null
                        if (enable) {
                            pinDialogMode = PinDialogMode.SET_PRIMARY_PIN
                        } else {
                            // Require verifying Biometric or PIN before disabling App Lock
                            if (state.securityState.isBiometricEnabled &&
                                state.biometricAvailable &&
                                activity != null
                            ) {
                                viewModel.biometricAuthManager.authenticate(
                                    activity = activity,
                                    title = "Disable App Lock",
                                    subtitle = "Confirm biometrics to disable PIN protection",
                                    negativeButtonText = "Use PIN",
                                    onSuccess = {
                                        viewModel.pinSecurityManager.disableAppLockAfterBiometricConfirmation()
                                        viewModel.setStatus("App Lock disabled (SQLCipher encryption remains active)")
                                    },
                                    onError = {
                                        pinDialogMode = PinDialogMode.VERIFY_TO_DISABLE
                                    }
                                )
                            } else {
                                pinDialogMode = PinDialogMode.VERIFY_TO_DISABLE
                            }
                        }
                    },
                    onToggleBiometrics = { viewModel.pinSecurityManager.setBiometricEnabled(it) },
                    onSelectAutoLockTimeout = { viewModel.pinSecurityManager.setAutoLockTimeout(it) },
                    onConfigureDecoyPin = {
                        pinDialogError = null
                        pinDialogMode = PinDialogMode.SET_DECOY_PIN
                    },
                    onClearDecoyPin = {
                        viewModel.pinSecurityManager.clearDecoyPin()
                        viewModel.setStatus("Decoy PIN removed")
                    },
                    onLockNow = { viewModel.pinSecurityManager.lockNow() },
                    onOpenProPaywall = onOpenProPaywall
                )
            }

            // 2b. Appearance & Language (Runtime Language Switcher, Light/Dark/System, AMOLED & Material You)
            item {
                val systemDark = isSystemInDarkTheme()
                val isDarkActive = when (state.settings.themeMode) {
                    AppThemeMode.DARK -> true
                    AppThemeMode.LIGHT -> false
                    AppThemeMode.SYSTEM -> systemDark
                }
                val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

                ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, tint = KairotaskColors.KairosAmber)
                            Column {
                                Text(
                                    text = stringResource(UiR.string.settings_appearance_language),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "11 offline languages, theme mode, OLED pitch black & Material You",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Runtime App Language Selector Row (instant AppCompatDelegate locale switch)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
                            border = BorderStroke(1.dp, KairotaskColors.ElectricIndigo.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showLanguagePickerDialog = true }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Translate,
                                    contentDescription = null,
                                    tint = KairotaskColors.ElectricIndigo
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(UiR.string.settings_app_language),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${state.currentLanguage.nativeName} • ${state.currentLanguage.englishName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = KairotaskColors.KairosAmber,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = stringResource(UiR.string.settings_app_language_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (state.currentLanguage.isRtl) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = KairotaskColors.KairosAmber.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = stringResource(UiR.string.lang_rtl_badge),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = KairotaskColors.KairosAmber,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider()

                        // 3-Way Theme Selector: System Default, Light Mode, Dark Mode
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AppThemeMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = state.settings.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, AppThemeMode.entries.size)
                                ) {
                                    Text(mode.displayName, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        // AMOLED Pitch Black Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(UiR.string.settings_amoled_title), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (isDarkActive) {
                                        "True #000000 background & #0D0D0D cards to save OLED battery and cut glare during night driving"
                                    } else {
                                        "Switch to Dark Mode (or System Dark) to activate pure black OLED surfaces"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.settings.amoledPitchBlack,
                                enabled = isDarkActive,
                                onCheckedChange = viewModel::setAmoledPitchBlack
                            )
                        }

                        HorizontalDivider()

                        // Material You Dynamic Color Toggle (Android 12+)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(UiR.string.settings_dynamic_color_title), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (supportsDynamicColor) {
                                        "Use Android 12+ wallpaper-derived colors instead of Kairotask Sapphire & Amber"
                                    } else {
                                        "Requires Android 12 or higher"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.settings.dynamicColorEnabled && supportsDynamicColor,
                                enabled = supportsDynamicColor,
                                onCheckedChange = viewModel::setDynamicColorEnabled
                            )
                        }
                    }
                }
            }

            // 3. System Health & OEM Battery Wizard
            item {
                ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("System Health & OEM Battery Wizard", style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = viewModel::refreshHealthChecks) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Diagnostics")
                            }
                        }

                        state.healthChecks.forEach { check ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    if (check.isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = if (check.isGranted) KairotaskColors.EmeraldMint else KairotaskColors.KairosAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(check.title, style = MaterialTheme.typography.labelLarge)
                                    Text(check.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (!check.isGranted) {
                                    TextButton(
                                        onClick = {
                                            val intent = when (check.id) {
                                                "notif_listener" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                                "overlay" -> Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                                "battery" -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                else -> Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            }
                                            runCatching { context.startActivity(intent) }
                                        }
                                    ) { Text("Fix") }
                                }
                            }
                        }

                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Quiet Hours (22:30 – 07:00)", style = MaterialTheme.typography.labelLarge)
                                Text("Suppresses non-urgent context triggers overnight", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = state.settings.quietHours.enabled,
                                onCheckedChange = viewModel::toggleQuietHours
                            )
                        }

                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Mask Private Tasks on Widgets", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "Shows '🔒 Private Task (Tap to unlock)' on Glance home widgets when App Lock or Private flag is set",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.settings.maskPrivateTasksOnWidgets,
                                onCheckedChange = viewModel::setMaskPrivateTasksOnWidgets
                            )
                        }
                    }
                }
            }

            // 4a. Optional Zero-Knowledge Google Drive Sync (Pro Feature)
            item {
                val sync = state.driveSyncState
                val lastSyncedLabel = remember(sync.lastSyncedAtMillis) {
                    sync.lastSyncedAtMillis?.let {
                        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(it))
                    } ?: "Never synced"
                }

                ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = KairotaskColors.EmeraldMint)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Zero-Knowledge Google Drive Sync", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Opt-in client-side AES-256-GCM (PBKDF2 150k) into hidden drive.appdata folder",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!state.billingState.isPro) {
                                Badge(containerColor = KairotaskColors.KairosAmber) {
                                    Text("PRO", color = KairotaskColors.VaultObsidian)
                                }
                            }
                        }

                        if (!state.billingState.isPro) {
                            Text(
                                text = "Upgrade to Kairotask Pro for encrypted multi-device Drive sync. Local .kairotask export below always stays free.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onOpenProPaywall, modifier = Modifier.fillMaxWidth()) {
                                Text("Unlock Zero-Knowledge Drive Sync")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sync.connectedEmail ?: if (sync.isAuthorized) "Google Drive Connected" else "Not connected",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "Last sync: $lastSyncedLabel • Passphrase: ${if (sync.hasSyncPassphrase) "Set ✓" else "Not set"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = sync.isEnabled,
                                    onCheckedChange = viewModel::setDriveSyncEnabled
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Allow Mobile Data", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "Off by default (Wi-Fi only via WorkManager NetworkType.UNMETERED)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = sync.allowMobileData,
                                    onCheckedChange = viewModel::setDriveSyncAllowMobileData
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.appLockLifecycleObserver.suppressNextBackgroundLock()
                                        scope.launch {
                                            when (val auth = viewModel.driveAuthManager.requestDriveAppDataAuthorization()) {
                                                is DriveAuthOutcome.Authorized -> {
                                                    viewModel.driveSyncManager.saveAuthorization(auth.accessToken, auth.accountEmail)
                                                    viewModel.setDriveSyncEnabled(true)
                                                }
                                                is DriveAuthOutcome.NeedsConsentResolution -> {
                                                    driveAuthConsentLauncher.launch(
                                                        IntentSenderRequest.Builder(auth.pendingIntent.intentSender).build()
                                                    )
                                                }
                                                is DriveAuthOutcome.Failure -> viewModel.setStatus(auth.reason)
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (sync.isAuthorized) "Reconnect" else "Connect Drive")
                                }
                                OutlinedButton(
                                    onClick = { showDrivePassphraseDialog = true },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (sync.hasSyncPassphrase) "Change Pass" else "Set Passphrase")
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !sync.isSyncing,
                                    onClick = { viewModel.triggerDriveSyncNow(forceOverwriteRemote = false) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (sync.isSyncing) "Syncing..." else "Sync Now")
                                }
                                FilledTonalButton(
                                    enabled = !sync.isSyncing,
                                    onClick = { viewModel.restoreFromDriveRemote() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Restore")
                                }
                            }

                            if (sync.isAuthorized) {
                                TextButton(onClick = viewModel::disconnectDriveSync) {
                                    Text("Disconnect Google Account", color = KairotaskColors.DangerRed)
                                }
                            }
                        }
                    }
                }
            }

            // 4b. Local Encrypted Backup (.kairotask — always free/accessible) & P2P Offline QR / .ktask Share
            item {
                ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Archive, contentDescription = null, tint = KairotaskColors.ElectricIndigo)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Local Encrypted Backup & P2P Share", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Vault files: ${state.vaultFilesCount} (${state.vaultTotalKb} KB AES-256-GCM) • Local .kairotask always free",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    if (state.securityState.isAppLockEnabled) {
                                        pendingBackupExport = true
                                        pinDialogError = null
                                        pinDialogMode = PinDialogMode.STEP_UP_VERIFY
                                    } else {
                                        showExportPasswordDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Export .kairotask")
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.appLockLifecycleObserver.suppressNextBackgroundLock()
                                    importFileLauncher.launch(arrayOf("*/*"))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Import .kairotask")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (state.billingState.isPro) showP2pShareDialog = true else onOpenProPaywall()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share QR / .ktask")
                            }
                            OutlinedButton(
                                onClick = {
                                    if (state.billingState.isPro) showP2pImportDialog = true else onOpenProPaywall()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Receive .ktask")
                            }
                        }
                    }
                }
            }

            // 5. Trigger Audit Log & Interactive Rule Simulator ("Dry Run")
            item {
                ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Trigger Audit Log & Simulator", style = MaterialTheme.typography.titleMedium)
                            Row {
                                FilledTonalButton(onClick = { showDryRunDialog = true }) {
                                    Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Dry Run")
                                }
                            }
                        }

                        if (state.dryRunResults.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Latest Dry Run (${state.dryRunResults.count { it.shouldFire }} fired)", style = MaterialTheme.typography.labelLarge)
                                    state.dryRunResults.take(5).forEach { r ->
                                        Text(
                                            text = "${if (r.shouldFire) "✓" else "✕"} ${r.auditEntry.taskTitle}: ${r.reason}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (r.shouldFire) KairotaskColors.EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (state.auditLogs.isEmpty()) {
                            Text(
                                "No trigger evaluations recorded yet. Tap 'Dry Run' to simulate arrival speed, Wi-Fi BSSID, or messaging keywords.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            state.auditLogs.take(12).forEach { entry ->
                                val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampEpochMs))
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (entry.outcome == AuditOutcome.FIRED) KairotaskColors.EmeraldMint.copy(alpha = 0.4f) else Color.Transparent
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${if (entry.isDryRun) "[DRY RUN] " else ""}${entry.taskTitle}",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                            Text(
                                                text = "$ts • ${entry.outcome.name}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (entry.outcome == AuditOutcome.FIRED) KairotaskColors.EmeraldMint else KairotaskColors.KairosAmber
                                            )
                                        }
                                        Text(entry.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            TextButton(onClick = viewModel::clearAuditLogs) { Text("Clear Audit Log") }
                        }
                    }
                }
            }

            // 6. Demo Data Management
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Demo Seed Data", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::reloadDemoData) { Text("Load Demo") }
                        TextButton(onClick = viewModel::clearAllDemoData) { Text("Clear All", color = KairotaskColors.DangerRed) }
                    }
                }
            }
        }
    }

    // PIN Setup / Verification Dialogs
    pinDialogMode?.let { mode ->
        PinEntryDialog(
            mode = mode,
            stepUpReason = "Confirm your PIN before exporting an encrypted .kairotask vault backup.",
            errorMessage = pinDialogError,
            onDismiss = {
                pinDialogMode = null
                pendingBackupExport = false
            },
            onConfirmPin = { pin ->
                when (mode) {
                    PinDialogMode.SET_PRIMARY_PIN -> {
                        when (val res = viewModel.pinSecurityManager.setPrimaryPin(pin, state.biometricAvailable)) {
                            is PinSetupResult.Success -> {
                                pinDialogMode = null
                                viewModel.setStatus("App Lock enabled" + if (state.biometricAvailable) " with Biometrics" else "")
                            }
                            is PinSetupResult.Error -> pinDialogError = res.message
                        }
                    }
                    PinDialogMode.SET_DECOY_PIN -> {
                        when (val res = viewModel.pinSecurityManager.setDecoyPin(pin)) {
                            is PinSetupResult.Success -> {
                                pinDialogMode = null
                                viewModel.setStatus("Decoy PIN configured for isolated decoy_vault.db")
                            }
                            is PinSetupResult.Error -> pinDialogError = res.message
                        }
                    }
                    PinDialogMode.VERIFY_TO_DISABLE -> {
                        when (val res = viewModel.pinSecurityManager.disableAppLockWithPin(pin)) {
                            is PinVerificationResult.Success -> {
                                pinDialogMode = null
                                viewModel.setStatus("App Lock disabled (SQLCipher encryption stays active)")
                            }
                            is PinVerificationResult.Invalid -> pinDialogError = "Incorrect Primary PIN"
                            is PinVerificationResult.LockedOut -> pinDialogError = "Locked out (${res.lockoutRemainingMs / 1000L}s)"
                        }
                    }
                    PinDialogMode.STEP_UP_VERIFY -> {
                        when (val res = viewModel.pinSecurityManager.verifyPin(pin, unlockAppOnSuccess = true)) {
                            is PinVerificationResult.Success -> {
                                pinDialogMode = null
                                if (pendingBackupExport) {
                                    pendingBackupExport = false
                                    showExportPasswordDialog = true
                                }
                            }
                            is PinVerificationResult.Invalid -> pinDialogError = "Incorrect PIN"
                            is PinVerificationResult.LockedOut -> pinDialogError = "Locked out (${res.lockoutRemainingMs / 1000L}s)"
                        }
                    }
                }
            }
        )
    }

    // Export .kairotask Password Dialog
    if (showExportPasswordDialog) {
        var pwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExportPasswordDialog = false },
            title = { Text("Encrypt .kairotask Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Set a backup password (min 6 characters). Derived with PBKDF2-HMAC-SHA256 (120,000 iterations) + AES-256-GCM.")
                    OutlinedTextField(value = pwd, onValueChange = { pwd = it }, label = { Text("Backup Password") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = pwd.length >= 6,
                    onClick = {
                        exportPassword = pwd
                        showExportPasswordDialog = false
                        viewModel.appLockLifecycleObserver.suppressNextBackgroundLock()
                        exportFileLauncher.launch("kairotask_vault_backup.kairotask")
                    }
                ) { Text("Choose Save Location") }
            },
            dismissButton = { TextButton(onClick = { showExportPasswordDialog = false }) { Text("Cancel") } }
        )
    }

    // Import .kairotask Password Dialog
    showImportPasswordDialog?.let { uri ->
        var pwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportPasswordDialog = null },
            title = { Text("Decrypt .kairotask Backup") },
            text = {
                OutlinedTextField(value = pwd, onValueChange = { pwd = it }, label = { Text("Archive Password") }, singleLine = true)
            },
            confirmButton = {
                Button(
                    enabled = pwd.isNotBlank(),
                    onClick = {
                        viewModel.importEncryptedBackupFromUri(uri, pwd)
                        showImportPasswordDialog = null
                    }
                ) { Text("Restore Vault") }
            },
            dismissButton = { TextButton(onClick = { showImportPasswordDialog = null }) { Text("Cancel") } }
        )
    }

    // Encrypted P2P QR / .ktask Share Dialog
    if (showP2pShareDialog) {
        var selectedTask: Task? by remember { mutableStateOf(state.tasks.firstOrNull { !it.isPrivate }) }
        var sharePass by remember { mutableStateOf("kairos-2026") }
        val qrResult = remember(selectedTask, sharePass) {
            selectedTask?.let { viewModel.buildEncryptedShareQr(it, sharePass).getOrNull() }
        }

        AlertDialog(
            onDismissRequest = { showP2pShareDialog = false },
            title = { Text("P2P Encrypted QR / .ktask") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.tasks.filter { !it.isPrivate }.take(6).forEach { t ->
                            FilterChip(
                                selected = selectedTask?.id == t.id,
                                onClick = { selectedTask = t },
                                label = { Text(t.title.take(18)) }
                            )
                        }
                    }
                    OutlinedTextField(value = sharePass, onValueChange = { sharePass = it }, label = { Text("Shared Passphrase") }, singleLine = true)
                    if (qrResult != null) {
                        OfflineQrCodeView(payload = qrResult, sizeDp = 180.dp)
                        Text(
                            text = "Offline AES-256-GCM QR • Send via any messenger with zero cloud server.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text("Create a non-private task to share via encrypted QR.")
                    }
                }
            },
            confirmButton = { Button(onClick = { showP2pShareDialog = false }) { Text("Done") } }
        )
    }

    // Receive P2P .ktask Snippet Dialog
    if (showP2pImportDialog) {
        var payload by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showP2pImportDialog = false },
            title = { Text("Import Encrypted .ktask Snippet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = payload, onValueChange = { payload = it }, label = { Text("Paste KAIROTASK1:... payload") }, minLines = 2)
                    OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Shared Passphrase") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = payload.isNotBlank() && pass.isNotBlank(),
                    onClick = {
                        viewModel.importEncryptedShareSnippet(payload, pass)
                        showP2pImportDialog = false
                    }
                ) { Text("Decrypt & Add") }
            },
            dismissButton = { TextButton(onClick = { showP2pImportDialog = false }) { Text("Cancel") } }
        )
    }

    // Interactive Rule Simulator ("Dry Run") Dialog
    if (showDryRunDialog) {
        var selectedPlaceId by remember { mutableStateOf(state.places.firstOrNull()?.id) }
        var speedKmh by remember { mutableFloatStateOf(54f) }
        var activityType by remember { mutableStateOf(DetectedActivityType.IN_VEHICLE) }
        var wifiMatch by remember { mutableStateOf(false) }
        var dwellSec by remember { mutableIntStateOf(180) }
        var carConnected by remember { mutableStateOf(false) }
        var testMsg by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showDryRunDialog = false },
            title = { Text("Rule Simulator (Dry Run)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.places.forEach { p ->
                            FilterChip(selected = selectedPlaceId == p.id, onClick = { selectedPlaceId = p.id }, label = { Text(p.name) })
                        }
                    }
                    Text("Simulated Speed: ${speedKmh.toInt()} km/h", style = MaterialTheme.typography.labelMedium)
                    Slider(value = speedKmh, onValueChange = { speedKmh = it }, valueRange = 0f..90f)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(DetectedActivityType.STILL, DetectedActivityType.WALKING, DetectedActivityType.IN_VEHICLE).forEach { act ->
                            FilterChip(selected = activityType == act, onClick = { activityType = act }, label = { Text(act.displayName) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wifiMatch, onCheckedChange = { wifiMatch = it })
                        Text("Anchored Wi-Fi BSSID connected", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = carConnected, onCheckedChange = { carConnected = it })
                        Text("Car Bluetooth connected", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(
                        value = testMsg,
                        onValueChange = { testMsg = it },
                        label = { Text("Optional test message (e.g. 'delivery invoice')") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.runDryRunSimulation(
                            DryRunSimulationInput(
                                placeId = selectedPlaceId,
                                speedKmh = speedKmh,
                                activity = activityType,
                                wifiBssidMatched = wifiMatch,
                                dwellSeconds = dwellSec,
                                carConnected = carConnected,
                                testMessageBody = testMsg
                            )
                        )
                        showDryRunDialog = false
                    }
                ) { Text("Simulate") }
            },
            dismissButton = { TextButton(onClick = { showDryRunDialog = false }) { Text("Cancel") } }
        )
    }

    // Zero-Knowledge Sync Encryption Passphrase Dialog (PBKDF2 150k + AES-256-GCM)
    if (showDrivePassphraseDialog) {
        var pass by remember { mutableStateOf("") }
        var confirm by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showDrivePassphraseDialog = false },
            title = { Text("Sync Encryption Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Derived strictly on-device with PBKDF2-HMAC-SHA256 (150,000 iterations) + AES-256-GCM. Google Drive receives only ciphertext and cannot read your data.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Passphrase (min 8 chars)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text("Confirm Passphrase") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pass.length >= 8 && pass == confirm,
                    onClick = {
                        viewModel.setDriveSyncPassphrase(pass)
                        showDrivePassphraseDialog = false
                    }
                ) { Text("Save Passphrase") }
            },
            dismissButton = { TextButton(onClick = { showDrivePassphraseDialog = false }) { Text("Cancel") } }
        )
    }

    // Multi-Device Sync Conflict Resolution Dialog (Remote Newer Snapshot Detected)
    state.driveSyncState.pendingConflict?.let { conflict ->
        val remoteTs = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
            .format(Date(conflict.remoteManifest.updatedAtMillis))
        val localTs = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
            .format(Date(conflict.localUpdatedAtMillis))

        AlertDialog(
            onDismissRequest = { viewModel.driveSyncManager.dismissConflict() },
            title = { Text("Newer Remote Snapshot Found") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Another device (${conflict.remoteManifest.deviceId}) uploaded a newer encrypted vault to Google Drive:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text("• Remote Drive snapshot: $remoteTs", style = MaterialTheme.typography.bodySmall)
                    Text("• This device last edit: $localTs", style = MaterialTheme.typography.bodySmall)
                    Text("Choose whether to restore the newer snapshot or overwrite Drive with this device.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.restoreFromDriveRemote() }) {
                    Text("Restore Newer Remote")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.triggerDriveSyncNow(forceOverwriteRemote = true) }) {
                    Text("Overwrite Drive")
                }
            }
        )
    }

    // Runtime 11-Language Selector Dialog (triggers instant AppCompatDelegate switch, widget refresh & Wear sync)
    if (showLanguagePickerDialog) {
        LanguagePickerDialog(
            currentLanguage = state.currentLanguage,
            onSelectLanguage = { lang ->
                viewModel.selectLanguage(lang.tag)
                showLanguagePickerDialog = false
            },
            onDismiss = { showLanguagePickerDialog = false }
        )
    }
}

@Composable
private fun LanguagePickerDialog(
    currentLanguage: SupportedLanguage,
    onSelectLanguage: (SupportedLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Rounded.Translate,
                contentDescription = null,
                tint = KairotaskColors.ElectricIndigo
            )
        },
        title = {
            Text(
                text = stringResource(UiR.string.settings_choose_language),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SupportedLanguage.entries, key = { it.tag }) { lang ->
                    val isSelected = lang == currentLanguage
                    Surface(
                        onClick = { onSelectLanguage(lang) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            KairotaskColors.ElectricIndigo.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) {
                                KairotaskColors.ElectricIndigo
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = lang.nativeName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (lang.isRtl) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = KairotaskColors.KairosAmber.copy(alpha = 0.22f)
                                        ) {
                                            Text(
                                                text = stringResource(UiR.string.lang_rtl_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = KairotaskColors.KairosAmber,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${lang.englishName} • ${lang.previewTaskExample}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = KairotaskColors.EmeraldMint
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiR.string.action_cancel))
            }
        }
    )
}
