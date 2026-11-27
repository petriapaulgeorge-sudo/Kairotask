package com.kairotask.app.receiver

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.kairotask.app.core.engine.ActiveCallEvent
import com.kairotask.app.core.model.CallDirection
import com.kairotask.app.engine.ContextRuntimeCoordinator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 100% local phone state receiver detecting Incoming, Outgoing, and Missed calls
 * to surface talking-point notifications and InCallOverlayService.
 * Degrades gracefully when READ_PHONE_STATE is denied.
 */
@AndroidEntryPoint
class CallStateReceiver : BroadcastReceiver() {

    @Inject lateinit var runtimeCoordinator: ContextRuntimeCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return
        }

        val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        val direction = when (stateStr) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                wasRinging = true
                CallDirection.INCOMING
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                val dir = if (wasRinging) CallDirection.INCOMING else CallDirection.OUTGOING
                wasAnswered = true
                dir
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                val missed = wasRinging && !wasAnswered
                wasRinging = false
                wasAnswered = false
                if (missed) CallDirection.MISSED else return
            }
            else -> return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runtimeCoordinator.onCallStateEvent(
                    ActiveCallEvent(
                        direction = direction,
                        phoneNumber = number,
                        isUnknownCaller = number.isNullOrBlank(),
                        timestampEpochMs = System.currentTimeMillis()
                    )
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        @Volatile private var wasRinging = false
        @Volatile private var wasAnswered = false
    }
}
