package com.kairotask.app.core.engine

import com.kairotask.app.core.model.*
import java.time.LocalDate
import java.time.MonthDay
import java.time.Year
import java.time.temporal.ChronoUnit

data class ParsedBirthdayDate(
    val month: Int, // 1..12
    val day: Int,   // 1..31
    val year: Int?  // nullable if yearless (--MM-DD)
)

data class RawContactBirthday(
    val lookupKey: String?,
    val displayName: String,
    val phoneNumber: String?,
    val rawBirthdayString: String
)

data class UpcomingBirthdayInfo(
    val birthday: Birthday,
    val nextOccurrenceDate: LocalDate,
    val daysUntil: Int,
    val turningAge: Int?,
    val isToday: Boolean,
    val isWishedThisYear: Boolean
)

/**
 * Pure offline Smart Birthdays & Contextual Gift Alerts engine.
 * Handles:
 * - Android ContactsContract date parsing (`YYYY-MM-DD`, `--MM-DD`, `MM/DD/YYYY`, etc.)
 * - Feb 29 leap-year resolution (maps safely to Feb 28 in non-leap years)
 * - Turning age calculation (nullable if contact omitted birth year)
 * - Context-aware delivery (`CAR_OR_MORNING`, `MORNING_TIME`, `CAR_ENTER`, `HOME_ARRIVE`)
 * - Automatic pre-birthday gift reminder generation (`giftReminderDaysBefore` days early)
 */
object BirthdaySyncManager {

