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
        get() = triggerRule != null || dueAtEpochMs != null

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
                conds.any { it is TriggerCondition.ExactTime || it is TriggerCondition.TimeWindow } || dueAtEpochMs != null -> "⏰"
                else -> null
            }
        }

    companion object {
        const val DEFAULT_EMOJI = "📌"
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
