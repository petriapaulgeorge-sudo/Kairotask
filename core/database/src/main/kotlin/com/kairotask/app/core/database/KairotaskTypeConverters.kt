package com.kairotask.app.core.database

import androidx.room.TypeConverter
import com.kairotask.app.core.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class KairotaskTypeConverters {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @TypeConverter fun fromPriority(v: TaskPriority): String = v.name
    @TypeConverter fun toPriority(v: String): TaskPriority = TaskPriority.valueOf(v)

    @TypeConverter fun fromEnergy(v: EnergyLevel): String = v.name
    @TypeConverter fun toEnergy(v: String): EnergyLevel = EnergyLevel.valueOf(v)

    @TypeConverter fun fromStatus(v: TaskStatus): String = v.name
    @TypeConverter fun toStatus(v: String): TaskStatus = TaskStatus.valueOf(v)

    @TypeConverter fun fromSchedulingMode(v: TaskSchedulingMode): String = v.name
    @TypeConverter fun toSchedulingMode(v: String): TaskSchedulingMode =
        runCatching { TaskSchedulingMode.valueOf(v) }.getOrDefault(TaskSchedulingMode.INBOX)

    @TypeConverter fun fromRuleActionType(v: RuleActionType): String = v.name
    @TypeConverter fun toRuleActionType(v: String): RuleActionType =
        runCatching { RuleActionType.valueOf(v) }.getOrDefault(RuleActionType.NOTIFY_ONLY)

    @TypeConverter fun fromPlaceCategory(v: PlaceCategory): String = v.name
    @TypeConverter fun toPlaceCategory(v: String): PlaceCategory = PlaceCategory.valueOf(v)

    @TypeConverter fun fromNfcAction(v: NfcActionType): String = v.name
    @TypeConverter fun toNfcAction(v: String): NfcActionType = NfcActionType.valueOf(v)

    @TypeConverter fun fromAuditOutcome(v: AuditOutcome): String = v.name
    @TypeConverter fun toAuditOutcome(v: String): AuditOutcome = AuditOutcome.valueOf(v)

    @TypeConverter fun fromChecklist(list: List<ChecklistItem>): String = json.encodeToString(list)
    @TypeConverter fun toChecklist(raw: String): List<ChecklistItem> =
        runCatching { json.decodeFromString<List<ChecklistItem>>(raw) }.getOrDefault(emptyList())

    @TypeConverter fun fromAttachments(list: List<VaultAttachment>): String = json.encodeToString(list)
    @TypeConverter fun toAttachments(raw: String): List<VaultAttachment> =
        runCatching { json.decodeFromString<List<VaultAttachment>>(raw) }.getOrDefault(emptyList())

    @TypeConverter fun fromActionLink(link: TaskActionLink?): String? = link?.let { json.encodeToString(it) }
    @TypeConverter fun toActionLink(raw: String?): TaskActionLink? =
        raw?.let { runCatching { json.decodeFromString<TaskActionLink>(it) }.getOrNull() }

    @TypeConverter fun fromTriggerRule(rule: TriggerRule?): String? = rule?.let { json.encodeToString(it) }
    @TypeConverter fun toTriggerRule(raw: String?): TriggerRule? =
        raw?.let { runCatching { json.decodeFromString<TriggerRule>(it) }.getOrNull() }

    @TypeConverter fun fromRecurrence(spec: RecurrenceSpec?): String? = spec?.let { json.encodeToString(it) }
    @TypeConverter fun toRecurrence(raw: String?): RecurrenceSpec? =
        raw?.let { runCatching { json.decodeFromString<RecurrenceSpec>(it) }.getOrNull() }

    @TypeConverter fun fromStringList(list: List<String>): String = json.encodeToString(list)
    @TypeConverter fun toStringList(raw: String): List<String> =
        runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())

    @TypeConverter fun fromSettings(settings: GlobalAutomationSettings): String = json.encodeToString(settings)
    @TypeConverter fun toSettings(raw: String): GlobalAutomationSettings =
        runCatching { json.decodeFromString<GlobalAutomationSettings>(raw) }.getOrDefault(GlobalAutomationSettings())
}
