package com.kairotask.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.model.AppThemeMode
import com.kairotask.app.core.security.BiometricAuthManager
import com.kairotask.app.core.security.LanguageManager
import com.kairotask.app.core.security.PinSecurityManager
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.core.ui.billing.ProPaywallScreen
import com.kairotask.app.core.ui.security.AuthLockScreen
import com.kairotask.app.core.ui.theme.KairotaskColors
import com.kairotask.app.core.ui.theme.KairotaskTheme
import com.kairotask.app.feature.birthdays.BirthdaysScreen
import com.kairotask.app.feature.calendar.CalendarScreen
import com.kairotask.app.feature.dashboard.DashboardScreen
import com.kairotask.app.feature.map.MapPlacesScreen
import com.kairotask.app.feature.onboarding.LanguageOnboardingScreen
import com.kairotask.app.feature.onboarding.OnboardingScreen
import com.kairotask.app.feature.stats.StatsScreen
import com.kairotask.app.feature.system.SystemScreen
import com.kairotask.app.nfc.NfcAnchorManager
import com.kairotask.app.voice.VoiceCaptureActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private enum class KairoTab(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector
) {
    HERE_NOW("tab_here_now", UiR.string.tab_here_now, Icons.Rounded.Bolt),
    CALENDAR("tab_calendar", UiR.string.tab_calendar, Icons.Rounded.CalendarMonth),
    MAP("tab_map", UiR.string.tab_map, Icons.Rounded.Map),
    SYSTEM("tab_system", UiR.string.tab_vault, Icons.Rounded.Shield)
}

