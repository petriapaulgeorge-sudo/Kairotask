package com.kairotask.app.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.kairotask.app.core.model.*

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val emoji: String = Task.DEFAULT_EMOJI,
    val isEmojiUserLocked: Boolean = false,
    val notes: String,
    val priority: TaskPriority,
    val energyLevel: EnergyLevel,
    val estimatedMinutes: Int,
    val schedulingMode: TaskSchedulingMode = TaskSchedulingMode.INBOX,
    val scheduledStartMinute: Int? = null,
    val colorHex: String = Task.DEFAULT_COLOR_HEX,
    val actualMinutesSpent: Int = 0,
    val status: TaskStatus,
    val isPrivate: Boolean,
    val isWorkRelated: Boolean,
    val isCommuteOrSchool: Boolean,
    val dueAtEpochMs: Long?,
    val snoozedUntilEpochMs: Long?,
    val snoozeTargetPlaceId: String?,
    val snoozeUntilCar: Boolean,
    val checklist: List<ChecklistItem>,
    val autoResetChecklistOnRecur: Boolean,
    val attachments: List<VaultAttachment>,
    val actionLink: TaskActionLink?,
    val triggerRule: TriggerRule?,
    val recurrence: RecurrenceSpec?,
    val ignoredCount: Int,
    val lastTriggeredAtEpochMs: Long?,
    val lastCompletedAtEpochMs: Long?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val isStickyNotification: Boolean
)

@Entity(tableName = "trigger_groups")
data class TriggerGroupEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val ruleJson: String,
    val postTriggerAction: RuleActionType = RuleActionType.NOTIFY_ONLY,
    val actionPayload: String? = null
)

@Entity(tableName = "smart_places")
data class SmartPlaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: PlaceCategory,
    val latitude: Double,
    val longitude: Double,
    val entryRadiusMeters: Float,
    val wifiSsid: String?,
    val wifiBssid: String?,
    val address: String,
    val iconKey: String,
    val colorHex: Long,
    val visitCount: Int,
    val lastEnteredAtEpochMs: Long?,
    val lastExitedAtEpochMs: Long?,
    val isCurrentlyInside: Boolean
)

@Entity(tableName = "car_profiles")
data class CarBluetoothProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val macAddress: String,
    val isHeadUnit: Boolean,
    val exitDelaySeconds: Int,
    val autoParkingPinEnabled: Boolean,
    val isConnected: Boolean,
    val lastConnectedAtEpochMs: Long?,
    val lastDisconnectedAtEpochMs: Long?
)

@Entity(tableName = "nfc_tags")
data class NfcTagAnchorEntity(
    @PrimaryKey val id: String,
    val tagUid: String,
    val label: String,
    val actionType: NfcActionType,
    val linkedTaskIds: List<String>,
    val linkedPlaceId: String?
)

@Entity(tableName = "parking_pins")
data class ParkingPinEntity(
    @PrimaryKey val id: String,
    val carProfileId: String,
    val carName: String,
    val latitude: Double,
    val longitude: Double,
    val parkedAtEpochMs: Long,
    val floorOrZoneNote: String,
    val meterExpiresAtEpochMs: Long?,
    val isActive: Boolean
)

@Entity(tableName = "trigger_audit_logs")
data class TriggerAuditLogEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val taskTitle: String,
    val timestampEpochMs: Long,
    val outcome: AuditOutcome,
    val reason: String,
    val matchedConditions: List<String>,
    val isDryRun: Boolean
)

@Entity(tableName = "task_completions")
data class TaskCompletionEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val taskTitle: String,
    val completedAtEpochMs: Long,
    val contextSummary: String
)

@Entity(tableName = "app_config")
data class AppConfigEntity(
    @PrimaryKey val id: Int = 1,
    val settings: GlobalAutomationSettings
)

