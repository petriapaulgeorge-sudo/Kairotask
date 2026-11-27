package com.kairotask.app.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.model.AppThemeMode

object KairotaskColors {
    val DeepSapphire = Color(0xFF3730A3)
    val ElectricIndigo = Color(0xFF4F46E5)
    val SoftIndigo = Color(0xFF818CF8)
    val IndigoTint = Color(0xFFEEF2FF)
    val KairosAmber = Color(0xFFF59E0B)
    val KairosAmberSoft = Color(0xFFFEF3C7)
    val EmeraldMint = Color(0xFF10B981)
    val EmeraldSoft = Color(0xFFD1FAE5)
    val VaultObsidian = Color(0xFF0B1120)
    val ObsidianSurface = Color(0xFF111A2E)
    val ObsidianElevated = Color(0xFF1A2540)
    val AmoledPureBlack = Color(0xFF000000)
    val AmoledContainer = Color(0xFF0D0D0D)
    val AmoledContainerHigh = Color(0xFF161616)
    val SlateBorderDark = Color(0xFF283552)
    val SlateTextMuted = Color(0xFF94A3B8)
    val DangerRed = Color(0xFFEF4444)
    val LightCanvas = Color(0xFFF8FAFC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightBorder = Color(0xFFE2E8F0)
}

private val DarkColorScheme = darkColorScheme(
    primary = KairotaskColors.ElectricIndigo,
    onPrimary = Color.White,
    primaryContainer = KairotaskColors.DeepSapphire,
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = KairotaskColors.KairosAmber,
    onSecondary = Color(0xFF1E1B0B),
    secondaryContainer = Color(0xFF452E05),
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = KairotaskColors.EmeraldMint,
    onTertiary = Color(0xFF042F20),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = KairotaskColors.EmeraldSoft,
    background = KairotaskColors.VaultObsidian,
    onBackground = Color(0xFFF1F5F9),
    surface = KairotaskColors.ObsidianSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceContainer = KairotaskColors.ObsidianSurface,
    surfaceContainerLow = KairotaskColors.VaultObsidian,
    surfaceContainerHigh = KairotaskColors.ObsidianElevated,
    surfaceVariant = KairotaskColors.ObsidianElevated,
    onSurfaceVariant = KairotaskColors.SlateTextMuted,
    outline = KairotaskColors.SlateBorderDark,
    error = KairotaskColors.DangerRed,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = KairotaskColors.DeepSapphire,
    onPrimary = Color.White,
    primaryContainer = KairotaskColors.IndigoTint,
    onPrimaryContainer = KairotaskColors.DeepSapphire,
    secondary = KairotaskColors.KairosAmber,
    onSecondary = Color(0xFF231802),
    secondaryContainer = KairotaskColors.KairosAmberSoft,
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = KairotaskColors.EmeraldMint,
    onTertiary = Color.White,
    tertiaryContainer = KairotaskColors.EmeraldSoft,
    onTertiaryContainer = Color(0xFF065F46),
    background = KairotaskColors.LightCanvas,
    onBackground = Color(0xFF0F172A),
    surface = KairotaskColors.LightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainerHigh = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = KairotaskColors.LightBorder,
    error = KairotaskColors.DangerRed,
    onError = Color.White
)

private val KairotaskTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp)
)

private val KairotaskShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

fun ColorScheme.toAmoledPitchBlack(): ColorScheme = copy(
    background = KairotaskColors.AmoledPureBlack,
    surface = KairotaskColors.AmoledPureBlack,
    surfaceDim = KairotaskColors.AmoledPureBlack,
    surfaceBright = KairotaskColors.AmoledContainerHigh,
    surfaceContainerLowest = KairotaskColors.AmoledPureBlack,
    surfaceContainerLow = Color(0xFF080808),
    surfaceContainer = KairotaskColors.AmoledContainer,
    surfaceContainerHigh = KairotaskColors.AmoledContainerHigh,
    surfaceContainerHighest = Color(0xFF1E1E1E),
    surfaceVariant = Color(0xFF121212),
    outline = Color(0xFF262626)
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

    val finalScheme = if (useDark && amoledPitchBlack) {
        baseScheme.toAmoledPitchBlack()
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = finalScheme,
        typography = KairotaskTypography,
        shapes = KairotaskShapes,
        content = content
    )
}
