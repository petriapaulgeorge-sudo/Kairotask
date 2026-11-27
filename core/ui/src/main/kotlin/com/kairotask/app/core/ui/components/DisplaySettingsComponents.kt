package com.kairotask.app.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.model.*
import com.kairotask.app.core.ui.theme.KairotaskColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Safely parses `#RRGGBB` task swatch hex strings into Compose [Color].
 */
fun parseTaskColorHex(hex: String, fallback: Color = KairotaskColors.ElectricIndigo): Color {
    return runCatching {
        val clean = hex.trim().removePrefix("#")
        when (clean.length) {
            6 -> Color(android.graphics.Color.parseColor("#FF$clean"))
            8 -> Color(android.graphics.Color.parseColor("#$clean"))
            else -> fallback
        }
    }.getOrDefault(fallback)
}

/**
 * Compact 8-swatch Material-harmonized Task Color Picker row.
 */
@Composable
fun TaskColorSwatchPicker(
    selectedHex: String,
    onSelectHex: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Accent Color",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(TaskColorPalette.SWATCHES, key = { it.hex }) { swatch ->
                val color = parseTaskColorHex(swatch.hex)
                val isSelected = selectedHex.equals(swatch.hex, ignoreCase = true)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.clickable { onSelectHex(swatch.hex) }
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(color)
                            .then(
                                if (isSelected) {
                                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = swatch.name,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = swatch.name,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = if (isSelected) color else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Display Settings Bottom Sheet shared across Tab 1 ("Here & Now") and Tab 2 ("Calendar & Timeline").
 * Offers 3-way Layout Switcher (List / Board / Calendar), Grouping (Context / Status), and Sorting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisplaySettingsBottomSheet(
    title: String = "Display & Layout",
    prefs: TabDisplayPreferences,
    onUpdatePrefs: (TabDisplayPreferences) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.BottomSheetShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ViewQuilt,
                        contentDescription = null,
                        tint = KairotaskColors.ElectricIndigo
                    )
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            // 1. 3-Way Layout Selector: List / Board / Calendar
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Layout", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DisplayLayoutMode.entries.forEach { mode ->
                        val selected = prefs.layout == mode
                        val icon = when (mode) {
                            DisplayLayoutMode.LIST -> Icons.Rounded.ViewAgenda
                            DisplayLayoutMode.BOARD -> Icons.Rounded.ViewKanban
                            DisplayLayoutMode.CALENDAR -> Icons.Rounded.CalendarMonth
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) KairotaskColors.ElectricIndigo else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onUpdatePrefs(prefs.copy(layout = mode)) }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = mode.displayName,
                                    tint = if (selected) KairotaskColors.ElectricIndigo else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = mode.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // 2. Grouping Selector: Context / Smart Place vs Status
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Group By", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TaskGroupingMode.entries.forEach { grouping ->
                        FilterChip(
                            selected = prefs.grouping == grouping,
                            onClick = { onUpdatePrefs(prefs.copy(grouping = grouping)) },
                            label = { Text(grouping.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = {
                                Icon(
                                    if (grouping == TaskGroupingMode.CONTEXT_PLACE) Icons.Rounded.Place else Icons.Rounded.ViewColumn,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 3. Sort Order Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sort By", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TaskSortMode.entries) { sort ->
                        FilterChip(
                            selected = prefs.sortBy == sort,
                            onClick = { onUpdatePrefs(prefs.copy(sortBy = sort)) },
                            label = { Text(sort.displayName) }
                        )
                    }
                }
            }
        }
    }
}

data class KanbanColumnSpec(
    val key: String,
    val title: String,
    val glyph: String,
    val accentColor: Color,
    val tasks: List<Task>
)

/**
 * Pure helper classifying tasks into Kanban columns for either
 * [TaskGroupingMode.CONTEXT_PLACE] (`@Home`, `@Car`, `@Work`, `@Market`, `No Context`)
 * or [TaskGroupingMode.STATUS] (`Inbox`, `Today`, `Completed`).
 */
fun buildKanbanColumns(
    tasks: List<Task>,
    places: List<SmartPlace>,
    grouping: TaskGroupingMode,
    sortBy: TaskSortMode,
    scoreLookup: Map<String, Int> = emptyMap(),
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault()
): List<KanbanColumnSpec> {
    val sortedTasks = sortTasksByMode(tasks, sortBy, scoreLookup)
    val placesById = places.associateBy { it.id }

    return when (grouping) {
        TaskGroupingMode.CONTEXT_PLACE -> {
            val active = sortedTasks.filter { it.status == TaskStatus.ACTIVE || it.status == TaskStatus.SNOOZED }
            val buckets = linkedMapOf(
                "HOME" to mutableListOf<Task>(),
                "CAR" to mutableListOf<Task>(),
                "WORK" to mutableListOf<Task>(),
                "MARKET" to mutableListOf<Task>(),
                "NONE" to mutableListOf<Task>()
            )
            for (task in active) {
                val key = resolveContextColumnKey(task, placesById)
                buckets.getOrPut(key) { mutableListOf() }.add(task)
            }
            listOf(
                KanbanColumnSpec("HOME", "@Home", "🏠", KairotaskColors.ElectricIndigo, buckets["HOME"].orEmpty()),
                KanbanColumnSpec("CAR", "@Car", "🚗", KairotaskColors.KairosAmber, buckets["CAR"].orEmpty()),
                KanbanColumnSpec("WORK", "@Work", "💼", KairotaskColors.SoftIndigo, buckets["WORK"].orEmpty()),
                KanbanColumnSpec("MARKET", "@Market", "🛒", KairotaskColors.EmeraldMint, buckets["MARKET"].orEmpty()),
                KanbanColumnSpec("NONE", "No Context", "📥", Color(0xFF64748B), buckets["NONE"].orEmpty())
            )
        }

        TaskGroupingMode.STATUS -> {
            val inbox = mutableListOf<Task>()
            val todayList = mutableListOf<Task>()
            val completed = mutableListOf<Task>()

            for (task in sortedTasks) {
                when {
                    task.status == TaskStatus.COMPLETED -> completed += task
                    task.status == TaskStatus.ARCHIVED -> Unit
                    task.schedulingMode == TaskSchedulingMode.PLANNED ||
                        task.schedulingMode == TaskSchedulingMode.ALL_DAY ||
                        (task.dueAtEpochMs != null &&
                            !Instant.ofEpochMilli(task.dueAtEpochMs!!).atZone(zoneId).toLocalDate().isAfter(today)) ->
                        todayList += task
                    else -> inbox += task
                }
            }
            listOf(
                KanbanColumnSpec("INBOX", "Inbox", "📥", Color(0xFF64748B), inbox),
                KanbanColumnSpec("TODAY", "Today", "⚡", KairotaskColors.ElectricIndigo, todayList),
                KanbanColumnSpec("COMPLETED", "Completed", "✅", KairotaskColors.EmeraldMint, completed)
            )
        }
    }
}

fun sortTasksByMode(
    tasks: List<Task>,
    sortBy: TaskSortMode,
    scoreLookup: Map<String, Int> = emptyMap()
): List<Task> = when (sortBy) {
    TaskSortMode.SMART_CONTEXT_SCORE -> tasks.sortedWith(
        compareByDescending<Task> { scoreLookup[it.id] ?: (it.priority.weight * 10) }
            .thenBy { it.dueAtEpochMs ?: Long.MAX_VALUE }
    )
    TaskSortMode.PRIORITY -> tasks.sortedWith(
        compareByDescending<Task> { it.priority.weight }
            .thenBy { it.dueAtEpochMs ?: Long.MAX_VALUE }
    )
    TaskSortMode.DEADLINE -> tasks.sortedWith(
        compareBy<Task> { it.dueAtEpochMs ?: Long.MAX_VALUE }
            .thenByDescending { it.priority.weight }
    )
    TaskSortMode.DURATION -> tasks.sortedWith(
        compareBy<Task> { it.estimatedMinutes }
            .thenByDescending { it.priority.weight }
    )
}

private fun resolveContextColumnKey(task: Task, placesById: Map<String, SmartPlace>): String {
    val conds = task.triggerRule?.allConditions().orEmpty()
    if (conds.any { it is TriggerCondition.CarEnter || it is TriggerCondition.CarExit || it is TriggerCondition.EnRouteCorridor }) {
        return "CAR"
    }
    val placeIds = conds.mapNotNull {
        when (it) {
            is TriggerCondition.LocationArrive -> it.placeId
            is TriggerCondition.LocationLeave -> it.placeId
            is TriggerCondition.LocationDwell -> it.placeId
            is TriggerCondition.LocationReturnAfterAbsence -> it.placeId
            else -> null
        }
    }
    for (pid in placeIds) {
        val p = placesById[pid]
        val nameLower = p?.name?.lowercase().orEmpty()
        return when {
            p?.category == PlaceCategory.HOME || nameLower.contains("home") -> "HOME"
            p?.category == PlaceCategory.WORK || nameLower.contains("work") || nameLower.contains("office") -> "WORK"
            p?.category == PlaceCategory.SUPERMARKET || nameLower.contains("market") || nameLower.contains("mart") -> "MARKET"
            else -> "NONE"
        }
    }
    return if (task.isWorkRelated) "WORK" else "NONE"
}

/**
 * Horizontal `LazyRow` Kanban Board with color-coded task cards, 1-tap check-off,
 * and smooth 1-tap transfer between columns.
 */
@Composable
fun KanbanBoardView(
    columns: List<KanbanColumnSpec>,
    onTaskClick: (Task) -> Unit,
    onToggleComplete: (Task) -> Unit,
    onMoveTaskToColumn: (Task, targetColumnKey: String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(columns, key = { it.key }) { col ->
            ElevatedCard(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .width(268.dp)
                    .heightIn(min = 240.dp, max = 520.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(col.glyph, fontSize = 15.sp)
                            Text(
                                text = col.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = col.accentColor
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = col.accentColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "${col.tasks.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = col.accentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (col.tasks.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "No tasks in ${col.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            items(col.tasks, key = { "${col.key}_${it.id}" }) { task ->
                                KanbanTaskCard(
                                    task = task,
                                    currentColumnKey = col.key,
                                    allColumns = columns,
                                    onClick = { onTaskClick(task) },
                                    onToggleComplete = { onToggleComplete(task) },
                                    onMoveToColumn = { targetKey -> onMoveTaskToColumn(task, targetKey) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KanbanTaskCard(
    task: Task,
    currentColumnKey: String,
    allColumns: List<KanbanColumnSpec>,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit,
    onMoveToColumn: (String) -> Unit
) {
    var moveMenuExpanded by remember { mutableStateOf(false) }
    val accent = parseTaskColorHex(task.colorHex)
    val isDone = task.status == TaskStatus.COMPLETED

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .heightIn(min = 68.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onToggleComplete,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = "Complete",
                            tint = if (isDone) KairotaskColors.EmeraldMint else accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = if (task.isPrivate) "🔒 Private Task" else "${task.emoji} ${task.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(
                            onClick = { moveMenuExpanded = true },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.DriveFileMove,
                                contentDescription = "Move column",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = moveMenuExpanded,
                            onDismissRequest = { moveMenuExpanded = false }
                        ) {
                            allColumns.filter { it.key != currentColumnKey }.forEach { target ->
                                DropdownMenuItem(
                                    text = { Text("Move to ${target.glyph} ${target.title}") },
                                    onClick = {
                                        moveMenuExpanded = false
                                        onMoveToColumn(target.key)
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = task.schedulingMode.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "~${task.estimatedMinutes}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (task.actualMinutesSpent > 0) {
                        Text(
                            text = "• ⏱ ${task.actualMinutesSpent}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = KairotaskColors.KairosAmber
                        )
                    }
                }
            }
        }
    }
}
