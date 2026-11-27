package com.kairotask.app.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.model.AppThemeMode

object KairotaskColors {
    val DeepSapphire = KairotaskDesignTokens.DeepSapphire
    val ElectricIndigo = KairotaskDesignTokens.SapphireIndigo
    val SoftIndigo = KairotaskDesignTokens.SoftIndigo
    val IndigoTint = Color(0xFFEEF2FF)
    val KairosAmber = KairotaskDesignTokens.KairosAmber
    val KairosAmberSoft = Color(0xFFFEF3C7)
    val EmeraldMint = KairotaskDesignTokens.EmeraldCompletion
    val EmeraldSoft = Color(0xFFD1FAE5)
    val VaultObsidian = KairotaskDesignTokens.ObsidianCanvas
    val ObsidianSurface = KairotaskDesignTokens.ObsidianCard
    val ObsidianElevated = KairotaskDesignTokens.ObsidianElevatedRow
    val AmoledPureBlack = KairotaskDesignTokens.AmoledCanvas
    val AmoledContainer = KairotaskDesignTokens.AmoledCard
    val AmoledContainerHigh = KairotaskDesignTokens.AmoledElevatedRow
    val SlateBorderDark = KairotaskDesignTokens.ObsidianBorder
    val SlateTextMuted = KairotaskDesignTokens.ObsidianMutedInk
    val DangerRed = KairotaskDesignTokens.CoralAlert
    val LightCanvas = KairotaskDesignTokens.LightCanvas
    val LightSurface = KairotaskDesignTokens.LightCard
    val LightBorder = KairotaskDesignTokens.LightBorder
}

private val DarkColorScheme = darkColorScheme(
    primary = KairotaskDesignTokens.SapphireIndigo,
    onPrimary = Color.White,
    primaryContainer = KairotaskDesignTokens.DeepSapphire,
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = KairotaskDesignTokens.KairosAmber,
    onSecondary = Color(0xFF0B1120),
    secondaryContainer = Color(0xFF452E05),
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = KairotaskDesignTokens.EmeraldCompletion,
    onTertiary = Color(0xFF042F20),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = KairotaskColors.EmeraldSoft,
    background = KairotaskDesignTokens.ObsidianCanvas,
    onBackground = KairotaskDesignTokens.ObsidianInk,
    surface = KairotaskDesignTokens.ObsidianCard,
    onSurface = KairotaskDesignTokens.ObsidianInk,
    surfaceContainerLowest = KairotaskDesignTokens.ObsidianCanvas,
    surfaceContainerLow = KairotaskDesignTokens.ObsidianCanvas,
    surfaceContainer = KairotaskDesignTokens.ObsidianCard,
    surfaceContainerHigh = KairotaskDesignTokens.ObsidianElevatedRow,
    surfaceVariant = KairotaskDesignTokens.ObsidianElevatedRow,
    onSurfaceVariant = KairotaskDesignTokens.ObsidianMutedInk,
    outline = KairotaskDesignTokens.ObsidianBorder,
    outlineVariant = KairotaskDesignTokens.ObsidianBorder,
    error = KairotaskDesignTokens.CoralAlert,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = KairotaskDesignTokens.SapphireIndigo,
    onPrimary = Color.White,
    primaryContainer = KairotaskColors.IndigoTint,
    onPrimaryContainer = KairotaskDesignTokens.DeepSapphire,
    secondary = KairotaskDesignTokens.KairosAmber,
    onSecondary = Color(0xFF1F1602),
    secondaryContainer = KairotaskColors.KairosAmberSoft,
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = KairotaskDesignTokens.EmeraldCompletion,
    onTertiary = Color.White,
    tertiaryContainer = KairotaskColors.EmeraldSoft,
    onTertiaryContainer = Color(0xFF065F46),
    background = KairotaskDesignTokens.LightCanvas,
    onBackground = KairotaskDesignTokens.LightInk,
    surface = KairotaskDesignTokens.LightCard,
    onSurface = KairotaskDesignTokens.LightInk,
    surfaceContainerLowest = KairotaskDesignTokens.LightCard,
    surfaceContainerLow = KairotaskDesignTokens.LightCanvas,
    surfaceContainer = KairotaskDesignTokens.LightCard,
    surfaceContainerHigh = KairotaskDesignTokens.LightElevatedRow,
    surfaceVariant = KairotaskDesignTokens.LightElevatedRow,
    onSurfaceVariant = KairotaskDesignTokens.LightMutedInk,
    outline = KairotaskDesignTokens.LightBorder,
    outlineVariant = KairotaskDesignTokens.LightBorder,
    error = KairotaskDesignTokens.CoralAlert,
    onError = Color.White
)

