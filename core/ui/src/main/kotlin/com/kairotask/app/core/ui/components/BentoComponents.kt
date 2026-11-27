package com.kairotask.app.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.ui.theme.KairotaskDesignTokens
import com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces
import com.kairotask.app.core.ui.theme.tabular
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tactile Bento card container adhering strictly to 20.dp outer corners and 1.dp hairline borders
 * across Light, Obsidian Dark, and AMOLED Pitch Black modes.
 */
@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = KairotaskDesignTokens.BentoCardShape,
    containerColor: Color? = null,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaces = LocalKairotaskSurfaces.current
    val resolvedBg = containerColor ?: surfaces.card
    val resolvedBorder = borderColor ?: surfaces.cardBorder

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = shape,
            color = resolvedBg,
            border = BorderStroke(KairotaskDesignTokens.HairlineWidth, resolvedBorder),
            modifier = modifier
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            shape = shape,
            color = resolvedBg,
            border = BorderStroke(KairotaskDesignTokens.HairlineWidth, resolvedBorder),
            modifier = modifier
        ) {
            Column(content = content)
        }
    }
}

/**
 * Custom 26.dp tactile rounded-square checkbox enclosed in an accessible 48.dp touch target.
 *
 * Animates fill, bounce, and Canvas checkmark stroke draw using
 * `spring(dampingRatio = 0.55f, stiffness = 420f)` paired with `HapticFeedbackType.LongPress`.
 */
