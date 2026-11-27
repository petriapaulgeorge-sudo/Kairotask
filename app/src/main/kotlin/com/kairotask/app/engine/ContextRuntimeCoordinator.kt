package com.kairotask.app.engine

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.*
import com.kairotask.app.core.model.*
import com.kairotask.app.notification.KairotaskNotificationManager
import com.kairotask.app.service.InCallOverlayService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates live context events from GPS/Geofences, Car Bluetooth, Phone Calls,
 * Local Messaging Notification Listener, NFC tags, and WorkManager into TriggerEvaluationEngine.
 */
@Singleton
class ContextRuntimeCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: KairotaskRepository,
    private val geofenceTracker: HysteresisGeofenceTracker,
    private val evaluationEngine: TriggerEvaluationEngine,
    private val notificationManager: KairotaskNotificationManager
) {
    private val mutex = Mutex()
    private val presenceCache = mutableMapOf<String, PlacePresenceState>()

    @Volatile private var lastLocation: LocationFix? = null
    @Volatile private var lastActivity: DetectedActivityType = DetectedActivityType.STILL
    @Volatile private var lastWifiBssid: String? = null
    @Volatile private var lastWifiSsid: String? = null
    @Volatile private var carSession = CarSessionState()

    suspend fun onLocationOrWifiUpdate(
        location: LocationFix? = null,
        activity: DetectedActivityType? = null,
        wifiBssid: String? = null,
        wifiSsid: String? = null
    ) = mutex.withLock {
        if (location != null) lastLocation = location
        if (activity != null) lastActivity = activity
        if (wifiBssid != null) lastWifiBssid = wifiBssid
        if (wifiSsid != null) lastWifiSsid = wifiSsid

        val now = System.currentTimeMillis()
        val places = repository.getAllPlaces()
        val arrived = mutableSetOf<String>()
        val left = mutableSetOf<String>()

        places.forEach { place ->
            val update = geofenceTracker.updatePlacePresence(
                place = place,
                previous = presenceCache[place.id],
                location = lastLocation,
                connectedWifiBssid = lastWifiBssid,
                connectedWifiSsid = lastWifiSsid,
                nowEpochMs = now
            )
            presenceCache[place.id] = update.state
            when (update.transition) {
                PlaceTransition.ENTERED -> {
                    arrived += place.id
                    repository.upsertPlace(
                        place.copy(
                            isCurrentlyInside = true,
                            lastEnteredAtEpochMs = now,
                            visitCount = update.state.visitCount
                        )
                    )
                }
                PlaceTransition.EXITED -> {
                    left += place.id
                    repository.upsertPlace(
                        place.copy(
                            isCurrentlyInside = false,
                            lastExitedAtEpochMs = now
                        )
                    )
                }
                PlaceTransition.NONE -> Unit
            }
        }

        evaluateAndDispatchLocked(
            nowMs = now,
            justArrivedPlaceIds = arrived,
            justLeftPlaceIds = left
        )
    }

    suspend fun onCarBluetoothConnectionChanged(macAddress: String, connected: Boolean) = mutex.withLock {
        val now = System.currentTimeMillis()
        val profiles = repository.getAllCarProfiles()
        val matchedCar = profiles.firstOrNull {
            it.isHeadUnit && it.macAddress.equals(macAddress, ignoreCase = true)
        } ?: return@withLock

        if (connected) {
            carSession = CarSessionState(connectedProfileId = matchedCar.id)
            repository.upsertCarProfile(matchedCar.copy(isConnected = true, lastConnectedAtEpochMs = now))
            evaluateAndDispatchLocked(nowMs = now, carJustConnectedProfileId = matchedCar.id)
        } else {
            carSession = CarSessionState(
                connectedProfileId = null,
                disconnectedProfileId = matchedCar.id,
                disconnectedAtEpochMs = now
            )
            repository.upsertCarProfile(matchedCar.copy(isConnected = false, lastDisconnectedAtEpochMs = now))

            // Automatically drop GPS Parking Pin on Car BT disconnect!
            if (matchedCar.autoParkingPinEnabled) {
                val loc = lastLocation
                val fallbackPlace = repository.getAllPlaces().firstOrNull { it.isCurrentlyInside }
                val lat = loc?.latitude ?: fallbackPlace?.latitude ?: 37.7749
                val lon = loc?.longitude ?: fallbackPlace?.longitude ?: -122.4194
                repository.saveActiveParkingPin(
                    ParkingPin(
                        carProfileId = matchedCar.id,
                        carName = matchedCar.name,
                        latitude = lat,
                        longitude = lon,
                        parkedAtEpochMs = now,
                        floorOrZoneNote = "Auto-pinned on ${matchedCar.name} disconnect",
                        isActive = true
                    )
                )
            }
            evaluateAndDispatchLocked(nowMs = now)
        }
    }

    suspend fun onCallStateEvent(callEvent: ActiveCallEvent) = mutex.withLock {
        val now = System.currentTimeMillis()
        val firedTasks = evaluateAndDispatchLocked(nowMs = now, activeCall = callEvent)

        // Launch compact draggable In-Call Floating Overlay if permission granted and call tasks matched
        if (firedTasks.isNotEmpty() && Settings.canDrawOverlays(context)) {
            val topTask = firedTasks.first()
            val intent = Intent(context, InCallOverlayService::class.java).apply {
                putExtra(InCallOverlayService.EXTRA_CALLER_NAME, callEvent.contactName ?: callEvent.phoneNumber ?: "Active Call")
                putExtra(
                    InCallOverlayService.EXTRA_TASK_TITLE,
                    if (topTask.isPrivate) "🔒 Private Talking Points (Unlock Vault)" else "${topTask.emoji} ${topTask.title}"
                )
                putExtra(InCallOverlayService.EXTRA_TASK_NOTES, if (topTask.isPrivate) "" else topTask.notes)
                putStringArrayListExtra(
                    InCallOverlayService.EXTRA_CHECKLIST_ITEMS,
                    ArrayList(if (topTask.isPrivate) emptyList() else topTask.checklist.map { it.text })
                )
                putExtra(InCallOverlayService.EXTRA_ATTACHMENT_COUNT, topTask.attachments.size)
            }
            runCatching { context.startService(intent) }
        }
    }

    suspend fun onLocalMessageReceived(event: IncomingMessageEvent) = mutex.withLock {
        evaluateAndDispatchLocked(nowMs = event.timestampEpochMs, incomingMessage = event)
    }

    suspend fun onNfcTagTapped(tagUid: String) = mutex.withLock {
        val now = System.currentTimeMillis()
        val anchor = repository.findNfcTagByUid(tagUid)
        if (anchor != null) {
            when (anchor.actionType) {
                NfcActionType.TOGGLE_FOCUS_MODE -> {
                    repository.updateSettings { it.copy(vacationFocusModeEnabled = !it.vacationFocusModeEnabled) }
                }
                NfcActionType.COMPLETE_TASKS -> {
                    anchor.linkedTaskIds.forEach { tid ->
                        repository.getTaskById(tid)?.let { task ->
                            repository.upsertTask(RecurrenceCalculator.completeTask(task, now))
                        }
                    }
                }
                NfcActionType.TRIGGER_TASKS -> Unit
            }
        }
        evaluateAndDispatchLocked(nowMs = now, nfcTap = NfcTapEvent(tagUid = tagUid, timestampEpochMs = now))
    }

    suspend fun runPeriodicEvaluation() = mutex.withLock {
        evaluateAndDispatchLocked(nowMs = System.currentTimeMillis())
    }

    private suspend fun evaluateAndDispatchLocked(
        nowMs: Long,
        justArrivedPlaceIds: Set<String> = emptySet(),
        justLeftPlaceIds: Set<String> = emptySet(),
        carJustConnectedProfileId: String? = null,
        activeCall: ActiveCallEvent? = null,
        incomingMessage: IncomingMessageEvent? = null,
        nfcTap: NfcTapEvent? = null
    ): List<Task> {
        val tasks = repository.getAllTasks()
        val places = repository.getAllPlaces()
        val settings = repository.getSettings()

        val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
        val tzOffsetHours = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(nowMs)).totalSeconds / 3600.0

        val presenceMap = places.associate { p ->
            p.id to (presenceCache[p.id] ?: PlacePresenceState(
                placeId = p.id,
                isInside = p.isCurrentlyInside,
                enteredAtEpochMs = p.lastEnteredAtEpochMs,
                exitedAtEpochMs = p.lastExitedAtEpochMs,
                visitCount = p.visitCount
            ))
        }

        val snapshot = ContextSnapshot(
            nowEpochMs = nowMs,
            minuteOfDay = ldt.hour * 60 + ldt.minute,
            dayOfWeekIso = ldt.dayOfWeek.value,
            dayOfYear = ldt.dayOfYear,
            timezoneOffsetHours = tzOffsetHours,
            currentLocation = lastLocation,
            detectedActivity = lastActivity,
            connectedWifiBssid = lastWifiBssid,
            connectedWifiSsid = lastWifiSsid,
            places = places.associateBy { it.id },
            placePresence = presenceMap,
            justArrivedPlaceIds = justArrivedPlaceIds,
            justLeftPlaceIds = justLeftPlaceIds,
            carState = carSession,
            carJustConnectedProfileId = carJustConnectedProfileId,
            activeCall = activeCall,
            incomingMessage = incomingMessage,
            nfcTap = nfcTap,
            globalSettings = settings
        )

        val fired = mutableListOf<Task>()
        val results = evaluationEngine.evaluateBatch(tasks, snapshot, isDryRun = false)
        for (res in results) {
            val task = tasks.firstOrNull { it.id == res.taskId } ?: continue
            if (res.shouldFire) {
                fired += task
                repository.recordAuditEntry(res.auditEntry)
                val mutated = res.mutatedTask
                val toPersist = if (mutated != null) {
                    mutated.copy(
                        lastTriggeredAtEpochMs = nowMs,
                        updatedAtEpochMs = nowMs
                    )
                } else {
                    task.copy(
                        status = TaskStatus.ACTIVE,
                        snoozedUntilEpochMs = null,
                        snoozeTargetPlaceId = null,
                        snoozeUntilCar = false,
                        lastTriggeredAtEpochMs = nowMs,
                        updatedAtEpochMs = nowMs
                    )
                }
                repository.upsertTask(toPersist)
                notificationManager.showTriggeredTaskNotification(toPersist, res.reason)
            } else if (res.reason.contains("drive-by", ignoreCase = true) ||
                res.reason.contains("Cooldown", ignoreCase = true) ||
                res.reason.contains("Quiet Hours", ignoreCase = true)
            ) {
                repository.recordAuditEntry(res.auditEntry)
            }
        }

        // Evaluate Smart Birthdays & Pre-Birthday Contextual Gift Alerts
        val today = ldt.toLocalDate()
        val birthdays = runCatching { repository.getAllBirthdays() }.getOrDefault(emptyList())
        val existingTaskIds = tasks.map { it.id }.toSet()
        val shoppingPlace = places.firstOrNull {
            it.category == PlaceCategory.SUPERMARKET ||
                it.name.contains("market", ignoreCase = true) ||
                it.name.contains("mall", ignoreCase = true)
        }

        for (birthday in birthdays) {
            // 1. Pre-birthday gift reminder task (e.g. 3 days earlier bound to @Market / @Mall)
            val giftTask = BirthdaySyncManager.buildPreBirthdayGiftTask(
                birthday = birthday,
                today = today,
                shoppingPlace = shoppingPlace
            )
            if (giftTask != null && giftTask.id !in existingTaskIds) {
                repository.upsertTask(giftTask)
            }

            // 2. Context-aware birthday wish notification (once per birthday per calendar day)
            val dailyKey = "${birthday.id}_${today}"
            if (dailyKey !in firedBirthdayNotificationsToday &&
                BirthdaySyncManager.shouldFireBirthdayReminder(birthday, snapshot, today)
            ) {
                firedBirthdayNotificationsToday += dailyKey
                val age = BirthdaySyncManager.calculateTurningAge(birthday, today)
                notificationManager.showBirthdayNotification(birthday, age)
            }
        }

        return fired
    }

    private val firedBirthdayNotificationsToday = mutableSetOf<String>()
}
