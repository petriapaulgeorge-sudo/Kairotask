package com.kairotask.app.core.model

import kotlin.math.*

/**
 * Pure Kotlin spherical geodesy helpers for geofence hysteresis,
 * Walk-to-Car compass bearing, and En-Route Corridor detour alerts.
 */
object GeoMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2).pow(2) + cos(radLat1) * cos(radLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Initial compass bearing in degrees [0, 360) from (lat1, lon1) to (lat2, lon2).
     */
    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)

        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        val theta = atan2(y, x)
        return (Math.toDegrees(theta) + 360.0) % 360.0
    }

    /**
     * Smallest angular difference between two compass headings in degrees [0, 180].
     */
    fun headingDeltaDegrees(headingA: Double, headingB: Double): Double {
        val diff = abs(((headingA - headingB + 540.0) % 360.0) - 180.0)
        return diff
    }

    /**
     * Computes perpendicular cross-track detour distance from the driver's current ray
     * (position + headingDegrees) to a target place, returning null if the place is behind the driver
     * or farther ahead than maxLookaheadMeters.
     */
    fun forwardCorridorDetourMeters(
        currentLat: Double,
        currentLon: Double,
        headingDegrees: Double,
        targetLat: Double,
        targetLon: Double,
        maxLookaheadMeters: Double = 5_000.0
    ): Double? {
        val dist = distanceMeters(currentLat, currentLon, targetLat, targetLon)
        if (dist > maxLookaheadMeters) return null

        val targetBearing = bearingDegrees(currentLat, currentLon, targetLat, targetLon)
        val delta = headingDeltaDegrees(headingDegrees, targetBearing)
        // Must be generally ahead of driver (< 75 deg off nose)
        if (delta > 75.0) return null

        val angularDist = dist / EARTH_RADIUS_METERS
        val crossTrack = abs(asin(sin(angularDist) * sin(Math.toRadians(delta))) * EARTH_RADIUS_METERS)
        return crossTrack
    }
}

/**
 * 100% offline NOAA sunrise/sunset approximation returning local minutes-of-day [0..1439].
 */
object SolarCalculator {

    data class SolarTimes(
        val sunriseMinuteOfDay: Int,
        val sunsetMinuteOfDay: Int
    )

    fun calculateSolarTimes(
        latitude: Double,
        longitude: Double,
        dayOfYear: Int,
        timezoneOffsetHours: Double
    ): SolarTimes {
        val sunrise = computeEventMinute(latitude, longitude, dayOfYear, timezoneOffsetHours, isSunrise = true)
        val sunset = computeEventMinute(latitude, longitude, dayOfYear, timezoneOffsetHours, isSunrise = false)
        return SolarTimes(sunrise, sunset)
    }

    private fun computeEventMinute(
        latitude: Double,
        longitude: Double,
        dayOfYear: Int,
        tzOffsetHours: Double,
        isSunrise: Boolean
    ): Int {
        val zenith = 90.833 // Official civil sunrise/sunset zenith
        val lngHour = longitude / 15.0
        val t = if (isSunrise) {
            dayOfYear + ((6.0 - lngHour) / 24.0)
        } else {
            dayOfYear + ((18.0 - lngHour) / 24.0)
        }

        val m = (0.9856 * t) - 3.289
        var l = m + (1.916 * sin(Math.toRadians(m))) + (0.020 * sin(Math.toRadians(2 * m))) + 282.634
        l = normalizeDegrees(l)

        var ra = Math.toDegrees(atan(0.91764 * tan(Math.toRadians(l))))
        ra = normalizeDegrees(ra)

        val lQuadrant = floor(l / 90.0) * 90.0
        val raQuadrant = floor(ra / 90.0) * 90.0
        ra = (ra + (lQuadrant - raQuadrant)) / 15.0

        val sinDec = 0.39782 * sin(Math.toRadians(l))
        val cosDec = cos(asin(sinDec))

        val cosH = (cos(Math.toRadians(zenith)) - (sinDec * sin(Math.toRadians(latitude)))) /
            (cosDec * cos(Math.toRadians(latitude)))

        // Polar fallback (midnight sun / polar night)
        if (cosH > 1.0) return if (isSunrise) 12 * 60 else 12 * 60
        if (cosH < -1.0) return if (isSunrise) 0 else 23 * 60 + 59

        val h = if (isSunrise) {
            (360.0 - Math.toDegrees(acos(cosH))) / 15.0
        } else {
            Math.toDegrees(acos(cosH)) / 15.0
        }

        val localMeanTime = h + ra - (0.06571 * t) - 6.622
        var utc = (localMeanTime - lngHour) % 24.0
        if (utc < 0) utc += 24.0

        var localHours = (utc + tzOffsetHours) % 24.0
        if (localHours < 0) localHours += 24.0

        return (localHours * 60.0).roundToInt().coerceIn(0, 1439)
    }

    private fun normalizeDegrees(angle: Double): Double {
        var res = angle % 360.0
        if (res < 0) res += 360.0
        return res
    }
}
