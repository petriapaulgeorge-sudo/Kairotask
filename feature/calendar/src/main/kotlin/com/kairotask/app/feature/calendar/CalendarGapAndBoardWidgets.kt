package com.kairotask.app.feature.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.engine.FreeTimeGap
import com.kairotask.app.core.engine.TimelineGapCalculator
import com.kairotask.app.core.model.MultilingualEmojiSuggester
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.model.TaskSchedulingMode
import com.kairotask.app.core.ui.components.LiveEmojiSuggestionBar
import com.kairotask.app.core.ui.components.TaskColorSwatchPicker
import com.kairotask.app.core.ui.theme.KairotaskColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Interactive dashed/outlined Free-Time Gap card rendered along the "My Day" timeline spine.
 * Shows exact free duration (`"3h 15min free • + Create a task"`) plus an expandable
 * **"Fit from Inbox"** pill recommending duration- & context-matched Inbox tasks for 1-tap slotting.
 */
@Composable
internal fun FreeTimeGapTimelineCard(
    gap: FreeTimeGap,
    onCreateInGap: (FreeTimeGap) -> Unit,
    onSlotInboxTask: (Task, FreeTimeGap) -> Unit
) {
    var showInboxSuggestions by remember { mutableStateOf(false) }
    val outlineColor = KairotaskColors.EmeraldMint.copy(alpha = 0.58f)
    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current

    Box(modifier = Modifier.fillMaxWidth()) {
        // Clean 14.dp dashed border outline
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRoundRect(
                color = outlineColor,
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(
                    width = 1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onCreateInGap(gap) },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = gap.formattedDuration,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = KairotaskColors.EmeraldMint
                    )
                    Text(
                        text = "${gap.startTimeLabel} – ${gap.endTimeLabel}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = surfaces.mutedInk
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { onCreateInGap(gap) },
                        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.PillShape,
                        color = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.EmeraldMint)
                    ) {
                        Text(
                            text = "+ Schedule",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = KairotaskColors.EmeraldMint,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    if (gap.suggestedInboxTasks.isNotEmpty()) {
                        Surface(
                            onClick = { showInboxSuggestions = !showInboxSuggestions },
                            shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.PillShape,
                            color = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.ElectricIndigo),
                            border = BorderStroke(1.dp, KairotaskColors.ElectricIndigo.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = KairotaskColors.ElectricIndigo,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Fit from Inbox (${gap.suggestedInboxTasks.size})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = KairotaskColors.ElectricIndigo,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showInboxSuggestions && gap.suggestedInboxTasks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "1-tap slot matching Inbox tasks into ${gap.startTimeLabel}:",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = surfaces.mutedInk
                    )
                    gap.suggestedInboxTasks.forEach { candidate ->
                        Surface(
                            onClick = { onSlotInboxTask(candidate, gap) },
                            shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                            color = surfaces.card,
                            border = BorderStroke(1.dp, surfaces.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(if (candidate.isPrivate) "🔒" else candidate.emoji, fontSize = 16.sp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (candidate.isPrivate) "Private Vault Task" else candidate.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "~${candidate.estimatedMinutes}m • fits ${gap.formattedDuration}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = surfaces.mutedInk
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.EmeraldMint)
                                ) {
                                    Text(
                                        text = "Slot +",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = KairotaskColors.EmeraldMint,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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

/**
 * Streamlined 3-mode Task Creator pre-filled from a Free-Time Gap (`Planned` / `All-day` / `Inbox`),
 * complete with start/end time display, duration chips, 8-swatch color picker, and live emoji suggester.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GapTaskCreatorSheet(
    date: LocalDate,
    gap: FreeTimeGap,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        emoji: String,
        isEmojiLocked: Boolean,
        startMinute: Int,
        durationMinutes: Int,
        mode: TaskSchedulingMode,
        colorHex: String
    ) -> Unit
) {
    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current
    var title by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf(Task.DEFAULT_EMOJI) }
    var isEmojiLocked by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(TaskSchedulingMode.PLANNED) }
    var startMinute by remember { mutableIntStateOf(gap.startMinute) }
    var duration by remember { mutableIntStateOf(gap.durationMinutes.coerceIn(15, 60)) }
    var colorHex by remember { mutableStateOf(Task.DEFAULT_COLOR_HEX) }

    val activeLocaleTag = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]?.toLanguageTag()
    val emojiResult = remember(title, activeLocaleTag) {
        MultilingualEmojiSuggester.suggest(title, preferredLanguageTag = activeLocaleTag)
    }
    LaunchedEffect(emojiResult.primaryEmoji, isEmojiLocked) {
        if (!isEmojiLocked && title.isNotBlank()) {
            emoji = emojiResult.primaryEmoji
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.BottomSheetShape,
        containerColor = surfaces.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Schedule on ${date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            // 3-Mode Top Pill Switcher: Inbox / All-day / Planned
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    TaskSchedulingMode.INBOX,
                    TaskSchedulingMode.ALL_DAY,
                    TaskSchedulingMode.PLANNED
                )
                modes.forEachIndexed { idx, m ->
                    SegmentedButton(
                        selected = mode == m,
                        onClick = { mode = m },
                        shape = SegmentedButtonDefaults.itemShape(idx, modes.size)
                    ) {
                        Text(m.displayName)
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Task title") },
                leadingIcon = { Text(emoji, fontSize = 20.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LiveEmojiSuggestionBar(
                selectedEmoji = emoji,
                isUserLocked = isEmojiLocked,
                suggestions = emojiResult.candidates,
                onSelectAndLockEmoji = { chosen ->
                    emoji = chosen
                    isEmojiLocked = true
                },
                onUnlockAutoSuggest = {
                    isEmojiLocked = false
                    emoji = emojiResult.primaryEmoji
                }
            )

            if (mode == TaskSchedulingMode.PLANNED) {
                val endMin = (startMinute + duration).coerceAtMost(23 * 60 + 55)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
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
                            Text(
                                text = "⏰ ${TimelineGapCalculator.formatClockMinute(startMinute)} → ${TimelineGapCalculator.formatClockMinute(endMin)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(
                                    onClick = { startMinute = (startMinute - 15).coerceAtLeast(0) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("-15m") }
                                OutlinedButton(
                                    onClick = { startMinute = (startMinute + 15).coerceAtMost(23 * 60 + 45) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("+15m") }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val presets = listOf(15, 25, 30, 45, 60, gap.durationMinutes.coerceAtMost(180))
                                .distinct()
                                .filter { it >= 10 }
                            items(presets) { mins ->
                                FilterChip(
                                    selected = duration == mins,
                                    onClick = { duration = mins },
                                    label = { Text("${mins}m") }
                                )
                            }
                        }
                    }
                }
            }

            TaskColorSwatchPicker(
                selectedHex = colorHex,
                onSelectHex = { colorHex = it }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        onSave(title, emoji, isEmojiLocked, startMinute, duration, mode, colorHex)
                    },
                    enabled = title.isNotBlank()
                ) {
                    Text("Save Task")
                }
            }
        }
    }
}
