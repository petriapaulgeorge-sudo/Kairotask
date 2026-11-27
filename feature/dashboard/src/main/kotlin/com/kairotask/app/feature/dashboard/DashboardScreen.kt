package com.kairotask.app.feature.dashboard

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.engine.DashboardFilterChip
import com.kairotask.app.core.engine.PrioritizedTask
import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.PinSetupResult
import com.kairotask.app.core.security.PinVerificationResult
import com.kairotask.app.core.ui.security.PinDialogMode
import com.kairotask.app.core.ui.security.PinEntryDialog
import com.kairotask.app.core.ui.theme.KairotaskColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    showQuickAddTrigger: Boolean,
    onQuickAddHandled: () -> Unit,
    onOpenProPaywall: () -> Unit,
    onSensitiveScreenChanged: (Boolean) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showQuickAddSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<Task?>(null) }
    var pendingStepUpTask by remember { mutableStateOf<Task?>(null) }
    var pendingStepUpAttachment by remember { mutableStateOf<VaultAttachment?>(null) }
    var viewingAttachment by remember { mutableStateOf<Pair<VaultAttachment, ByteArray>?>(null) }
    var showStepUpPinDialog by remember { mutableStateOf(false) }
    var stepUpPinError by remember { mutableStateOf<String?>(null) }
    var showSetupPinForPrivateDialog by remember { mutableStateOf(false) }
    var setupPinError by remember { mutableStateOf<String?>(null) }
    var pendingPrivateEnableCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(showQuickAddTrigger) {
        if (showQuickAddTrigger) {
            showQuickAddSheet = true
            onQuickAddHandled()
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Activate FLAG_SECURE whenever viewing a private task or decrypted vault attachment
    DisposableEffect(editingTask?.isPrivate, viewingAttachment) {
        val sensitive = (editingTask?.isPrivate == true) || viewingAttachment != null
        onSensitiveScreenChanged(sensitive)
        onDispose { onSensitiveScreenChanged(false) }
    }

    fun requestStepUpAuth(reason: String, onAuthorized: () -> Unit) {
        if (!state.securityState.isAppLockEnabled) {
            // App lock is disabled; allow viewing directly (private guard prompts when setting private)
            onAuthorized()
            return
        }
        if (state.securityState.isBiometricEnabled &&
            activity != null &&
            viewModel.biometricAuthManager.isStrongBiometricAvailable()
        ) {
            viewModel.biometricAuthManager.authenticate(
                activity = activity,
                title = "Step-Up Verification",
                subtitle = reason,
                negativeButtonText = "Use PIN",
                onSuccess = onAuthorized,
                onError = {
                    stepUpPinError = null
                    showStepUpPinDialog = true
                }
            )
        } else {
            stepUpPinError = null
            showStepUpPinDialog = true
        }
    }

    fun openTaskWithPrivacyGuard(task: Task) {
        if (task.isPrivate && state.securityState.isAppLockEnabled) {
            pendingStepUpTask = task
            requestStepUpAuth("Verify identity to open private task '${task.title}'") {
                pendingStepUpTask = null
                editingTask = task
            }
        } else {
            editingTask = task
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Context Header Card
            item {
                ContextHeroCard(
                    currentPlaceLabel = state.currentPlaceLabel,
                    isInCar = state.isInCar,
                    activeCount = state.prioritizedTasks.size,
                    completedToday = state.completedTodayCount,
                    vacationModeEnabled = state.settings.vacationFocusModeEnabled,
                    onToggleVacationMode = viewModel::toggleVacationFocusMode,
                    onOpenNewTask = { editingTask = Task(title = "") }
                )
            }

            // Subtle Founder's 48h Pro Banner for non-Pro users
            if (!state.billingState.isProUnlocked && state.billingState.isFounderOfferEligible) {
                item {
                    val hrs = (state.billingState.founderOfferRemainingMs / 3_600_000L).coerceAtLeast(1L)
                    Surface(
                        onClick = onOpenProPaywall,
                        shape = RoundedCornerShape(16.dp),
                        color = KairotaskColors.KairosAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, KairotaskColors.KairosAmber.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = KairotaskColors.KairosAmber)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Founder's 48h Offer • ${state.billingState.founderPrice} Lifetime",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${hrs}h left — Unlimited Places, Car BT, Compound Rules & Vault",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }

            // Energy & Duration Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DashboardFilterChip.entries.forEach { chip ->
                        FilterChip(
                            selected = state.selectedFilter == chip,
                            onClick = { viewModel.selectFilter(chip) },
                            label = { Text(chip.label) }
                        )
                    }
                }
            }

            if (state.prioritizedTasks.isEmpty()) {
                item {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircleOutline,
                                contentDescription = null,
                                tint = KairotaskColors.EmeraldMint,
                                modifier = Modifier.size(40.dp)
                            )
                            Text("All clear for this context", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tap + to capture a task with natural language like '@Home !high ~10m #low'.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(state.prioritizedTasks, key = { it.task.id }) { item ->
                PrioritizedTaskCard(
                    prioritized = item,
                    onComplete = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.completeTask(item.task)
                    },
                    onOpenDetail = { openTaskWithPrivacyGuard(item.task) },
                    onToggleChecklist = { cid -> viewModel.toggleChecklistItem(item.task, cid) },
                    onActionLinkClick = { link ->
                        when (link.type) {
                            ActionLinkType.DIAL_CONTACT -> {
                                val uri = Uri.parse("tel:${Uri.encode(link.targetValue)}")
                                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, uri)) }
                            }
                            ActionLinkType.NAVIGATE_TO_PLACE -> {
                                val uri = Uri.parse("geo:${link.targetValue}?q=${link.targetValue}(${Uri.encode(link.label)})")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            }
                            ActionLinkType.NONE -> Unit
                        }
                    },
                    onSnooze1h = { viewModel.snoozeTaskOneHour(item.task) },
                    onDecayReschedule = { viewModel.rescheduleDecayedTask(item.task) },
                    onDecayChangeContext = { openTaskWithPrivacyGuard(item.task) },
                    onDecayArchive = { viewModel.archiveTask(item.task) }
                )
            }
        }
    }

    // Quick-Capture Offline NLP Sheet
    if (showQuickAddSheet) {
        QuickCaptureBottomSheet(
            knownPlaces = state.places,
            knownNfcTags = state.nfcTags,
            onDismiss = { showQuickAddSheet = false },
            onSubmit = { raw ->
                viewModel.createQuickTask(raw)
                showQuickAddSheet = false
            }
        )
    }

    // Rich Task Editor Sheet
    editingTask?.let { taskToEdit ->
        TaskEditorBottomSheet(
            initialTask = taskToEdit,
            places = state.places,
            carProfiles = state.carProfiles,
            nfcTags = state.nfcTags,
            isAppLockEnabled = state.securityState.isAppLockEnabled,
            isProUnlocked = state.billingState.isProUnlocked,
            canAddVaultAttachment = viewModel.canAddVaultAttachment(),
            vaultEncryptionManager = viewModel.vaultEncryptionManager,
            appLockLifecycleObserver = viewModel.appLockLifecycleObserver,
            onRequestEnablePinFirst = { onPinReady ->
                pendingPrivateEnableCallback = onPinReady
                setupPinError = null
                showSetupPinForPrivateDialog = true
            },
            onOpenProPaywall = onOpenProPaywall,
            onEncryptUriAttachment = viewModel::encryptUriAttachment,
            onIngestCameraAttachment = viewModel::ingestPrivateCameraCapture,
            onCreateNoteAttachment = viewModel::createEncryptedVoiceOrNoteAttachment,
            onViewAttachment = { attachment ->
                pendingStepUpAttachment = attachment
                requestStepUpAuth("Decrypt '${attachment.fileName}' strictly in RAM") {
                    pendingStepUpAttachment = null
                    scope.launch {
                        val bytes = viewModel.decryptAttachmentToMemory(attachment.vaultFileName)
                        if (bytes != null) {
                            viewingAttachment = attachment to bytes
                        }
                    }
                }
            },
            onSave = { updated ->
                viewModel.saveTask(updated)
                editingTask = null
            },
            onDelete = { toDelete ->
                viewModel.deleteTask(toDelete)
                editingTask = null
            },
            onDismiss = { editingTask = null }
        )
    }

    // Step-Up PIN Verification Dialog
    if (showStepUpPinDialog) {
        PinEntryDialog(
            mode = PinDialogMode.STEP_UP_VERIFY,
            stepUpReason = "Confirm your PIN to access this private task or encrypted vault file.",
            errorMessage = stepUpPinError,
            onDismiss = {
                showStepUpPinDialog = false
                pendingStepUpTask = null
                pendingStepUpAttachment = null
            },
            onConfirmPin = { pin ->
                when (val res = viewModel.pinSecurityManager.verifyPin(pin, unlockAppOnSuccess = true)) {
                    is PinVerificationResult.Success -> {
                        showStepUpPinDialog = false
                        stepUpPinError = null
                        pendingStepUpTask?.let {
                            editingTask = it
                            pendingStepUpTask = null
                        }
                        pendingStepUpAttachment?.let { att ->
                            pendingStepUpAttachment = null
                            scope.launch {
                                val bytes = viewModel.decryptAttachmentToMemory(att.vaultFileName)
                                if (bytes != null) viewingAttachment = att to bytes
                            }
                        }
                    }
                    is PinVerificationResult.Invalid -> {
                        stepUpPinError = "Incorrect PIN (${res.remainingAttemptsBeforeLockout} left)."
                    }
                    is PinVerificationResult.LockedOut -> {
                        stepUpPinError = "Locked out for ${(res.lockoutRemainingMs / 1000L).coerceAtLeast(1L)}s."
                    }
                }
            }
        )
    }

    // Prompt to set up PIN first when marking a task isPrivate = true while App Lock is OFF
    if (showSetupPinForPrivateDialog) {
        PinEntryDialog(
            mode = PinDialogMode.SET_PRIMARY_PIN,
            errorMessage = setupPinError,
            onDismiss = {
                showSetupPinForPrivateDialog = false
                pendingPrivateEnableCallback = null
            },
            onConfirmPin = { pin ->
                val bio = viewModel.biometricAuthManager.isStrongBiometricAvailable()
                when (val res = viewModel.pinSecurityManager.setPrimaryPin(pin, bio)) {
                    is PinSetupResult.Success -> {
                        showSetupPinForPrivateDialog = false
                        setupPinError = null
                        pendingPrivateEnableCallback?.invoke()
                        pendingPrivateEnableCallback = null
                    }
                    is PinSetupResult.Error -> {
                        setupPinError = res.message
                    }
                }
            }
        )
    }

    // In-Memory Decrypted Vault Attachment Viewer (FLAG_SECURE active!)
    viewingAttachment?.let { (attachment, bytes) ->
        AlertDialog(
            onDismissRequest = { viewingAttachment = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = KairotaskColors.EmeraldMint)
                    Text(attachment.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Decrypted strictly in-memory via CipherInputStream • Screenshots blocked",
                        style = MaterialTheme.typography.labelSmall,
                        color = KairotaskColors.EmeraldMint
                    )
                    if (attachment.mimeType.startsWith("image/")) {
                        val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = attachment.fileName,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                            )
                        } else {
                            Text("Encrypted image (${bytes.size} bytes)")
                        }
                    } else if (attachment.mimeType.startsWith("text/")) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = String(bytes, Charsets.UTF_8),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        Text("Decrypted ${attachment.attachmentType.name} (${bytes.size} bytes in RAM).")
                    }
                    attachment.expiresAtEpochMs?.let { exp ->
                        val fmt = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(exp))
                        Text(
                            text = "Expiration reminder: $fmt",
                            style = MaterialTheme.typography.labelMedium,
                            color = KairotaskColors.KairosAmber
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewingAttachment = null }) { Text("Close & Wipe RAM") }
            }
        )
    }
}

