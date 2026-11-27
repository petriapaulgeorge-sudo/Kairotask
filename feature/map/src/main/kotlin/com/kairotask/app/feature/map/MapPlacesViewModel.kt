package com.kairotask.app.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.billing.BillingState
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.map.MapRepository
import com.kairotask.app.core.map.OfflineCacheStatus
import com.kairotask.app.core.map.OfflineRegionSpec
import com.kairotask.app.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MapPlacesUiState(
    val places: List<SmartPlace> = emptyList(),
    val taskCountsByPlaceId: Map<String, Int> = emptyMap(),
    val carProfiles: List<CarBluetoothProfile> = emptyList(),
    val nfcTags: List<NfcTagAnchor> = emptyList(),
    val activeParkingPin: ParkingPin? = null,
    val offlineCacheStatus: OfflineCacheStatus = OfflineCacheStatus(),
    val billingState: BillingState = BillingState(),
    val selectedPlaceId: String? = null,
    val statusMessage: String? = null
)

@HiltViewModel
class MapPlacesViewModel @Inject constructor(
    private val repository: KairotaskRepository,
    val mapRepository: MapRepository,
    val billingManager: BillingManager
) : ViewModel() {

    private val selectedPlaceId = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val dataBundle = combine(
        repository.placesFlow,
        repository.tasksFlow,
        repository.carProfilesFlow,
        repository.nfcTagsFlow,
        repository.activeParkingPinFlow
    ) { places, tasks, cars, nfc, pin ->
        MapBundle(places, tasks, cars, nfc, pin)
    }

    val uiState: StateFlow<MapPlacesUiState> = combine(
        dataBundle,
        mapRepository.offlineCacheStatus,
        billingManager.state,
        selectedPlaceId,
        statusMessage
    ) { bundle, cache, billing, selId, msg ->
        val counts = mutableMapOf<String, Int>()
        bundle.tasks.filter { it.status == TaskStatus.ACTIVE }.forEach { task ->
            task.triggerRule?.allConditions().orEmpty().forEach { cond ->
                val pid = when (cond) {
                    is TriggerCondition.LocationArrive -> cond.placeId
                    is TriggerCondition.LocationLeave -> cond.placeId
                    is TriggerCondition.LocationDwell -> cond.placeId
                    is TriggerCondition.LocationReturnAfterAbsence -> cond.placeId
                    is TriggerCondition.EnRouteCorridor -> cond.placeId
                    else -> null
                }
                if (pid != null) counts[pid] = (counts[pid] ?: 0) + 1
            }
        }
        MapPlacesUiState(
            places = bundle.places,
            taskCountsByPlaceId = counts,
            carProfiles = bundle.cars,
            nfcTags = bundle.nfc,
            activeParkingPin = bundle.pin,
            offlineCacheStatus = cache,
            billingState = billing,
            selectedPlaceId = selId,
            statusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapPlacesUiState())

    fun selectPlace(placeId: String?) {
        selectedPlaceId.value = placeId
    }

    fun canAddSmartPlace(): Boolean = billingManager.canAddSmartPlace(uiState.value.places.size)

    fun savePlace(place: SmartPlace) {
        viewModelScope.launch {
            val resolvedAddress = if (place.address.isBlank()) {
                mapRepository.reverseGeocode(place.latitude, place.longitude)
            } else {
                place.address
            }
            repository.upsertPlace(place.copy(address = resolvedAddress))
            statusMessage.value = "Saved Smart Place '${place.name}' (exit hysteresis ${place.exitRadiusMeters.toInt()}m)"
        }
    }

    fun deletePlace(placeId: String) {
        viewModelScope.launch {
            repository.deletePlace(placeId)
            statusMessage.value = "Removed Smart Place"
        }
    }

    fun toggleSimulatedPresence(place: SmartPlace) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val entering = !place.isCurrentlyInside
            repository.upsertPlace(
                place.copy(
                    isCurrentlyInside = entering,
                    lastEnteredAtEpochMs = if (entering) now else place.lastEnteredAtEpochMs,
                    lastExitedAtEpochMs = if (!entering) now else place.lastExitedAtEpochMs,
                    visitCount = if (entering) place.visitCount + 1 else place.visitCount
                )
            )
            statusMessage.value = if (entering) "Arrived at ${place.name}" else "Left ${place.name}"
        }
    }

    fun saveCarProfile(profile: CarBluetoothProfile) {
        viewModelScope.launch {
            repository.upsertCarProfile(profile)
            statusMessage.value = "Saved Car Profile '${profile.name}'"
        }
    }

    fun dropAutoParkingPinForCar(car: CarBluetoothProfile, lat: Double, lon: Double) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.saveActiveParkingPin(
                ParkingPin(
                    carProfileId = car.id,
                    carName = car.name,
                    latitude = lat,
                    longitude = lon,
                    parkedAtEpochMs = now,
                    floorOrZoneNote = "Auto-pinned on ${car.name} disconnect",
                    meterExpiresAtEpochMs = now + 60 * 60_000L,
                    isActive = true
                )
            )
            statusMessage.value = "Auto-Parking Pin dropped for ${car.name}"
        }
    }

    fun updateParkingNote(note: String) {
        viewModelScope.launch {
            val pin = uiState.value.activeParkingPin ?: return@launch
            repository.saveActiveParkingPin(pin.copy(floorOrZoneNote = note))
        }
    }

    fun setParkingMeterMinutes(minutesFromNow: Int) {
        viewModelScope.launch {
            val pin = uiState.value.activeParkingPin ?: return@launch
            repository.saveActiveParkingPin(
                pin.copy(meterExpiresAtEpochMs = System.currentTimeMillis() + minutesFromNow * 60_000L)
            )
            statusMessage.value = "Parking meter countdown set to ${minutesFromNow}m"
        }
    }

    fun clearParkingPin() {
        viewModelScope.launch {
            repository.clearParkingPin()
            statusMessage.value = "Cleared active Parking Pin"
        }
    }

    fun saveNfcTag(tag: NfcTagAnchor) {
        viewModelScope.launch {
            repository.upsertNfcTag(tag)
            statusMessage.value = "Paired NFC Anchor '${tag.label}'"
        }
    }

    fun cacheCurrentOfflineRegion() {
        viewModelScope.launch {
            val focus = uiState.value.places.firstOrNull()
            mapRepository.cacheOfflineRegion(
                OfflineRegionSpec(
                    regionName = focus?.name ?: "Local Metro Vault",
                    centerLat = focus?.latitude ?: 37.7749,
                    centerLon = focus?.longitude ?: -122.4194,
                    radiusKm = 8.0
                )
            )
            statusMessage.value = "Offline vector tile cache updated for garages & roaming"
        }
    }

    fun clearStatus() {
        statusMessage.value = null
    }

    private data class MapBundle(
        val places: List<SmartPlace>,
        val tasks: List<Task>,
        val cars: List<CarBluetoothProfile>,
        val nfc: List<NfcTagAnchor>,
        val pin: ParkingPin?
    )
}
