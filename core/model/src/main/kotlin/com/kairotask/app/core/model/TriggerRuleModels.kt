package com.kairotask.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class CallDirection(val displayName: String) {
    INCOMING("Incoming Call"),
    OUTGOING("Outgoing Call"),
    MISSED("Missed Call"),
    ANY("Any Call")
}

@Serializable
enum class SolarEventType(val displayName: String) {
    SUNRISE("Sunrise"),
    SUNSET("Sunset")
}

@Serializable
enum class RecurrenceMode(val displayName: String) {
    NONE("One-Time"),
    FIXED_INTERVAL("Every X Interval"),
    DAYS_OF_WEEK("Specific Days"),
    RELATIVE_TO_COMPLETION("After Completion"),
    VISIT_COUNTER_MODULO("Every Nth Visit"),
    SOLAR_DAILY("Daily Sunrise/Sunset")
}

@Serializable
enum class IntervalUnit(val displayName: String, val millis: Long) {
    HOURS("Hours", 3_600_000L),
    DAYS("Days", 86_400_000L),
    WEEKS("Weeks", 604_800_000L),
    MONTHS("Months", 2_592_000_000L)
}

@Serializable
data class RecurrenceSpec(
    val mode: RecurrenceMode = RecurrenceMode.NONE,
    val intervalValue: Int = 1,
    val intervalUnit: IntervalUnit = IntervalUnit.DAYS,
    val daysOfWeekIso: Set<Int> = emptySet(),
    val visitPlaceId: String? = null,
    val visitModuloN: Int = 3
)

@Serializable
sealed interface TriggerCondition {
    @Serializable
    @SerialName("location_arrive")
    data class LocationArrive(
        val placeId: String,
        val placeNameHint: String = "",
        val minDwellSeconds: Int = 120,
        val maxVehicleSpeedKmh: Float = 15f,
        val allowWifiBssidOverride: Boolean = true
    ) : TriggerCondition

    @Serializable
    @SerialName("location_leave")
    data class LocationLeave(
        val placeId: String,
        val placeNameHint: String = ""
    ) : TriggerCondition

    @Serializable
    @SerialName("location_dwell")
    data class LocationDwell(
        val placeId: String,
        val placeNameHint: String = "",
        val dwellSeconds: Int = 120
    ) : TriggerCondition

    @Serializable
    @SerialName("location_return_after_absence")
    data class LocationReturnAfterAbsence(
        val placeId: String,
        val placeNameHint: String = "",
        val minAbsenceHours: Int = 24
    ) : TriggerCondition

    @Serializable
    @SerialName("en_route_corridor")
    data class EnRouteCorridor(
        val placeId: String,
        val placeNameHint: String = "",
        val maxDetourMeters: Float = 500f
    ) : TriggerCondition

    @Serializable
    @SerialName("car_enter")
    data class CarEnter(
        val carProfileId: String? = null
    ) : TriggerCondition

    @Serializable
    @SerialName("car_exit")
    data class CarExit(
        val carProfileId: String? = null,
        val postDisconnectDelaySeconds: Int = 45,
        val waitForWalking: Boolean = false
    ) : TriggerCondition

    @Serializable
    @SerialName("phone_call")
    data class PhoneCall(
        val direction: CallDirection = CallDirection.ANY,
        val contactNameOrNumber: String? = null,
        val contactGroup: String? = null,
        val matchUnknownCaller: Boolean = false
    ) : TriggerCondition

    @Serializable
    @SerialName("messaging_keyword")
    data class MessagingKeyword(
        val allowedPackages: List<String> = DEFAULT_MESSAGING_PACKAGES,
        val senderFilter: String? = null,
        val keywords: List<String> = emptyList()
    ) : TriggerCondition {
        companion object {
            val DEFAULT_MESSAGING_PACKAGES = listOf(
                "com.google.android.apps.messaging",
                "com.android.mms",
                "com.whatsapp",
                "org.telegram.messenger",
                "org.thoughtcrime.securesms"
            )
        }
    }

    @Serializable
    @SerialName("nfc_tap")
    data class NfcTap(
        val tagUid: String,
        val tagLabelHint: String = ""
    ) : TriggerCondition

    @Serializable
    @SerialName("time_window")
    data class TimeWindow(
        val startMinuteOfDay: Int,
        val endMinuteOfDay: Int
    ) : TriggerCondition

