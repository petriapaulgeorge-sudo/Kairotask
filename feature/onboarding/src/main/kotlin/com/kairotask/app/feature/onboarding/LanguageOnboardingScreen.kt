package com.kairotask.app.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.model.SupportedLanguage
import com.kairotask.app.core.security.LanguageManager
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.core.ui.components.KairotaskEmblem
import com.kairotask.app.core.ui.theme.KairotaskColors

/**
 * Step 0 of Kairotask first-launch onboarding (right after Splash Screen, before Smart Places):
 * - Auto-detects the device's system language and pins it at the top when supported.
 * - Provides a zero-friction primary "Continue in [Native Name]" CTA.
 * - Lists all 11 supported offline languages with native endonym, English subtitle, RTL indicator,
 *   and live localized task preview chip.
 * - Tapping any language updates `AppCompatDelegate.setApplicationLocales` immediately so the
 *   UI previews the selected language (and RTL direction for Arabic) live before proceeding.
 */
@Composable
fun LanguageOnboardingScreen(
    languageManager: LanguageManager,
    onContinue: () -> Unit
) {
    val selectedLanguage by languageManager.currentLanguage.collectAsStateWithLifecycle()
    val detectedLanguage = remember { languageManager.detectedDeviceLanguage }
    val isDetectedDirectly = remember { languageManager.isDeviceLanguageDirectlySupported }

    // Pin the detected device language at the top, followed by all other supported languages
    val orderedLanguages = remember(detectedLanguage) {
        listOf(detectedLanguage) + SupportedLanguage.entries.filter { it != detectedLanguage }
    }

    Scaffold(
        containerColor = KairotaskColors.VaultObsidian,
        bottomBar = {
            Surface(
                color = KairotaskColors.VaultObsidian.copy(alpha = 0.96f),
                tonalElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            languageManager.completeLanguageSelection(selectedLanguage.tag)
                            onContinue()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KairotaskColors.ElectricIndigo,
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = stringResource(UiR.string.lang_continue_in, selectedLanguage.nativeName),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            KairotaskColors.VaultObsidian,
                            Color(0xFF101933),
                            KairotaskColors.VaultObsidian
                        )
                    )
                )
                .padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KairotaskEmblem(size = 76.dp)
                    Text(
                        text = stringResource(UiR.string.lang_onboarding_title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(UiR.string.lang_onboarding_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1),
                        textAlign = TextAlign.Center
                    )

                    // Live preview pill updating immediately when user switches language
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = KairotaskColors.ElectricIndigo.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, KairotaskColors.KairosAmber.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = KairotaskColors.KairosAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${stringResource(UiR.string.lang_live_preview)}: ${selectedLanguage.previewTaskExample}",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(UiR.string.lang_all_languages_header),
                    style = MaterialTheme.typography.labelLarge,
                    color = KairotaskColors.KairosAmber,
                    fontWeight = FontWeight.SemiBold
                )
            }

            items(orderedLanguages, key = { it.tag }) { lang ->
                val isSelected = lang == selectedLanguage
                val showDetectedBadge = isDetectedDirectly && lang == detectedLanguage
                LanguageOptionCard(
                    language = lang,
                    isSelected = isSelected,
                    isAutoDetected = showDetectedBadge,
                    onClick = { languageManager.selectLanguage(lang.tag) }
                )
            }
        }
    }
}

@Composable
private fun LanguageOptionCard(
    language: SupportedLanguage,
    isSelected: Boolean,
    isAutoDetected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            KairotaskColors.ElectricIndigo.copy(alpha = 0.26f)
        } else {
            Color(0xFF131C31)
        },
        border = BorderStroke(
            width = if (isSelected) 1.75.dp else 1.dp,
            color = if (isSelected) KairotaskColors.KairosAmber else Color(0xFF1E293B)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) KairotaskColors.KairosAmber.copy(alpha = 0.22f)
                        else Color(0xFF1E293B)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = language.tag.substringBefore('-').uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) KairotaskColors.KairosAmber else Color(0xFF94A3B8)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = language.nativeName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    if (language.isRtl) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = KairotaskColors.EmeraldMint.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = stringResource(UiR.string.lang_rtl_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = KairotaskColors.EmeraldMint,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Text(
                    text = language.englishName,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )

                if (isAutoDetected) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = KairotaskColors.EmeraldMint,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(UiR.string.lang_detected_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = KairotaskColors.EmeraldMint,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Live localized task example chip
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0B1120).copy(alpha = 0.7f)
                ) {
                    Text(
                        text = language.previewTaskExample,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE2E8F0),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (isSelected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = KairotaskColors.KairosAmber,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
