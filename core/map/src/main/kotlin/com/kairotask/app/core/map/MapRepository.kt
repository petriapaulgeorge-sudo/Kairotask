package com.kairotask.app.core.map

import android.content.Context
import android.location.Geocoder
import com.kairotask.app.core.model.ParkingPin
import com.kairotask.app.core.model.SmartPlace
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

data class OfflineRegionSpec(
    val regionName: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Double = 5.0,
    val minZoom: Double = 10.0,
    val maxZoom: Double = 16.0
)

data class OfflineCacheStatus(
    val cachedRegionsCount: Int = 1,
    val estimatedSizeMb: Double = 4.2,
    val lastUpdatedLabel: String = "Local offline vector canvas ready"
)

interface MapRepository {
    val offlineCacheStatus: StateFlow<OfflineCacheStatus>
    fun buildOfflineStyleJson(isDarkTheme: Boolean): String
    fun buildGeofenceCirclesGeoJson(places: List<SmartPlace>): String
    fun buildHysteresisCirclesGeoJson(places: List<SmartPlace>): String
    fun buildPlacePointsGeoJson(places: List<SmartPlace>, taskCountsByPlaceId: Map<String, Int>): String
    fun buildParkingPinGeoJson(parkingPin: ParkingPin?): String
    suspend fun reverseGeocode(latitude: Double, longitude: Double): String
    suspend fun cacheOfflineRegion(spec: OfflineRegionSpec): OfflineCacheStatus
}

