package com.kairotask.app.feature.dashboard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.AppLockLifecycleObserver
import com.kairotask.app.core.security.VaultEncryptionManager
import com.kairotask.app.core.ui.components.LinkifiedNotesText
import com.kairotask.app.core.ui.components.LiveEmojiSuggestionBar
import com.kairotask.app.core.ui.theme.KairotaskColors
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorBottomSheet(
    initialTask: Task,
    places: List<SmartPlace>,
    carProfiles: List<CarBluetoothProfile>,
    nfcTags: List<NfcTagAnchor>,
    isAppLockEnabled: Boolean,
    isProUnlocked: Boolean,
    canAddVaultAttachment: Boolean,
    vaultEncryptionManager: VaultEncryptionManager,
    appLockLifecycleObserver: AppLockLifecycleObserver,
    activeFocusSession: com.kairotask.app.core.database.FocusTimerSession? = null,
    onRequestEnablePinFirst: (onPinCreated: () -> Unit) -> Unit,
    onOpenProPaywall: () -> Unit,
    onEncryptUriAttachment: suspend (String, Uri, String, String, AttachmentType, Long?) -> VaultAttachment?,
    onIngestCameraAttachment: suspend (String, File, String, Long?) -> VaultAttachment?,
    onCreateNoteAttachment: suspend (String, String, String, AttachmentType, Long?) -> VaultAttachment,
    onViewAttachment: (VaultAttachment) -> Unit,
    onDuplicate: (Task) -> Unit = {},
    onStartFocusTimer: (Task) -> Unit = {},
    onPauseFocusTimer: () -> Unit = {},
    onResumeFocusTimer: () -> Unit = {},
    onStopFocusTimer: () -> Unit = {},
    onSave: (Task) -> Unit,
    onDelete: (Task) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf(initialTask.title) }
    var selectedEmoji by remember { mutableStateOf(initialTask.emoji) }
    var isEmojiUserLocked by remember { mutableStateOf(initialTask.isEmojiUserLocked) }
    var schedulingMode by remember { mutableStateOf(initialTask.schedulingMode) }
    var scheduledStartMinute by remember { mutableIntStateOf(initialTask.scheduledStartMinute ?: (9 * 60)) }
    var selectedDateOffsetDays by remember {
        mutableIntStateOf(
            initialTask.dueAtEpochMs?.let { due ->
                val d = java.time.Instant.ofEpochMilli(due).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), d).toInt().coerceIn(0, 14)
            } ?: 0
        )
    }
    var colorHex by remember { mutableStateOf(initialTask.colorHex) }
    var notes by remember { mutableStateOf(initialTask.notes) }
    var notesExpanded by remember { mutableStateOf(initialTask.notes.isNotBlank()) }
    var priority by remember { mutableStateOf(initialTask.priority) }
    var energy by remember { mutableStateOf(initialTask.energyLevel) }
    var estimatedMinutes by remember { mutableIntStateOf(initialTask.estimatedMinutes) }
    var isPrivate by remember { mutableStateOf(initialTask.isPrivate) }
    var isWorkRelated by remember { mutableStateOf(initialTask.isWorkRelated) }
    var checklist by remember { mutableStateOf(initialTask.checklist.sortedBy { it.sortOrder }) }
    var newChecklistItem by remember { mutableStateOf("") }
    var autoResetChecklist by remember { mutableStateOf(initialTask.autoResetChecklistOnRecur) }
    var attachments by remember { mutableStateOf(initialTask.attachments) }
    var triggerRule by remember { mutableStateOf(initialTask.triggerRule) }
    var postTriggerAction by remember { mutableStateOf(initialTask.triggerRule?.postTriggerAction ?: RuleActionType.NOTIFY_ONLY) }
    var actionPayload by remember { mutableStateOf(initialTask.triggerRule?.actionPayload.orEmpty()) }
    var recurrenceMode by remember { mutableStateOf(initialTask.recurrence?.mode ?: RecurrenceMode.NONE) }
    var recurrenceInterval by remember { mutableIntStateOf(initialTask.recurrence?.intervalValue ?: 7) }
    var actionContactOrCoord by remember { mutableStateOf(initialTask.actionLink?.targetValue ?: "") }
    var actionType by remember { mutableStateOf(initialTask.actionLink?.type ?: ActionLinkType.NONE) }

    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }
    var showAddMemoDialog by remember { mutableStateOf(false) }
    var showPrivateRequiresPinPrompt by remember { mutableStateOf(false) }

    // Progressive Disclosure accordion states (collapsed by default for calm UX; power users expand in 1 tap)
    var showTriggerSection by remember { mutableStateOf(false) }
    var showRepeatSection by remember { mutableStateOf(false) }
    var showSubtasksSection by remember { mutableStateOf(initialTask.checklist.isNotEmpty()) }
    var showVaultSection by remember { mutableStateOf(false) }
    var showNotesFocusSection by remember { mutableStateOf(activeFocusSession?.taskId == initialTask.id) }

    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current

    // Live <1ms Multilingual Emoji Suggester (11 global languages, boosting active app locale)
    val activeLocaleTag = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]?.toLanguageTag()
    val emojiSuggestions = remember(title, activeLocaleTag) {
        MultilingualEmojiSuggester.suggest(title, preferredLanguageTag = activeLocaleTag)
    }
    LaunchedEffect(emojiSuggestions.primaryEmoji, isEmojiUserLocked) {
        if (!isEmojiUserLocked && title.isNotBlank()) {
            selectedEmoji = emojiSuggestions.primaryEmoji
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCaptureFile
        pendingCaptureFile = null
        if (success && file != null && file.exists()) {
            scope.launch {
                val att = onIngestCameraAttachment(
                    initialTask.id,
                    file,
                    "Vault_Photo_${System.currentTimeMillis() % 10000}.jpg",
                    System.currentTimeMillis() + 365L * 86_400_000L
                )
                if (att != null) attachments = attachments + att
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val type = when {
                    mime.startsWith("image/") -> AttachmentType.PHOTO
                    mime == "application/pdf" -> AttachmentType.PDF
                    mime.startsWith("audio/") -> AttachmentType.VOICE_MEMO
                    else -> AttachmentType.DOCUMENT
                }
                val att = onEncryptUriAttachment(
                    initialTask.id,
                    uri,
                    uri.lastPathSegment?.substringAfterLast('/') ?: "Encrypted_Doc",
                    mime,
                    type,
                    null
                )
                if (att != null) attachments = attachments + att
            }
        }
    }

    val accentColor = com.kairotask.app.core.ui.components.parseTaskColorHex(colorHex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.BottomSheetShape,
        containerColor = surfaces.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header row with 42.dp tinted emoji tile & Copy/Delete actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.EmojiTileShape,
                        color = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(accentColor),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(selectedEmoji, fontSize = 22.sp)
                        }
                    }
                    Column {
                        Text(
                            if (initialTask.title.isBlank()) "New Task" else "Edit Task",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${schedulingMode.displayName} • " + if (triggerRule != null || schedulingMode == TaskSchedulingMode.PLANNED) {
                                "Smart Reminder"
                            } else {
                                "Calm To-Do"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = surfaces.mutedInk
                        )
                    }
                }
                if (initialTask.title.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onDuplicate(initialTask) }) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Copy / Duplicate Task",
                                tint = KairotaskColors.ElectricIndigo
                            )
                        }
                        IconButton(onClick = { onDelete(initialTask) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = KairotaskColors.DangerRed)
                        }
                    }
                }
            }

            // 1. Clean Primary Title Field
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                leadingIcon = { Text(selectedEmoji, fontSize = 20.sp) },
                label = { Text("What needs to happen?") },
                shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // 2. Live 5-Emoji Multilingual Suggestion Strip
            LiveEmojiSuggestionBar(
                selectedEmoji = selectedEmoji,
                isUserLocked = isEmojiUserLocked,
                suggestions = emojiSuggestions.candidates,
                onSelectAndLockEmoji = { emoji ->
                    selectedEmoji = emoji
                    isEmojiUserLocked = true
                },
                onUnlockAutoSuggest = {
                    isEmojiUserLocked = false
                    selectedEmoji = emojiSuggestions.primaryEmoji
                }
            )

            // 3. 3-Mode Pills: Inbox / All-day / Planned
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    TaskSchedulingMode.INBOX,
                    TaskSchedulingMode.ALL_DAY,
                    TaskSchedulingMode.PLANNED
                )
                modes.forEachIndexed { idx, m ->
                    SegmentedButton(
                        selected = schedulingMode == m,
                        onClick = { schedulingMode = m },
                        shape = SegmentedButtonDefaults.itemShape(idx, modes.size)
                    ) {
                        Text(m.displayName)
                    }
                }
            }

            // Mode-specific Scheduling Controls (only visible for Planned / All-day)
            androidx.compose.animation.AnimatedVisibility(
                visible = schedulingMode == TaskSchedulingMode.PLANNED || schedulingMode == TaskSchedulingMode.ALL_DAY
            ) {
                Surface(
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    color = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(accentColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf(0 to "Today", 1 to "Tomorrow", 2 to "+2 Days", 7 to "Next Week").forEach { (offset, label) ->
                                FilterChip(
                                    selected = selectedDateOffsetDays == offset,
                                    onClick = { selectedDateOffsetDays = offset },
                                    label = { Text(label) }
                                )
                            }
                        }

                        if (schedulingMode == TaskSchedulingMode.PLANNED) {
                            val endMin = (scheduledStartMinute + estimatedMinutes).coerceAtMost(23 * 60 + 55)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "⏰ %02d:%02d → %02d:%02d (%dm)".format(
                                        scheduledStartMinute / 60,
                                        scheduledStartMinute % 60,
                                        endMin / 60,
                                        endMin % 60,
                                        estimatedMinutes
                                    ),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(
                                        onClick = { scheduledStartMinute = (scheduledStartMinute - 15).coerceAtLeast(0) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) { Text("-15m", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")) }
                                    OutlinedButton(
                                        onClick = { scheduledStartMinute = (scheduledStartMinute + 15).coerceAtMost(23 * 60 + 45) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) { Text("+15m", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")) }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                listOf(15, 25, 30, 45, 60, 90).forEach { dur ->
                                    FilterChip(
                                        selected = estimatedMinutes == dur,
                                        onClick = { estimatedMinutes = dur },
                                        label = { Text("${dur}m", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")) }
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Date-only All-day task — calm scheduling without clock pressure.",
                                style = MaterialTheme.typography.bodySmall,
                                color = surfaces.mutedInk
                            )
                        }
                    }
                }
            }

            // 4. 1-Tap Context Chips (@Home, @Car, @Market, @Call)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val homePlace = places.firstOrNull { it.category == PlaceCategory.HOME }
                val marketPlace = places.firstOrNull { it.category == PlaceCategory.SUPERMARKET }
                val activeConditions = triggerRule?.allConditions().orEmpty()
                val hasHome = activeConditions.any { it is TriggerCondition.LocationArrive && it.placeId == (homePlace?.id ?: "place_home") }
                val hasCar = activeConditions.any { it is TriggerCondition.CarEnter || it is TriggerCondition.CarExit }
                val hasMarket = activeConditions.any { it is TriggerCondition.LocationArrive && it.placeId == (marketPlace?.id ?: "place_supermarket") }
                val hasCall = actionType == ActionLinkType.DIAL_CONTACT

                FilterChip(
                    selected = hasHome,
                    onClick = {
                        triggerRule = if (hasHome) null else TriggerRule(
                            RuleNode.Leaf(TriggerCondition.LocationArrive(homePlace?.id ?: "place_home", homePlace?.name ?: "Home"))
                        )
                    },
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    label = { Text("🏠 @Home") }
                )
                FilterChip(
                    selected = hasCar,
                    onClick = {
                        triggerRule = if (hasCar) null else TriggerRule(
                            RuleNode.Leaf(TriggerCondition.CarEnter(carProfileId = carProfiles.firstOrNull()?.id))
                        )
                    },
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    label = { Text("🚗 @Car") }
                )
                FilterChip(
                    selected = hasMarket,
                    onClick = {
                        triggerRule = if (hasMarket) null else TriggerRule(
                            RuleNode.Leaf(TriggerCondition.LocationArrive(marketPlace?.id ?: "place_supermarket", marketPlace?.name ?: "Market"))
                        )
                    },
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    label = { Text("🛒 @Market") }
                )
                FilterChip(
                    selected = hasCall,
                    onClick = {
                        if (hasCall) {
                            actionType = ActionLinkType.NONE
                        } else {
                            actionType = ActionLinkType.DIAL_CONTACT
                            showTriggerSection = true
                        }
                    },
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    label = { Text("📞 @Call") }
                )
            }

            // 8-Swatch Curated Task Color Picker
            com.kairotask.app.core.ui.components.TaskColorSwatchPicker(
                selectedHex = colorHex,
                onSelectHex = { colorHex = it }
            )

            // 5. Progressive Disclosure Accordion Pills (+ Trigger, + Repeat, + Subtasks, + Vault, + Notes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.kairotask.app.core.ui.components.ProgressiveAccordionPill(
                    label = if (triggerRule != null) "+ Trigger ✓" else "+ Trigger",
                    expanded = showTriggerSection,
                    hasActiveConfig = triggerRule != null || actionType != ActionLinkType.NONE,
                    accentColor = KairotaskColors.ElectricIndigo,
                    onClick = { showTriggerSection = !showTriggerSection }
                )
                com.kairotask.app.core.ui.components.ProgressiveAccordionPill(
                    label = if (recurrenceMode != RecurrenceMode.NONE) "+ Repeat ✓" else "+ Repeat",
                    expanded = showRepeatSection,
                    hasActiveConfig = recurrenceMode != RecurrenceMode.NONE,
                    accentColor = KairotaskColors.SoftIndigo,
                    onClick = { showRepeatSection = !showRepeatSection }
                )
                com.kairotask.app.core.ui.components.ProgressiveAccordionPill(
                    label = if (checklist.isNotEmpty()) "+ Subtasks (${checklist.size})" else "+ Subtasks",
                    expanded = showSubtasksSection,
                    hasActiveConfig = checklist.isNotEmpty(),
                    accentColor = KairotaskColors.EmeraldMint,
                    onClick = { showSubtasksSection = !showSubtasksSection }
                )
                com.kairotask.app.core.ui.components.ProgressiveAccordionPill(
                    label = if (isPrivate || attachments.isNotEmpty()) "+ Vault (${attachments.size})" else "+ Vault",
                    expanded = showVaultSection,
                    hasActiveConfig = isPrivate || attachments.isNotEmpty(),
                    accentColor = KairotaskColors.KairosAmber,
                    onClick = { showVaultSection = !showVaultSection }
                )
                com.kairotask.app.core.ui.components.ProgressiveAccordionPill(
                    label = if (notes.isNotBlank() || initialTask.actualMinutesSpent > 0) "+ Notes & Focus" else "+ Notes",
                    expanded = showNotesFocusSection,
                    hasActiveConfig = notes.isNotBlank() || activeFocusSession?.taskId == initialTask.id,
                    accentColor = accentColor,
                    onClick = { showNotesFocusSection = !showNotesFocusSection }
                )
            }

            // Expandable Section A: + Trigger (Places, Car, Solar, NFC, Rule Actions, Priority/Energy/Duration, Action Link)
            androidx.compose.animation.AnimatedVisibility(visible = showTriggerSection) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                        color = surfaces.elevatedRow,
                        border = androidx.compose.foundation.BorderStroke(1.dp, surfaces.cardBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Advanced Context Trigger", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = triggerRule?.describeHumanReadable() ?: "None — stays in calm To-Do Inbox",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                places.forEach { place ->
                                    AssistChip(
                                        onClick = {
                                            triggerRule = TriggerRule(
                                                rootNode = RuleNode.Leaf(
                                                    TriggerCondition.LocationArrive(
                                                        placeId = place.id,
                                                        placeNameHint = place.name
                                                    )
                                                )
                                            )
                                        },
                                        label = { Text("📍 @${place.name}") }
                                    )
                                }
                                if (carProfiles.isNotEmpty()) {
                                    AssistChip(
                                        onClick = {
                                            triggerRule = TriggerRule(
                                                rootNode = RuleNode.Leaf(
                                                    TriggerCondition.CarExit(carProfileId = carProfiles.first().id)
                                                )
                                            )
                                        },
                                        label = { Text("🚗 @ExitCar") }
                                    )
                                }
                                AssistChip(
                                    onClick = {
                                        triggerRule = TriggerRule(
                                            rootNode = RuleNode.Leaf(TriggerCondition.SolarEvent(SolarEventType.SUNSET))
                                        )
                                    },
                                    label = { Text("🌅 @Sunset") }
                                )
                                if (nfcTags.isNotEmpty()) {
                                    AssistChip(
                                        onClick = {
                                            val t = nfcTags.first()
                                            triggerRule = TriggerRule(
                                                rootNode = RuleNode.Leaf(TriggerCondition.NfcTap(t.tagUid, t.label))
                                            )
                                        },
                                        label = { Text("🏷️ @NFC") }
                                    )
                                }
                                if (triggerRule != null) {
                                    AssistChip(
                                        onClick = { triggerRule = null },
                                        label = { Text("Clear Trigger") }
                                    )
                                }
                            }
                        }
                    }

                    // Priority, Energy & Duration
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Priority & Energy", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TaskPriority.entries.forEach { p ->
                                FilterChip(
                                    selected = priority == p,
                                    onClick = { priority = p },
                                    label = { Text(p.displayName) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EnergyLevel.entries.forEach { e ->
                                FilterChip(
                                    selected = energy == e,
                                    onClick = { energy = e },
                                    label = { Text(e.displayName) }
                                )
                            }
                        }
                        Text(
                            text = "Estimated Duration: ~${estimatedMinutes} min",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
                        )
                        Slider(
                            value = estimatedMinutes.toFloat(),
                            onValueChange = { estimatedMinutes = ((it.toInt() / 5) * 5).coerceAtLeast(5) },
                            valueRange = 5f..120f
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Work / Commute Related (Paused in Vacation Mode)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = isWorkRelated, onCheckedChange = { isWorkRelated = it })
                    }

                    // 1-Tap Action Link
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionLinkType.entries.forEach { t ->
                            FilterChip(
                                selected = actionType == t,
                                onClick = { actionType = t },
                                label = { Text(t.name.replace('_', ' ')) }
                            )
                        }
                    }
                    if (actionType != ActionLinkType.NONE) {
                        OutlinedTextField(
                            value = actionContactOrCoord,
                            onValueChange = { actionContactOrCoord = it },
                            label = { Text(if (actionType == ActionLinkType.DIAL_CONTACT) "Phone Number" else "Lat,Lng Coordinates") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Automated Post-Trigger Rule Action
                    if (triggerRule != null) {
                        Surface(
                            shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                            color = surfaces.elevatedRow,
                            border = androidx.compose.foundation.BorderStroke(1.dp, surfaces.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Automated Post-Trigger Action",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    RuleActionType.entries.forEach { act ->
                                        FilterChip(
                                            selected = postTriggerAction == act,
                                            onClick = { postTriggerAction = act },
                                            label = { Text(act.displayName) }
                                        )
                                    }
                                }
                                if (postTriggerAction == RuleActionType.APPEND_TAG) {
                                    OutlinedTextField(
                                        value = actionPayload,
                                        onValueChange = { actionPayload = it },
                                        label = { Text("Tag to append (e.g. #urgent)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Expandable Section B: + Repeat (Multi-Mode Recurrence Selector)
            androidx.compose.animation.AnimatedVisibility(visible = showRepeatSection) {
                Surface(
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    color = surfaces.elevatedRow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, surfaces.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Recurrence Mode", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            RecurrenceMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = recurrenceMode == mode,
                                    onClick = { recurrenceMode = mode },
                                    label = { Text(mode.displayName) }
                                )
                            }
                        }
                        if (recurrenceMode == RecurrenceMode.RELATIVE_TO_COMPLETION || recurrenceMode == RecurrenceMode.FIXED_INTERVAL) {
                            Text(
                                text = "Repeat every $recurrenceInterval day(s)",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                            )
                            Slider(
                                value = recurrenceInterval.toFloat(),
                                onValueChange = { recurrenceInterval = it.toInt().coerceAtLeast(1) },
                                valueRange = 1f..60f
                            )
                        }
                    }
                }
            }

            // Expandable Section C: + Subtasks (Drag-to-Reorder + per-item resetOnRecurrence)
            androidx.compose.animation.AnimatedVisibility(visible = showSubtasksSection) {
                SubtasksReorderableSection(
                    checklist = checklist,
                    autoResetChecklist = autoResetChecklist,
                    newItemText = newChecklistItem,
                    onNewItemTextChange = { newChecklistItem = it },
                    onToggleTaskLevelAutoReset = { autoResetChecklist = it },
                    onAddItem = {
                        if (newChecklistItem.isNotBlank()) {
                            checklist = checklist + ChecklistItem(
                                text = newChecklistItem.trim(),
                                sortOrder = checklist.size,
                                resetOnRecurrence = true
                            )
                            newChecklistItem = ""
                        }
                    },
                    onToggleItemCompleted = { id ->
                        checklist = checklist.map { if (it.id == id) it.copy(isCompleted = !it.isCompleted) else it }
                    },
                    onToggleItemResetOnRecur = { id ->
                        checklist = checklist.map { if (it.id == id) it.copy(resetOnRecurrence = !it.resetOnRecurrence) else it }
                    },
                    onRemoveItem = { id ->
                        checklist = checklist.filterNot { it.id == id }
                            .mapIndexed { idx, item -> item.copy(sortOrder = idx) }
                    },
                    onMoveItem = { fromIdx, toIdx ->
                        if (fromIdx in checklist.indices && toIdx in checklist.indices && fromIdx != toIdx) {
                            val mutable = checklist.toMutableList()
                            val moved = mutable.removeAt(fromIdx)
                            mutable.add(toIdx, moved)
                            checklist = mutable.mapIndexed { idx, item -> item.copy(sortOrder = idx) }
                        }
                    }
                )
            }

            // Expandable Section D: + Vault (Private Step-Up Lock + Encrypted File Attachments)
            androidx.compose.animation.AnimatedVisibility(visible = showVaultSection) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                        color = surfaces.elevatedRow,
                        border = androidx.compose.foundation.BorderStroke(1.dp, surfaces.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Private Vault Task (Step-Up Auth)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Blocks screenshots & masks title on dashboard & widgets", style = MaterialTheme.typography.bodySmall, color = surfaces.mutedInk)
                            }
                            Switch(
                                checked = isPrivate,
                                onCheckedChange = { checked ->
                                    if (checked && !isAppLockEnabled) {
                                        showPrivateRequiresPinPrompt = true
                                    } else {
                                        isPrivate = checked
                                    }
                                }
                            )
                        }
                    }

                    Surface(
                        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                        color = surfaces.elevatedRow,
                        border = androidx.compose.foundation.BorderStroke(1.dp, surfaces.cardBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Encrypted Vault Attachments (${attachments.size})", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                if (!isProUnlocked) {
                                    Text("Free limit: 5", style = MaterialTheme.typography.labelSmall, color = KairotaskColors.KairosAmber)
                                }
                            }

                            attachments.forEach { att ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = KairotaskColors.EmeraldMint, modifier = Modifier.size(16.dp))
                                    Text(att.fileName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { onViewAttachment(att) }) { Text("Decrypt") }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        if (!canAddVaultAttachment) {
                                            onOpenProPaywall()
                                            return@OutlinedButton
                                        }
                                        appLockLifecycleObserver.suppressNextBackgroundLock()
                                        val tempFile = vaultEncryptionManager.createPrivateCaptureTempFile("jpg")
                                        pendingCaptureFile = tempFile
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.vault.fileprovider",
                                            tempFile
                                        )
                                        cameraLauncher.launch(uri)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Scan")
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (!canAddVaultAttachment) {
                                            onOpenProPaywall()
                                            return@OutlinedButton
                                        }
                                        appLockLifecycleObserver.suppressNextBackgroundLock()
                                        documentPickerLauncher.launch(arrayOf("*/*"))
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("File")
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (!canAddVaultAttachment) {
                                            onOpenProPaywall()
                                        } else {
                                            showAddMemoDialog = true
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Memo")
                                }
                            }
                        }
                    }
                }
            }

            // Expandable Section E: + Notes & Focus Timer
            androidx.compose.animation.AnimatedVisibility(visible = showNotesFocusSection) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (initialTask.title.isNotBlank()) {
                        val isTimerRunningForThis = activeFocusSession?.taskId == initialTask.id
                        Surface(
                            shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                            color = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.ElectricIndigo),
                            border = androidx.compose.foundation.BorderStroke(1.dp, KairotaskColors.ElectricIndigo.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isTimerRunningForThis) {
                                            "⏱ Focusing • ${activeFocusSession!!.elapsedFormatted}"
                                        } else {
                                            "Built-In Focus Timer"
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isTimerRunningForThis) {
                                            "Remaining: ${activeFocusSession!!.remainingFormatted} • Total: ${initialTask.actualMinutesSpent}m"
                                        } else {
                                            "Logged focused time: ${initialTask.actualMinutesSpent} min"
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = surfaces.mutedInk
                                    )
                                }
                                if (isTimerRunningForThis) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilledTonalIconButton(
                                            onClick = {
                                                if (activeFocusSession!!.isPaused) onResumeFocusTimer() else onPauseFocusTimer()
                                            }
                                        ) {
                                            Icon(
                                                if (activeFocusSession!!.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                                contentDescription = "Pause/Resume"
                                            )
                                        }
                                        Button(
                                            onClick = onStopFocusTimer,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Log")
                                        }
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = { onStartFocusTimer(initialTask) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Start Focus")
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                        color = surfaces.elevatedRow,
                        border = androidx.compose.foundation.BorderStroke(1.dp, surfaces.cardBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Interactive Rich Notes", style = MaterialTheme.typography.labelLarge)
                            if (notes.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = surfaces.card,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        LinkifiedNotesText(notes = notes)
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                placeholder = { Text("Add talking points, URLs, phone numbers, or addresses...") },
                                minLines = 3,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val rec = if (recurrenceMode == RecurrenceMode.NONE) null else RecurrenceSpec(
                        mode = recurrenceMode,
                        intervalValue = recurrenceInterval,
                        intervalUnit = IntervalUnit.DAYS,
                        visitPlaceId = places.firstOrNull()?.id,
                        visitModuloN = 3
                    )
                    val link = if (actionType == ActionLinkType.NONE || actionContactOrCoord.isBlank()) {
                        null
                    } else {
                        TaskActionLink(
                            type = actionType,
                            label = if (actionType == ActionLinkType.DIAL_CONTACT) "Call $actionContactOrCoord" else "Navigate",
                            targetValue = actionContactOrCoord.trim()
                        )
                    }
                    val normalizedChecklist = checklist.mapIndexed { idx, item -> item.copy(sortOrder = idx) }
                    val zone = java.time.ZoneId.systemDefault()
                    val targetDate = java.time.LocalDate.now().plusDays(selectedDateOffsetDays.toLong())
                    val computedDueMs = when (schedulingMode) {
                        TaskSchedulingMode.PLANNED -> targetDate
                            .atTime(
                                (scheduledStartMinute / 60).coerceIn(0, 23),
                                (scheduledStartMinute % 60).coerceIn(0, 59)
                            )
                            .atZone(zone)
                            .toInstant()
                            .toEpochMilli()
                        TaskSchedulingMode.ALL_DAY -> targetDate
                            .atStartOfDay(zone)
                            .toInstant()
                            .toEpochMilli()
                        TaskSchedulingMode.INBOX -> initialTask.dueAtEpochMs
                    }
                    val updatedRule = triggerRule?.copy(
                        postTriggerAction = postTriggerAction,
                        actionPayload = actionPayload.trim().takeIf { it.isNotBlank() }
                    )
                    onSave(
                        initialTask.copy(
                            title = title.trim(),
                            emoji = selectedEmoji,
                            isEmojiUserLocked = isEmojiUserLocked,
                            notes = notes.trim(),
                            priority = priority,
                            energyLevel = energy,
                            estimatedMinutes = estimatedMinutes,
                            schedulingMode = schedulingMode,
                            scheduledStartMinute = if (schedulingMode == TaskSchedulingMode.PLANNED) scheduledStartMinute else null,
                            colorHex = colorHex,
                            dueAtEpochMs = computedDueMs,
                            isPrivate = isPrivate,
                            isWorkRelated = isWorkRelated,
                            checklist = normalizedChecklist,
                            autoResetChecklistOnRecur = autoResetChecklist,
                            attachments = attachments,
                            triggerRule = updatedRule,
                            recurrence = rec,
                            actionLink = link
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape
            ) {
                Text("Save $selectedEmoji to Encrypted Vault")
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showPrivateRequiresPinPrompt) {
        AlertDialog(
            onDismissRequest = { showPrivateRequiresPinPrompt = false },
            title = { Text("Set Up App PIN First?") },
            text = {
                Text("Private tasks require Step-Up Authentication (PIN or Biometrics). App Lock is currently OFF—would you like to set a 4–6 digit PIN now?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPrivateRequiresPinPrompt = false
                        onRequestEnablePinFirst { isPrivate = true }
                    }
                ) { Text("Set App PIN") }
            },
            dismissButton = {
                TextButton(onClick = { showPrivateRequiresPinPrompt = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddMemoDialog) {
        var memoTitle by remember { mutableStateOf("Warranty / Voice Note") }
        var memoBody by remember { mutableStateOf("") }
        var expirationDays by remember { mutableStateOf("90") }

        AlertDialog(
            onDismissRequest = { showAddMemoDialog = false },
            title = { Text("New Encrypted Vault Memo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = memoTitle, onValueChange = { memoTitle = it }, label = { Text("Label") })
                    OutlinedTextField(value = memoBody, onValueChange = { memoBody = it }, label = { Text("Secret Note / Receipt Details") }, minLines = 3)
                    OutlinedTextField(value = expirationDays, onValueChange = { expirationDays = it.filter(Char::isDigit) }, label = { Text("Expiration Reminder (days, optional)") })
                }
            },
            confirmButton = {
                Button(
                    enabled = memoBody.isNotBlank(),
                    onClick = {
                        val expMs = expirationDays.toLongOrNull()?.let { System.currentTimeMillis() + it * 86_400_000L }
                        scope.launch {
                            val att = onCreateNoteAttachment(
                                initialTask.id,
                                memoTitle,
                                memoBody,
                                AttachmentType.VOICE_MEMO,
                                expMs
                            )
                            attachments = attachments + att
                            showAddMemoDialog = false
                        }
                    }
                ) { Text("Encrypt to Vault") }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemoDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SubtasksReorderableSection(
    checklist: List<ChecklistItem>,
    autoResetChecklist: Boolean,
    newItemText: String,
    onNewItemTextChange: (String) -> Unit,
    onToggleTaskLevelAutoReset: (Boolean) -> Unit,
    onAddItem: () -> Unit,
    onToggleItemCompleted: (String) -> Unit,
    onToggleItemResetOnRecur: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    onMoveItem: (fromIdx: Int, toIdx: Int) -> Unit
) {
    val doneCount = checklist.count { it.isCompleted }
    val totalCount = checklist.size

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (totalCount > 0) "Subtasks ($doneCount/$totalCount completed)" else "Subtasks",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Drag handle to reorder • ↻ toggles reset on recurrence",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                    Checkbox(checked = autoResetChecklist, onCheckedChange = onToggleTaskLevelAutoReset)
                }
            }

            if (totalCount > 0) {
                LinearProgressIndicator(
                    progress = { doneCount.toFloat() / totalCount.toFloat() },
                    color = if (doneCount == totalCount) KairotaskColors.EmeraldMint else KairotaskColors.ElectricIndigo,
                    trackColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                )
            }

            checklist.forEachIndexed { index, item ->
                var dragOffsetY by remember(item.id) { mutableFloatStateOf(0f) }
                var isDragging by remember(item.id) { mutableStateOf(false) }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isDragging) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shadowElevation = if (isDragging) 6.dp else 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer { translationY = dragOffsetY }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Drag-to-reorder handle
                        Icon(
                            Icons.Rounded.DragHandle,
                            contentDescription = "Drag to reorder subtask",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(24.dp)
                                .pointerInput(item.id, index, checklist.size) {
                                    detectDragGestures(
                                        onDragStart = { isDragging = true },
                                        onDragEnd = {
                                            isDragging = false
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            isDragging = false
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            val rowThresholdPx = 90f
                                            if (dragOffsetY > rowThresholdPx && index < checklist.lastIndex) {
                                                onMoveItem(index, index + 1)
                                                dragOffsetY = 0f
                                            } else if (dragOffsetY < -rowThresholdPx && index > 0) {
                                                onMoveItem(index, index - 1)
                                                dragOffsetY = 0f
                                            }
                                        }
                                    )
                                }
                        )

                        Checkbox(
                            checked = item.isCompleted,
                            onCheckedChange = { onToggleItemCompleted(item.id) },
                            modifier = Modifier.size(32.dp)
                        )

                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                                fontWeight = if (isDragging) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        // Per-subtask resetOnRecurrence toggle
                        IconButton(
                            onClick = { onToggleItemResetOnRecur(item.id) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Autorenew,
                                contentDescription = "Reset subtask on recurrence",
                                tint = if (item.resetOnRecurrence && autoResetChecklist) {
                                    KairotaskColors.EmeraldMint
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        IconButton(
                            onClick = { onRemoveItem(item.id) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newItemText,
                    onValueChange = onNewItemTextChange,
                    placeholder = { Text("Add subtask item") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(onClick = onAddItem) { Text("Add") }
            }
        }
    }
}