/**
 * Extends [AppCompatActivity] (subclass of FragmentActivity) to support BOTH:
 * - AndroidX Per-App Language Switching (`AppCompatDelegate.setApplicationLocales`)
 * - `androidx.biometric.BiometricPrompt` (`BIOMETRIC_STRONG`)
 *
 * Dynamically enforces `FLAG_SECURE` on lock screen and private vault screens and
 * launches [LanguageOnboardingScreen] as Step 0 before Smart Places onboarding.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var pinSecurityManager: PinSecurityManager
    @Inject lateinit var biometricAuthManager: BiometricAuthManager
    @Inject lateinit var billingManager: BillingManager
    @Inject lateinit var repository: KairotaskRepository
    @Inject lateinit var nfcAnchorManager: NfcAnchorManager
    @Inject lateinit var languageManager: LanguageManager

    private val openQuickAddSignal = MutableStateFlow(false)
    private val openWalkToCarSignal = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIncomingIntent(intent)

        setContent {
            val securityState by pinSecurityManager.state.collectAsStateWithLifecycle()
            val billingState by billingManager.state.collectAsStateWithLifecycle()
            val settings by repository.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val hasCompletedLanguage by languageManager.hasCompletedLanguageSelectionFlow.collectAsStateWithLifecycle()
            val quickAddPending by openQuickAddSignal.collectAsStateWithLifecycle()
            val walkToCarPending by openWalkToCarSignal.collectAsStateWithLifecycle()

            var showPaywall by remember { mutableStateOf(false) }
            var showStats by remember { mutableStateOf(false) }
            var showBirthdays by remember { mutableStateOf(false) }
            var sensitiveScreenActive by remember { mutableStateOf(false) }

            val launchVoiceCapture: () -> Unit = {
                startActivity(Intent(this@MainActivity, VoiceCaptureActivity::class.java))
            }

            KairotaskTheme(
                themeMode = settings?.themeMode ?: AppThemeMode.SYSTEM,
                amoledPitchBlack = settings?.amoledPitchBlack ?: false,
                dynamicColorEnabled = settings?.dynamicColorEnabled ?: false
            ) {
                // Enforce WindowManager.LayoutParams.FLAG_SECURE on lock screen and private vault views
                val shouldBlockScreenshots = securityState.isLocked || sensitiveScreenActive
                LaunchedEffect(shouldBlockScreenshots) {
                    if (shouldBlockScreenshots) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                when {
                    securityState.isLocked -> {
                        AuthLockScreen(
                            securityState = securityState,
                            biometricAvailable = biometricAuthManager.isStrongBiometricAvailable(),
                            onSubmitPin = { pin -> pinSecurityManager.verifyPin(pin, unlockAppOnSuccess = true) },
                            onRequestBiometric = {
                                biometricAuthManager.authenticate(
                                    activity = this@MainActivity,
                                    onSuccess = { pinSecurityManager.unlockWithBiometric() },
                                    onError = {}
                                )
                            }
                        )
                    }

                    // Step 0 of First-Launch Onboarding: Auto-Detected Language Selection
                    !hasCompletedLanguage -> {
                        LanguageOnboardingScreen(
                            languageManager = languageManager,
                            onContinue = {
                                // State updates immediately via languageManager.hasCompletedLanguageSelectionFlow
                            }
                        )
                    }

                    showPaywall -> {
                        ProPaywallScreen(
                            billingState = billingState,
                            onPurchaseProduct = { productId ->
                                billingManager.launchPurchase(this@MainActivity, productId)
                            },
                            onRestorePurchases = { billingManager.restorePurchases() },
                            onDismiss = { showPaywall = false }
                        )
                    }

                    showStats -> {
                        StatsScreen(onBack = { showStats = false })
                    }

                    showBirthdays -> {
                        BirthdaysScreen(onBack = { showBirthdays = false })
                    }

                    settings != null && !settings!!.onboardingCompleted -> {
                        OnboardingScreen(
                            onFinished = {
                                // State updates automatically via repository.settingsFlow
                            }
                        )
                    }

                    settings != null -> {
                        MainFourTabShell(
                            quickAddPending = quickAddPending,
                            walkToCarPending = walkToCarPending,
                            onTriggerQuickAdd = { openQuickAddSignal.value = true },
                            onQuickAddHandled = { openQuickAddSignal.value = false },
                            onWalkToCarHandled = { openWalkToCarSignal.value = false },
                            onLaunchVoiceCapture = launchVoiceCapture,
                            onOpenProPaywall = { showPaywall = true },
                            onOpenStats = { showStats = true },
                            onOpenBirthdays = { showBirthdays = true },
                            onSensitiveScreenChanged = { sensitiveScreenActive = it }
                        )
                    }

                    else -> {
                        Box(modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_QUICK_ADD, false)) {
            openQuickAddSignal.value = true
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_WALK_TO_CAR, false)) {
            openWalkToCarSignal.value = true
        }
        if (nfcAnchorManager.isNfcIntent(intent)) {
            lifecycleScope.launch {
                nfcAnchorManager.handleNfcIntent(intent)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_QUICK_ADD = "com.kairotask.app.EXTRA_OPEN_QUICK_ADD"
        const val EXTRA_OPEN_WALK_TO_CAR = "com.kairotask.app.EXTRA_OPEN_WALK_TO_CAR"
    }
}

@Composable
private fun MainFourTabShell(
    quickAddPending: Boolean,
    walkToCarPending: Boolean,
    onTriggerQuickAdd: () -> Unit,
    onQuickAddHandled: () -> Unit,
    onWalkToCarHandled: () -> Unit,
    onLaunchVoiceCapture: () -> Unit,
    onOpenProPaywall: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBirthdays: () -> Unit,
    onSensitiveScreenChanged: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Deep-link from Parking Meter Glance widget "Walk to Car" straight into Map tab
    LaunchedEffect(walkToCarPending) {
        if (walkToCarPending && currentRoute != KairoTab.MAP.route) {
            navController.navigate(KairoTab.MAP.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current

    Scaffold(
        containerColor = surfaces.canvas,
        floatingActionButton = {
            // Dual Thumb-Zone Floating Action Dock: Primary '+ New Task' pill + compact Voice Mic button side-by-side
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onLaunchVoiceCapture,
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.PillShape,
                    color = KairotaskColors.KairosAmber,
                    contentColor = Color(0xFF0B1120),
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(54.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Mic,
                            contentDescription = stringResource(UiR.string.cd_instant_voice),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                ExtendedFloatingActionButton(
                    onClick = {
                        if (currentRoute != KairoTab.HERE_NOW.route) {
                            navController.navigate(KairoTab.HERE_NOW.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                        onTriggerQuickAdd()
                    },
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.PillShape,
                    containerColor = KairotaskColors.ElectricIndigo,
                    contentColor = Color.White,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                    modifier = Modifier.height(54.dp),
                    icon = {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    text = {
                        Text(
                            text = "New Task",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(
                    thickness = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.HairlineWidth,
                    color = surfaces.cardBorder
                )
                NavigationBar(
                    containerColor = surfaces.card,
                    tonalElevation = 0.dp
                ) {
                    KairoTab.entries.forEach { tab ->
                        val label = stringResource(tab.labelRes)
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = label) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = KairotaskColors.ElectricIndigo,
                                selectedTextColor = KairotaskColors.ElectricIndigo,
                                indicatorColor = KairotaskColors.ElectricIndigo.copy(alpha = 0.14f),
                                unselectedIconColor = surfaces.mutedInk,
                                unselectedTextColor = surfaces.mutedInk
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = KairoTab.HERE_NOW.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            composable(KairoTab.HERE_NOW.route) {
                DashboardScreen(
                    showQuickAddTrigger = quickAddPending,
                    onQuickAddHandled = onQuickAddHandled,
                    onOpenProPaywall = onOpenProPaywall,
                    onOpenStats = onOpenStats,
                    onOpenBirthdays = onOpenBirthdays,
                    onLaunchVoiceCapture = onLaunchVoiceCapture,
                    onOpenWalkToCar = {
                        navController.navigate(KairoTab.MAP.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                        onWalkToCarHandled()
                    },
                    onSensitiveScreenChanged = onSensitiveScreenChanged
                )
            }
            composable(KairoTab.CALENDAR.route) {
                CalendarScreen(
                    onOpenStats = onOpenStats,
                    onOpenBirthdays = onOpenBirthdays
                )
            }
            composable(KairoTab.MAP.route) {
                MapPlacesScreen(
                    onOpenProPaywall = onOpenProPaywall,
                    openWalkToCarTrigger = walkToCarPending,
                    onWalkToCarHandled = onWalkToCarHandled
                )
            }
            composable(KairoTab.SYSTEM.route) {
                SystemScreen(
                    onOpenProPaywall = onOpenProPaywall,
                    onSensitiveScreenChanged = onSensitiveScreenChanged
                )
            }
        }
    }
}