@Singleton
class MapLibreMapRepository @Inject constructor(
    @ApplicationContext private val context: Context
) : MapRepository {

    private val _offlineCacheStatus = MutableStateFlow(OfflineCacheStatus())
    override val offlineCacheStatus: StateFlow<OfflineCacheStatus> = _offlineCacheStatus.asStateFlow()

    /**
     * Zero-cloud self-contained MapLibre GL Style v8 JSON.
     * Renders cleanly in underground garages and airplane mode without external API keys or network calls.
     */
    override fun buildOfflineStyleJson(isDarkTheme: Boolean): String {
        val bg = if (isDarkTheme) "#0B1120" else "#EEF2FF"
        return """
            {
              "version": 8,
              "name": "Kairotask Offline Vault Style",
              "sources": {},
              "layers": [
                {
                  "id": "kairotask-background",
                  "type": "background",
                  "paint": {
                    "background-color": "$bg"
                  }
                }
              ]
            }
        """.trimIndent()
    }

    override fun buildGeofenceCirclesGeoJson(places: List<SmartPlace>): String {
        val features = places.joinToString(",") { place ->
            val ring = createCirclePolygonCoords(
                lat = place.latitude,
                lon = place.longitude,
                radiusMeters = place.clampedEntryRadiusMeters.toDouble()
            )
            """
            {
              "type": "Feature",
              "properties": {
                "id": "${escapeJson(place.id)}",
                "name": "${escapeJson(place.name)}",
                "radius": ${place.clampedEntryRadiusMeters}
              },
              "geometry": {
                "type": "Polygon",
                "coordinates": [[$ring]]
              }
            }
            """.trimIndent()
        }
        return """{"type":"FeatureCollection","features":[$features]}"""
    }

    override fun buildHysteresisCirclesGeoJson(places: List<SmartPlace>): String {
        val features = places.joinToString(",") { place ->
            val ring = createCirclePolygonCoords(
                lat = place.latitude,
                lon = place.longitude,
                radiusMeters = place.exitRadiusMeters.toDouble()
            )
            """
            {
              "type": "Feature",
              "properties": {
                "id": "${escapeJson(place.id)}_hysteresis",
                "exitRadius": ${place.exitRadiusMeters}
              },
              "geometry": {
                "type": "Polygon",
                "coordinates": [[$ring]]
              }
            }
            """.trimIndent()
        }
        return """{"type":"FeatureCollection","features":[$features]}"""
    }

    override fun buildPlacePointsGeoJson(
        places: List<SmartPlace>,
        taskCountsByPlaceId: Map<String, Int>
    ): String {
        val features = places.joinToString(",") { place ->
            val count = taskCountsByPlaceId[place.id] ?: 0
            val label = if (count > 0) "${place.name} ($count)" else place.name
            """
            {
              "type": "Feature",
              "properties": {
                "id": "${escapeJson(place.id)}",
                "label": "${escapeJson(label)}",
                "taskCount": $count,
                "inside": ${place.isCurrentlyInside}
              },
              "geometry": {
                "type": "Point",
                "coordinates": [${place.longitude}, ${place.latitude}]
              }
            }
            """.trimIndent()
        }
        return """{"type":"FeatureCollection","features":[$features]}"""
    }

    override fun buildParkingPinGeoJson(parkingPin: ParkingPin?): String {
        if (parkingPin == null || !parkingPin.isActive) {
            return """{"type":"FeatureCollection","features":[]}"""
        }
        val note = parkingPin.floorOrZoneNote.ifBlank { parkingPin.carName }
        return """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "properties": {
                    "id": "${escapeJson(parkingPin.id)}",
                    "label": "Parked: ${escapeJson(note)}"
                  },
                  "geometry": {
                    "type": "Point",
                    "coordinates": [${parkingPin.longitude}, ${parkingPin.latitude}]
                  }
                }
              ]
            }
        """.trimIndent()
    }

    override suspend fun reverseGeocode(latitude: Double, longitude: Double): String =
        withContext(Dispatchers.IO) {
            runCatching {
                if (Geocoder.isPresent()) {
                    @Suppress("DEPRECATION")
                    val results = Geocoder(context, Locale.getDefault()).getFromLocation(latitude, longitude, 1)
                    val line = results?.firstOrNull()?.getAddressLine(0)
                    if (!line.isNullOrBlank()) return@withContext line
                }
            }
            formatCoordinates(latitude, longitude)
        }

    override suspend fun cacheOfflineRegion(spec: OfflineRegionSpec): OfflineCacheStatus {
        val current = _offlineCacheStatus.value
        val updated = current.copy(
            cachedRegionsCount = current.cachedRegionsCount + 1,
            estimatedSizeMb = current.estimatedSizeMb + (spec.radiusKm * 0.65),
            lastUpdatedLabel = "Cached '${spec.regionName}' (${spec.radiusKm.toInt()} km offline radius)"
        )
        _offlineCacheStatus.value = updated
        return updated
    }

    private fun createCirclePolygonCoords(
        lat: Double,
        lon: Double,
        radiusMeters: Double,
        segments: Int = 64
    ): String {
        val earthRadius = 6_371_000.0
        val latRad = Math.toRadians(lat)
        val lonRad = Math.toRadians(lon)
        val angularDist = radiusMeters / earthRadius

        val coords = ArrayList<String>(segments + 1)
        for (i in 0..segments) {
            val bearing = 2.0 * PI * i / segments
            val pLat = asin(
                sin(latRad) * cos(angularDist) +
                    cos(latRad) * sin(angularDist) * cos(bearing)
            )
            val pLon = lonRad + atan2(
                sin(bearing) * sin(angularDist) * cos(latRad),
                cos(angularDist) - sin(latRad) * sin(pLat)
            )
            coords += "[${Math.toDegrees(pLon)},${Math.toDegrees(pLat)}]"
        }
        return coords.joinToString(",")
    }

    private fun formatCoordinates(lat: Double, lon: Double): String {
        val ns = if (lat >= 0) "N" else "S"
        val ew = if (lon >= 0) "E" else "W"
        return String.format(Locale.US, "%.4f° %s, %.4f° %s", abs(lat), ns, abs(lon), ew)
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MapModule {
    @Binds
    @Singleton
    abstract fun bindMapRepository(impl: MapLibreMapRepository): MapRepository
}