    @Serializable
    @SerialName("days_of_week")
    data class DaysOfWeek(
        val daysIso: Set<Int> // 1 = Monday .. 7 = Sunday
    ) : TriggerCondition

    @Serializable
    @SerialName("solar_event")
    data class SolarEvent(
        val event: SolarEventType,
        val offsetMinutes: Int = 0,
        val toleranceMinutes: Int = 15
    ) : TriggerCondition

    @Serializable
    @SerialName("not_completed_within_hours")
    data class NotCompletedWithinHours(
        val hours: Int
    ) : TriggerCondition

    @Serializable
    @SerialName("visit_modulo")
    data class VisitModulo(
        val placeId: String,
        val everyNVisits: Int
    ) : TriggerCondition

    @Serializable
    @SerialName("exact_time")
    data class ExactTime(
        val triggerAtEpochMs: Long,
        val toleranceMinutes: Int = 10
    ) : TriggerCondition
}

@Serializable
sealed interface RuleNode {
    @Serializable
    @SerialName("and")
    data class AllOf(val children: List<RuleNode>) : RuleNode

    @Serializable
    @SerialName("or")
    data class AnyOf(val children: List<RuleNode>) : RuleNode

    @Serializable
    @SerialName("not")
    data class Not(val child: RuleNode) : RuleNode

    @Serializable
    @SerialName("cond")
    data class Leaf(val condition: TriggerCondition) : RuleNode
}

@Serializable
data class TriggerRule(
    val rootNode: RuleNode,
    val cooldownMinutes: Int = 360,
    val respectQuietHours: Boolean = true,
    val postTriggerAction: RuleActionType = RuleActionType.NOTIFY_ONLY,
    val actionPayload: String? = null
) {
    val isCompound: Boolean
        get() = rootNode !is RuleNode.Leaf

    fun allConditions(): List<TriggerCondition> {
        val result = mutableListOf<TriggerCondition>()
        fun walk(node: RuleNode) {
            when (node) {
                is RuleNode.Leaf -> result += node.condition
                is RuleNode.AllOf -> node.children.forEach(::walk)
                is RuleNode.AnyOf -> node.children.forEach(::walk)
                is RuleNode.Not -> walk(node.child)
            }
        }
        walk(rootNode)
        return result
    }

    fun containsCommunicationCondition(): Boolean =
        allConditions().any { it is TriggerCondition.PhoneCall || it is TriggerCondition.MessagingKeyword }

    fun describeHumanReadable(): String {
        fun describeNode(node: RuleNode): String = when (node) {
            is RuleNode.AllOf -> node.children.joinToString(" AND ") { "(${describeNode(it)})" }
            is RuleNode.AnyOf -> node.children.joinToString(" OR ") { "(${describeNode(it)})" }
            is RuleNode.Not -> "NOT (${describeNode(node.child)})"
            is RuleNode.Leaf -> when (val c = node.condition) {
                is TriggerCondition.LocationArrive -> "Arrive at ${c.placeNameHint.ifBlank { c.placeId }}"
                is TriggerCondition.LocationLeave -> "Leave ${c.placeNameHint.ifBlank { c.placeId }}"
                is TriggerCondition.LocationDwell -> "Stay ${c.dwellSeconds}s at ${c.placeNameHint.ifBlank { c.placeId }}"
                is TriggerCondition.LocationReturnAfterAbsence -> "Return to ${c.placeNameHint.ifBlank { c.placeId }} after ${c.minAbsenceHours}h"
                is TriggerCondition.EnRouteCorridor -> "En-route near ${c.placeNameHint.ifBlank { c.placeId }} (≤${c.maxDetourMeters.toInt()}m)"
                is TriggerCondition.CarEnter -> "Enter Car"
                is TriggerCondition.CarExit -> "Exit Car (+${c.postDisconnectDelaySeconds}s)"
                is TriggerCondition.PhoneCall -> "${c.direction.displayName}: ${c.contactNameOrNumber ?: c.contactGroup ?: "Unknown"}"
                is TriggerCondition.MessagingKeyword -> "Msg [${c.keywords.joinToString()}]"
                is TriggerCondition.NfcTap -> "NFC Tap: ${c.tagLabelHint.ifBlank { c.tagUid }}"
                is TriggerCondition.TimeWindow -> "${formatMin(c.startMinuteOfDay)}–${formatMin(c.endMinuteOfDay)}"
                is TriggerCondition.DaysOfWeek -> "Days ${c.daysIso.sorted().joinToString()}"
                is TriggerCondition.SolarEvent -> "${c.event.displayName} (${if (c.offsetMinutes >= 0) "+" else ""}${c.offsetMinutes}m)"
                is TriggerCondition.NotCompletedWithinHours -> "Not done in ${c.hours}h"
                is TriggerCondition.VisitModulo -> "Every #${c.everyNVisits} visit"
                is TriggerCondition.ExactTime -> "Scheduled Time"
            }
        }
        val base = describeNode(rootNode)
        return if (postTriggerAction == RuleActionType.NOTIFY_ONLY) {
            base
        } else {
            val payloadSuffix = actionPayload?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            "$base → ${postTriggerAction.displayName}$payloadSuffix"
        }
    }

    private fun formatMin(totalMin: Int): String = "%02d:%02d".format(totalMin / 60, totalMin % 60)
}

