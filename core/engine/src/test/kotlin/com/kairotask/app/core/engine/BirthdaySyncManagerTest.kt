package com.kairotask.app.core.engine

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.*
import org.junit.Test
import java.time.LocalDate

class BirthdaySyncManagerTest {

    @Test
    fun parseContactBirthday_handlesFullIsoYearlessAndLeapDates() {
        val full = BirthdaySyncManager.parseContactBirthday("1992-05-14")
        assertThat(full).isEqualTo(ParsedBirthdayDate(month = 5, day = 14, year = 1992))

        val yearless = BirthdaySyncManager.parseContactBirthday("--11-27")
        assertThat(yearless).isEqualTo(ParsedBirthdayDate(month = 11, day = 27, year = null))

        val usSlash = BirthdaySyncManager.parseContactBirthday("07/04/1988")
        assertThat(usSlash).isEqualTo(ParsedBirthdayDate(month = 7, day = 4, year = 1988))

        val leapValid = BirthdaySyncManager.parseContactBirthday("1996-02-29")
        assertThat(leapValid).isEqualTo(ParsedBirthdayDate(month = 2, day = 29, year = 1996))

        // Invalid non-leap Feb 29, invalid month, and blank input must return null
        assertThat(BirthdaySyncManager.parseContactBirthday("1999-02-29")).isNull()
        assertThat(BirthdaySyncManager.parseContactBirthday("2000-13-40")).isNull()
        assertThat(BirthdaySyncManager.parseContactBirthday("   ")).isNull()
    }

    @Test
    fun effectiveBirthdayInYear_handlesFeb29LeapYearsSafely() {
        // 2028 is a leap year -> stays Feb 29
        assertThat(BirthdaySyncManager.effectiveBirthdayInYear(2, 29, 2028))
            .isEqualTo(LocalDate.of(2028, 2, 29))

        // 2026 is not a leap year -> safely resolves to Feb 28
        assertThat(BirthdaySyncManager.effectiveBirthdayInYear(2, 29, 2026))
            .isEqualTo(LocalDate.of(2026, 2, 28))
    }

    @Test
    fun calculateTurningAge_handlesKnownAndMissingBirthYear() {
        val withYear = Birthday(
            id = "b1",
            personName = "Elena Vance",
            birthMonth = 11,
            birthDay = 30,
            birthYear = 1996
        )
        // Before birthday in 2026 -> turning 30 on Nov 30, 2026
        assertThat(BirthdaySyncManager.calculateTurningAge(withYear, LocalDate.of(2026, 11, 27)))
            .isEqualTo(30)

        // After birthday in 2026 -> next occurrence is 2027 -> turning 31
        assertThat(BirthdaySyncManager.calculateTurningAge(withYear, LocalDate.of(2026, 12, 1)))
            .isEqualTo(31)

        val withoutYear = withYear.copy(id = "b2", birthYear = null)
        assertThat(BirthdaySyncManager.calculateTurningAge(withoutYear, LocalDate.of(2026, 11, 27)))
            .isNull()
    }

    @Test
    fun shouldFireBirthdayReminder_respectsPreferredContextAndLastWishedYear() {
        val today = LocalDate.of(2026, 11, 27)
        val homePlace = SmartPlace(
            id = "place_home",
            name = "Home",
            category = PlaceCategory.HOME,
            latitude = 37.77,
            longitude = -122.41
        )
        val carBday = Birthday(
            id = "b_car",
            personName = "Dad",
            birthMonth = 11,
            birthDay = 27,
            birthYear = 1965,
            preferredTriggerContext = BirthdayTriggerContext.CAR_ENTER.name
        )

        val baseSnapshot = ContextSnapshot(
            nowEpochMs = 1_700_000_000_000L,
            minuteOfDay = 9 * 60, // 09:00 AM
            dayOfWeekIso = 5,
            dayOfYear = 331,
            places = mapOf(homePlace.id to homePlace),
            placePresence = mapOf(homePlace.id to PlacePresenceState(homePlace.id, isInside = true))
        )

        // CAR_ENTER should NOT fire when not in car even during morning window
        assertThat(BirthdaySyncManager.shouldFireBirthdayReminder(carBday, baseSnapshot, today)).isFalse()

        // CAR_ENTER fires when connected to Car Bluetooth
        val inCarSnapshot = baseSnapshot.copy(carState = CarSessionState(connectedProfileId = "car_1"))
        assertThat(BirthdaySyncManager.shouldFireBirthdayReminder(carBday, inCarSnapshot, today)).isTrue()

        // Already wished this year -> must NOT re-fire
        val wished = carBday.copy(lastWishedYear = 2026)
        assertThat(BirthdaySyncManager.shouldFireBirthdayReminder(wished, inCarSnapshot, today)).isFalse()

        // HOME_ARRIVE fires when inside Home
        val homeBday = carBday.copy(preferredTriggerContext = BirthdayTriggerContext.HOME_ARRIVE.name)
        assertThat(BirthdaySyncManager.shouldFireBirthdayReminder(homeBday, baseSnapshot, today)).isTrue()

        // CAR_OR_MORNING fires during morning window even without car
        val carOrMorning = carBday.copy(preferredTriggerContext = BirthdayTriggerContext.CAR_OR_MORNING.name)
        assertThat(BirthdaySyncManager.shouldFireBirthdayReminder(carOrMorning, baseSnapshot, today)).isTrue()
    }

