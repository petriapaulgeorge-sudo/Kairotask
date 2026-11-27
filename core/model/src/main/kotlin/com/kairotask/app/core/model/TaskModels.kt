package com.kairotask.app.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class TaskPriority(val displayName: String, val weight: Int) {
    LOW("Low", 1),
    MEDIUM("Medium", 2),
    HIGH("High", 3),
    URGENT("Urgent", 4)
}

@Serializable
enum class EnergyLevel(val displayName: String) {
    LOW("Low Energy"),
    MEDIUM("Balanced"),
    DEEP_FOCUS("Deep Focus")
}

@Serializable
enum class TaskStatus {
    ACTIVE,
    COMPLETED,
    SNOOZED,
    ARCHIVED
}

@Serializable
enum class TaskSchedulingMode(val displayName: String) {
    INBOX("Inbox"),
    ALL_DAY("All-day"),
    PLANNED("Planned")
}

@Serializable
enum class RuleActionType(val displayName: String) {
    NOTIFY_ONLY("Notify Only"),
    AUTO_RESCHEDULE_NEXT_WORKDAY("Auto-Reschedule Next Workday"),
    AUTO_MOVE_TO_TODAY("Auto-Move to Today"),
    UPDATE_PRIORITY_HIGH("Set Priority High"),
    APPEND_TAG("Append Tag")
}

data class TaskColorSwatch(
    val name: String,
    val hex: String
)

object TaskColorPalette {
    val SWATCHES: List<TaskColorSwatch> = listOf(
        TaskColorSwatch("Sapphire", "#4F46E5"),
        TaskColorSwatch("Emerald", "#10B981"),
        TaskColorSwatch("Amber", "#F59E0B"),
        TaskColorSwatch("Coral", "#EF4444"),
        TaskColorSwatch("Violet", "#8B5CF6"),
        TaskColorSwatch("Teal", "#14B8A6"),
        TaskColorSwatch("Rose", "#F43F5E"),
        TaskColorSwatch("Slate", "#64748B")
    )
}

@Serializable
enum class AttachmentType {
    PHOTO,
    DOCUMENT,
    PDF,
    VOICE_MEMO,
    FILE
}

@Serializable
enum class ActionLinkType {
    NONE,
    DIAL_CONTACT,
    NAVIGATE_TO_PLACE
}

@Serializable
data class ChecklistItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isCompleted: Boolean = false,
    val sortOrder: Int = 0,
    val resetOnRecurrence: Boolean = true
)

@Serializable
data class VaultAttachment(
    val id: String = UUID.randomUUID().toString(),
    val taskId: String,
    val fileName: String,
    val mimeType: String,
    val attachmentType: AttachmentType,
    val vaultFileName: String,
    val fileSizeBytes: Long = 0L,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val expiresAtEpochMs: Long? = null
)

@Serializable
data class TaskActionLink(
    val type: ActionLinkType = ActionLinkType.NONE,
    val label: String = "",
    val targetValue: String = ""
)

@Serializable
data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val emoji: String = DEFAULT_EMOJI,
    val isEmojiUserLocked: Boolean = false,
    val notes: String = "",
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val energyLevel: EnergyLevel = EnergyLevel.MEDIUM,
    val estimatedMinutes: Int = 15,
    val schedulingMode: TaskSchedulingMode = TaskSchedulingMode.INBOX,
    val scheduledStartMinute: Int? = null,
    val colorHex: String = DEFAULT_COLOR_HEX,
    val actualMinutesSpent: Int = 0,
    val status: TaskStatus = TaskStatus.ACTIVE,
    val isPrivate: Boolean = false,
    val isWorkRelated: Boolean = false,
    val isCommuteOrSchool: Boolean = false,
    val dueAtEpochMs: Long? = null,
    val snoozedUntilEpochMs: Long? = null,
    val snoozeTargetPlaceId: String? = null,
    val snoozeUntilCar: Boolean = false,
    val checklist: List<ChecklistItem> = emptyList(),
    val autoResetChecklistOnRecur: Boolean = true,
    val attachments: List<VaultAttachment> = emptyList(),
    val actionLink: TaskActionLink? = null,
    val triggerRule: TriggerRule? = null,
    val recurrence: RecurrenceSpec? = null,
    val ignoredCount: Int = 0,
    val lastTriggeredAtEpochMs: Long? = null,
    val lastCompletedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val isStickyNotification: Boolean = false
) {
    val needsDecayPrompt: Boolean
        get() = status == TaskStatus.ACTIVE && ignoredCount >= DECAY_DISMISSAL_THRESHOLD

    val isCallOrMessageTask: Boolean
        get() = triggerRule?.containsCommunicationCondition() == true ||
            actionLink?.type == ActionLinkType.DIAL_CONTACT

    /**
     * Distinguishes active Smart Reminders (bound to time or context trigger)
     * from calm To-Do Inbox items (zero notification pressure).
     */
    val isReminder: Boolean
        get() = triggerRule != null || dueAtEpochMs != null || schedulingMode == TaskSchedulingMode.PLANNED

    val isTodo: Boolean
        get() = !isReminder

    val primaryTriggerGlyph: String?
        get() {
            val conds = triggerRule?.allConditions().orEmpty()
            return when {
                conds.any { it is TriggerCondition.LocationArrive || it is TriggerCondition.LocationLeave || it is TriggerCondition.LocationDwell || it is TriggerCondition.LocationReturnAfterAbsence || it is TriggerCondition.EnRouteCorridor } -> "📍"
                conds.any { it is TriggerCondition.CarEnter || it is TriggerCondition.CarExit } -> "🚗"
                conds.any { it is TriggerCondition.PhoneCall } -> "📞"
                conds.any { it is TriggerCondition.MessagingKeyword } -> "💬"
                conds.any { it is TriggerCondition.NfcTap } -> "🏷️"
                conds.any { it is TriggerCondition.SolarEvent } -> "🌅"
                conds.any { it is TriggerCondition.ExactTime || it is TriggerCondition.TimeWindow } || dueAtEpochMs != null || schedulingMode == TaskSchedulingMode.PLANNED -> "⏰"
                else -> null
            }
        }

    /**
     * Creates a fresh uncompleted clone of this task preserving subtasks (reset to unchecked),
     * color swatch, emoji, scheduling metadata, and trigger rules, appending " (Copy)" to title.
     */
    fun duplicateForReuse(nowEpochMs: Long = System.currentTimeMillis()): Task {
        val newTaskId = UUID.randomUUID().toString()
        val clonedChecklist = checklist.mapIndexed { idx, item ->
            item.copy(
                id = UUID.randomUUID().toString(),
                isCompleted = false,
                sortOrder = idx
            )
        }
        return copy(
            id = newTaskId,
            title = if (title.endsWith(" (Copy)")) title else "$title (Copy)",
            status = TaskStatus.ACTIVE,
            actualMinutesSpent = 0,
            snoozedUntilEpochMs = null,
            snoozeTargetPlaceId = null,
            snoozeUntilCar = false,
            checklist = clonedChecklist,
            attachments = emptyList(),
            ignoredCount = 0,
            lastTriggeredAtEpochMs = null,
            lastCompletedAtEpochMs = null,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs
        )
    }

    companion object {
        const val DEFAULT_EMOJI = "📌"
        const val DEFAULT_COLOR_HEX = "#4F46E5"
        const val DECAY_DISMISSAL_THRESHOLD = 3
    }
}

@Serializable
data class TaskCompletionRecord(
    val id: String = UUID.randomUUID().toString(),
    val taskId: String,
    val taskTitle: String,
    val completedAtEpochMs: Long,
    val contextSummary: String = ""
)