fun TaskEntity.toDomain() = Task(
    id = id,
    title = title,
    emoji = emoji,
    isEmojiUserLocked = isEmojiUserLocked,
    notes = notes,
    priority = priority,
    energyLevel = energyLevel,
    estimatedMinutes = estimatedMinutes,
    schedulingMode = schedulingMode,
    scheduledStartMinute = scheduledStartMinute,
    colorHex = colorHex,
    actualMinutesSpent = actualMinutesSpent,
    status = status,
    isPrivate = isPrivate,
    isWorkRelated = isWorkRelated,
    isCommuteOrSchool = isCommuteOrSchool,
    dueAtEpochMs = dueAtEpochMs,
    snoozedUntilEpochMs = snoozedUntilEpochMs,
    snoozeTargetPlaceId = snoozeTargetPlaceId,
    snoozeUntilCar = snoozeUntilCar,
    checklist = checklist,
    autoResetChecklistOnRecur = autoResetChecklistOnRecur,
    attachments = attachments,
    actionLink = actionLink,
    triggerRule = triggerRule,
    recurrence = recurrence,
    ignoredCount = ignoredCount,
    lastTriggeredAtEpochMs = lastTriggeredAtEpochMs,
    lastCompletedAtEpochMs = lastCompletedAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    isStickyNotification = isStickyNotification
)

fun Task.toEntity() = TaskEntity(
    id = id,
    title = title,
    emoji = emoji,
    isEmojiUserLocked = isEmojiUserLocked,
    notes = notes,
    priority = priority,
    energyLevel = energyLevel,
    estimatedMinutes = estimatedMinutes,
    schedulingMode = schedulingMode,
    scheduledStartMinute = scheduledStartMinute,
    colorHex = colorHex,
    actualMinutesSpent = actualMinutesSpent,
    status = status,
    isPrivate = isPrivate,
    isWorkRelated = isWorkRelated,
    isCommuteOrSchool = isCommuteOrSchool,
    dueAtEpochMs = dueAtEpochMs,
    snoozedUntilEpochMs = snoozedUntilEpochMs,
    snoozeTargetPlaceId = snoozeTargetPlaceId,
    snoozeUntilCar = snoozeUntilCar,
    checklist = checklist,
    autoResetChecklistOnRecur = autoResetChecklistOnRecur,
    attachments = attachments,
    actionLink = actionLink,
    triggerRule = triggerRule,
    recurrence = recurrence,
    ignoredCount = ignoredCount,
    lastTriggeredAtEpochMs = lastTriggeredAtEpochMs,
    lastCompletedAtEpochMs = lastCompletedAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    isStickyNotification = isStickyNotification
)

fun SmartPlaceEntity.toDomain() = SmartPlace(
    id = id,
    name = name,
    category = category,
    latitude = latitude,
    longitude = longitude,
    entryRadiusMeters = entryRadiusMeters,
    wifiSsid = wifiSsid,
    wifiBssid = wifiBssid,
    address = address,
    iconKey = iconKey,
    colorHex = colorHex,
    visitCount = visitCount,
    lastEnteredAtEpochMs = lastEnteredAtEpochMs,
    lastExitedAtEpochMs = lastExitedAtEpochMs,
    isCurrentlyInside = isCurrentlyInside
)

fun SmartPlace.toEntity() = SmartPlaceEntity(
    id = id,
    name = name,
    category = category,
    latitude = latitude,
    longitude = longitude,
    entryRadiusMeters = entryRadiusMeters,
    wifiSsid = wifiSsid,
    wifiBssid = wifiBssid,
    address = address,
    iconKey = iconKey,
    colorHex = colorHex,
    visitCount = visitCount,
    lastEnteredAtEpochMs = lastEnteredAtEpochMs,
    lastExitedAtEpochMs = lastExitedAtEpochMs,
    isCurrentlyInside = isCurrentlyInside
)

fun CarBluetoothProfileEntity.toDomain() = CarBluetoothProfile(
    id = id,
    name = name,
    macAddress = macAddress,
    isHeadUnit = isHeadUnit,
    exitDelaySeconds = exitDelaySeconds,
    autoParkingPinEnabled = autoParkingPinEnabled,
    isConnected = isConnected,
    lastConnectedAtEpochMs = lastConnectedAtEpochMs,
    lastDisconnectedAtEpochMs = lastDisconnectedAtEpochMs
)

fun CarBluetoothProfile.toEntity() = CarBluetoothProfileEntity(
    id = id,
    name = name,
    macAddress = macAddress,
    isHeadUnit = isHeadUnit,
    exitDelaySeconds = exitDelaySeconds,
    autoParkingPinEnabled = autoParkingPinEnabled,
    isConnected = isConnected,
    lastConnectedAtEpochMs = lastConnectedAtEpochMs,
    lastDisconnectedAtEpochMs = lastDisconnectedAtEpochMs
)

