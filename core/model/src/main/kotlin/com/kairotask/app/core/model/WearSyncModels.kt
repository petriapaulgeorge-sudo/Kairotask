package com.kairotask.app.core.model

import kotlinx.serialization.Serializable

/**
 * Lightweight, privacy-sanitized payload synchronized exclusively over Bluetooth
 * between Phone (`:app`) and Wear OS Companion (`:wear`) via Google Wearable Data Layer API.
 * Never transmits private task titles, notes, or encrypted vault attachments.
 */
@Serializable
data class WearTaskSummary(
    val id: String,
    val title: String,
    val emoji: String = Task.DEFAULT_EMOJI,
    val colorHex: String = Task.DEFAULT_COLOR_HEX,
    val contextBadge: String? = null,
    val isPrivateMasked: Boolean = false
)

@Serializable
data class WearHereNowSnapshot(
    val contextLabel: String = "Here & Now",
    val languageTag: String = "en",
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val tasks: List<WearTaskSummary> = emptyList()
)

object WearSyncPaths {
    const val DATA_HERE_NOW = "/kairotask/here_now"
    const val KEY_PAYLOAD_JSON = "payload_json"
    const val MSG_TASK_COMPLETE = "/task/complete"
    const val MSG_VOICE_CREATE = "/task/voice_create"
    const val MASKED_PRIVATE_TITLE = "🔒 Private Task"
}
