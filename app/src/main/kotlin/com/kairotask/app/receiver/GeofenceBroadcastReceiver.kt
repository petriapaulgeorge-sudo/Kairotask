package com.kairotask.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.GeofencingEvent
import com.kairotask.app.core.engine.LocationFix
import com.kairotask.app.engine.ContextRuntimeCoordinator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class GeofenceBroadcastReceiver : BroadcastReceiver() {

    @Inject lateinit var runtimeCoordinator: ContextRuntimeCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val loc = event.triggeringLocation ?: return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runtimeCoordinator.onLocationOrWifiUpdate(
                    location = LocationFix(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        speedKmh = loc.speed * 3.6f,
                        bearingDegrees = if (loc.hasBearing()) loc.bearing else null,
                        accuracyMeters = loc.accuracy,
                        timestampEpochMs = loc.time
                    )
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
