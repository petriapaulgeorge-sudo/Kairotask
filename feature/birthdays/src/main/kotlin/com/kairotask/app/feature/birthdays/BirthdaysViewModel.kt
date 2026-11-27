package com.kairotask.app.feature.birthdays

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.BirthdaySyncManager
import com.kairotask.app.core.engine.UpcomingBirthdayInfo
import com.kairotask.app.core.model.Birthday
import com.kairotask.app.core.model.PlaceCategory
import com.kairotask.app.core.model.SmartPlace
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class BirthdaysUiState(
    val upcoming: List<UpcomingBirthdayInfo> = emptyList(),
    val places: List<SmartPlace> = emptyList(),
    val hasContactsPermission: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class BirthdaysViewModel @Inject constructor(
    private val repository: KairotaskRepository,
    private val contactsImporter: LocalContactsBirthdayImporter
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)
    private val permSignal = MutableStateFlow(contactsImporter.hasContactsPermission())

    val uiState: StateFlow<BirthdaysUiState> = combine(
        repository.birthdaysFlow,
        repository.placesFlow,
        permSignal,
        statusMessage
    ) { birthdays, places, hasPerm, msg ->
        BirthdaysUiState(
            upcoming = BirthdaySyncManager.evaluateUpcoming(birthdays, LocalDate.now()),
            places = places,
            hasContactsPermission = hasPerm,
            statusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BirthdaysUiState())

    fun refreshPermission() {
        permSignal.value = contactsImporter.hasContactsPermission()
    }

    fun importFromLocalContacts() {
        viewModelScope.launch {
            permSignal.value = contactsImporter.hasContactsPermission()
            if (!contactsImporter.hasContactsPermission()) {
                statusMessage.value = "Grant Contacts permission to import birthdays locally"
                return@launch
            }
            val raw = contactsImporter.readLocalBirthdays()
            if (raw.isEmpty()) {
                statusMessage.value = "No contact birthdays found on device"
                return@launch
            }
            val existing = repository.getAllBirthdays()
            val merged = BirthdaySyncManager.mergeImportedContacts(raw, existing)
            if (merged.isNotEmpty()) {
                repository.upsertBirthdays(merged)
                statusMessage.value = "Imported/updated ${merged.size} contact birthday(s) locally"
            } else {
                statusMessage.value = "No parseable birthday dates found"
            }
        }
    }

    fun saveBirthday(birthday: Birthday) {
        viewModelScope.launch {
            repository.upsertBirthday(birthday)
            // Also generate pre-birthday gift reminder immediately if within window
            val market = uiState.value.places.firstOrNull { it.category == PlaceCategory.SUPERMARKET }
                ?: uiState.value.places.firstOrNull()
            BirthdaySyncManager.buildPreBirthdayGiftTask(birthday, LocalDate.now(), market)?.let { giftTask ->
                repository.upsertTask(giftTask)
            }
            statusMessage.value = "Saved ${birthday.personName}'s birthday"
        }
    }

    fun deleteBirthday(id: String) {
        viewModelScope.launch {
            repository.deleteBirthday(id)
            statusMessage.value = "Removed birthday"
        }
    }

    fun markWished(birthday: Birthday) {
        viewModelScope.launch {
            val currentYear = LocalDate.now().year
            repository.markBirthdayWished(birthday.id, currentYear)
            statusMessage.value = "Marked ${birthday.personName} wished for $currentYear 🎉"
        }
    }

    fun generateGiftTaskNow(birthday: Birthday) {
        viewModelScope.launch {
            val today = LocalDate.now()
            val market = uiState.value.places.firstOrNull { it.category == PlaceCategory.SUPERMARKET }
                ?: uiState.value.places.firstOrNull()
            val task = BirthdaySyncManager.buildPreBirthdayGiftTask(
                birthday = birthday.copy(giftReminderDaysBefore = maxOf(birthday.giftReminderDaysBefore, BirthdaySyncManager.daysUntilNextBirthday(birthday, today).coerceAtLeast(1))),
                today = today,
                shoppingPlace = market
            )
            if (task != null) {
                repository.upsertTask(task)
                statusMessage.value = "Created gift reminder: ${task.title}"
            }
        }
    }

    fun clearStatus() {
        statusMessage.value = null
    }
}
