package com.kairotask.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class OnboardingStep {
    WELCOME,
    SMART_PLACES,
    HARDWARE_ANCHORS,
    PERMISSIONS
}

data class OnboardingUiState(
    val currentStep: OnboardingStep = OnboardingStep.WELCOME,
    val selectedCategories: Set<PlaceCategory> = setOf(PlaceCategory.HOME, PlaceCategory.WORK),
    val wifiSsidForHome: String = "",
    val carName: String = "My Car Head-Unit",
    val carMacAddress: String = "",
    val carExitDelaySeconds: Int = 45,
    val loadDemoData: Boolean = true,
    val isFinishing: Boolean = false
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val repository: KairotaskRepository,
    val billingManager: BillingManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun setStep(step: OnboardingStep) {
        _uiState.value = _uiState.value.copy(currentStep = step)
    }

    fun nextStep() {
        val next = when (_uiState.value.currentStep) {
            OnboardingStep.WELCOME -> OnboardingStep.SMART_PLACES
            OnboardingStep.SMART_PLACES -> OnboardingStep.HARDWARE_ANCHORS
            OnboardingStep.HARDWARE_ANCHORS -> OnboardingStep.PERMISSIONS
            OnboardingStep.PERMISSIONS -> OnboardingStep.PERMISSIONS
        }
        _uiState.value = _uiState.value.copy(currentStep = next)
    }

    fun previousStep() {
        val prev = when (_uiState.value.currentStep) {
            OnboardingStep.WELCOME -> OnboardingStep.WELCOME
            OnboardingStep.SMART_PLACES -> OnboardingStep.WELCOME
            OnboardingStep.HARDWARE_ANCHORS -> OnboardingStep.SMART_PLACES
            OnboardingStep.PERMISSIONS -> OnboardingStep.HARDWARE_ANCHORS
        }
        _uiState.value = _uiState.value.copy(currentStep = prev)
    }

    fun toggleCategory(category: PlaceCategory) {
        val current = _uiState.value.selectedCategories.toMutableSet()
        if (category in current) current.remove(category) else current.add(category)
        _uiState.value = _uiState.value.copy(selectedCategories = current)
    }

    fun updateHomeWifi(ssid: String) {
        _uiState.value = _uiState.value.copy(wifiSsidForHome = ssid)
    }

    fun updateCarName(name: String) {
        _uiState.value = _uiState.value.copy(carName = name)
    }

    fun updateCarMac(mac: String) {
        _uiState.value = _uiState.value.copy(carMacAddress = mac)
    }

    fun updateCarExitDelay(seconds: Int) {
        _uiState.value = _uiState.value.copy(carExitDelaySeconds = seconds.coerceIn(0, 180))
    }

    fun toggleLoadDemoData(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(loadDemoData = enabled)
    }

    fun completeOnboarding(skipped: Boolean, onDone: () -> Unit) {
        if (_uiState.value.isFinishing) return
        _uiState.value = _uiState.value.copy(isFinishing = true)
        viewModelScope.launch {
            val state = _uiState.value
            if (state.loadDemoData) {
                repository.loadDemoSeedData()
            } else if (!skipped) {
                val maxPlaces = if (billingManager.state.value.isProUnlocked) 20 else 2
                state.selectedCategories.take(maxPlaces).forEachIndexed { index, category ->
                    repository.upsertPlace(
                        SmartPlace(
                            name = category.displayName,
                            category = category,
                            latitude = 37.7749 + (index * 0.008),
                            longitude = -122.4194 + (index * 0.006),
                            entryRadiusMeters = 100f,
                            wifiSsid = if (category == PlaceCategory.HOME) state.wifiSsidForHome.ifBlank { null } else null,
                            address = "Tap Map tab to fine-tune pin"
                        )
                    )
                }
                if (state.carName.isNotBlank() && state.carMacAddress.isNotBlank()) {
                    repository.upsertCarProfile(
                        CarBluetoothProfile(
                            name = state.carName.trim(),
                            macAddress = state.carMacAddress.trim(),
                            exitDelaySeconds = state.carExitDelaySeconds,
                            autoParkingPinEnabled = true
                        )
                    )
                }
            }
            repository.updateSettings { it.copy(onboardingCompleted = true) }
            onDone()
        }
    }
}
