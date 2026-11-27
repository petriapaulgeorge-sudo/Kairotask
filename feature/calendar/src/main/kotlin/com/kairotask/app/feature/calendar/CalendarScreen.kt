package com.kairotask.app.feature.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.engine.BirthdaySyncManager
import com.kairotask.app.core.model.Birthday
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.model.TaskCompletionRecord
import com.kairotask.app.core.model.TaskStatus
import com.kairotask.app.core.ui.theme.KairotaskColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale

@Composable
fun CalendarScreen(
    onOpenStats: () -> Unit = {},
    onOpenBirthdays: () -> Unit = {},
    viewModel: CalendarViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val monthTitle = remember(state.visibleMonth) {
        state.visibleMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    }
    val dayTasks = state.projectedTasksByDate[state.selectedDate].orEmpty()
    val dayBirthdays = state.birthdaysByDate[state.selectedDate].orEmpty()

    var nowTime by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowTime = LocalTime.now()
            delay(30_000L)
        }
    }
    val nowMinuteOfDay = nowTime.hour * 60 + nowTime.minute
    val nowLabel = "%02d:%02d".format(nowTime.hour, nowTime.minute)

    var anytimeExpanded by remember { mutableStateOf(true) }
    var showDisplaySettings by remember { mutableStateOf(false) }
    var activeGapForCreation by remember { mutableStateOf<com.kairotask.app.core.engine.FreeTimeGap?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current

    Scaffold(
        containerColor = surfaces.canvas,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { scaffoldPadding ->
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(scaffoldPadding),
        contentPadding = PaddingValues(
            start = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.ScreenHorizontalMargin,
            end = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.ScreenHorizontalMargin,
            top = 12.dp,
            bottom = 104.dp
        ),
        verticalArrangement = Arrangement.spacedBy(com.kairotask.app.core.ui.theme.KairotaskDesignTokens.BentoGridGap)
    ) {
        // Header with Layout Switcher, Birthdays & Productivity Trophy shortcuts
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Calendar & Timeline", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "${state.selectedDate.format(DateTimeFormatter.ofPattern("EEEE, MMM d"))} • ${state.displayPrefs.layout.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = surfaces.mutedInk
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showDisplaySettings = true }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ViewQuilt,
                            contentDescription = "Display Layout & Grouping",
                            tint = KairotaskColors.ElectricIndigo
                        )
                    }
                    IconButton(onClick = onOpenBirthdays) {
                        Icon(
                            Icons.Rounded.Cake,
                            contentDescription = "Smart Birthdays",
                            tint = KairotaskColors.EmeraldMint
                        )
                    }
                    IconButton(onClick = onOpenStats) {
                        Icon(
                            Icons.Rounded.EmojiEvents,
                            contentDescription = "Productivity & Streaks",
                            tint = KairotaskColors.KairosAmber
                        )
                    }
                    if (state.displayPrefs.layout == com.kairotask.app.core.model.DisplayLayoutMode.CALENDAR &&
                        (state.viewMode == CalendarViewMode.MONTH || state.viewMode == CalendarViewMode.WEEK)
                    ) {
                        IconButton(onClick = { viewModel.shiftMonth(-1) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous Month")
                        }
                        IconButton(onClick = { viewModel.shiftMonth(1) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next Month")
                        }
                    }
                }
            }
        }

        // Layout Mode Override: Kanban Board or Grouped List directly inside Tab 2
        if (state.displayPrefs.layout == com.kairotask.app.core.model.DisplayLayoutMode.BOARD) {
            item {
                val columns = remember(state.allTasks, state.places, state.displayPrefs) {
                    com.kairotask.app.core.ui.components.buildKanbanColumns(
                        tasks = state.allTasks,
                        places = state.places,
                        grouping = state.displayPrefs.grouping,
                        sortBy = state.displayPrefs.sortBy
                    )
                }
                com.kairotask.app.core.ui.components.KanbanBoardView(
                    columns = columns,
                    onTaskClick = { viewModel.toggleTaskCompletedInline(it) },
                    onToggleComplete = viewModel::toggleTaskCompletedInline,
                    onMoveTaskToColumn = { task, targetKey ->
                        viewModel.moveTaskToKanbanColumn(task, targetKey, state.displayPrefs.grouping)
                    }
                )
            }
        } else if (state.displayPrefs.layout == com.kairotask.app.core.model.DisplayLayoutMode.LIST) {
            val grouped = com.kairotask.app.core.ui.components.buildKanbanColumns(
                tasks = state.allTasks,
                places = state.places,
                grouping = state.displayPrefs.grouping,
                sortBy = state.displayPrefs.sortBy
            )
            grouped.forEach { group ->
                if (group.tasks.isNotEmpty()) {
                    item(key = "list_hdr_${group.key}") {
                        Text(
                            text = "${group.glyph} ${group.title} (${group.tasks.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = group.accentColor
                        )
                    }
                    items(group.tasks, key = { "list_${group.key}_${it.id}" }) { task ->
                        TimelineTaskCard(
                            task = task,
                            isCheckedOff = task.status == TaskStatus.COMPLETED,
                            onToggleComplete = { viewModel.toggleTaskCompletedInline(task) }
                        )
                    }
                }
            }
        } else {
        // 4-Way Sub-View Switcher: My Day (default) / Month / Week / Agenda
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                CalendarViewMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = state.viewMode == mode,
                        onClick = { viewModel.setViewMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(idx, CalendarViewMode.entries.size)
                    ) {
                        Text(mode.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        when (state.viewMode) {
            CalendarViewMode.MY_DAY -> {
                // 0. Interactive 7-Day Horizontal Strip with per-day circular completion rings
                item(key = "myday_7day_ring_strip") {
                    Interactive7DayCompletionStrip(
                        selectedDate = state.selectedDate,
                        completionRatioByDate = state.completionRatioByDate,
                        onSelectDate = viewModel::selectDate
                    )
                }

                // Birthday banner if selected date has birthdays
                if (dayBirthdays.isNotEmpty()) {
                    items(dayBirthdays, key = { "myday_bday_${it.id}" }) { bday ->
                        BirthdayDateBanner(bday, state.selectedDate, onOpenBirthdays)
                    }
                }

                // 1. Collapsible Top Tray: "Anytime Today"
                item(key = "myday_anytime_tray") {
                    AnytimeTodayTray(
                        tasks = state.anytimeTodayTasks,
                        completedTodayIds = state.completedTodayIds,
                        expanded = anytimeExpanded,
                        onToggleExpand = { anytimeExpanded = !anytimeExpanded },
                        onToggleComplete = viewModel::toggleTaskCompletedInline
                    )
                }

                // 2. Structured-Style Visual Timeline Rail with 44.dp Emoji Nodes & Free-Time Gaps
                item(key = "myday_timeline_hdr") {
                    Text(
                        text = if (state.selectedDate == LocalDate.now()) {
                            "My Day Flow"
                        } else {
                            "Flow • ${state.selectedDate.format(DateTimeFormatter.ofPattern("EEE, MMM d"))}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                val slots = state.myDayTimelineSlots
                if (slots.isEmpty()) {
                    item(key = "empty_now_indicator") {
                        StructuredNowIndicatorRow(nowLabel = nowLabel)
                    }
                    item(key = "empty_timeline_card") {
                        com.kairotask.app.core.ui.components.BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Your visual timeline is open. Plan a task with a start time or attach a Smart Place trigger to see continuous emoji nodes and free-time gaps here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = surfaces.mutedInk,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    val nowInsertIdx = slots.indexOfFirst { it.sortMinuteOfDay >= nowMinuteOfDay }
                        .let { if (it == -1) slots.size else it }

                    slots.forEachIndexed { idx, slot ->
                        if (idx == nowInsertIdx) {
                            item(key = "live_now_indicator") {
                                StructuredNowIndicatorRow(nowLabel = nowLabel)
                            }
                        }
                        item(key = "slot_${idx}_${slot.sortMinuteOfDay}_${slot::class.simpleName}") {
                            when (slot) {
                                is TimelineSlotItem.ExactTimeBlock -> {
                                    StructuredPlannedTaskRow(
                                        task = slot.task,
                                        startMinute = slot.sortMinuteOfDay,
                                        isCheckedOff = slot.task.status == TaskStatus.COMPLETED || slot.task.id in state.completedTodayIds,
                                        isPast = slot.sortMinuteOfDay < nowMinuteOfDay,
                                        onToggleComplete = { viewModel.toggleTaskCompletedInline(slot.task) },
                                        modifier = Modifier.animateItem()
                                    )
                                }

                                is TimelineSlotItem.FreeGapBlock -> {
                                    StructuredRailAttachmentRow(
                                        nodeGlyph = null,
                                        nodeColor = KairotaskColors.EmeraldMint,
                                        modifier = Modifier.animateItem()
                                    ) {
                                        FreeTimeGapTimelineCard(
                                            gap = slot.gap,
                                            onCreateInGap = { activeGapForCreation = it },
                                            onSlotInboxTask = { task, g ->
                                                viewModel.slotInboxTaskIntoGap(task, state.selectedDate, g.startMinute)
                                            }
                                        )
                                    }
                                }

                                is TimelineSlotItem.ContextGroupBlock -> {
                                    StructuredRailAttachmentRow(
                                        nodeGlyph = slot.contextGlyph,
                                        nodeColor = KairotaskColors.KairosAmber,
                                        modifier = Modifier.animateItem()
                                    ) {
                                        ContextGroupTimelineCard(
                                            block = slot,
                                            completedTodayIds = state.completedTodayIds,
                                            onToggleComplete = viewModel::toggleTaskCompletedInline
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (nowInsertIdx == slots.size) {
                        item(key = "live_now_indicator_end") {
                            StructuredNowIndicatorRow(nowLabel = nowLabel)
                        }
                    }
                }
            }

            CalendarViewMode.MONTH -> {
                item {
                    MonthGridCard(
                        monthTitle = monthTitle,
                        firstDayOfMonth = state.visibleMonth.atDay(1),
                        daysInMonth = state.visibleMonth.lengthOfMonth(),
                        selectedDate = state.selectedDate,
                        dotsByDate = state.dayDotsByDate,
                        onSelectDate = viewModel::selectDate,
                        onSwipeMonth = viewModel::shiftMonth
                    )
                }
            }

            CalendarViewMode.WEEK -> {
                item {
                    WeekStripCard(
                        selectedDate = state.selectedDate,
                        projectedByDate = state.projectedTasksByDate,
                        birthdaysByDate = state.birthdaysByDate,
                        onSelectDate = viewModel::selectDate
                    )
                }
            }

            CalendarViewMode.AGENDA -> {
                val upcomingDates = (state.projectedTasksByDate.keys + state.birthdaysByDate.keys)
                    .filter { !it.isBefore(LocalDate.now().minusDays(1)) }
                    .sorted()
                if (upcomingDates.isEmpty()) {
                    item {
                        Text(
                            "No scheduled tasks or birthdays in this month range.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    upcomingDates.forEach { date ->
                        item(key = "hdr_$date") {
                            Text(
                                text = date.format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(state.birthdaysByDate[date].orEmpty(), key = { "ag_bday_${date}_${it.id}" }) { b ->
                            BirthdayDateBanner(b, date, onOpenBirthdays)
                        }
                        items(state.projectedTasksByDate[date].orEmpty(), key = { "${date}_${it.id}" }) { task ->
                            CalendarTaskRow(task)
                        }
                    }
                }
            }
        }

        // Synchronized Agenda Preview + 1-Tap "Open Day Timeline" below Month & Week grids
        if (state.viewMode == CalendarViewMode.MONTH || state.viewMode == CalendarViewMode.WEEK) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.selectedDate.format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = { viewModel.openDayTimeline(state.selectedDate) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.ViewTimeline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Day Timeline", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (dayBirthdays.isNotEmpty()) {
                items(dayBirthdays, key = { "sel_bday_${it.id}" }) { bday ->
                    BirthdayDateBanner(bday, state.selectedDate, onOpenBirthdays)
                }
            }

            if (dayTasks.isEmpty() && dayBirthdays.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No scheduled reminders or birthdays on this date.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(dayTasks, key = { "sel_${it.id}" }) { task ->
                    CalendarTaskRow(task)
                }
            }
        }

        if (state.viewMode != CalendarViewMode.MY_DAY && state.contextOnlyTasks.isNotEmpty()) {
            item {
                Text("Always-Watching Context Tasks", style = MaterialTheme.typography.titleMedium)
            }
            items(state.contextOnlyTasks, key = { "ctx_${it.id}" }) { task ->
                CalendarTaskRow(task)
            }
        }

        item {
            Text("Recent Completions", style = MaterialTheme.typography.titleMedium)
        }
        if (state.completions.isEmpty()) {
            item {
                Text(
                    "Completed tasks will appear here with context stamps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(state.completions.take(10), key = { it.id }) { rec ->
                CompletionHistoryRow(rec)
            }
        }
        } // end Calendar layout branch
    }
    } // end Scaffold

    if (showDisplaySettings) {
        com.kairotask.app.core.ui.components.DisplaySettingsBottomSheet(
            title = "Calendar & Board Display",
            prefs = state.displayPrefs,
            onUpdatePrefs = viewModel::updateDisplayPrefs,
            onDismiss = { showDisplaySettings = false }
        )
    }

    val gapForCreation = activeGapForCreation
    if (gapForCreation != null) {
        GapTaskCreatorSheet(
            date = state.selectedDate,
            gap = gapForCreation,
            onDismiss = { activeGapForCreation = null },
            onSave = { title, emoji, isEmojiLocked, startMin, durationMin, mode, colorHex ->
                viewModel.createTaskFromGap(
                    title = title,
                    emoji = emoji,
                    isEmojiLocked = isEmojiLocked,
                    date = state.selectedDate,
                    startMinute = startMin,
                    durationMinutes = durationMin,
                    schedulingMode = mode,
                    colorHex = colorHex
                )
                activeGapForCreation = null
            }
        )
    }
}

@Composable
private fun BirthdayDateBanner(
    birthday: Birthday,
    onDate: LocalDate,
    onOpenBirthdays: () -> Unit
) {
    val age = birthday.birthYear?.let { (onDate.year - it).coerceAtLeast(0) }
    Surface(
        onClick = onOpenBirthdays,
        shape = RoundedCornerShape(16.dp),
        color = KairotaskColors.EmeraldMint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, KairotaskColors.EmeraldMint.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("🎂", fontSize = 20.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${birthday.personName}'s Birthday" + if (age != null) " (Turning $age)" else "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Delivery: ${birthday.triggerContextEnum.displayName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun AnytimeTodayTray(
    tasks: List<Task>,
    completedTodayIds: Set<String>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleComplete: (Task) -> Unit
) {
    ElevatedCard(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = KairotaskColors.KairosAmber, modifier = Modifier.size(18.dp))
                    Text("Anytime Today", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = "${tasks.size}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle Anytime Today"
                )
            }

            AnimatedVisibility(visible = expanded) {
                if (tasks.isEmpty()) {
                    Text(
                        text = "No unscheduled flexible tasks waiting today.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        tasks.forEach { task ->
                            val done = task.status == TaskStatus.COMPLETED || task.id in completedTodayIds
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleComplete(task) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = "Check off",
                                        tint = if (done) KairotaskColors.EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(if (task.isPrivate) "🔒" else task.emoji, fontSize = 16.sp)
                                    Text(
                                        text = if (task.isPrivate) "Private Vault Task" else task.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = "To-Do",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowGlowingIndicatorRow(nowLabel: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = KairotaskColors.KairosAmber,
            modifier = Modifier.shadow(6.dp, RoundedCornerShape(999.dp), ambientColor = KairotaskColors.KairosAmber, spotColor = KairotaskColors.KairosAmber)
        ) {
            Text(
                text = "NOW $nowLabel",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = KairotaskColors.VaultObsidian,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(10.dp)
                .shadow(8.dp, CircleShape, ambientColor = KairotaskColors.KairosAmber, spotColor = KairotaskColors.KairosAmber)
                .clip(CircleShape)
                .background(KairotaskColors.KairosAmber)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(2.5.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(KairotaskColors.KairosAmber, KairotaskColors.ElectricIndigo.copy(alpha = 0.6f), Color.Transparent)
                    )
                )
        )
    }
}

@Composable
private fun TimelineSpineRow(
    timeLabel: String,
    nodeColor: Color,
    isPast: Boolean,
    content: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = timeLabel,
            style = MaterialTheme.typography.labelMedium,
            color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .width(46.dp)
                .padding(top = 12.dp)
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(12.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            )
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(if (isPast) nodeColor.copy(alpha = 0.55f) else nodeColor)
            )
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 8.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun TimelineTaskCard(
    task: Task,
    isCheckedOff: Boolean,
    onToggleComplete: () -> Unit
) {
    val accent = com.kairotask.app.core.ui.components.parseTaskColorHex(task.colorHex)
    ElevatedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleComplete)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(accent)
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    if (isCheckedOff) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = "Toggle done",
                    tint = if (isCheckedOff) KairotaskColors.EmeraldMint else accent
                )
                Text(if (task.isPrivate) "🔒" else task.emoji, fontSize = 18.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (task.isPrivate) "Private Scheduled Reminder" else task.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            textDecoration = if (isCheckedOff) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (isCheckedOff) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = task.schedulingMode.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = "~${task.estimatedMinutes}m" + if (task.actualMinutesSpent > 0) " • ⏱ ${task.actualMinutesSpent}m" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextGroupTimelineCard(
    block: TimelineSlotItem.ContextGroupBlock,
    completedTodayIds: Set<String>,
    onToggleComplete: (Task) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(block.contextGlyph, fontSize = 16.sp)
                Text(
                    text = block.groupTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            block.tasks.forEach { task ->
                val done = task.status == TaskStatus.COMPLETED || task.id in completedTodayIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleComplete(task) }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = "Complete inline",
                        tint = if (done) KairotaskColors.EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(if (task.isPrivate) "🔒" else task.emoji, fontSize = 16.sp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (task.isPrivate) "Private Context Task" else task.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        if (!task.isPrivate && task.checklist.isNotEmpty()) {
                            val cDone = task.checklist.count { it.isCompleted }
                            Text(
                                text = "$cDone/${task.checklist.size} subtasks done",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    task.primaryTriggerGlyph?.let { glyph ->
                        Text(glyph, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

/**
 * Interactive Month Grid View with:
 * - Smooth horizontal swipe to change months
 * - Today ring highlight & selected date highlight
 * - Up to 3 color-coded indicator dots under each date:
 *   Sapphire (time reminders), Emerald (birthdays), Amber-Gold (location/car context & recurring)
 */
@Composable
private fun MonthGridCard(
    monthTitle: String,
    firstDayOfMonth: LocalDate,
    daysInMonth: Int,
    selectedDate: LocalDate,
    dotsByDate: Map<LocalDate, CalendarDayDots>,
    onSelectDate: (LocalDate) -> Unit,
    onSwipeMonth: (Long) -> Unit
) {
    val startOffset = firstDayOfMonth.dayOfWeek.value - 1
    val totalCells = startOffset + daysInMonth
    val rows = (totalCells + 6) / 7
    val today = LocalDate.now()
    var accumulatedDrag by remember(firstDayOfMonth) { mutableFloatStateOf(0f) }

    ElevatedCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(firstDayOfMonth) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            accumulatedDrag < -80f -> onSwipeMonth(1)
                            accumulatedDrag > 80f -> onSwipeMonth(-1)
                        }
                        accumulatedDrag = 0f
                    },
                    onDragCancel = { accumulatedDrag = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        accumulatedDrag += dragAmount
                    }
                )
            }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(monthTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "← Swipe month →",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 3-Dot Color Legend
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DotLegendItem(color = KairotaskColors.ElectricIndigo, label = "Time")
                DotLegendItem(color = KairotaskColors.EmeraldMint, label = "Birthdays")
                DotLegendItem(color = KairotaskColors.KairosAmber, label = "Context / Recur")
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
                    Text(
                        text = d,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            for (r in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until 7) {
                        val dayIndex = r * 7 + c - startOffset + 1
                        if (dayIndex !in 1..daysInMonth) {
                            Spacer(modifier = Modifier.weight(1f).height(46.dp))
                        } else {
                            val cellDate = firstDayOfMonth.withDayOfMonth(dayIndex)
                            val isSelected = cellDate == selectedDate
                            val isToday = cellDate == today
                            val dots = dotsByDate[cellDate]

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            isSelected -> KairotaskColors.ElectricIndigo
                                            isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .then(
                                        if (isToday && !isSelected) {
                                            Modifier.border(1.5.dp, KairotaskColors.KairosAmber, RoundedCornerShape(10.dp))
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable { onSelectDate(cellDate) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "$dayIndex",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(3.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    if (dots?.hasTimeReminder == true) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) Color.White else KairotaskColors.ElectricIndigo)
                                        )
                                    }
                                    if (dots?.hasBirthday == true) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(KairotaskColors.EmeraldMint)
                                        )
                                    }
                                    if (dots?.hasContextOrRecurring == true) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(KairotaskColors.KairosAmber)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DotLegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WeekStripCard(
    selectedDate: LocalDate,
    projectedByDate: Map<LocalDate, List<Task>>,
    birthdaysByDate: Map<LocalDate, List<Birthday>>,
    onSelectDate: (LocalDate) -> Unit
) {
    val monday = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (offset in 0..6) {
                val date = monday.plusDays(offset.toLong())
                val selected = date == selectedDate
                val count = (projectedByDate[date]?.size ?: 0) + (birthdaysByDate[date]?.size ?: 0)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) KairotaskColors.ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .clickable { onSelectDate(date) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = date.dayOfWeek.name.take(3),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${date.dayOfMonth}",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (count > 0) "$count" else "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) KairotaskColors.KairosAmber else KairotaskColors.EmeraldMint
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarTaskRow(task: Task) {
    ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (task.isPrivate) "🔒" else task.emoji, fontSize = 20.sp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (task.isPrivate) "Private Vault Task" else task.title,
                    style = MaterialTheme.typography.titleSmall
                )
                val sub = buildString {
                    task.triggerRule?.let { append(it.describeHumanReadable()) }
                    task.recurrence?.let {
                        if (isNotEmpty()) append(" • ")
                        append(it.mode.displayName)
                    }
                    if (isEmpty()) append("~${task.estimatedMinutes}m • ${task.priority.displayName}")
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            task.primaryTriggerGlyph?.let { Text(it, fontSize = 15.sp) }
        }
    }
}

@Composable
private fun CompletionHistoryRow(record: TaskCompletionRecord) {
    val timeFmt = remember(record.completedAtEpochMs) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(record.completedAtEpochMs))
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = KairotaskColors.EmeraldMint, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(record.taskTitle, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "$timeFmt • ${record.contextSummary.ifBlank { "Completed locally" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
