package com.kairotask.app.feature.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.engine.DashboardFilterChip
import com.kairotask.app.core.engine.PrioritizedTask
import com.kairotask.app.core.engine.TaskKindFilter
import com.kairotask.app.core.model.*
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.core.ui.components.*
import com.kairotask.app.core.ui.theme.KairotaskColors
import com.kairotask.app.core.ui.theme.KairotaskDesignTokens
import com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces
import com.kairotask.app.core.ui.theme.tabular
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Top Context Hero Bento Card (`20.dp` BentoCard, `1.dp` hairline border):
 * Live detected context with animated pulse dot + compact circular daily progress ring (`4/7`).
 */
@Composable
internal fun BentoContextHeroCard(
    currentPlaceLabel: String,
    isInCar: Boolean,
    wifiAnchored: Boolean,
    activeCount: Int,
    completedToday: Int,
    vacationModeEnabled: Boolean,
    layoutLabel: String,
    onToggleVacationMode: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBirthdays: () -> Unit,
    onOpenNewTask: () -> Unit
) {
    val surfaces = LocalKairotaskSurfaces.current
    val pulseColor = when {
        isInCar -> KairotaskDesignTokens.KairosAmber
        wifiAnchored -> KairotaskDesignTokens.EmeraldCompletion
        else -> KairotaskDesignTokens.SapphireIndigo
    }
    val totalToday = (completedToday + activeCount).coerceAtLeast(completedToday)

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KairotaskDesignTokens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(UiR.string.tab_here_now),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LivePulseDot(color = pulseColor, dotSize = 7.dp)
                        Text(
                            text = currentPlaceLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = surfaces.mutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Compact circular daily progress ring (tabular numerals e.g. 4/7)
                CircularDayProgressRing(
                    completed = completedToday,
                    total = totalToday,
                    ringSize = 52.dp,
                    strokeWidth = 4.5.dp,
                    activeColor = KairotaskDesignTokens.EmeraldCompletion,
                    trackColor = surfaces.cardBorder
                )
            }

            // Calm Bento utility actions bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BentoHeroPillButton(
                    icon = Icons.AutoMirrored.Rounded.ViewQuilt,
                    label = layoutLabel,
                    tint = KairotaskDesignTokens.SapphireIndigo,
                    contentDesc = stringResource(UiR.string.cd_display_layout),
                    onClick = onOpenDisplaySettings
                )
                BentoHeroPillButton(
                    icon = Icons.Rounded.Cake,
                    label = "Birthdays",
                    tint = KairotaskDesignTokens.EmeraldCompletion,
                    contentDesc = stringResource(UiR.string.cd_smart_birthdays),
                    onClick = onOpenBirthdays
                )
                BentoHeroPillButton(
                    icon = Icons.Rounded.EmojiEvents,
                    label = "Stats",
                    tint = KairotaskDesignTokens.KairosAmber,
                    contentDesc = stringResource(UiR.string.cd_productivity_stats),
                    onClick = onOpenStats
                )
                BentoHeroPillButton(
                    icon = Icons.Rounded.BeachAccess,
                    label = if (vacationModeEnabled) "Vacation ON" else "Vacation",
                    tint = if (vacationModeEnabled) KairotaskDesignTokens.KairosAmber else surfaces.mutedInk,
                    isSelected = vacationModeEnabled,
                    contentDesc = "Vacation Focus Mode",
                    onClick = onToggleVacationMode
                )
                BentoHeroPillButton(
                    icon = Icons.Rounded.EditNote,
                    label = "Editor",
                    tint = surfaces.mutedInk,
                    contentDesc = "Full Task Editor",
                    onClick = onOpenNewTask
                )
            }
        }
    }
}