@Composable
fun TactileSpringCheckbox(
    checked: Boolean,
    accentColor: Color,
    contentDescriptionText: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val springSpec = remember {
        spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
    }

    val checkProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = springSpec,
        label = "checkbox_stroke_progress"
    )
    val scale by animateFloatAsState(
        targetValue = if (checked) 1.08f else 1f,
        animationSpec = springSpec,
        label = "checkbox_scale"
    )
    val fillColor by animateColorAsState(
        targetValue = if (checked) accentColor else accentColor.copy(alpha = 0.10f),
        animationSpec = tween(durationMillis = 180),
        label = "checkbox_fill"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) accentColor else accentColor.copy(alpha = 0.72f),
        animationSpec = tween(durationMillis = 180),
        label = "checkbox_border"
    )

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(KairotaskDesignTokens.MinTouchTarget)
            .semantics { contentDescription = contentDescriptionText }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Checkbox,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggle()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(KairotaskDesignTokens.CheckboxVisualSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            val radius = 8.dp.toPx()
            val strokePx = 1.8.dp.toPx()
            drawRoundRect(
                color = fillColor,
                cornerRadius = CornerRadius(radius, radius)
            )
            drawRoundRect(
                color = borderColor,
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = strokePx)
            )

            val progress = checkProgress.coerceIn(0f, 1f)
            if (progress > 0.01f) {
                val fullPath = Path().apply {
                    moveTo(size.width * 0.24f, size.height * 0.52f)
                    lineTo(size.width * 0.43f, size.height * 0.71f)
                    lineTo(size.width * 0.77f, size.height * 0.31f)
                }
                val partialPath = Path()
                val measure = PathMeasure().apply { setPath(fullPath, false) }
                measure.getSegment(0f, measure.length * progress, partialPath, true)
                drawPath(
                    path = partialPath,
                    color = Color.White,
                    style = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

/**
 * Subtle animated breathing pulse dot for the Hero Context Bento Card.
 */
@Composable
fun LivePulseDot(
    color: Color,
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "live_context_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 2.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    Box(
        modifier = modifier.size(dotSize * 2.2f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseRadius = (dotSize / 2f).toPx()
            drawCircle(
                color = color.copy(alpha = pulseAlpha),
                radius = baseRadius * pulseScale
            )
            drawCircle(
                color = color,
                radius = baseRadius
            )
        }
    }
}

/**
 * Compact circular daily progress ring displaying tabular numerals (e.g., `4/7`) at center.
 */
@Composable
fun CircularDayProgressRing(
    completed: Int,
    total: Int,
    modifier: Modifier = Modifier,
    ringSize: Dp = 50.dp,
    strokeWidth: Dp = 4.dp,
    activeColor: Color = KairotaskDesignTokens.EmeraldCompletion,
    trackColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
) {
    val targetFraction = if (total > 0) (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedSweep by animateFloatAsState(
        targetValue = targetFraction * 360f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "day_ring_sweep"
    )

    Box(
        modifier = modifier.size(ringSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedSweep > 0.5f) {
                drawArc(
                    color = activeColor,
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
            text = "$completed/$total",
            style = MaterialTheme.typography.labelSmall.tabular(),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Brief, tasteful Canvas Kairos particle/spark celebration banner shown when the user clears
 * the final active task of the day.
 */
@Composable
fun AllClearCelebrationBanner(
    completedCount: Int,
    modifier: Modifier = Modifier
) {
    val surfaces = LocalKairotaskSurfaces.current
    val burst = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        burst.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing)
        )
    }

    Surface(
        shape = KairotaskDesignTokens.BentoCardShape,
        color = KairotaskDesignTokens.EmeraldCompletion.copy(alpha = if (surfaces.isDark) 0.14f else 0.11f),
        border = BorderStroke(1.dp, KairotaskDesignTokens.EmeraldCompletion.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle deterministic Kairos spark particles burst on Canvas
            Canvas(
                modifier = Modifier
                    .matchParentSize()
            ) {
                val p = burst.value
                val particleColors = listOf(
                    KairotaskDesignTokens.KairosAmber,
                    KairotaskDesignTokens.EmeraldCompletion,
                    KairotaskDesignTokens.SapphireIndigo,
                    KairotaskDesignTokens.SoftIndigo
                )
                val center = Offset(size.width * 0.85f, size.height * 0.5f)
                val maxDist = size.height * 0.85f
                for (i in 0 until 12) {
                    val angle = (i * (2.0 * PI / 12.0))
                    val dist = maxDist * (0.25f + 0.75f * p)
                    val px = center.x + (cos(angle) * dist).toFloat()
                    val py = center.y + (sin(angle) * dist * 0.55f).toFloat()
                    val radius = (3.5.dp.toPx() * (1f - 0.55f * p)).coerceAtLeast(1.5f)
                    val alpha = (1f - p * 0.65f).coerceIn(0.15f, 0.9f)
                    drawCircle(
                        color = particleColors[i % particleColors.size].copy(alpha = alpha),
                        radius = radius,
                        center = Offset(px, py)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(KairotaskDesignTokens.CardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = KairotaskDesignTokens.EmojiTileShape,
                    color = KairotaskDesignTokens.tintedContainer(KairotaskDesignTokens.EmeraldCompletion),
                    modifier = Modifier.size(KairotaskDesignTokens.EmojiTileSize)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = KairotaskDesignTokens.EmeraldCompletion,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "All clear for today!",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$completedCount task${if (completedCount == 1) "" else "s"} completed • Enjoy the calm.",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Compact progressive-disclosure accordion pill (`+ Trigger`, `+ Repeat`, `+ Subtasks`, `+ Vault`)
 * with an active accent badge when configured and accessible touch height.
 */
@Composable
fun ProgressiveAccordionPill(
    label: String,
    expanded: Boolean,
    hasActiveConfig: Boolean,
    accentColor: Color = KairotaskDesignTokens.SapphireIndigo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaces = LocalKairotaskSurfaces.current
    val bg = when {
        expanded -> accentColor.copy(alpha = 0.18f)
        hasActiveConfig -> accentColor.copy(alpha = 0.12f)
        else -> surfaces.elevatedRow
    }
    val border = when {
        expanded || hasActiveConfig -> accentColor.copy(alpha = 0.55f)
        else -> surfaces.cardBorder
    }

    Surface(
        onClick = onClick,
        shape = KairotaskDesignTokens.TaskRowShape,
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier.heightIn(min = 40.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (expanded || hasActiveConfig) accentColor else MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = if (expanded || hasActiveConfig) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
