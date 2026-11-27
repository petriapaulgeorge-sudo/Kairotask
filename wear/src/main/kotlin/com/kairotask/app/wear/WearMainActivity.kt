package com.kairotask.app.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.*
import com.kairotask.app.R
import com.kairotask.app.core.model.SupportedLanguage
import com.kairotask.app.core.model.WearTaskSummary
import kotlinx.coroutines.launch

private val WearSapphire = Color(0xFF3730A3)
private val WearIndigo = Color(0xFF4F46E5)
private val WearAmber = Color(0xFFF59E0B)
private val WearEmerald = Color(0xFF10B981)
private val WearObsidian = Color(0xFF000000)

/**
 * Wear OS Companion Main Activity (Wear Compose).
 * Displays the top 5 current "Here & Now" context tasks synced from the phone over Bluetooth
 * with large, glove/wrist-friendly 1-tap completion chips, emoji badges, voice capture,
 * and automatic locale + RTL synchronization with the phone app.
 */
class WearMainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearSyncRepository.loadCached(applicationContext)

        setContent {
            KairotaskWearTheme {
                WearHereNowScreen(
                    onLaunchVoice = {
                        startActivity(Intent(this, WearVoiceInputActivity::class.java))
                    }
                )
            }
        }
    }
}

@Composable
private fun KairotaskWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = Colors(
            primary = WearIndigo,
            primaryVariant = WearSapphire,
            secondary = WearAmber,
            background = WearObsidian,
            surface = Color(0xFF111827),
            onPrimary = Color.White,
            onSecondary = Color(0xFF0B1120),
            onBackground = Color(0xFFF8FAFC),
            onSurface = Color(0xFFF8FAFC)
        ),
        content = content
    )
}

@Composable
private fun WearHereNowScreen(
    onLaunchVoice: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by WearSyncRepository.snapshot.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()

    val activeLang = remember(snapshot.languageTag) {
        SupportedLanguage.fromTagOrNull(snapshot.languageTag) ?: SupportedLanguage.ENGLISH
    }
    val localizedCtx = remember(context, activeLang.tag) {
        context.localizedForWear(activeLang.tag)
    }
    val layoutDirection = if (activeLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        Scaffold(
            timeText = { TimeText() },
            vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
            positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
        ) {
            ScalingLazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WearObsidian),
                state = listState,
                contentPadding = PaddingValues(top = 28.dp, bottom = 36.dp, start = 8.dp, end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = localizedCtx.getString(R.string.wear_app_name),
                            color = WearAmber,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = snapshot.contextLabel,
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Large wrist-friendly Quick-Voice Mic button
                item {
                    CompactChip(
                        onClick = onLaunchVoice,
                        label = {
                            Text(
                                text = "🎙 ${localizedCtx.getString(R.string.wear_voice_task)}",
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        },
                        colors = ChipDefaults.chipColors(backgroundColor = WearSapphire)
                    )
                }

                if (snapshot.tasks.isEmpty()) {
                    item {
                        Text(
                            text = localizedCtx.getString(R.string.wear_all_clear, snapshot.contextLabel),
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 14.dp, horizontal = 12.dp)
                        )
                    }
                } else {
                    items(snapshot.tasks.take(5), key = { it.id }) { task ->
                        WearTaskCheckChip(
                            task = task,
                            unlockOnPhoneLabel = localizedCtx.getString(R.string.wear_unlock_on_phone),
                            tapToCompleteLabel = localizedCtx.getString(R.string.wear_tap_to_complete),
                            onComplete = {
                                scope.launch {
                                    WearSyncRepository.sendTaskComplete(context, task.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WearTaskCheckChip(
    task: WearTaskSummary,
    unlockOnPhoneLabel: String,
    tapToCompleteLabel: String,
    onComplete: () -> Unit
) {
    val accent = runCatching {
        Color(android.graphics.Color.parseColor(task.colorHex))
    }.getOrDefault(WearIndigo)

    Chip(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        onClick = {
            if (!task.isPrivateMasked) {
                onComplete()
            }
        },
        colors = ChipDefaults.chipColors(
            backgroundColor = Color(0xFF131C31)
        ),
        icon = {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = task.emoji, fontSize = 15.sp)
            }
        },
        label = {
            Text(
                text = task.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (task.isPrivateMasked) Color(0xFF94A3B8) else Color(0xFFF8FAFC)
            )
        },
        secondaryLabel = {
            val sub = when {
                task.isPrivateMasked -> unlockOnPhoneLabel
                !task.contextBadge.isNullOrBlank() -> "${task.contextBadge} • $tapToCompleteLabel"
                else -> tapToCompleteLabel
            }
            Text(
                text = sub,
                maxLines = 1,
                fontSize = 10.sp,
                color = if (task.isPrivateMasked) Color(0xFF64748B) else WearEmerald
            )
        }
    )
}
