package com.kairotask.app.service

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.kairotask.app.core.engine.LocationFix
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.engine.ContextRuntimeCoordinator
import com.kairotask.app.notification.KairotaskNotificationManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State-aware foreground ContextMonitorService feeding live GPS speed, bearing, and geofence
 * updates into ContextRuntimeCoordinator. Degrades gracefully if location permission is denied.
 */
@AndroidEntryPoint
class ContextMonitorService : Service() {

    @Inject lateinit var runtimeCoordinator: ContextRuntimeCoordinator
    @Inject lateinit var notificationManager: KairotaskNotificationManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var fusedClient: FusedLocationProviderClient? = null
    private var locationCallback: LocationCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notificationManager.ensureChannelsCreated()
        val ongoingNotification = NotificationCompat.Builder(this, KairotaskNotificationManager.CHANNEL_MONITOR)
            .setSmallIcon(UiR.drawable.ic_launcher_monochrome)
            .setContentTitle("Kairotask Context Engine")
            .setContentText("Monitoring local Smart Places & anchors (zero-cloud)")
            .setOngoing(true)
            .build()

        startForeground(FOREGROUND_ID, ongoingNotification)
        startLocationUpdatesIfPermitted()
        return START_STICKY
    }

    private fun startLocationUpdatesIfPermitted() {
        val hasFine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) return

        val client = LocationServices.getFusedLocationProviderClient(this)
        fusedClient = client

        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60_000L)
            .setMinUpdateIntervalMillis(20_000L)
            .setMinUpdateDistanceMeters(25f)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val fix = LocationFix(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    speedKmh = loc.speed * 3.6f,
                    bearingDegrees = if (loc.hasBearing()) loc.bearing else null,
                    accuracyMeters = loc.accuracy,
                    timestampEpochMs = loc.time
                )
                serviceScope.launch {
                    runtimeCoordinator.onLocationOrWifiUpdate(location = fix)
                }
            }
        }
        locationCallback = callback
        runCatching {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }
    }

    override fun onDestroy() {
        locationCallback?.let { cb -> fusedClient?.removeLocationUpdates(cb) }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val FOREGROUND_ID = 4101
    }
}