fun NfcTagAnchorEntity.toDomain() = NfcTagAnchor(
    id = id,
    tagUid = tagUid,
    label = label,
    actionType = actionType,
    linkedTaskIds = linkedTaskIds,
    linkedPlaceId = linkedPlaceId
)

fun NfcTagAnchor.toEntity() = NfcTagAnchorEntity(
    id = id,
    tagUid = tagUid,
    label = label,
    actionType = actionType,
    linkedTaskIds = linkedTaskIds,
    linkedPlaceId = linkedPlaceId
)

fun ParkingPinEntity.toDomain() = ParkingPin(
    id = id,
    carProfileId = carProfileId,
    carName = carName,
    latitude = latitude,
    longitude = longitude,
    parkedAtEpochMs = parkedAtEpochMs,
    floorOrZoneNote = floorOrZoneNote,
    meterExpiresAtEpochMs = meterExpiresAtEpochMs,
    isActive = isActive
)

fun ParkingPin.toEntity() = ParkingPinEntity(
    id = id,
    carProfileId = carProfileId,
    carName = carName,
    latitude = latitude,
    longitude = longitude,
    parkedAtEpochMs = parkedAtEpochMs,
    floorOrZoneNote = floorOrZoneNote,
    meterExpiresAtEpochMs = meterExpiresAtEpochMs,
    isActive = isActive
)

fun TriggerAuditLogEntity.toDomain() = TriggerAuditEntry(
    id = id,
    taskId = taskId,
    taskTitle = taskTitle,
    timestampEpochMs = timestampEpochMs,
    outcome = outcome,
    reason = reason,
    matchedConditions = matchedConditions,
    isDryRun = isDryRun
)

fun TriggerAuditEntry.toEntity() = TriggerAuditLogEntity(
    id = id,
    taskId = taskId,
    taskTitle = taskTitle,
    timestampEpochMs = timestampEpochMs,
    outcome = outcome,
    reason = reason,
    matchedConditions = matchedConditions,
    isDryRun = isDryRun
)

fun TaskCompletionEntity.toDomain() = TaskCompletionRecord(
    id = id,
    taskId = taskId,
    taskTitle = taskTitle,
    completedAtEpochMs = completedAtEpochMs,
    contextSummary = contextSummary
)

fun TaskCompletionRecord.toEntity() = TaskCompletionEntity(
    id = id,
    taskId = taskId,
    taskTitle = taskTitle,
    completedAtEpochMs = completedAtEpochMs,
    contextSummary = contextSummary
)

@Entity(tableName = "birthdays")
data class BirthdayEntity(
    @PrimaryKey val id: String,
    val personName: String,
    val contactLookupKey: String? = null,
    val phoneNumber: String? = null,
    val birthMonth: Int,
    val birthDay: Int,
    val birthYear: Int? = null,
    val giftReminderDaysBefore: Int = 3,
    val preferredTriggerContext: String = BirthdayTriggerContext.CAR_OR_MORNING.key,
    val notes: String = "",
    val lastWishedYear: Int? = null
)

fun BirthdayEntity.toDomain() = Birthday(
    id = id,
    personName = personName,
    contactLookupKey = contactLookupKey,
    phoneNumber = phoneNumber,
    birthMonth = birthMonth,
    birthDay = birthDay,
    birthYear = birthYear,
    giftReminderDaysBefore = giftReminderDaysBefore,
    preferredTriggerContext = preferredTriggerContext,
    notes = notes,
    lastWishedYear = lastWishedYear
)

fun Birthday.toEntity() = BirthdayEntity(
    id = id,
    personName = personName,
    contactLookupKey = contactLookupKey,
    phoneNumber = phoneNumber,
    birthMonth = birthMonth,
    birthDay = birthDay,
    birthYear = birthYear,
    giftReminderDaysBefore = giftReminderDaysBefore,
    preferredTriggerContext = preferredTriggerContext,
    notes = notes,
    lastWishedYear = lastWishedYear
)