@Composable
private fun BentoHeroPillButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    contentDesc: String,
    isSelected: Boolean = false,
    onClick: () -> Unit
) {
    val surfaces = LocalKairotaskSurfaces.current
    Surface(
        onClick = onClick,
        shape = KairotaskDesignTokens.TaskRowShape,
        color = if (isSelected) KairotaskDesignTokens.tintedContainer(tint) else surfaces.elevatedRow,
        border = BorderStroke(
            width = KairotaskDesignTokens.HairlineWidth,
            color = if (isSelected) tint.copy(alpha = 0.5f) else surfaces.cardBorder
        ),
        modifier = Modifier.heightIn(min = 38.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Dynamic 2-Column Bento Row rendered whenever a [ParkingPin] is active OR a time-scheduled task
 * starts within the next 2 hours.
 * - Left Card: Live Parking Timer / "Walk to Car" 1-tap action OR Next Scheduled Event countdown (`tnum`).
 * - Right Card: Quick Energy/Time Filter Bento (`< 15 min`, `Low Energy`, `To-Do`, `Reminders`).
 */
@Composable
internal fun ContextualQuickGlanceBentoRow(
    parkingPin: ParkingPin?,
    nextScheduledTask: Task?,
    selectedFilter: DashboardFilterChip,
    selectedKindFilter: TaskKindFilter,
    onOpenWalkToCar: () -> Unit,
    onOpenTask: (Task) -> Unit,
    onSelectFilter: (DashboardFilterChip) -> Unit,
    onSelectKindFilter: (TaskKindFilter) -> Unit
) {
    val surfaces = LocalKairotaskSurfaces.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(parkingPin?.id, nextScheduledTask?.id) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(KairotaskDesignTokens.BentoGridGap)
    ) {
        // Left Bento Card: Live Parking Timer OR Next Scheduled Event Countdown
        if (parkingPin != null) {
            val elapsedMin = ((nowMs - parkingPin.parkedAtEpochMs) / 60_000L).coerceAtLeast(0L)
            val meterRemainingMin = parkingPin.meterExpiresAtEpochMs?.let { (it - nowMs) / 60_000L }
            val timerAccent = when {
                meterRemainingMin != null && meterRemainingMin <= 10 -> KairotaskDesignTokens.CoralAlert
                else -> KairotaskDesignTokens.KairosAmber
            }
            val timerHeadline = when {
                meterRemainingMin != null && meterRemainingMin > 0 -> "${meterRemainingMin}m left"
                meterRemainingMin != null -> "Meter expired"
                elapsedMin >= 60 -> "${elapsedMin / 60}h ${elapsedMin % 60}m"
                else -> "${elapsedMin}m parked"
            }

            BentoCard(
                onClick = onOpenWalkToCar,
                borderColor = timerAccent.copy(alpha = 0.45f),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = KairotaskDesignTokens.tintedContainer(timerAccent),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.LocalParking,
                                    contentDescription = null,
                                    tint = timerAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = parkingPin.carName.ifBlank { "Parked Car" },
                            style = MaterialTheme.typography.labelMedium,
                            color = surfaces.mutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = timerHeadline,
                            style = MaterialTheme.typography.titleLarge.tabular(),
                            fontWeight = FontWeight.Bold,
                            color = timerAccent
                        )
                        Surface(
                            shape = KairotaskDesignTokens.PillShape,
                            color = KairotaskDesignTokens.tintedContainer(KairotaskDesignTokens.SapphireIndigo)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    androidx.compose.material.icons.Icons.AutoMirrored.Rounded.DirectionsWalk,
                                    contentDescription = null,
                                    tint = KairotaskDesignTokens.SapphireIndigo,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(UiR.string.widget_walk_to_car),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = KairotaskDesignTokens.SapphireIndigo
                                )
                            }
                        }
                    }
                }
            }
        } else if (nextScheduledTask != null) {
            val dueMs = nextScheduledTask.dueAtEpochMs ?: nowMs
            val diffMin = ((dueMs - nowMs) / 60_000L)
            val countdownLabel = when {
                diffMin <= 0 -> "Starting now"
                diffMin >= 60 -> "in ${diffMin / 60}h ${diffMin % 60}m"
                else -> "in ${diffMin}m"
            }
            val clockLabel = remember(dueMs) {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(dueMs))
            }
            val accent = parseTaskColorHex(nextScheduledTask.colorHex)

            BentoCard(
                onClick = { onOpenTask(nextScheduledTask) },
                borderColor = accent.copy(alpha = 0.42f),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = KairotaskDesignTokens.tintedContainer(accent),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (nextScheduledTask.isPrivate) "🔒" else nextScheduledTask.emoji,
                                    fontSize = 15.sp
                                )
                            }
                        }
                        Text(
                            text = "Up Next • $clockLabel",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = surfaces.mutedInk
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = countdownLabel,
                            style = MaterialTheme.typography.titleLarge.tabular(),
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                        Text(
                            text = if (nextScheduledTask.isPrivate) "Private Task" else nextScheduledTask.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Right Bento Card: Quick Energy / Time Filter Bento (2x2 clean pill grid)
        BentoCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Quick Filter",
                    style = MaterialTheme.typography.labelMedium,
                    color = surfaces.mutedInk
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickFilterBentoTile(
                        label = "< 15m",
                        selected = selectedFilter == DashboardFilterChip.UNDER_15_MIN,
                        accent = KairotaskDesignTokens.EmeraldCompletion,
                        onClick = {
                            onSelectFilter(
                                if (selectedFilter == DashboardFilterChip.UNDER_15_MIN) {
                                    DashboardFilterChip.ALL
                                } else {
                                    DashboardFilterChip.UNDER_15_MIN
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickFilterBentoTile(
                        label = "Low Energy",
                        selected = selectedFilter == DashboardFilterChip.LOW_ENERGY,
                        accent = KairotaskDesignTokens.KairosAmber,
                        onClick = {
                            onSelectFilter(
                                if (selectedFilter == DashboardFilterChip.LOW_ENERGY) {
                                    DashboardFilterChip.ALL
                                } else {
                                    DashboardFilterChip.LOW_ENERGY
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickFilterBentoTile(
                        label = "To-Do",
                        selected = selectedKindFilter == TaskKindFilter.TODO_ONLY,
                        accent = KairotaskDesignTokens.SoftIndigo,
                        onClick = {
                            onSelectKindFilter(
                                if (selectedKindFilter == TaskKindFilter.TODO_ONLY) {
                                    TaskKindFilter.ALL
                                } else {
                                    TaskKindFilter.TODO_ONLY
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickFilterBentoTile(
                        label = "Reminders",
                        selected = selectedKindFilter == TaskKindFilter.REMINDERS_ONLY,
                        accent = KairotaskDesignTokens.SapphireIndigo,
                        onClick = {
                            onSelectKindFilter(
                                if (selectedKindFilter == TaskKindFilter.REMINDERS_ONLY) {
                                    TaskKindFilter.ALL
                                } else {
                                    TaskKindFilter.REMINDERS_ONLY
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickFilterBentoTile(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaces = LocalKairotaskSurfaces.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) KairotaskDesignTokens.tintedContainer(accent) else surfaces.elevatedRow,
        border = BorderStroke(
            width = KairotaskDesignTokens.HairlineWidth,
            color = if (selected) accent.copy(alpha = 0.6f) else surfaces.cardBorder
        ),
        modifier = modifier.heightIn(min = 36.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.tabular(),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Tactile Task Card wrapped in an RTL-safe bidirectional [SwipeToDismissBox]:
 * - **Start → End:** Emerald (`#10B981`) reveal with animated checkmark icon → completes task.
 * - **End → Start:** Kairos Amber (`#F59E0B`) reveal with clock/context icon → opens Quick Context Snooze Sheet.
 *
 * Inside the `14.dp` hairline Bento row:
 * - Leading `42.dp` rounded-square (`14.dp`) container tinted with `task.colorHex` at 14% alpha displaying Emoji.
 * - Center column: crisp title (max 2 lines + ellipsis, animated strikethrough) + single clean metadata row
 *   showing context badge (`@Market`, `@Car`), subtle subtask progress bar (`3/5` in `tnum`), and `🔒` if private.
 * - Trailing edge: custom `26.dp` [TactileSpringCheckbox] inside a `48.dp` accessible touch target.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TactileSwipeableTaskCard(
    prioritized: PrioritizedTask,
    onComplete: () -> Unit,
    onOpenContextSnooze: () -> Unit,
    onOpenDetail: () -> Unit,
    onMakeReminderClick: () -> Unit,
    onActionLinkClick: (TaskActionLink) -> Unit,
    onDecayReschedule: () -> Unit,
    onDecayChangeContext: () -> Unit,
    onDecayArchive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val task = prioritized.task
    val haptic = LocalHapticFeedback.current
    val surfaces = LocalKairotaskSurfaces.current
    val taskAccent = parseTaskColorHex(task.colorHex)

    var locallyCompleted by remember(task.id, task.status) {
        mutableStateOf(task.status == TaskStatus.COMPLETED)
    }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    locallyCompleted = true
                    onComplete()
                    false // Keep card stable while DB flow removes/updates cleanly with animateItem()
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenContextSnooze()
                    false // Snap back cleanly after opening Quick Context Snooze sheet
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier.fillMaxWidth(),
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val bgColor by animateColorAsState(
                targetValue = when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> KairotaskDesignTokens.EmeraldCompletion
                    SwipeToDismissBoxValue.EndToStart -> KairotaskDesignTokens.KairosAmber
                    SwipeToDismissBoxValue.Settled -> Color.Transparent
                },
                label = "swipe_bg_color"
            )
            val iconScale by animateFloatAsState(
                targetValue = if (dismissState.targetValue == SwipeToDismissBoxValue.Settled) 0.85f else 1.15f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                label = "swipe_icon_scale"
            )
            val alignment = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
                SwipeToDismissBoxValue.Settled -> Alignment.Center
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(KairotaskDesignTokens.TaskRowShape)
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = alignment
            ) {
                when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = stringResource(UiR.string.cd_complete_task),
                                tint = Color.White,
                                modifier = Modifier
                                    .size(24.dp)
                                    .scale(iconScale)
                            )
                            Text(
                                text = stringResource(UiR.string.action_complete),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Snooze",
                                style = MaterialTheme.typography.labelLarge,
                                color = KairotaskDesignTokens.ObsidianCanvas,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                Icons.Rounded.Schedule,
                                contentDescription = "Context Snooze",
                                tint = KairotaskDesignTokens.ObsidianCanvas,
                                modifier = Modifier
                                    .size(24.dp)
                                    .scale(iconScale)
                            )
                        }
                    }
                    SwipeToDismissBoxValue.Settled -> Unit
                }
            }
        }
    ) {
        Surface(
            onClick = onOpenDetail,
            shape = KairotaskDesignTokens.TaskRowShape,
            color = surfaces.card,
            border = BorderStroke(KairotaskDesignTokens.HairlineWidth, surfaces.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Leading 42.dp rounded-square (14.dp) tinted Emoji tile (task.colorHex @ 14% alpha)
                    Surface(
                        shape = KairotaskDesignTokens.EmojiTileShape,
                        color = KairotaskDesignTokens.tintedContainer(taskAccent),
                        border = BorderStroke(1.dp, taskAccent.copy(alpha = 0.24f)),
                        modifier = Modifier.size(KairotaskDesignTokens.EmojiTileSize)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (task.isPrivate) "🔒" else task.emoji,
                                fontSize = 20.sp
                            )
                        }
                    }

                    // Center Column: Crisp task title + single clean metadata row
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val titleColor by animateColorAsState(
                            targetValue = if (locallyCompleted) surfaces.mutedInk else MaterialTheme.colorScheme.onSurface,
                            label = "task_title_color"
                        )
                        Text(
                            text = if (task.isPrivate) "Private Task • Tap to Verify" else task.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                textDecoration = if (locallyCompleted) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = titleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Single clean metadata row: Context badge, duration, subtask bar, 🔒 badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val primaryBadge = prioritized.contextBadges.firstOrNull()
                                ?: if (task.isTodo) "To-Do" else "${task.primaryTriggerGlyph ?: "⏰"} Reminder"
                            val badgeAccent = if (task.isTodo) surfaces.mutedInk else taskAccent

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (task.isTodo) surfaces.elevatedRow else KairotaskDesignTokens.tintedContainer(badgeAccent)
                            ) {
                                Text(
                                    text = primaryBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (task.isTodo) surfaces.mutedInk else badgeAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }

                            Text(
                                text = "${task.estimatedMinutes}m",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = surfaces.mutedInk
                            )

                            if (!task.isPrivate && task.checklist.isNotEmpty()) {
                                val doneCount = task.checklist.count { it.isCompleted }
                                val totalCount = task.checklist.size
                                val frac = (doneCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = if (doneCount == totalCount) KairotaskDesignTokens.EmeraldCompletion else taskAccent,
                                    trackColor = surfaces.cardBorder,
                                    modifier = Modifier
                                        .width(38.dp)
                                        .height(4.dp)
                                        .clip(KairotaskDesignTokens.PillShape)
                                )
                                Text(
                                    text = "$doneCount/$totalCount",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = surfaces.mutedInk
                                )
                            }

                            if (task.isPrivate) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = KairotaskDesignTokens.tintedContainer(KairotaskDesignTokens.KairosAmber)
                                ) {
                                    Text(
                                        text = "🔒",
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            } else if (task.attachments.isNotEmpty()) {
                                Text(
                                    text = "📎${task.attachments.size}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = surfaces.mutedInk
                                )
                            }
                        }
                    }

                    // Trailing Edge: Custom 26.dp tactile rounded-square spring checkbox (48.dp touch target)
                    TactileSpringCheckbox(
                        checked = locallyCompleted,
                        accentColor = taskAccent,
                        contentDescriptionText = stringResource(UiR.string.cd_complete_task),
                        onToggle = {
                            locallyCompleted = !locallyCompleted
                            if (locallyCompleted) {
                                onComplete()
                            }
                        }
                    )
                }

                // Compact optional 1-tap Action Link or Promote Reminder CTA (only when relevant)
                val hasActionLink = !task.isPrivate && task.actionLink != null && task.actionLink!!.type != ActionLinkType.NONE
                if (hasActionLink || task.needsDecayPrompt) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasActionLink) {
                            val link = task.actionLink!!
                            Surface(
                                onClick = { onActionLinkClick(link) },
                                shape = KairotaskDesignTokens.PillShape,
                                color = KairotaskDesignTokens.tintedContainer(KairotaskDesignTokens.SapphireIndigo)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        if (link.type == ActionLinkType.DIAL_CONTACT) Icons.Rounded.Call else Icons.Rounded.Navigation,
                                        contentDescription = null,
                                        tint = KairotaskDesignTokens.SapphireIndigo,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = link.label.ifBlank { link.targetValue },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = KairotaskDesignTokens.SapphireIndigo
                                    )
                                }
                            }
                        }

                        if (task.isTodo && !hasActionLink && !task.needsDecayPrompt) {
                            TextButton(
                                onClick = onMakeReminderClick,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("+ Trigger", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Smart Task Decay Prompt (ignoredCount >= 3)
                if (task.needsDecayPrompt) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = KairotaskDesignTokens.tintedContainer(KairotaskDesignTokens.KairosAmber),
                        border = BorderStroke(1.dp, KairotaskDesignTokens.KairosAmber.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Dismissed ${task.ignoredCount}×",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = KairotaskDesignTokens.KairosAmber
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = onDecayReschedule, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("Tomorrow", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = onDecayChangeContext, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("Edit", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = onDecayArchive, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("Archive", style = MaterialTheme.typography.labelSmall)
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
 * 1-tap Quick Context Snooze Bottom Sheet triggered on End → Start swipe:
 * +1 Hour, Tonight 20:00, Tomorrow Morning, When I enter Car, When I arrive Home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickContextSnoozeSheet(
    task: Task,
    onSnooze1Hour: () -> Unit,
    onSnoozeTonight: () -> Unit,
    onSnoozeTomorrowMorning: () -> Unit,
    onSnoozeUntilCar: () -> Unit,
    onSnoozeUntilHome: () -> Unit,
    onDismiss: () -> Unit
) {
    val surfaces = LocalKairotaskSurfaces.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = KairotaskDesignTokens.BottomSheetShape,
        containerColor = surfaces.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = KairotaskDesignTokens.EmojiTileShape,
                    color = KairotaskDesignTokens.tintedContainer(KairotaskDesignTokens.KairosAmber),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = KairotaskDesignTokens.KairosAmber
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Context Snooze",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (task.isPrivate) "🔒 Private Task" else "${task.emoji} ${task.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = surfaces.mutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            SnoozeOptionRow(
                icon = Icons.Rounded.AccessTime,
                accent = KairotaskDesignTokens.SapphireIndigo,
                title = "+1 Hour",
                subtitle = "Nudge again in 60 minutes",
                onClick = onSnooze1Hour
            )
            SnoozeOptionRow(
                icon = Icons.Rounded.NightsStay,
                accent = KairotaskDesignTokens.SoftIndigo,
                title = "Tonight 20:00",
                subtitle = "Calm evening reminder",
                onClick = onSnoozeTonight
            )
            SnoozeOptionRow(
                icon = Icons.Rounded.WbTwilight,
                accent = KairotaskDesignTokens.KairosAmber,
                title = "Tomorrow Morning",
                subtitle = "08:30 next morning",
                onClick = onSnoozeTomorrowMorning
            )
            SnoozeOptionRow(
                icon = Icons.Rounded.DirectionsCar,
                accent = KairotaskDesignTokens.KairosAmber,
                title = "When I enter Car",
                subtitle = "Triggers on Car Bluetooth head-unit connect",
                onClick = onSnoozeUntilCar
            )
            SnoozeOptionRow(
                icon = Icons.Rounded.Home,
                accent = KairotaskDesignTokens.EmeraldCompletion,
                title = "When I arrive Home",
                subtitle = "Triggers via Smart Place geofence & Wi-Fi",
                onClick = onSnoozeUntilHome
            )
        }
    }
}

@Composable
private fun SnoozeOptionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val surfaces = LocalKairotaskSurfaces.current
    Surface(
        onClick = onClick,
        shape = KairotaskDesignTokens.TaskRowShape,
        color = surfaces.elevatedRow,
        border = BorderStroke(KairotaskDesignTokens.HairlineWidth, surfaces.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = KairotaskDesignTokens.tintedContainer(accent),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.tabular(), fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall.tabular(), color = surfaces.mutedInk)
            }
        }
    }
}
