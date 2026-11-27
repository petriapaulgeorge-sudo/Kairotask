package com.kairotask.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.kairotask.app.MainActivity
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.model.TaskStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun repository(): KairotaskRepository
}

private val WidgetObsidianBg = ColorProvider(Color(0xFF0B1120))
private val WidgetIndigoAccent = ColorProvider(Color(0xFF4F46E5))
private val WidgetAmberAccent = ColorProvider(Color(0xFFF59E0B))
private val WidgetMintAccent = ColorProvider(Color(0xFF10B981))
private val WidgetTextWhite = ColorProvider(Color(0xFFF8FAFC))
private val WidgetTextMuted = ColorProvider(Color(0xFF94A3B8))

/**
 * Widget 1: "Here & Now Tasks" Home Screen Glance Widget.
 * Never leaks private task titles onto the home screen.
 */
class HereAndNowWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).repository()
        val tasks = runCatching {
            repo.getAllTasks()
                .filter { it.status == TaskStatus.ACTIVE }
                .take(4)
        }.getOrDefault(emptyList())

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetObsidianBg)
                    .cornerRadius(20.dp)
                    .padding(14.dp)
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Kairotask • Here & Now",
                        style = TextStyle(color = WidgetAmberAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    )
                }
                Spacer(GlanceModifier.height(8.dp))
                if (tasks.isEmpty()) {
                    Text(
                        text = "All clear in current context",
                        style = TextStyle(color = WidgetTextMuted, fontSize = 12.sp)
                    )
                } else {
                    tasks.forEach { task ->
                        val label = if (task.isPrivate) "🔒 Private Vault Task" else "${task.emoji} ${task.title}"
                        Text(
                            text = label,
                            maxLines = 1,
                            style = TextStyle(color = WidgetTextWhite, fontSize = 13.sp),
                            modifier = GlanceModifier.padding(vertical = 2.dp)
                        )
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
 * Widget 2: "Quick Voice / Text Capture" Glance Widget launching directly into Quick-Add NLP sheet.
 */
class QuickCaptureWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val quickAddIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_QUICK_ADD, true)
        }

        provideContent {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetIndigoAccent)
                    .cornerRadius(20.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clickable(actionStartActivity(quickAddIntent)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = "+ Quick Capture",
                        style = TextStyle(color = WidgetTextWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "NLP tags: @Home !high ~10m *private",
                        style = TextStyle(color = WidgetTextMuted, fontSize = 11.sp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

class QuickCaptureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickCaptureWidget()
}

/**
 * Widget 3: "Parking Meter Timer" Glance Widget showing active Auto-Parking Pin note & countdown.
 */
class ParkingMeterWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).repository()
        val pin = runCatching { repo.getActiveParkingPin() }.getOrNull()
        val now = System.currentTimeMillis()
        val remainingMin = pin?.meterExpiresAtEpochMs?.let { ((it - now) / 60_000L).coerceAtLeast(0L) }

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetObsidianBg)
                    .cornerRadius(20.dp)
                    .padding(14.dp)
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                Text(
                    text = "Parking Meter",
                    style = TextStyle(color = WidgetAmberAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(GlanceModifier.height(6.dp))
                if (pin == null) {
                    Text(
                        text = "No active parking pin",
                        style = TextStyle(color = WidgetTextMuted, fontSize = 12.sp)
                    )
                } else {
                    Text(
                        text = if (remainingMin != null) "${remainingMin} min left" else "Pinned (No timer)",
                        style = TextStyle(color = WidgetMintAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = pin.floorOrZoneNote.ifBlank { pin.carName },
                        maxLines = 2,
                        style = TextStyle(color = WidgetTextWhite, fontSize = 12.sp),
                        modifier = GlanceModifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

class ParkingMeterWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ParkingMeterWidget()
}
