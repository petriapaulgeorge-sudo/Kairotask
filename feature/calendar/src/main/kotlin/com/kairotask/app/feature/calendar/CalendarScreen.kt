package com.kairotask.app.feature.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    viewModel: CalendarViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val monthTitle = remember(state.visibleMonth) {
        state.visibleMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    }
    val dayTasks = state.projectedTasksByDate[state.selectedDate].orEmpty()

    // Live current-time clock for the glowing "Now" spine indicator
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header with Trophy / Productivity Stats shortcut
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Calendar & Timeline", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenStats) {
                        Icon(
                            Icons.Rounded.EmojiEvents,
                            contentDescription = "Productivity & Streaks",
                            tint = KairotaskColors.KairosAmber
                        )
                    }
                    if (state.viewMode == CalendarViewMode.MONTH || state.viewMode == CalendarViewMode.WEEK) {
                        IconButton(onClick = { viewModel.shiftMonth(-1) }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous Month")
                        }
                        IconButton(onClick = { viewModel.shiftMonth(1) }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next Month")
                        }
                    }
                }
            }
        }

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
                // 1. Collapsible Top Tray: "Anytime Today"
                item {
                    AnytimeTodayTray(
                        tasks = state.anytimeTodayTasks,
                        completedTodayIds = state.completedTodayIds,
                        expanded = anytimeExpanded,
                        onToggleExpand = { anytimeExpanded = !anytimeExpanded },
                        onToggleComplete = viewModel::toggleTaskCompletedInline
                    )
                }

                // 2. Chronological Vertical Spine with Live Glowing "Now" Indicator + Interleaved Time & Context Blocks
                item {
                    Text(
                        text = "Timeline of My Day",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val slots = state.myDayTimelineSlots
                if (slots.isEmpty()) {
                    item {
                        NowGlowingIndicatorRow(nowLabel = nowLabel)
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Your chronological spine is clear. Attach a time or Smart Place trigger to see interleaved blocks here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    // Determine insertion index for the live "Now" glowing line
                    val nowInsertIdx = slots.indexOfFirst { it.sortMinuteOfDay >= nowMinuteOfDay }
                        .let { if (it == -1) slots.size else it }

                    slots.forEachIndexed { idx, slot ->
                        if (idx == nowInsertIdx) {
                            item(key = "live_now_indicator") {
                                NowGlowingIndicatorRow(nowLabel = nowLabel)
                            }
                        }
                        item(key = "slot_${idx}_${slot.sortMinuteOfDay}") {
                            when (slot) {
                                is TimelineSlotItem.ExactTimeBlock -> {
                                    TimelineSpineRow(
                                        timeLabel = slot.timeLabel,
                                        nodeColor = KairotaskColors.ElectricIndigo,
                                        isPast = slot.sortMinuteOfDay < nowMinuteOfDay
                                    ) {
                                        TimelineTaskCard(
                                            task = slot.task,
                                            isCheckedOff = slot.task.status == TaskStatus.COMPLETED || slot.task.id in state.completedTodayIds,
                                            onToggleComplete = { viewModel.toggleTaskCompletedInline(slot.task) }
                                        )
                                    }
                                }

                                is TimelineSlotItem.ContextGroupBlock -> {
                                    TimelineSpineRow(
                                        timeLabel = slot.timeLabel,
                                        nodeColor = KairotaskColors.KairosAmber,
                                        isPast = slot.sortMinuteOfDay < nowMinuteOfDay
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
                            NowGlowingIndicatorRow(nowLabel = nowLabel)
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
                        projectedByDate = state.projectedTasksByDate,
                        onSelectDate = viewModel::selectDate
                    )
                }
            }

            CalendarViewMode.WEEK -> {
                item {
                    WeekStripCard(
                        selectedDate = state.selectedDate,
                        projectedByDate = state.projectedTasksByDate,
                        onSelectDate = viewModel::selectDate
                    )
                }
            }

            CalendarViewMode.AGENDA -> {
                val upcomingDates = state.projectedTasksByDate.keys
                    .filter { !it.isBefore(LocalDate.now().minusDays(1)) }
                    .sorted()
                if (upcomingDates.isEmpty()) {
                    item {
                        Text(
                            "No scheduled tasks in this month range.",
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
                        items(state.projectedTasksByDate[date].orEmpty(), key = { "${date}_${it.id}" }) { task ->
                            CalendarTaskRow(task)
                        }
                    }
                }
            }
        }

        if (state.viewMode == CalendarViewMode.MONTH || state.viewMode == CalendarViewMode.WEEK) {
            item {
                Text(
                    text = "Scheduled & Projected • ${state.selectedDate.format(DateTimeFormatter.ofPattern("EEE, MMM d"))}",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (dayTasks.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No time-bound tasks on this date.",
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

        // Completion History section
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
        // Left timestamp axis
        Text(
            text = timeLabel,
            style = MaterialTheme.typography.labelMedium,
            color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .width(46.dp)
                .padding(top = 12.dp)
        )

        // Chronological vertical spine + glowing node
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

        // Right block content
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
    ElevatedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleComplete)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                if (isCheckedOff) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = "Toggle done",
                tint = if (isCheckedOff) KairotaskColors.EmeraldMint else MaterialTheme.colorScheme.primary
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
                Text(
                    text = "⏰ Scheduled Reminder • ~${task.estimatedMinutes}m",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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

@Composable
private fun MonthGridCard(
    monthTitle: String,
    firstDayOfMonth: LocalDate,
    daysInMonth: Int,
    selectedDate: LocalDate,
    projectedByDate: Map<LocalDate, List<Task>>,
    onSelectDate: (LocalDate) -> Unit
) {
    val startOffset = firstDayOfMonth.dayOfWeek.value - 1
    val totalCells = startOffset + daysInMonth
    val rows = (totalCells + 6) / 7
    val today = LocalDate.now()

    ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(monthTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                            Spacer(modifier = Modifier.weight(1f).height(42.dp))
                        } else {
                            val cellDate = firstDayOfMonth.withDayOfMonth(dayIndex)
                            val isSelected = cellDate == selectedDate
                            val isToday = cellDate == today
                            val hasTasks = !projectedByDate[cellDate].isNullOrEmpty()

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            isSelected -> KairotaskColors.ElectricIndigo
                                            isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable { onSelectDate(cellDate) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "$dayIndex",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                if (hasTasks) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) KairotaskColors.KairosAmber else KairotaskColors.EmeraldMint)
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

@Composable
private fun WeekStripCard(
    selectedDate: LocalDate,
    projectedByDate: Map<LocalDate, List<Task>>,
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
                val count = projectedByDate[date]?.size ?: 0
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
