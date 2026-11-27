package com.kairotask.app.feature.calendar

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.model.TaskCompletionRecord
import com.kairotask.app.core.ui.theme.KairotaskColors
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale

@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val monthTitle = remember(state.visibleMonth) {
        state.visibleMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    }
    val dayTasks = state.projectedTasksByDate[state.selectedDate].orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Calendar & Timeline", style = MaterialTheme.typography.headlineMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { viewModel.shiftMonth(-1) }) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous Month")
                    }
                    IconButton(onClick = { viewModel.shiftMonth(1) }) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Next Month")
                    }
                }
            }
        }

        // View mode switcher: Month / Week / Agenda
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                CalendarViewMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = state.viewMode == mode,
                        onClick = { viewModel.setViewMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(idx, CalendarViewMode.entries.size)
                    ) {
                        Text(mode.label)
                    }
                }
            }
        }

        when (state.viewMode) {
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

        if (state.viewMode != CalendarViewMode.AGENDA) {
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

        // Context-Only Recurring Tasks section
        if (state.contextOnlyTasks.isNotEmpty()) {
            item {
                Text("Always-Watching Context Tasks", style = MaterialTheme.typography.titleMedium)
            }
            items(state.contextOnlyTasks, key = { "ctx_${it.id}" }) { task ->
                CalendarTaskRow(task)
            }
        }

        // Completion History section
        item {
            Text("Completion History", style = MaterialTheme.typography.titleMedium)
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
            items(state.completions.take(15), key = { it.id }) { rec ->
                CompletionHistoryRow(rec)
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
    val startOffset = firstDayOfMonth.dayOfWeek.value - 1 // Mon=0 .. Sun=6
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
            Icon(
                if (task.triggerRule != null) Icons.Rounded.AutoAwesome else Icons.Rounded.Event,
                contentDescription = null,
                tint = KairotaskColors.KairosAmber
            )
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
