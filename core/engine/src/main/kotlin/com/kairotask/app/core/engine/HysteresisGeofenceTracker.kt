package com.kairotask.app.core.engine

import com.kairotask.app.core.model.GeoMath
import com.kairotask.app.core.model.SmartPlace

enum class PlaceTransition {
    NONE,
    ENTERED,
    EXITED
}

data class PlacePresenceUpdate(
    val state: PlacePresenceState,
    val transition: PlaceTransition,
    val distanceMeters: Double?
)

/**
 * Evaluates place entry/exit with:
 * 1) Indoor Wi-Fi BSSID / SSID anchoring (instant arrival confirmation & anti-drift lock).
 * 2) Automatic Hysteresis Buffer (exitRadiusMeters = entryRadiusMeters + 50m).
 */
class HysteresisGeofenceTracker {

    fun updatePlacePresence(
        place: SmartPlace,
        previous: PlacePresenceState?,
        location: LocationFix?,
        connectedWifiBssid: String?,
        connectedWifiSsid: String?,
        nowEpochMs: Long
    ): PlacePresenceUpdate {
        val current = previous ?: PlacePresenceState(
            placeId = place.id,
            isInside = place.isCurrentlyInside,
            enteredAtEpochMs = place.lastEnteredAtEpochMs,
            exitedAtEpochMs = place.lastExitedAtEpochMs,
            visitCount = place.visitCount
        )

        val wifiMatched = matchesWifiAnchor(place, connectedWifiBssid, connectedWifiSsid)
        val distance = location?.let {
            GeoMath.distanceMeters(it.latitude, it.longitude, place.latitude, place.longitude)
        }

        // Wi-Fi anchor guarantees indoor presence and suppresses GPS drift exits
        if (wifiMatched) {
            return if (!current.isInside) {
                PlacePresenceUpdate(
                    state = current.copy(
                        isInside = true,
                        enteredAtEpochMs = nowEpochMs,
                        previousExitBeforeArrivalEpochMs = current.exitedAtEpochMs,
                        confirmedByWifiBssid = true,
                        visitCount = current.visitCount + 1
                    ),
                    transition = PlaceTransition.ENTERED,
                    distanceMeters = distance
                )
            } else {
                PlacePresenceUpdate(
                    state = current.copy(confirmedByWifiBssid = true),
                    transition = PlaceTransition.NONE,
                    distanceMeters = distance
                )
            }
        }

        if (distance == null) {
            return PlacePresenceUpdate(
                state = current.copy(confirmedByWifiBssid = false),
                transition = PlaceTransition.NONE,
                distanceMeters = null
            )
        }

        return if (!current.isInside) {
            if (distance <= place.clampedEntryRadiusMeters) {
                PlacePresenceUpdate(
                    state = current.copy(
                        isInside = true,
                        enteredAtEpochMs = nowEpochMs,
                        previousExitBeforeArrivalEpochMs = current.exitedAtEpochMs,
                        confirmedByWifiBssid = false,
                        visitCount = current.visitCount + 1
                    ),
                    transition = PlaceTransition.ENTERED,
                    distanceMeters = distance
                )
            } else {
                PlacePresenceUpdate(
                    state = current.copy(confirmedByWifiBssid = false),
                    transition = PlaceTransition.NONE,
                    distanceMeters = distance
                )
            }
        } else {
            // Must exceed entryRadius + 50m hysteresis buffer to exit
            if (distance > place.exitRadiusMeters) {
                PlacePresenceUpdate(
                    state = current.copy(
                        isInside = false,
                        exitedAtEpochMs = nowEpochMs,
                        confirmedByWifiBssid = false
                    ),
                    transition = PlaceTransition.EXITED,
                    distanceMeters = distance
                )
            } else {
                PlacePresenceUpdate(
                    state = current.copy(confirmedByWifiBssid = false),
                    transition = PlaceTransition.NONE,
                    distanceMeters = distance
                )
            }
        }
    }

    fun matchesWifiAnchor(
        place: SmartPlace,
        connectedWifiBssid: String?,
        connectedWifiSsid: String?
    ): Boolean {
        val targetBssid = place.wifiBssid?.trim()?.takeIf { it.isNotEmpty() }
        val targetSsid = place.wifiSsid?.trim()?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() }

        if (targetBssid != null && !connectedWifiBssid.isNullOrBlank()) {
            if (targetBssid.equals(connectedWifiBssid.trim(), ignoreCase = true)) {
                return true
            }
        }
        if (targetBssid == null && targetSsid != null && !connectedWifiSsid.isNullOrBlank()) {
            val cleaned = connectedWifiSsid.trim().removeSurrounding("\"")
            if (targetSsid.equals(cleaned, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
