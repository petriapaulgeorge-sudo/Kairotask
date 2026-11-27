package com.kairotask.app.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class PlaceCategory(
    val displayName: String,
    val defaultIconKey: String,
    val defaultColorHex: Long
) {
    HOME("Home", "home", 0xFF4F46E5),
    WORK("Work", "work", 0xFF3730A3),
    GYM("Gym", "fitness", 0xFF10B981),
    FRIENDS("Friends", "group", 0xFF8B5CF6),
    PARENTS("Parents", "family", 0xFFF59E0B),
    KIDS("Kids / School", "school", 0xFFEC4899),
    SUPERMARKET("Supermarket", "shopping_cart", 0xFF06B6D4),
    PHARMACY("Pharmacy", "local_pharmacy", 0xFFEF4444),
    MECHANIC("Mechanic", "build", 0xFF64748B),
    BANK("Bank", "account_balance", 0xFF0EA5E9),
    CUSTOM("Custom", "place", 0xFF6366F1)
}

@Serializable
data class SmartPlace(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: PlaceCategory = PlaceCategory.CUSTOM,
    val latitude: Double,
    val longitude: Double,
    val entryRadiusMeters: Float = DEFAULT_ENTRY_RADIUS_METERS,
    val wifiSsid: String? = null,
    val wifiBssid: String? = null,
    val address: String = "",
    val iconKey: String = category.defaultIconKey,
    val colorHex: Long = category.defaultColorHex,
    val visitCount: Int = 0,
    val lastEnteredAtEpochMs: Long? = null,
    val lastExitedAtEpochMs: Long? = null,
    val isCurrentlyInside: Boolean = false
) {
    /**
     * Hysteresis buffer prevents boundary jitter and GPS drift flip-flops.
     */
    val exitRadiusMeters: Float
        get() = entryRadiusMeters + HYSTERESIS_BUFFER_METERS

    val clampedEntryRadiusMeters: Float
        get() = entryRadiusMeters.coerceIn(MIN_RADIUS_METERS, MAX_RADIUS_METERS)

    companion object {
        const val MIN_RADIUS_METERS = 30f
        const val MAX_RADIUS_METERS = 2000f
        const val DEFAULT_ENTRY_RADIUS_METERS = 100f
        const val HYSTERESIS_BUFFER_METERS = 50f
    }
}

@Serializable
data class CarBluetoothProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val macAddress: String,
    val isHeadUnit: Boolean = true,
    val exitDelaySeconds: Int = DEFAULT_EXIT_DELAY_SECONDS,
    val autoParkingPinEnabled: Boolean = true,
    val isConnected: Boolean = false,
    val lastConnectedAtEpochMs: Long? = null,
    val lastDisconnectedAtEpochMs: Long? = null
) {
    companion object {
        const val DEFAULT_EXIT_DELAY_SECONDS = 45
    }
}

@Serializable
enum class NfcActionType(val displayName: String) {
    TRIGGER_TASKS("Trigger Linked Tasks"),
    COMPLETE_TASKS("Complete Linked Tasks"),
    TOGGLE_FOCUS_MODE("Toggle Vacation/Focus Mode")
}

@Serializable
data class NfcTagAnchor(
    val id: String = UUID.randomUUID().toString(),
    val tagUid: String,
    val label: String,
    val actionType: NfcActionType = NfcActionType.TRIGGER_TASKS,
    val linkedTaskIds: List<String> = emptyList(),
    val linkedPlaceId: String? = null
)

@Serializable
data class ParkingPin(
    val id: String = UUID.randomUUID().toString(),
    val carProfileId: String,
    val carName: String,
    val latitude: Double,
    val longitude: Double,
    val parkedAtEpochMs: Long = System.currentTimeMillis(),
    val floorOrZoneNote: String = "",
    val meterExpiresAtEpochMs: Long? = null,
    val isActive: Boolean = true
)