    private val isoFullRegex = Regex("""^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?:[T\s].*)?$""")
    private val isoYearlessRegex = Regex("""^--(\d{1,2})[-/.](\d{1,2})$""")
    private val usSlashRegex = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$""")
    private val monthDayOnlyRegex = Regex("""^(\d{1,2})[-/.](\d{1,2})$""")

    fun parseContactBirthday(rawDate: String): ParsedBirthdayDate? {
        val trimmed = rawDate.trim()
        if (trimmed.isEmpty()) return null

        isoFullRegex.matchEntire(trimmed)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return null
            val month = m.groupValues[2].toIntOrNull() ?: return null
            val day = m.groupValues[3].toIntOrNull() ?: return null
            return validateDate(month, day, year)
        }

        isoYearlessRegex.matchEntire(trimmed)?.let { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return null
            val day = m.groupValues[2].toIntOrNull() ?: return null
            return validateDate(month, day, null)
        }

        usSlashRegex.matchEntire(trimmed)?.let { m ->
            val first = m.groupValues[1].toIntOrNull() ?: return null
            val second = m.groupValues[2].toIntOrNull() ?: return null
            val year = m.groupValues[3].toIntOrNull() ?: return null
            // Standard MM/DD/YYYY (fallback to DD/MM/YYYY if first > 12)
            return if (first <= 12) {
                validateDate(first, second, year)
            } else {
                validateDate(second, first, year)
            }
        }

        monthDayOnlyRegex.matchEntire(trimmed)?.let { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return null
            val day = m.groupValues[2].toIntOrNull() ?: return null
            return validateDate(month, day, null)
        }

        return null
    }

    private fun validateDate(month: Int, day: Int, year: Int?): ParsedBirthdayDate? {
        if (month !in 1..12) return null
        if (year != null && year !in 1900..2100) return null
        val valid = runCatching { MonthDay.of(month, day) }.isSuccess
        if (!valid) return null
        // If year is explicitly provided and Feb 29 was given for a non-leap birth year, reject invalid birth date
        if (year != null && month == 2 && day == 29 && !Year.isLeap(year.toLong())) {
            return null
        }
        return ParsedBirthdayDate(month = month, day = day, year = year)
    }

    /**
     * Resolves the calendar date on which a birthday is observed in [targetYear].
     * Leap-year Feb 29 safely resolves to Feb 28 in non-leap years.
     */
    fun effectiveBirthdayInYear(month: Int, day: Int, targetYear: Int): LocalDate {
        return if (month == 2 && day == 29 && !Year.isLeap(targetYear.toLong())) {
            LocalDate.of(targetYear, 2, 28)
        } else {
            val clampedDay = day.coerceAtMost(LocalDate.of(targetYear, month, 1).lengthOfMonth())
            LocalDate.of(targetYear, month, clampedDay)
        }
    }

    fun nextOccurrenceDate(birthday: Birthday, today: LocalDate): LocalDate {
        val thisYear = effectiveBirthdayInYear(birthday.birthMonth, birthday.birthDay, today.year)
        return if (!thisYear.isBefore(today)) {
            thisYear
        } else {
            effectiveBirthdayInYear(birthday.birthMonth, birthday.birthDay, today.year + 1)
        }
    }

    fun daysUntilNextBirthday(birthday: Birthday, today: LocalDate): Int {
        val next = nextOccurrenceDate(birthday, today)
        return ChronoUnit.DAYS.between(today, next).toInt()
    }

    /**
     * Calculates the age the person is turning on their next (or today's) birthday.
     * Returns null if [Birthday.birthYear] is absent.
     */
    fun calculateTurningAge(birthday: Birthday, today: LocalDate): Int? {
        val birthYear = birthday.birthYear ?: return null
        val nextDate = nextOccurrenceDate(birthday, today)
        return (nextDate.year - birthYear).coerceAtLeast(0)
    }

    fun evaluateUpcoming(
        birthdays: List<Birthday>,
        today: LocalDate = LocalDate.now()
    ): List<UpcomingBirthdayInfo> = birthdays
        .map { b ->
            val next = nextOccurrenceDate(b, today)
            val days = ChronoUnit.DAYS.between(today, next).toInt()
            UpcomingBirthdayInfo(
                birthday = b,
                nextOccurrenceDate = next,
                daysUntil = days,
                turningAge = calculateTurningAge(b, today),
                isToday = days == 0,
                isWishedThisYear = b.lastWishedYear == today.year
            )
        }
        .sortedWith(compareBy<UpcomingBirthdayInfo> { it.daysUntil }.thenBy { it.birthday.personName })

    /**
     * Merges raw local ContactsContract birthday entries with existing database birthdays
     * without overwriting user customizations (gift days, preferred context, notes, lastWishedYear).
     */
    fun mergeImportedContacts(
        rawContacts: List<RawContactBirthday>,
        existingBirthdays: List<Birthday>
    ): List<Birthday> {
        val byLookup = existingBirthdays
            .filter { !it.contactLookupKey.isNullOrBlank() }
            .associateBy { it.contactLookupKey!! }
        val byName = existingBirthdays.associateBy { it.personName.trim().lowercase() }

        return rawContacts.mapNotNull { raw ->
            val parsed = parseContactBirthday(raw.rawBirthdayString) ?: return@mapNotNull null
            val existing = raw.lookupKey?.let { byLookup[it] }
                ?: byName[raw.displayName.trim().lowercase()]

            if (existing != null) {
                existing.copy(
                    personName = raw.displayName.trim(),
                    contactLookupKey = raw.lookupKey ?: existing.contactLookupKey,
                    phoneNumber = raw.phoneNumber ?: existing.phoneNumber,
                    birthMonth = parsed.month,
                    birthDay = parsed.day,
                    birthYear = parsed.year ?: existing.birthYear
                )
            } else {
                Birthday(
                    personName = raw.displayName.trim(),
                    contactLookupKey = raw.lookupKey,
                    phoneNumber = raw.phoneNumber,
                    birthMonth = parsed.month,
                    birthDay = parsed.day,
                    birthYear = parsed.year
                )
            }
        }
    }

    /**
     * Context-Aware Birthday Delivery:
     * Fires on the person's birthday when the user enters their preferred context
     * (`CAR_ENTER`, `HOME_ARRIVE`, `MORNING_TIME`, or `CAR_OR_MORNING`) unless already wished this year.
     */
    fun shouldFireBirthdayReminder(
        birthday: Birthday,
        snapshot: ContextSnapshot,
        today: LocalDate
    ): Boolean {
        if (birthday.lastWishedYear == today.year) return false
        val effectiveToday = effectiveBirthdayInYear(birthday.birthMonth, birthday.birthDay, today.year)
        if (effectiveToday != today) return false

        val inCar = snapshot.carJustConnectedProfileId != null || snapshot.carState.connectedProfileId != null
        val isMorningWindow = snapshot.minuteOfDay in (8 * 60 + 30)..(11 * 60)
        val atHome = snapshot.places.values.any { place ->
            place.category == PlaceCategory.HOME &&
                (snapshot.placePresence[place.id]?.isInside == true || place.id in snapshot.justArrivedPlaceIds)
        }

        return when (birthday.triggerContextEnum) {
            BirthdayTriggerContext.MORNING_TIME -> isMorningWindow
            BirthdayTriggerContext.CAR_ENTER -> inCar
            BirthdayTriggerContext.HOME_ARRIVE -> atHome
            BirthdayTriggerContext.CAR_OR_MORNING -> inCar || isMorningWindow
        }
    }

    /**
     * Generates a pre-birthday temporary gift task `giftReminderDaysBefore` days early,
     * optionally bound to a shopping place (`@Market` / `@Mall`).
     */
    fun buildPreBirthdayGiftTask(
        birthday: Birthday,
        today: LocalDate,
        shoppingPlace: SmartPlace? = null
    ): Task? {
        if (birthday.giftReminderDaysBefore <= 0) return null
        if (birthday.lastWishedYear == today.year) return null

        val days = daysUntilNextBirthday(birthday, today)
        if (days !in 1..birthday.giftReminderDaysBefore) return null

        val age = calculateTurningAge(birthday, today)
        val ageSuffix = if (age != null) " (turning $age)" else ""
        val taskId = "bday_gift_${birthday.id}_${nextOccurrenceDate(birthday, today).year}"

        val triggerRule = shoppingPlace?.let { place ->
            TriggerRule(
                rootNode = RuleNode.Leaf(
                    TriggerCondition.LocationArrive(
                        placeId = place.id,
                        placeNameHint = place.name,
                        minDwellSeconds = 60
                    )
                ),
                cooldownMinutes = 720
            )
        }

        return Task(
            id = taskId,
            title = "Buy gift for ${birthday.personName}$ageSuffix",
            emoji = "🎁",
            isEmojiUserLocked = true,
            notes = birthday.notes.ifBlank { "Birthday in $days day(s)!" },
            priority = TaskPriority.HIGH,
            energyLevel = EnergyLevel.MEDIUM,
            estimatedMinutes = 20,
            triggerRule = triggerRule,
            actionLink = birthday.phoneNumber?.let { phone ->
                TaskActionLink(
                    type = ActionLinkType.DIAL_CONTACT,
                    label = "Call ${birthday.personName}",
                    targetValue = phone
                )
            }
        )
    }
}
