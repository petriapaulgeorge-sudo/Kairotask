package com.kairotask.app.core.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * Centralized Tactile Bento Minimalism design tokens for Kairotask.
 *
 * Ensures strict surface elevation, hairline borders, corner radii, spacing rhythm,
 * and tabular-numeral (`tnum`) stability across Light, Obsidian Dark, and AMOLED Pitch Black themes.
 */
object KairotaskDesignTokens {

    // Light Mode Surface & Ink Palette
    val LightCanvas = Color(0xFFF8FAFC)          // Soft Alabaster
    val LightCard = Color(0xFFFFFFFF)            // Pure White Bento Card
    val LightBorder = Color(0xFFE2E8F0)          // 1dp Hairline Border
    val LightElevatedRow = Color(0xFFF1F5F9)     // Subtle Nested Pill
    val LightInk = Color(0xFF0F172A)             // High-Contrast Slate Ink
    val LightMutedInk = Color(0xFF475569)        // WCAG AA Muted Metadata

    // Obsidian Dark Mode (Default Dark) Surface & Ink Palette
    val ObsidianCanvas = Color(0xFF0B1120)       // Deep Midnight Slate
    val ObsidianCard = Color(0xFF131C31)         // Elevated Bento Card
    val ObsidianBorder = Color(0xFF1E293B)       // 1dp Subtle Inner-Glow Border
    val ObsidianElevatedRow = Color(0xFF1B2742)  // Nested Pill / Active Chip
    val ObsidianInk = Color(0xFFF8FAFC)          // Crisp Off-White
    val ObsidianMutedInk = Color(0xFF94A3B8)     // Muted Slate Metadata

    // AMOLED Pitch Black Surface & Border Palette
    val AmoledCanvas = Color(0xFF000000)         // Pure Pitch Black OLED
    val AmoledCard = Color(0xFF0C0C0E)           // Near-Black Bento Card
    val AmoledBorder = Color(0xFF1F1F23)         // 1dp Crisp Hairline Border
    val AmoledElevatedRow = Color(0xFF151518)    // Nested Pill

    // Brand & Semantic Accents
    val DeepSapphire = Color(0xFF3730A3)
    val SapphireIndigo = Color(0xFF4F46E5)
    val SoftIndigo = Color(0xFF818CF8)
    val KairosAmber = Color(0xFFF59E0B)
    val EmeraldCompletion = Color(0xFF10B981)
    val CoralAlert = Color(0xFFEF4444)

    // Standard Tinted Container Fill Alpha (14%)
    const val TINT_CONTAINER_ALPHA = 0.14f

    // Strict Geometry Scale
    val BentoCardShape = RoundedCornerShape(20.dp)
    val TaskRowShape = RoundedCornerShape(14.dp)
    val EmojiTileShape = RoundedCornerShape(14.dp)
    val CheckboxShape = RoundedCornerShape(8.dp)
    val BottomSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val PillShape = CircleShape

    // Strict Spacing & Sizing Scale
    val ScreenHorizontalMargin = 16.dp
    val BentoGridGap = 12.dp
    val CardPadding = 16.dp
    val HairlineWidth = 1.dp
    val EmojiTileSize = 42.dp
    val TimelineEmojiNodeSize = 44.dp
    val CheckboxVisualSize = 26.dp
    val MinTouchTarget = 48.dp

    /**
     * Soft 14% alpha tinted container fill derived from any brand/task accent color.
     */
    fun tintedContainer(accent: Color): Color = accent.copy(alpha = TINT_CONTAINER_ALPHA)

    /**
     * Subtle tinted border derived from an accent color.
     */
    fun tintedBorder(accent: Color): Color = accent.copy(alpha = 0.32f)
}

/**
 * Theme-resolved Bento surface & hairline border tokens accessible via [LocalKairotaskSurfaces].
 */
@Immutable
data class KairotaskSurfaceTokens(
    val canvas: Color,
    val card: Color,
    val cardBorder: Color,
    val elevatedRow: Color,
    val ink: Color,
    val mutedInk: Color,
    val isDark: Boolean,
    val isAmoled: Boolean
)

val LocalKairotaskSurfaces = staticCompositionLocalOf {
    KairotaskSurfaceTokens(
        canvas = KairotaskDesignTokens.ObsidianCanvas,
        card = KairotaskDesignTokens.ObsidianCard,
        cardBorder = KairotaskDesignTokens.ObsidianBorder,
        elevatedRow = KairotaskDesignTokens.ObsidianElevatedRow,
        ink = KairotaskDesignTokens.ObsidianInk,
        mutedInk = KairotaskDesignTokens.ObsidianMutedInk,
        isDark = true,
        isAmoled = false
    )
}

/**
 * Applies OpenType tabular numerals (`tnum`) so live ticking clocks, focus timers,
 * parking meter countdowns, durations (`15m`), and streak counters never jitter horizontally.
 */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
