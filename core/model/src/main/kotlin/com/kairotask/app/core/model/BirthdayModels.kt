package com.kairotask.app.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class BirthdayTriggerContext(val key: String, val displayName: String) {
    CAR_OR_MORNING("CAR_OR_MORNING", "Enter Car or Morning"),
    MORNING_TIME("MORNING_TIME", "Morning Alarm (09:00)"),
    CAR_ENTER("CAR_ENTER", "Enter Car (Hands-Free)"),
    HOME_ARRIVE("HOME_ARRIVE", "Arrive @Home");

    companion object {
        fun fromKey(key: String?): BirthdayTriggerContext =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: CAR_OR_MORNING
    }
}

@Serializable
data class Birthday(
    val id: String = UUID.randomUUID().toString(),
    val personName: String,
    val contactLookupKey: String? = null,
    val phoneNumber: String? = null,
    val birthMonth: Int, // 1..12
    val birthDay: Int,   // 1..31
    val birthYear: Int? = null,
    val giftReminderDaysBefore: Int = 3,
    val preferredTriggerContext: String = BirthdayTriggerContext.CAR_OR_MORNING.key,
    val notes: String = "",
    val lastWishedYear: Int? = null
) {
    val triggerContextEnum: BirthdayTriggerContext
        get() = BirthdayTriggerContext.fromKey(preferredTriggerContext)
}
