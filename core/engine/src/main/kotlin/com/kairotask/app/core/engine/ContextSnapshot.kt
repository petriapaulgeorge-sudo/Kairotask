package com.kairotask.app.core.engine

import com.kairotask.app.core.model.CallDirection
import com.kairotask.app.core.model.GlobalAutomationSettings
import com.kairotask.app.core.model.SmartPlace

enum class DetectedActivityType(val displayName: String) {
    STILL("Stationary"),
    WALKING("Walking"),
    RUNNING("Running"),
    ON_BICYCLE("Cycling"),
    IN_VEHICLE("In Vehicle"),
    UNKNOWN("Unknown")
}

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float = 0f,
    val bearingDegrees: Float? = null,
    val accuracyMeters: Float = 10f,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

data class PlacePresenceState(
    val placeId: String,
    val isInside: Boolean = false,
    val enteredAtEpochMs: Long? = null,
    val exitedAtEpochMs: Long? = null,
    val previousExitBeforeArrivalEpochMs: Long? = null,
    val confirmedByWifiBssid: Boolean = false,
    val visitCount: Int = 0
)

data class ActiveCallEvent(
    val direction: CallDirection,
    val contactName: String? = null,
    val phoneNumber: String? = null,
    val contactGroups: Set<String> = emptySet(),
    val isUnknownCaller: Boolean = false,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

data class IncomingMessageEvent(
    val packageName: String,
    val senderName: String,
    val messageBody: String,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

data class NfcTapEvent(
    val tagUid: String,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

data class CarSessionState(
    val connectedProfileId: String? = null,
    val disconnectedProfileId: String? = null,
    val disconnectedAtEpochMs: Long? = null
)

data class ContextSnapshot(
    val nowEpochMs: Long,
    val minuteOfDay: Int,
    val dayOfWeekIso: Int,
    val dayOfYear: Int = 180,
    val timezoneOffsetHours: Double = 0.0,
    val currentLocation: LocationFix? = null,
    val detectedActivity: DetectedActivityType = DetectedActivityType.STILL,
    val connectedWifiBssid: String? = null,
    val connectedWifiSsid: String? = null,
    val places: Map<String, SmartPlace> = emptyMap(),
    val placePresence: Map<String, PlacePresenceState> = emptyMap(),
    val justArrivedPlaceIds: Set<String> = emptySet(),
    val justLeftPlaceIds: Set<String> = emptySet(),
    val carState: CarSessionState = CarSessionState(),
    val carJustConnectedProfileId: String? = null,
    val activeCall: ActiveCallEvent? = null,
    val incomingMessage: IncomingMessageEvent? = null,
    val nfcTap: NfcTapEvent? = null,
    val globalSettings: GlobalAutomationSettings = GlobalAutomationSettings()
)
