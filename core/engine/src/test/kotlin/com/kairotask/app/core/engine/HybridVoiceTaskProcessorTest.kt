package com.kairotask.app.core.engine

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class HybridVoiceTaskProcessorTest {

    private val freshMart = SmartPlace(
        id = "place_market",
        name = "FreshMart",
        category = PlaceCategory.SUPERMARKET,
        latitude = 37.78,
        longitude = -122.42
    )

    private val sampleAudioAttachment = VaultAttachment(
        id = "att_voice_1",
        taskId = "task_voice_1",
        fileName = "Voice Memo 14:35.m4a",
        mimeType = "audio/mp4",
        attachmentType = AttachmentType.VOICE_MEMO,
        vaultFileName = "voice_1.m4a.enc",
        fileSizeBytes = 24_576L
    )

    @Test
    fun process_withValidTranscript_extractsStructuredContextPriorityDurationEmojiAndAudio() {
        val result = HybridVoiceTaskProcessor.process(
            transcript = "Buy oat milk at FreshMart high priority 15 minutes",
            encryptedAudioAttachment = sampleAudioAttachment,
            knownPlaces = listOf(freshMart),
            capturedAtEpochMs = 1_764_254_100_000L,
            zoneId = ZoneOffset.UTC
        )

        assertThat(result.usedTranscript).isTrue()
        assertThat(result.usedOfflineAudioFallback).isFalse()

        val task = result.task
        assertThat(task.id).isEqualTo("task_voice_1")
        assertThat(task.title).isEqualTo("Buy oat milk")
        assertThat(task.priority).isEqualTo(TaskPriority.HIGH)
        assertThat(task.estimatedMinutes).isEqualTo(15)
        assertThat(task.emoji).isEqualTo("🥛")
        assertThat(task.attachments).hasSize(1)
        assertThat(task.attachments.first().vaultFileName).isEqualTo("voice_1.m4a.enc")

        val arriveCond = task.triggerRule?.allConditions()
            ?.filterIsInstance<TriggerCondition.LocationArrive>()
            ?.firstOrNull()
        assertThat(arriveCond).isNotNull()
        assertThat(arriveCond!!.placeId).isEqualTo("place_market")
    }

    @Test
    fun process_withSpokenCarContext_bindsCarEnterRuleAndCallEmoji() {
        val result = HybridVoiceTaskProcessor.process(
            transcript = "Call mom in the car",
            encryptedAudioAttachment = sampleAudioAttachment,
            knownPlaces = listOf(freshMart)
        )

        assertThat(result.usedTranscript).isTrue()
        assertThat(result.task.title).isEqualTo("Call mom")
        assertThat(result.task.emoji).isEqualTo("📞")
        val carCond = result.task.triggerRule?.allConditions()
            ?.filterIsInstance<TriggerCondition.CarEnter>()
            ?.firstOrNull()
        assertThat(carCond).isNotNull()
    }

    @Test
    fun process_whenOfflineOrTranscriptBlank_fallsBackToTimestampedVoiceTaskWithEncryptedM4a() {
        val capturedAt = LocalDateTime.of(2026, 11, 27, 14, 35)
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()

        val result = HybridVoiceTaskProcessor.process(
            transcript = "   ",
            encryptedAudioAttachment = sampleAudioAttachment,
            knownPlaces = listOf(freshMart),
            capturedAtEpochMs = capturedAt,
            zoneId = ZoneOffset.UTC
        )

        assertThat(result.usedTranscript).isFalse()
        assertThat(result.usedOfflineAudioFallback).isTrue()

        val task = result.task
        assertThat(task.title).isEqualTo("🎙️ Voice Task (14:35)")
        assertThat(task.emoji).isEqualTo("🎙️")
        assertThat(task.isEmojiUserLocked).isTrue()
        assertThat(task.attachments).hasSize(1)
        assertThat(task.attachments.first().attachmentType).isEqualTo(AttachmentType.VOICE_MEMO)
        assertThat(task.attachments.first().vaultFileName).isEqualTo("voice_1.m4a.enc")
    }
}
