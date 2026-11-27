package com.kairotask.app.feature.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.engine.ChartBarPoint
import com.kairotask.app.core.engine.StatsTimeRange
import com.kairotask.app.core.ui.theme.KairotaskColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    onBack: () -> Unit,
    viewModel: StatsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val analytics = state.analytics
    val activeSeries = when (state.selectedRange) {
        StatsTimeRange.WEEK_7D -> analytics.weekSeries
        StatsTimeRange.MONTH_30D -> analytics.monthSeries
        StatsTimeRange.YEAR_12M -> analytics.yearSeries
    }
    val inspectedPoint = state.selectedBarIndex?.let { activeSeries.getOrNull(it) }
        ?: activeSeries.lastOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = KairotaskColors.KairosAmber
                        )
                        Text("Productivity & Streaks")
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Context-Fair Streak Hero Card
            item {
                ElevatedCard(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            StreakMetricTile(
                                label = "Current Streak",
                                value = "${analytics.currentStreakDays}d",
                                accent = KairotaskColors.KairosAmber,
                                icon = Icons.Rounded.LocalFireDepartment,
                                modifier = Modifier.weight(1f)
                            )
                            StreakMetricTile(
                                label = "Best Streak",
                                value = "${analytics.bestStreakDays}d",
                                accent = KairotaskColors.EmeraldMint,
                                icon = Icons.Rounded.EmojiEvents,
                                modifier = Modifier.weight(1f)
                            )
                            StreakMetricTile(
                                label = "All-Time Done",
                                value = "${analytics.totalCompleted}",
                                accent = KairotaskColors.SoftIndigo,
                                icon = Icons.Rounded.CheckCircle,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, KairotaskColors.EmeraldMint.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AcUnit,
                                    contentDescription = null,
                                    tint = KairotaskColors.EmeraldMint,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Context-Fair Streak Freeze active (${analytics.freezeDaysUsedInCurrentStreak} neutral day(s) preserved). Zero-task days & Vacation Mode never punish your streak.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 2. Interactive Canvas Completion Chart (7D / 30D / 12M)
            item {
                ElevatedCard(
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Completion Trend", style = MaterialTheme.typography.titleMedium)

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            StatsTimeRange.entries.forEachIndexed { idx, range ->
                                SegmentedButton(
                                    selected = state.selectedRange == range,
                                    onClick = { viewModel.selectRange(range) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, StatsTimeRange.entries.size)
                                ) {
                                    Text(range.label, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        // Tap-to-inspect readout banner
                        inspectedPoint?.let { pt ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = pt.detailLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = when {
                                            pt.count > 0 -> "${pt.count} task${if (pt.count == 1) "" else "s"} completed"
                                            pt.isFreezeDay -> "Streak Freeze day (0 due)"
                                            else -> "0 tasks completed"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (pt.count > 0) KairotaskColors.EmeraldMint else KairotaskColors.KairosAmber
                                    )
                                }
                            }
                        }

                        InteractiveCompletionCanvas(
                            points = activeSeries,
                            selectedIndex = state.selectedBarIndex ?: (activeSeries.lastIndex.takeIf { it >= 0 }),
                            onSelectBar = viewModel::selectBar
                        )

                        Text(
                            text = "Tap any bar to inspect daily or monthly completion totals.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Personal Insights Section
            item {
                Text("Personal Insights", style = MaterialTheme.typography.titleLarge)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val bestDay = analytics.mostProductiveDay
                    InsightCard(
                        icon = Icons.Rounded.CalendarToday,
                        iconTint = KairotaskColors.KairosAmber,
                        title = "Most Productive Day",
                        headline = bestDay?.dayOfWeekName ?: "—",
                        subtitle = if (bestDay != null) {
                            String.format(Locale.US, "avg. %.1f tasks (%d total)", bestDay.averageCompletions, bestDay.totalCompletions)
                        } else {
                            "Complete tasks to unlock"
                        },
                        modifier = Modifier.weight(1f)
                    )

                    val bestWeek = analytics.mostProductiveWeek
                    InsightCard(
                        icon = Icons.AutoMirrored.Rounded.TrendingUp,
                        iconTint = KairotaskColors.EmeraldMint,
                        title = "Best Week Record",
                        headline = if (bestWeek != null) "${bestWeek.completionCount} tasks" else "—",
                        subtitle = bestWeek?.weekRangeLabel ?: "No weekly record yet",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 3b. Built-In Focus Timer Accumulated Time Card
            item {
                val hours = analytics.totalFocusMinutes / 60
                val mins = analytics.totalFocusMinutes % 60
                val focusHeadline = when {
                    hours > 0 && mins > 0 -> "${hours}h ${mins}m"
                    hours > 0 -> "${hours}h"
                    else -> "${mins}m"
                }
                InsightCard(
                    icon = Icons.Rounded.Timer,
                    iconTint = KairotaskColors.ElectricIndigo,
                    title = "Total Focused Time",
                    headline = focusHeadline,
                    subtitle = if (analytics.focusedTaskCount > 0) {
                        "Logged across ${analytics.focusedTaskCount} task(s) via built-in Focus Timer"
                    } else {
                        "Start the Focus Timer from any task detail sheet to track deep work"
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 4. Most Productive Context / Place Breakdown
            item {
                ElevatedCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Place, contentDescription = null, tint = KairotaskColors.ElectricIndigo)
                            Text("Most Productive Context / Place", style = MaterialTheme.typography.titleMedium)
                        }

                        if (analytics.contextBreakdown.isEmpty()) {
                            Text(
                                "Complete context-aware tasks to see where you get the most done.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            analytics.contextBreakdown.forEachIndexed { idx, item ->
                                val barColor = when (idx) {
                                    0 -> KairotaskColors.ElectricIndigo
                                    1 -> KairotaskColors.KairosAmber
                                    2 -> KairotaskColors.EmeraldMint
                                    else -> KairotaskColors.SoftIndigo
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(item.contextLabel, style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            "${item.percentage}% (${item.count})",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (item.percentage / 100f).coerceIn(0.04f, 1f) },
                                        color = barColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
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
private fun StreakMetricTile(
    label: String,
    value: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current
    Surface(
        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
        color = surfaces.card,
        border = BorderStroke(com.kairotask.app.core.ui.theme.KairotaskDesignTokens.HairlineWidth, surfaces.cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = surfaces.mutedInk,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun InsightCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    headline: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current
    com.kairotask.app.core.ui.components.BentoCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = surfaces.mutedInk)
            Text(headline, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = surfaces.mutedInk)
        }
    }
}

@Composable
private fun InteractiveCompletionCanvas(
    points: List<ChartBarPoint>,
    selectedIndex: Int?,
    onSelectBar: (Int) -> Unit
) {
    val maxVal = (points.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val barDefaultTop = KairotaskColors.ElectricIndigo
    val barDefaultBottom = KairotaskColors.DeepSapphire.copy(alpha = 0.65f)
    val selectedColor = KairotaskColors.KairosAmber
    val trendLineColor = KairotaskColors.EmeraldMint
    val freezeColor = KairotaskColors.EmeraldMint.copy(alpha = 0.45f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.isNotEmpty() && size.width > 0) {
                            val slotWidth = size.width.toFloat() / points.size
                            val idx = (offset.x / slotWidth).toInt().coerceIn(0, points.lastIndex)
                            onSelectBar(idx)
                        }
                    }
                }
        ) {
            if (points.isEmpty()) return@Canvas
            val topPad = 14f
            val bottomPad = 12f
            val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
            val slotW = size.width / points.size
            val barW = (slotW * 0.62f).coerceIn(5f, 44f)

            // Subtle horizontal reference gridlines
            for (step in 0..3) {
                val y = topPad + (chartHeight * step / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }

            val trendPath = Path()
            val areaPath = Path()

            points.forEachIndexed { idx, pt ->
                val cx = idx * slotW + slotW / 2f
                val ratio = pt.count.toFloat() / maxVal.toFloat()
                val h = if (pt.count > 0) (chartHeight * ratio).coerceAtLeast(8f) else 0f
                val topY = topPad + (chartHeight - h)
                val baseY = topPad + chartHeight
                val isSelected = idx == selectedIndex

                if (pt.count > 0) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = if (isSelected) {
                                listOf(selectedColor, selectedColor.copy(alpha = 0.7f))
                            } else {
                                listOf(barDefaultTop, barDefaultBottom)
                            },
                            startY = topY,
                            endY = baseY
                        ),
                        topLeft = Offset(cx - barW / 2f, topY),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                } else if (pt.isFreezeDay) {
                    drawCircle(
                        color = if (isSelected) selectedColor else freezeColor,
                        radius = 5f,
                        center = Offset(cx, baseY - 6f)
                    )
                }

                val pointY = if (pt.count > 0) topY else baseY
                if (idx == 0) {
                    trendPath.moveTo(cx, pointY)
                    areaPath.moveTo(cx, baseY)
                    areaPath.lineTo(cx, pointY)
                } else {
                    trendPath.lineTo(cx, pointY)
                    areaPath.lineTo(cx, pointY)
                }
                if (idx == points.lastIndex) {
                    areaPath.lineTo(cx, baseY)
                    areaPath.close()
                }
            }

            // Soft area fill + trend line overlay
            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(trendLineColor.copy(alpha = 0.16f), Color.Transparent),
                    startY = topPad,
                    endY = topPad + chartHeight
                )
            )
            drawPath(
                path = trendPath,
                color = trendLineColor.copy(alpha = 0.7f),
                style = Stroke(width = 2.5f, cap = StrokeCap.Round)
            )
        }

        // Compact X-axis labels
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEachIndexed { idx, pt ->
                Text(
                    text = pt.label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (idx == selectedIndex) KairotaskColors.KairosAmber else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