@Composable
private fun ContextHeroCard(
    currentPlaceLabel: String,
    isInCar: Boolean,
    activeCount: Int,
    completedToday: Int,
    vacationModeEnabled: Boolean,
    onToggleVacationMode: () -> Unit,
    onOpenNewTask: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        )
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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Here & Now", style = MaterialTheme.typography.headlineMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (isInCar) Icons.Rounded.DirectionsCar else Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = KairotaskColors.KairosAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = currentPlaceLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilledTonalIconButton(onClick = onOpenNewTask) {
                    Icon(Icons.Rounded.EditNote, contentDescription = "Full Task Editor")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = "$activeCount Active • $completedToday Done Today",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                FilterChip(
                    selected = vacationModeEnabled,
                    onClick = onToggleVacationMode,
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.BeachAccess,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(if (vacationModeEnabled) "Focus / Vacation ON" else "Vacation Mode")
                    }
                )
            }
        }
    }
}

@Composable
private fun PrioritizedTaskCard(
    prioritized: PrioritizedTask,
    onComplete: () -> Unit,
    onOpenDetail: () -> Unit,
    onToggleChecklist: (String) -> Unit,
    onActionLinkClick: (TaskActionLink) -> Unit,
    onSnooze1h: () -> Unit,
    onDecayReschedule: () -> Unit,
    onDecayChangeContext: () -> Unit,
    onDecayArchive: () -> Unit
) {
    val task = prioritized.task
    val priorityColor = when (task.priority) {
        TaskPriority.URGENT -> KairotaskColors.DangerRed
        TaskPriority.HIGH -> KairotaskColors.KairosAmber
        TaskPriority.MEDIUM -> KairotaskColors.ElectricIndigo
        TaskPriority.LOW -> KairotaskColors.EmeraldMint
    }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onComplete,
                    shape = CircleShape,
                    color = priorityColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.5.dp, priorityColor),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Complete Task",
                            tint = priorityColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (task.isPrivate) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = "Private Vault Task",
                                tint = KairotaskColors.KairosAmber,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (task.isPrivate) "Private Task • Tap to Verify" else task.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Context badges + metadata pills
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        prioritized.contextBadges.forEach { badge ->
                            SuggestionChip(
                                onClick = onOpenDetail,
                                label = { Text(badge, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        AssistChip(
                            onClick = onOpenDetail,
                            label = { Text("~${task.estimatedMinutes}m • ${task.energyLevel.displayName}", style = MaterialTheme.typography.labelSmall) }
                        )
                        if (task.attachments.isNotEmpty()) {
                            AssistChip(
                                onClick = onOpenDetail,
                                leadingIcon = { Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(14.dp)) },
                                label = { Text("${task.attachments.size} Vault", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    if (!task.isPrivate && task.triggerRule != null) {
                        Text(
                            text = "Trigger: ${task.triggerRule!!.describeHumanReadable()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(onClick = onSnooze1h, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Snooze, contentDescription = "Snooze 1h", modifier = Modifier.size(18.dp))
                }
            }

            // Inline Smart Checklist preview (hidden if private)
            if (!task.isPrivate && task.checklist.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    task.checklist.take(3).forEach { ci ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleChecklist(ci.id) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                if (ci.isCompleted) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (ci.isCompleted) KairotaskColors.EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = ci.text,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDecoration = if (ci.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = if (ci.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (task.checklist.size > 3) {
                        Text(
                            text = "+${task.checklist.size - 3} more checklist items",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 1-Tap Action Link (Dial / Navigate)
            if (!task.isPrivate && task.actionLink != null && task.actionLink!!.type != ActionLinkType.NONE) {
                val link = task.actionLink!!
                FilledTonalButton(
                    onClick = { onActionLinkClick(link) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(
                        if (link.type == ActionLinkType.DIAL_CONTACT) Icons.Rounded.Call else Icons.Rounded.Navigation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(link.label.ifBlank { link.targetValue }, style = MaterialTheme.typography.labelMedium)
                }
            }

            // Smart Task Decay Prompt (ignoredCount >= 3)
            if (task.needsDecayPrompt) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = KairotaskColors.KairosAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, KairotaskColors.KairosAmber.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Smart Decay: Dismissed ${task.ignoredCount}× — want to adjust?",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onDecayReschedule) { Text("Tomorrow") }
                            TextButton(onClick = onDecayChangeContext) { Text("Edit Trigger") }
                            TextButton(onClick = onDecayArchive) { Text("Archive") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickCaptureBottomSheet(
    knownPlaces: List<SmartPlace>,
    knownNfcTags: List<NfcTagAnchor>,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    val preview = remember(text, knownPlaces, knownNfcTags) {
        QuickAddParser.parse(text, knownPlaces, knownNfcTags)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Offline NLP Quick-Add", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Try: Ask Dad about car insurance @Call:Dad or @Parents !high ~10m #low *private",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("What needs to happen and in what context?") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            if (text.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Parsed Preview: ${preview.title}", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "Priority: ${preview.priority.displayName} • ~${preview.estimatedMinutes}m • ${preview.energyLevel.displayName}" +
                                (if (preview.isPrivate) " • PRIVATE" else "") +
                                (if (preview.isWorkRelated) " • WORK" else ""),
                            style = MaterialTheme.typography.bodySmall
                        )
                        preview.triggerRule?.let { rule ->
                            Text(
                                text = "Bound Context: ${rule.describeHumanReadable()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        text = "Ask Dad about car insurance @Call:Dad or @Parents !high ~10m #low *private"
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Fill Example")
                }
                Button(
                    enabled = text.isNotBlank(),
                    onClick = { onSubmit(text) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Task")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
