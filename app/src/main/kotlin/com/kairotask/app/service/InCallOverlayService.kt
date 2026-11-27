package com.kairotask.app.service

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kairotask.app.MainActivity
import com.kairotask.app.core.ui.theme.KairotaskColors
import com.kairotask.app.core.ui.theme.KairotaskTheme

/**
 * Compact, draggable SYSTEM_ALERT_WINDOW Jetpack Compose overlay shown during active phone calls,
 * surfacing talking points, checklist items, and 1-tap jump to encrypted vault attachments.
 * Gracefully stops itself if SYSTEM_ALERT_WINDOW permission is not granted.
 */
class InCallOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val caller = intent?.getStringExtra(EXTRA_CALLER_NAME) ?: "Active Call"
        val title = intent?.getStringExtra(EXTRA_TASK_TITLE) ?: "Call Talking Points"
        val notes = intent?.getStringExtra(EXTRA_TASK_NOTES) ?: ""
        val items = intent?.getStringArrayListExtra(EXTRA_CHECKLIST_ITEMS).orEmpty()
        val attachmentCount = intent?.getIntExtra(EXTRA_ATTACHMENT_COUNT, 0) ?: 0

        showDraggableCard(caller, title, notes, items, attachmentCount)
        return START_NOT_STICKY
    }

    private fun showDraggableCard(
        caller: String,
        title: String,
        notes: String,
        checklist: List<String>,
        attachmentCount: Int
    ) {
        removeOverlay()

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 180
        }

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@InCallOverlayService)
            setViewTreeSavedStateRegistryOwner(this@InCallOverlayService)
            setContent {
                KairotaskTheme(darkTheme = true) {
                    InCallFloatingCard(
                        caller = caller,
                        title = title,
                        notes = notes,
                        checklist = checklist,
                        attachmentCount = attachmentCount,
                        onOpenVault = {
                            val launch = Intent(this@InCallOverlayService, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(launch)
                            stopSelf()
                        },
                        onDismiss = { stopSelf() }
                    )
                }
            }

            var startX = 0
            var startY = 0
            var touchX = 0f
            var touchY = 0f
            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = layoutParams.x
                        startY = layoutParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                        false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        layoutParams.x = startX + (event.rawX - touchX).toInt()
                        layoutParams.y = startY + (event.rawY - touchY).toInt()
                        runCatching { windowManager?.updateViewLayout(this, layoutParams) }
                        true
                    }
                    else -> false
                }
            }
        }

        overlayView = composeView
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        runCatching { windowManager?.addView(composeView, layoutParams) }
    }

    private fun removeOverlay() {
        overlayView?.let { v -> runCatching { windowManager?.removeView(v) } }
        overlayView = null
    }

    override fun onDestroy() {
        removeOverlay()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_TASK_NOTES = "extra_task_notes"
        const val EXTRA_CHECKLIST_ITEMS = "extra_checklist_items"
        const val EXTRA_ATTACHMENT_COUNT = "extra_attachment_count"
    }
}

@Composable
private fun InCallFloatingCard(
    caller: String,
    title: String,
    notes: String,
    checklist: List<String>,
    attachmentCount: Int,
    onOpenVault: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KairotaskColors.VaultObsidian.copy(alpha = 0.96f),
        border = BorderStroke(1.5.dp, KairotaskColors.KairosAmber),
        modifier = Modifier.width(290.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Call, contentDescription = null, tint = KairotaskColors.EmeraldMint, modifier = Modifier.size(16.dp))
                    Text("Call • $caller", style = MaterialTheme.typography.labelMedium, color = KairotaskColors.KairosAmber)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }

            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            if (notes.isNotBlank()) {
                Text(notes, style = MaterialTheme.typography.bodySmall, color = KairotaskColors.SlateTextMuted)
            }
            checklist.take(4).forEach { item ->
                Text("• $item", style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
            if (attachmentCount > 0) {
                FilledTonalButton(
                    onClick = onOpenVault,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open $attachmentCount Encrypted Vault File(s)")
                }
            }
        }
    }
}