private val KairotaskTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.25).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.15).sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

private val KairotaskShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = KairotaskDesignTokens.TaskRowShape,
    large = KairotaskDesignTokens.BentoCardShape,
    extraLarge = RoundedCornerShape(28.dp)
)

fun ColorScheme.toAmoledPitchBlack(): ColorScheme = copy(
    background = KairotaskDesignTokens.AmoledCanvas,
    surface = KairotaskDesignTokens.AmoledCard,
    surfaceDim = KairotaskDesignTokens.AmoledCanvas,
    surfaceBright = KairotaskDesignTokens.AmoledElevatedRow,
    surfaceContainerLowest = KairotaskDesignTokens.AmoledCanvas,
    surfaceContainerLow = KairotaskDesignTokens.AmoledCanvas,
    surfaceContainer = KairotaskDesignTokens.AmoledCard,
    surfaceContainerHigh = KairotaskDesignTokens.AmoledElevatedRow,
    surfaceContainerHighest = Color(0xFF1A1A1E),
    surfaceVariant = KairotaskDesignTokens.AmoledElevatedRow,
    outline = KairotaskDesignTokens.AmoledBorder,
    outlineVariant = KairotaskDesignTokens.AmoledBorder
)

@Composable
fun KairotaskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeMode: AppThemeMode? = null,
    amoledPitchBlack: Boolean = false,
    dynamicColorEnabled: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        null -> darkTheme
    }

    val context = LocalContext.current
    val baseScheme = when {
        dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> DarkColorScheme
        else -> LightColorScheme
    }

    val isAmoled = useDark && amoledPitchBlack
    val finalScheme = if (isAmoled) {
        baseScheme.toAmoledPitchBlack()
    } else {
        baseScheme
    }

    val surfaceTokens = when {
        isAmoled -> KairotaskSurfaceTokens(
            canvas = KairotaskDesignTokens.AmoledCanvas,
            card = KairotaskDesignTokens.AmoledCard,
            cardBorder = KairotaskDesignTokens.AmoledBorder,
            elevatedRow = KairotaskDesignTokens.AmoledElevatedRow,
            ink = KairotaskDesignTokens.ObsidianInk,
            mutedInk = KairotaskDesignTokens.ObsidianMutedInk,
            isDark = true,
            isAmoled = true
        )
        useDark -> KairotaskSurfaceTokens(
            canvas = finalScheme.background,
            card = KairotaskDesignTokens.ObsidianCard,
            cardBorder = KairotaskDesignTokens.ObsidianBorder,
            elevatedRow = KairotaskDesignTokens.ObsidianElevatedRow,
            ink = finalScheme.onBackground,
            mutedInk = finalScheme.onSurfaceVariant,
            isDark = true,
            isAmoled = false
        )
        else -> KairotaskSurfaceTokens(
            canvas = finalScheme.background,
            card = KairotaskDesignTokens.LightCard,
            cardBorder = KairotaskDesignTokens.LightBorder,
            elevatedRow = KairotaskDesignTokens.LightElevatedRow,
            ink = finalScheme.onBackground,
            mutedInk = finalScheme.onSurfaceVariant,
            isDark = false,
            isAmoled = false
        )
    }

    CompositionLocalProvider(LocalKairotaskSurfaces provides surfaceTokens) {
        MaterialTheme(
            colorScheme = finalScheme,
            typography = KairotaskTypography,
            shapes = KairotaskShapes,
            content = content
        )
    }
}
