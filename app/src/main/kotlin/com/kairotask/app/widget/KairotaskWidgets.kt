package com.kairotask.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.kairotask.app.MainActivity
import com.kairotask.app.R
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.*
import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.PinSecurityManager
import com.kairotask.app.voice.VoiceCaptureActivity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun repository(): KairotaskRepository
    fun pinSecurityManager(): PinSecurityManager
    fun languageManager(): com.kairotask.app.core.security.LanguageManager
}

private fun Context.localizedForTag(tag: String): Context {
    val locale = java.util.Locale.forLanguageTag(if (tag == "in") "id" else tag)
    val config = android.content.res.Configuration(resources.configuration)
    config.setLocale(locale)
    return createConfigurationContext(config)
}

private val WidgetTaskIdKey = ActionParameters.Key<String>("kairotask_widget_task_id")

private val SapphirePrimary = ColorProvider(day = Color(0xFF3730A3), night = Color(0xFF312E81))
private val SapphireTileBg = ColorProvider(day = Color(0xFFEEF2FF), night = Color(0xFF1E293B))
private val AmoledSurfaceBg = ColorProvider(day = Color(0xFFF8FAFC), night = Color(0xFF000000))
private val ObsidianSurfaceBg = ColorProvider(day = Color(0xFFF8FAFC), night = Color(0xFF0B1120))
private val CardRowBg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF131C31))
private val AmoledRowBg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF0E1320))
private val AmberGold = ColorProvider(day = Color(0xFFD97706), night = Color(0xFFF59E0B))
private val EmeraldMint = ColorProvider(day = Color(0xFF059669), night = Color(0xFF10B981))
private val UrgentCoral = ColorProvider(day = Color(0xFFDC2626), night = Color(0xFFF87171))
private val PrimaryText = ColorProvider(day = Color(0xFF0F172A), night = Color(0xFFF8FAFC))
private val MutedText = ColorProvider(day = Color(0xFF475569), night = Color(0xFF94A3B8))
private val WhiteText = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFFFFFFFF))

/**
 * Triggers an immediate Jetpack Glance refresh across all 3 Kairotask home-screen widgets
 * whenever tasks, smart places, car Bluetooth state, or parking pins mutate.
 */
object WidgetRefreshHelper {
    suspend fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        runCatching { HereAndNowWidget().updateAll(appContext) }
        runCatching { QuickCaptureWidget().updateAll(appContext) }
        runCatching { ParkingMeterWidget().updateAll(appContext) }
    }
}

/**
 * Direct 1-tap task check-off ActionCallback executed right from the "Here & Now" widget.
 */
class CompleteTaskWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val taskId = parameters[WidgetTaskIdKey] ?: return
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val repo = entryPoint.repository()
        val task = repo.getTaskById(taskId) ?: return
        val now = System.currentTimeMillis()
        val updated = RecurrenceCalculator.completeTask(task, now)
        repo.upsertTask(updated)
        repo.recordCompletion(
            TaskCompletionRecord(
                taskId = task.id,
                taskTitle = task.title,
                completedAtEpochMs = now,
                contextSummary = "Completed from Here & Now Widget"
            )
        )
        WidgetRefreshHelper.refreshAll(context)
    }
}

/**
 * Widget 1: "Here & Now" Context Widget (Resizable 4x2 / 4x3).
 * Mirrors Tab 1 DashboardPrioritizer (showing @Car tasks when in car, active Smart Place tasks,
 * or today's top reminders), supports direct 1-tap check-off via [CompleteTaskWidgetAction],
 * quick `+` add button, and strict privacy masking when App Lock is enabled or task.isPrivate.
 */
class HereAndNowWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(250.dp, 110.dp),
            DpSize(250.dp, 200.dp)
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val repo = entryPoint.repository()
        val pinSecurityManager = entryPoint.pinSecurityManager()
        val loc = context.localizedForTag(entryPoint.languageManager().currentLanguageTag.value)

        val settings = runCatching { repo.getSettings() }.getOrDefault(GlobalAutomationSettings())
        val allTasks = runCatching { repo.getAllTasks() }.getOrDefault(emptyList())
        val places = runCatching { repo.getAllPlaces() }.getOrDefault(emptyList())
        val cars = runCatching { repo.getAllCarProfiles() }.getOrDefault(emptyList())

        val connectedCar = cars.firstOrNull { it.isConnected }
        val activePlace = places.firstOrNull { it.isCurrentlyInside }
        val nowMs = System.currentTimeMillis()
        val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
        val snapshot = ContextSnapshot(
            nowEpochMs = nowMs,
            minuteOfDay = ldt.hour * 60 + ldt.minute,
            dayOfWeekIso = ldt.dayOfWeek.value,
            dayOfYear = ldt.dayOfYear,
            places = places.associateBy { it.id },
            placePresence = places.associate {
                it.id to PlacePresenceState(
                    placeId = it.id,
                    isInside = it.isCurrentlyInside,
                    enteredAtEpochMs = it.lastEnteredAtEpochMs,
                    exitedAtEpochMs = it.lastExitedAtEpochMs,
                    visitCount = it.visitCount
                )
            },
            carState = CarSessionState(connectedProfileId = connectedCar?.id),
            globalSettings = settings
        )

        val prioritized = DashboardPrioritizer.rank(allTasks, snapshot)
        val appLockEnabled = runCatching { pinSecurityManager.isAppLockEnabled() }.getOrDefault(false)
        val maskSetting = settings.maskPrivateTasksOnWidgets
        val contextHeader = when {
            connectedCar != null -> "🚗 @Car • ${connectedCar.name}"
            activePlace != null -> "📍 @${activePlace.name}"
            else -> "⚡ ${loc.getString(com.kairotask.app.core.ui.R.string.tab_here_now)}"
        }
        val allClearLabel = loc.getString(com.kairotask.app.core.ui.R.string.widget_all_clear)
        val privateMaskedLabel = loc.getString(com.kairotask.app.core.ui.R.string.widget_private_masked)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val quickAddIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_QUICK_ADD, true)
        }
        val voiceIntent = Intent(context, VoiceCaptureActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        val surfaceBg = if (settings.amoledPitchBlack) AmoledSurfaceBg else ObsidianSurfaceBg
        val rowBg = if (settings.amoledPitchBlack) AmoledRowBg else CardRowBg

        provideContent {
            val size = LocalSize.current
            val maxItems = if (size.height >= 175.dp) 5 else 3
            val visibleTasks = prioritized.take(maxItems)

            GlanceTheme {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(surfaceBg)
                        .cornerRadius(22.dp)
                        .padding(12.dp)
                ) {
                    // Header row: active context pill + quick mic + quick add (+)
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .clickable(actionStartActivity(openAppIntent))
                        ) {
                            Text(
                                text = contextHeader,
                                maxLines = 1,
                                style = TextStyle(
                                    color = AmberGold,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = "${prioritized.size}",
                                maxLines = 1,
                                style = TextStyle(color = MutedText, fontSize = 10.sp)
                            )
                        }

                        Box(
                            modifier = GlanceModifier
                                .size(30.dp)
                                .background(SapphireTileBg)
                                .cornerRadius(15.dp)
                                .clickable(actionStartActivity(voiceIntent)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "🎙",
                                style = TextStyle(fontSize = 13.sp)
                            )
                        }

                        Spacer(GlanceModifier.width(6.dp))

                        Box(
                            modifier = GlanceModifier
                                .size(30.dp)
                                .background(SapphirePrimary)
                                .cornerRadius(15.dp)
                                .clickable(actionStartActivity(quickAddIntent)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+",
                                style = TextStyle(
                                    color = WhiteText,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    Spacer(GlanceModifier.height(8.dp))

                    if (visibleTasks.isEmpty()) {
                        Box(
                            modifier = GlanceModifier
                                .fillMaxSize()
                                .clickable(actionStartActivity(openAppIntent)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = allClearLabel,
                                style = TextStyle(color = MutedText, fontSize = 12.sp)
                            )
                        }
                    } else {
                        visibleTasks.forEach { item ->
                            val task = item.task
                            val shouldMask = maskSetting && (appLockEnabled || task.isPrivate)
                            val displayLabel = if (shouldMask) {
                                privateMaskedLabel
                            } else {
                                "${task.emoji} ${task.title}"
                            }
                            val badge = if (shouldMask) null else item.contextBadges.firstOrNull()

                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .background(rowBg)
                                    .cornerRadius(12.dp)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!shouldMask) {
                                    Box(
                                        modifier = GlanceModifier
                                            .size(22.dp)
                                            .background(SapphireTileBg)
                                            .cornerRadius(11.dp)
                                            .clickable(
                                                actionRunCallback<CompleteTaskWidgetAction>(
                                                    actionParametersOf(WidgetTaskIdKey to task.id)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "✓",
                                            style = TextStyle(
                                                color = EmeraldMint,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                    }
                                    Spacer(GlanceModifier.width(8.dp))
                                }

                                Column(
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .clickable(actionStartActivity(openAppIntent))
                                ) {
                                    Text(
                                        text = displayLabel,
                                        maxLines = 1,
                                        style = TextStyle(
                                            color = if (shouldMask) MutedText else PrimaryText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }

                                if (badge != null) {
                                    Spacer(GlanceModifier.width(6.dp))
                                    Text(
                                        text = badge,
                                        maxLines = 1,
                                        style = TextStyle(
                                            color = EmeraldMint,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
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

class HereAndNowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HereAndNowWidget()
}

/**
 * Widget 2: Minimalist Quick-Voice Microphone Widget (1x1).
 * High-contrast Deep Sapphire & Kairos Amber-Gold squircle mic button that launches
 * [VoiceCaptureActivity] directly in under 300ms for instant hands-free voice task capture.
 */
class QuickCaptureWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val loc = context.localizedForTag(entryPoint.languageManager().currentLanguageTag.value)
        val voiceLabel = loc.getString(R.string.tile_voice_task_label)

        val voiceIntent = Intent(context, VoiceCaptureActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        provideContent {
            GlanceTheme {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(SapphirePrimary)
                        .cornerRadius(28.dp)
                        .clickable(actionStartActivity(voiceIntent)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_mic),
                            contentDescription = voiceLabel,
                            modifier = GlanceModifier.size(30.dp)
                        )
                        Text(
                            text = voiceLabel,
                            maxLines = 1,
                            style = TextStyle(
                                color = AmberGold,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }
}

class QuickCaptureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickCaptureWidget()
}

/**
 * Widget 3: Auto-Parking & Meter Timer Widget (2x1).
 * Displays active [ParkingPin] elapsed time, remaining meter countdown (if configured),
 * and a 1-tap "Walk to Car" button opening the map compass view in [MainActivity].
 */
class ParkingMeterWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val repo = entryPoint.repository()
        val loc = context.localizedForTag(entryPoint.languageManager().currentLanguageTag.value)
        val settings = runCatching { repo.getSettings() }.getOrDefault(GlobalAutomationSettings())
        val pin = runCatching { repo.getActiveParkingPin() }.getOrNull()
        val now = System.currentTimeMillis()

        val elapsedMinutes = pin?.let { ((now - it.parkedAtEpochMs) / 60_000L).coerceAtLeast(0L) }
        val elapsedLabel = elapsedMinutes?.let { mins ->
            if (mins >= 60L) "${mins / 60}h ${mins % 60}m" else "${mins}m"
        }
        val remainingMin = pin?.meterExpiresAtEpochMs?.let { (it - now) / 60_000L }

        val noPinLabel = loc.getString(com.kairotask.app.core.ui.R.string.widget_no_parking_pin)
        val walkToCarLabel = loc.getString(com.kairotask.app.core.ui.R.string.widget_walk_to_car)

        val walkToCarIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_WALK_TO_CAR, true)
        }
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val surfaceBg = if (settings.amoledPitchBlack) AmoledSurfaceBg else ObsidianSurfaceBg

        provideContent {
            GlanceTheme {
                Row(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(surfaceBg)
                        .cornerRadius(20.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .clickable(actionStartActivity(if (pin != null) walkToCarIntent else openAppIntent)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = if (pin != null) "🅿️ ${pin.carName}" else "🅿️ Auto-Parking",
                            maxLines = 1,
                            style = TextStyle(
                                color = AmberGold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(GlanceModifier.height(2.dp))
                        if (pin == null) {
                            Text(
                                text = noPinLabel,
                                maxLines = 1,
                                style = TextStyle(color = MutedText, fontSize = 11.sp)
                            )
                        } else {
                            val meterText = when {
                                remainingMin == null -> elapsedLabel ?: "Pinned"
                                remainingMin <= 0L -> "0m"
                                else -> "${remainingMin}m • $elapsedLabel"
                            }
                            val meterColor = when {
                                remainingMin != null && remainingMin <= 10L -> UrgentCoral
                                else -> EmeraldMint
                            }
                            Text(
                                text = meterText,
                                maxLines = 1,
                                style = TextStyle(
                                    color = meterColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            val note = pin.floorOrZoneNote.ifBlank { "GPS" }
                            Text(
                                text = note,
                                maxLines = 1,
                                style = TextStyle(color = MutedText, fontSize = 10.sp)
                            )
                        }
                    }

                    if (pin != null) {
                        Spacer(GlanceModifier.width(8.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(SapphirePrimary)
                                .cornerRadius(14.dp)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .clickable(actionStartActivity(walkToCarIntent)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = walkToCarLabel,
                                maxLines = 2,
                                style = TextStyle(
                                    color = WhiteText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

class ParkingMeterWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ParkingMeterWidget()
}