@Serializable
enum class AuditOutcome {
    FIRED,
    SUPPRESSED
}

@Serializable
data class TriggerAuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val taskId: String,
    val taskTitle: String,
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val outcome: AuditOutcome,
    val reason: String,
    val matchedConditions: List<String> = emptyList(),
    val isDryRun: Boolean = false
)

@Serializable
data class QuietHoursConfig(
    val enabled: Boolean = true,
    val startMinuteOfDay: Int = 22 * 60 + 30, // 22:30
    val endMinuteOfDay: Int = 7 * 60          // 07:00
) {
    fun isWithinQuietHours(minuteOfDay: Int): Boolean {
        if (!enabled) return false
        return if (startMinuteOfDay <= endMinuteOfDay) {
            minuteOfDay in startMinuteOfDay until endMinuteOfDay
        } else {
            minuteOfDay >= startMinuteOfDay || minuteOfDay < endMinuteOfDay
        }
    }
}

@Serializable
enum class AppThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

@Serializable
enum class DisplayLayoutMode(val displayName: String) {
    LIST("List"),
    BOARD("Board"),
    CALENDAR("Calendar")
}

@Serializable
enum class TaskGroupingMode(val displayName: String) {
    CONTEXT_PLACE("Context / Smart Place"),
    STATUS("Status")
}

@Serializable
enum class TaskSortMode(val displayName: String) {
    SMART_CONTEXT_SCORE("Smart Context Score"),
    PRIORITY("Priority"),
    DEADLINE("Deadline"),
    DURATION("Duration")
}

@Serializable
data class TabDisplayPreferences(
    val layout: DisplayLayoutMode = DisplayLayoutMode.LIST,
    val grouping: TaskGroupingMode = TaskGroupingMode.CONTEXT_PLACE,
    val sortBy: TaskSortMode = TaskSortMode.SMART_CONTEXT_SCORE
)

@Serializable
data class GlobalAutomationSettings(
    val vacationFocusModeEnabled: Boolean = false,
    val vacationModeDatesIso: Set<String> = emptySet(),
    val quietHours: QuietHoursConfig = QuietHoursConfig(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val amoledPitchBlack: Boolean = false,
    val dynamicColorEnabled: Boolean = false,
    val maskPrivateTasksOnWidgets: Boolean = true,
    val tab1DisplayPrefs: TabDisplayPreferences = TabDisplayPreferences(
        layout = DisplayLayoutMode.LIST,
        grouping = TaskGroupingMode.CONTEXT_PLACE,
        sortBy = TaskSortMode.SMART_CONTEXT_SCORE
    ),
    val tab2DisplayPrefs: TabDisplayPreferences = TabDisplayPreferences(
        layout = DisplayLayoutMode.CALENDAR,
        grouping = TaskGroupingMode.CONTEXT_PLACE,
        sortBy = TaskSortMode.SMART_CONTEXT_SCORE
    ),
    val driveSyncEnabled: Boolean = false,
    val driveSyncAllowMobileData: Boolean = false,
    val driveSyncConnectedEmail: String? = null,
    val driveSyncLastSyncedAtMs: Long? = null,
    val onboardingCompleted: Boolean = false,
    val demoSeedLoaded: Boolean = false
)
