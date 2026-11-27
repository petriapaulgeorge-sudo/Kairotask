package com.kairotask.app.feature.calendar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.engine.TimelineGapCalculator
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.core.ui.components.BentoCard
import com.kairotask.app.core.ui.components.TactileSpringCheckbox
import com.kairotask.app.core.ui.components.parseTaskColorHex
import com.kairotask.app.core.ui.theme.KairotaskDesignTokens
import com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces
import com.kairotask.app.core.ui.theme.tabular
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/**
 * Interactive 7-Day Horizontal Strip pinned atop Tab 2 ("My Day"):
 * Compact day pills displaying short day name, tabular date number, and a thin circular
 * completion ring around each date.
 */
@Composable
internal fun Interactive7DayCompletionStrip(
    selectedDate: LocalDate,
    completionRatioByDate: Map<LocalDate, Float>,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaces = LocalKairotaskSurfaces.current
    val today = remember { LocalDate.now() }
    val weekStart = remember(selectedDate) {
        selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE") }

    BentoCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (offset in 0 until 7) {
                val date = weekStart.plusDays(offset.toLong())
                val isSelected = date == selectedDate
                val isToday = date == today
                val ratio = completionRatioByDate[date] ?: 0f
                val animatedSweep by animateFloatAsState(
                    targetValue = ratio.coerceIn(0f, 1f) * 360f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 280f),
                    label = "day_strip_ring_$offset"
                )
                val ringColor = when {
                    ratio >= 0.99f -> KairotaskDesignTokens.EmeraldCompletion
                    ratio > 0f -> KairotaskDesignTokens.SapphireIndigo
                    else -> Color.Transparent
                }

                Surface(
                    onClick = { onSelectDate(date) },
                    shape = KairotaskDesignTokens.TaskRowShape,
                    color = if (isSelected) {
                        KairotaskDesignTokens.tintedContainer(KairotaskDesignTokens.SapphireIndigo)
                    } else {
                        Color.Transparent
                    },
                    border = if (isSelected) {
                        BorderStroke(1.dp, KairotaskDesignTokens.SapphireIndigo.copy(alpha = 0.5f))
                    } else {
                        null
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 66.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = date.format(dayFmt).take(3),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) KairotaskDesignTokens.SapphireIndigo else surfaces.mutedInk
                        )

                        // Circular completion ring framing the tabular date number
                        Box(
                            modifier = Modifier.size(34.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokePx = 2.4.dp.toPx()
                                val inset = strokePx / 2f
                                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                                drawArc(
                                    color = surfaces.cardBorder,
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                                if (animatedSweep > 1f) {
                                    drawArc(
                                        color = ringColor,
                                        startAngle = -90f,
                                        sweepAngle = animatedSweep,
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = arcSize,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            Text(
                                text = "${date.dayOfMonth}",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    isSelected -> KairotaskDesignTokens.SapphireIndigo
                                    isToday -> KairotaskDesignTokens.KairosAmber
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Glowing Kairos Amber (`#F59E0B`) horizontal **Current Time Indicator** with a tabular pill
 * timestamp (`14:20`) cutting directly across the continuous 2.dp timeline rail.
 */
@Composable
internal fun StructuredNowIndicatorRow(
    nowLabel: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Aligned directly over the 44.dp emoji rail column
        Box(
            modifier = Modifier.width(52.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = KairotaskDesignTokens.PillShape,
                color = KairotaskDesignTokens.KairosAmber,
                modifier = Modifier.shadow(
                    elevation = 8.dp,
                    shape = KairotaskDesignTokens.PillShape,
                    ambientColor = KairotaskDesignTokens.KairosAmber,
                    spotColor = KairotaskDesignTokens.KairosAmber
                )
            ) {
                Text(
                    text = nowLabel,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = KairotaskDesignTokens.ObsidianCanvas,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .size(9.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = CircleShape,
                    ambientColor = KairotaskDesignTokens.KairosAmber,
                    spotColor = KairotaskDesignTokens.KairosAmber
                )
                .clip(CircleShape)
                .background(KairotaskDesignTokens.KairosAmber)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .height(2.5.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            KairotaskDesignTokens.KairosAmber,
                            KairotaskDesignTokens.KairosAmber.copy(alpha = 0.45f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/**
 * Structured-style continuous `2.dp` vertical rail node for a `PLANNED` task:
 * - Oversized `44.dp` rounded-square (`14.dp`) tinted emoji badge anchored on the `2.dp` rail
 * - Color-tinted card body (`14.dp`, `1.dp` hairline border) showing exact tabular time range
 *   (`09:00 – 09:45 • 45m`), title, and trailing [TactileSpringCheckbox].
 */
@Composable
internal fun StructuredPlannedTaskRow(
    task: Task,
    startMinute: Int,
    isCheckedOff: Boolean,
    isPast: Boolean,
    onToggleComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaces = LocalKairotaskSurfaces.current
    val accent = parseTaskColorHex(task.colorHex)
    val endMinute = (startMinute + task.estimatedMinutes).coerceAtMost(23 * 60 + 59)
    val timeRangeText = "${TimelineGapCalculator.formatClockMinute(startMinute)} – ${TimelineGapCalculator.formatClockMinute(endMinute)} • ${task.estimatedMinutes}m"
    val railColor = surfaces.cardBorder

    val titleColor by animateColorAsState(
        targetValue = if (isCheckedOff) surfaces.mutedInk else MaterialTheme.colorScheme.onSurface,
        label = "timeline_task_title_color"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Continuous 2.dp vertical rail with oversized 44.dp rounded-square tinted emoji node
        Box(
            modifier = Modifier
                .width(52.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            // Vertical 2.dp continuous rail spine behind node
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(railColor)
            )
            Surface(
                shape = KairotaskDesignTokens.EmojiTileShape,
                color = surfaces.card,
                border = BorderStroke(1.2.dp, accent.copy(alpha = if (isPast && !isCheckedOff) 0.4f else 0.72f)),
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(KairotaskDesignTokens.TimelineEmojiNodeSize)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(KairotaskDesignTokens.tintedContainer(accent)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (task.isPrivate) "🔒" else task.emoji,
                        fontSize = 20.sp
                    )
                }
            }
        }

        // Right-hand color-tinted card body
        Surface(
            onClick = onToggleComplete,
            shape = KairotaskDesignTokens.TaskRowShape,
            color = surfaces.card,
            border = BorderStroke(
                width = KairotaskDesignTokens.HairlineWidth,
                color = if (isCheckedOff) surfaces.cardBorder else accent.copy(alpha = 0.36f)
            ),
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(accent.copy(alpha = if (surfaces.isDark) 0.08f else 0.05f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = timeRangeText,
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                        Text(
                            text = if (task.isPrivate) "Private Scheduled Reminder" else task.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                textDecoration = if (isCheckedOff) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = titleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (task.actualMinutesSpent > 0 || task.checklist.isNotEmpty()) {
                            val parts = buildList {
                                if (task.actualMinutesSpent > 0) add("⏱ ${task.actualMinutesSpent}m focused")
                                if (!task.isPrivate && task.checklist.isNotEmpty()) {
                                    add("${task.checklist.count { it.isCompleted }}/${task.checklist.size} subtasks")
                                }
                            }
                            Text(
                                text = parts.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = surfaces.mutedInk
                            )
                        }
                    }

                    TactileSpringCheckbox(
                        checked = isCheckedOff,
                        accentColor = accent,
                        contentDescriptionText = stringResource(UiR.string.cd_complete_task),
                        onToggle = onToggleComplete
                    )
                }
            }
        }
    }
}

/**
 * Continuous `2.dp` vertical rail wrapper for Free-Time Gap cards & Context Group cards so the
 * timeline rail never breaks vertically across the entire day.
 */
@Composable
internal fun StructuredRailAttachmentRow(
    nodeGlyph: String? = null,
    nodeColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val surfaces = LocalKairotaskSurfaces.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(surfaces.cardBorder)
            )
            if (nodeGlyph != null) {
                Surface(
                    shape = KairotaskDesignTokens.EmojiTileShape,
                    color = surfaces.card,
                    border = BorderStroke(1.dp, nodeColor.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(KairotaskDesignTokens.TimelineEmojiNodeSize)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(KairotaskDesignTokens.tintedContainer(nodeColor)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(nodeGlyph, fontSize = 19.sp)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .padding(top = 18.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(nodeColor)
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 10.dp)
        ) {
            content()
        }
    }
}