    @Test
    fun buildPreBirthdayGiftTask_createsLocationBoundGiftReminderWithinLeadWindow() {
        val today = LocalDate.of(2026, 11, 24)
        val birthday = Birthday(
            id = "b_elena",
            personName = "Elena Vance",
            phoneNumber = "+15550199",
            birthMonth = 11,
            birthDay = 27,
            birthYear = 1996,
            giftReminderDaysBefore = 3,
            notes = "Loves specialty matcha"
        )
        val market = SmartPlace(
            id = "place_market",
            name = "FreshMart",
            category = PlaceCategory.SUPERMARKET,
            latitude = 37.78,
            longitude = -122.42
        )

        val giftTask = BirthdaySyncManager.buildPreBirthdayGiftTask(birthday, today, market)
        assertThat(giftTask).isNotNull()
        assertThat(giftTask!!.title).isEqualTo("Buy gift for Elena Vance (turning 30)")
        assertThat(giftTask.emoji).isEqualTo("🎁")
        assertThat(giftTask.notes).isEqualTo("Loves specialty matcha")
        val arriveCondition = giftTask.triggerRule?.allConditions()
            ?.filterIsInstance<TriggerCondition.LocationArrive>()
            ?.firstOrNull()
        assertThat(arriveCondition?.placeId).isEqualTo("place_market")

        // Outside the 3-day lead window -> returns null
        assertThat(
            BirthdaySyncManager.buildPreBirthdayGiftTask(birthday, LocalDate.of(2026, 11, 15), market)
        ).isNull()
    }

    @Test
    fun mergeImportedContacts_preservesExistingUserNotesAndWishedStatus() {
        val existing = listOf(
            Birthday(
                id = "existing_1",
                personName = "Elena",
                contactLookupKey = "lookup_elena",
                birthMonth = 11,
                birthDay = 27,
                birthYear = 1996,
                giftReminderDaysBefore = 5,
                notes = "Custom gift note",
                lastWishedYear = 2025
            )
        )
        val rawContacts = listOf(
            RawContactBirthday(
                lookupKey = "lookup_elena",
                displayName = "Elena Vance",
                phoneNumber = "+15551234",
                rawBirthdayString = "--11-27"
            ),
            RawContactBirthday(
                lookupKey = "lookup_marco",
                displayName = "Marco Rossi",
                phoneNumber = null,
                rawBirthdayString = "1996-02-29"
            )
        )

        val merged = BirthdaySyncManager.mergeImportedContacts(rawContacts, existing)
        assertThat(merged).hasSize(2)
        val updatedElena = merged.first { it.id == "existing_1" }
        assertThat(updatedElena.personName).isEqualTo("Elena Vance")
        assertThat(updatedElena.birthYear).isEqualTo(1996) // preserved even though contact was --11-27
        assertThat(updatedElena.notes).isEqualTo("Custom gift note")
        assertThat(updatedElena.giftReminderDaysBefore).isEqualTo(5)
        assertThat(updatedElena.lastWishedYear).isEqualTo(2025)

        val newMarco = merged.first { it.personName == "Marco Rossi" }
        assertThat(newMarco.birthMonth).isEqualTo(2)
        assertThat(newMarco.birthDay).isEqualTo(29)
        assertThat(newMarco.birthYear).isEqualTo(1996)
    }
}
