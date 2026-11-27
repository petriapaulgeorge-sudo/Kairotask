package com.kairotask.app.core.engine

import com.kairotask.app.core.model.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

data class VoiceTaskResult(
    val task: Task,
    val usedTranscript: Boolean,
    val usedOfflineAudioFallback: Boolean,
    val recognizedTokens: List<String> = emptyList()
)

/**
 * Hybrid offline-resilient Voice Task Processor:
 * - Smart Parsing path: When speech-to-text succeeds, normalizes spoken context phrases
 *   (e.g., "at market", "at home", "in the car", "high priority", "15 minutes") into tokens,
 *   runs QuickAddParser + MultilingualEmojiSuggester, and attaches the encrypted `.m4a` audio note.
 * - Offline / Noisy Fallback path: When speech recognition fails or returns blank (e.g. underground
 *   garage or highway noise), saves `"🎙️ Voice Task (HH:mm)"` with the encrypted `.m4a` attachment
 *   so the thought is never lost.
 */
object HybridVoiceTaskProcessor {

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun process(
        transcript: String?,
        encryptedAudioAttachment: VaultAttachment?,
        knownPlaces: List<SmartPlace> = emptyList(),
        knownNfcTags: List<NfcTagAnchor> = emptyList(),
        capturedAtEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        preferredLanguageTag: String? = null
    ): VoiceTaskResult {
        val cleanedTranscript = transcript?.trim().orEmpty()
        val taskId = encryptedAudioAttachment?.taskId ?: UUID.randomUUID().toString()
        val attachments = listOfNotNull(
            encryptedAudioAttachment?.copy(taskId = taskId)
        )

        if (cleanedTranscript.isEmpty()) {
            val hhmm = Instant.ofEpochMilli(capturedAtEpochMs)
                .atZone(zoneId)
                .toLocalTime()
                .format(timeFormatter)

            val fallbackTask = Task(
                id = taskId,
                title = "🎙️ Voice Task ($hhmm)",
                emoji = "🎙️",
                isEmojiUserLocked = true,
                notes = if (attachments.isNotEmpty()) {
                    "Captured offline as encrypted AAC (.m4a) audio note."
                } else {
                    "Voice capture saved."
                },
                priority = TaskPriority.MEDIUM,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 5,
                attachments = attachments,
                createdAtEpochMs = capturedAtEpochMs,
                updatedAtEpochMs = capturedAtEpochMs
            )
            return VoiceTaskResult(
                task = fallbackTask,
                usedTranscript = false,
                usedOfflineAudioFallback = true
            )
        }

        val normalizedForParser = normalizeSpokenTokens(cleanedTranscript, knownPlaces)
        val parsed = QuickAddParser.parse(
            input = normalizedForParser,
            knownPlaces = knownPlaces,
            knownNfcTags = knownNfcTags
        )
        val suggestedEmoji = MultilingualEmojiSuggester.suggest(
            input = parsed.title,
            preferredLanguageTag = preferredLanguageTag
        ).primaryEmoji

        val task = Task(
            id = taskId,
            title = parsed.title,
            emoji = suggestedEmoji,
            isEmojiUserLocked = false,
            notes = if (attachments.isNotEmpty()) {
                "Voice transcript: \"$cleanedTranscript\""
            } else {
                ""
            },
            priority = parsed.priority,
            energyLevel = parsed.energyLevel,
            estimatedMinutes = parsed.estimatedMinutes,
            isPrivate = parsed.isPrivate,
            isWorkRelated = parsed.isWorkRelated,
            triggerRule = parsed.triggerRule,
            actionLink = parsed.actionLink,
            attachments = attachments,
            createdAtEpochMs = capturedAtEpochMs,
            updatedAtEpochMs = capturedAtEpochMs
        )

        return VoiceTaskResult(
            task = task,
            usedTranscript = true,
            usedOfflineAudioFallback = false,
            recognizedTokens = parsed.recognizedTokens
        )
    }

    /**
     * Converts natural spoken phrasing into QuickAddParser tokens while preserving
     * explicit `@Place`, `!high`, `~15m`, `#low`, `*private` tokens untouched.
     */
    internal fun normalizeSpokenTokens(
        spoken: String,
        knownPlaces: List<SmartPlace>
    ): String {
        var result = spoken

        // Spoken priority phrases
        result = result.replace(Regex("""(?i)\bhigh priority\b"""), "!high")
        result = result.replace(Regex("""(?i)\burgent priority\b"""), "!urgent")
        result = result.replace(Regex("""(?i)\blow priority\b"""), "!low")

        // Spoken duration phrases ("15 minutes", "10 mins", "2 hours")
        result = result.replace(Regex("""(?i)\b(\d{1,3})\s*(?:minutes|minute|mins|min)\b"""), "~$1m")
        result = result.replace(Regex("""(?i)\b(\d{1,2})\s*(?:hours|hour|hrs|hr)\b"""), "~$1h")

        // Spoken car context
        result = result.replace(Regex("""(?i)\b(?:in the car|when entering car|enter car)\b"""), "@Car")
        result = result.replace(Regex("""(?i)\b(?:exit car|leaving the car|out of the car)\b"""), "@ExitCar")

        // Spoken known Smart Places ("at Home", "at FreshMart", "at Market")
        val placeNames = (knownPlaces.map { it.name } + listOf("Home", "Work", "Gym", "Market", "Supermarket", "Parents", "Pharmacy"))
            .distinct()
            .sortedByDescending { it.length }

        for (placeName in placeNames) {
            val escaped = Regex.escape(placeName)
            val compact = placeName.replace(" ", "")
            result = result.replace(Regex("""(?i)\b(?:at|when at|arrive at)\s+(?:the\s+)?$escaped\b"""), "@$compact")
        }

        return result.replace(Regex("\\s+"), " ").trim()
    }
}
