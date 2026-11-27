package com.kairotask.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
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
import com.kairotask.app.core.security.PinSecurityManager
import com.kairotask.app.core.ui.billing.ProPaywallScreen
import com.kairotask.app.core.ui.security.AuthLockScreen
import com.kairotask.app.core.ui.theme.KairotaskColors
import com.kairotask.app.core.ui.theme.KairotaskTheme
import com.kairotask.app.feature.calendar.CalendarScreen
import com.kairotask.app.feature.dashboard.DashboardScreen
import com.kairotask.app.feature.map.MapPlacesScreen
import com.kairotask.app.feature.onboarding.OnboardingScreen
import com.kairotask.app.feature.stats.StatsScreen
import com.kairotask.app.feature.system.SystemScreen
import com.kairotask.app.nfc.NfcAnchorManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private enum class KairoTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HERE_NOW("tab_here_now", "Here & Now", Icons.Rounded.Bolt),
    CALENDAR("tab_calendar", "Calendar", Icons.Rounded.CalendarMonth),
    MAP("tab_map", "Map", Icons.Rounded.Map),
    SYSTEM("tab_system", "Vault", Icons.Rounded.Shield)
}

/**
 * Extends FragmentActivity to support androidx.biometric.BiometricPrompt (BIOMETRIC_STRONG).
 * Dynamically enforces FLAG_SECURE on lock screen and private vault screens to block screenshots
 * and Recent Apps previews. Applies user's live Light / Dark / System / AMOLED Pitch Black /
 * Material You Dynamic Color preferences across the entire app.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var pinSecurityManager: PinSecurityManager
    @Inject lateinit var biometricAuthManager: BiometricAuthManager
    @Inject lateinit var billingManager: BillingManager
    @Inject lateinit var repository: KairotaskRepository
    @Inject lateinit var nfcAnchorManager: NfcAnchorManager

    private val openQuickAddSignal = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIncomingIntent(intent)

        setContent {
            val securityState by pinSecurityManager.state.collectAsStateWithLifecycle()
            val billingState by billingManager.state.collectAsStateWithLifecycle()
            val settings by repository.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val quickAddPending by openQuickAddSignal.collectAsStateWithLifecycle()

            var showPaywall by remember { mutableStateOf(false) }
            var showStats by remember { mutableStateOf(false) }
            var sensitiveScreenActive by remember { mutableStateOf(false) }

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
                            onTriggerQuickAdd = { openQuickAddSignal.value = true },
                            onQuickAddHandled = { openQuickAddSignal.value = false },
                            onOpenProPaywall = { showPaywall = true },
                            onOpenStats = { showStats = true },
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
        if (nfcAnchorManager.isNfcIntent(intent)) {
            lifecycleScope.launch {
                nfcAnchorManager.handleNfcIntent(intent)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_QUICK_ADD = "com.kairotask.app.EXTRA_OPEN_QUICK_ADD"
    }
}

@Composable
private fun MainFourTabShell(
    quickAddPending: Boolean,
    onTriggerQuickAdd: () -> Unit,
    onQuickAddHandled: () -> Unit,
    onOpenProPaywall: () -> Unit,
    onOpenStats: () -> Unit,
    onSensitiveScreenChanged: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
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
                containerColor = KairotaskColors.ElectricIndigo,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Quick Capture Task")
            }
        },
        bottomBar = {
            NavigationBar {
                KairoTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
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
                    onSensitiveScreenChanged = onSensitiveScreenChanged
                )
            }
            composable(KairoTab.CALENDAR.route) {
                CalendarScreen(onOpenStats = onOpenStats)
            }
            composable(KairoTab.MAP.route) {
                MapPlacesScreen(onOpenProPaywall = onOpenProPaywall)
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
