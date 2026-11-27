package com.kairotask.app.wear

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.*
import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.PinSecurityManager
import com.kairotask.app.widget.WidgetRefreshHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline Bluetooth Phone <-> Wear OS Companion bridge powered by Google Wearable Data Layer API
 * (`DataClient` & `MessageClient`). Zero internet or cloud servers are ever touched.
 *
 * Security & Privacy Guarantee:
 * - Only transmits lightweight summaries of the top 5 active "Here & Now" tasks.
 * - Any task with `isPrivate == true` (or any task while App Lock + mask toggle is enabled)
 *   is strictly masked as `"🔒 Private Task"` with emoji `"🔒"` and zero notes/attachments.
 * - Handles incoming watch messages:
 *   - `/task/complete`: checks off task + updates recurrence & completion history.
 *   - `/task/voice_create`: pipes watch speech directly into [HybridVoiceTaskProcessor]
 *     (multilingual emoji detection + `@Place`/`@Car` NLP parsing).
 */
@Singleton
class WearDataLayerBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: KairotaskRepository,
    private val pinSecurityManager: PinSecurityManager,
    private val languageManager: com.kairotask.app.core.security.LanguageManager
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun syncHereNowToWatch() = withContext(Dispatchers.IO) {
        runCatching {
            val tasks = repository.getAllTasks()
            val places = repository.getAllPlaces()
            val cars = repository.getAllCarProfiles()
            val settings = repository.getSettings()
            val appLockEnabled = pinSecurityManager.isAppLockEnabled()
            val activeLangTag = languageManager.currentLanguageTag.value

            val nowMs = System.currentTimeMillis()
            val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
            val activeCar = cars.firstOrNull { it.isConnected }
            val activePlace = places.firstOrNull { it.isCurrentlyInside }

            val contextLabel = when {
                activeCar != null -> "@Car • ${activeCar.name}"
                activePlace != null -> "@${activePlace.name}"
                else -> "Here & Now"
            }

            val snapshot = ContextSnapshot(
                nowEpochMs = nowMs,
                minuteOfDay = ldt.hour * 60 + ldt.minute,
                dayOfWeekIso = ldt.dayOfWeek.value,
                dayOfYear = ldt.dayOfYear,
                places = places.associateBy { it.id },
                placePresence = places.associate {
                    it.id to PlacePresenceState(
                        placeId = it.id,
                        isInside = it.isCurrentlyInside,
                        enteredAtEpochMs = it.lastEnteredAtEpochMs,
                        exitedAtEpochMs = it.lastExitedAtEpochMs,
                        visitCount = it.visitCount
                    )
                },
                carState = CarSessionState(connectedProfileId = activeCar?.id),
                globalSettings = settings
            )

            val prioritized = DashboardPrioritizer.rank(tasks, snapshot)
            val wearSnapshot = buildSanitizedSnapshot(
                prioritizedTasks = prioritized,
                contextLabel = contextLabel,
                languageTag = activeLangTag,
                isAppLockEnabled = appLockEnabled,
                maskAllWhenAppLocked = settings.maskPrivateTasksOnWidgets,
                nowEpochMs = nowMs
            )

            val payloadJson = json.encodeToString(wearSnapshot)
            val putReq = PutDataMapRequest.create(WearSyncPaths.DATA_HERE_NOW).apply {
                dataMap.putString(WearSyncPaths.KEY_PAYLOAD_JSON, payloadJson)
                dataMap.putString("language_tag", activeLangTag)
                dataMap.putLong("updated_at_ms", nowMs)
            }.asPutDataRequest().setUrgent()

            Wearable.getDataClient(context).putDataItem(putReq).await()
        }
    }

    suspend fun handleWatchMessage(path: String, data: ByteArray): Boolean = withContext(Dispatchers.IO) {
        when (path) {
            WearSyncPaths.MSG_TASK_COMPLETE -> {
                val taskId = String(data, Charsets.UTF_8).trim()
                if (taskId.isBlank()) return@withContext false
                val task = repository.getTaskById(taskId) ?: return@withContext false
                val now = System.currentTimeMillis()
                val updated = RecurrenceCalculator.completeTask(task, now)
                repository.upsertTask(updated)
                repository.recordCompletion(
                    TaskCompletionRecord(
                        taskId = task.id,
                        taskTitle = task.title,
                        completedAtEpochMs = now,
                        contextSummary = "Completed from Wear OS Watch"
                    )
                )
                WidgetRefreshHelper.refreshAll(context)
                syncHereNowToWatch()
                true
            }

            WearSyncPaths.MSG_VOICE_CREATE -> {
                val spokenTranscript = String(data, Charsets.UTF_8).trim()
                if (spokenTranscript.isBlank()) return@withContext false
                val places = repository.getAllPlaces()
                val nfcTags = repository.getAllNfcTags()
                val voiceResult = HybridVoiceTaskProcessor.process(
                    transcript = spokenTranscript,
                    encryptedAudioAttachment = null,
                    knownPlaces = places,
                    knownNfcTags = nfcTags,
                    capturedAtEpochMs = System.currentTimeMillis(),
                    preferredLanguageTag = languageManager.currentLanguageTag.value
                )
                repository.upsertTask(voiceResult.task)
                WidgetRefreshHelper.refreshAll(context)
                syncHereNowToWatch()
                true
            }

            else -> false
        }
    }

    companion object {
        const val MAX_WATCH_TASKS = 5

        /**
         * Pure deterministic formatter sanitizing tasks prior to Bluetooth transfer.
         * Strictly masks `isPrivate == true` task titles as `"🔒 Private Task"` so sensitive
         * titles never leave the phone vault in plaintext.
         */
        fun buildSanitizedSnapshot(
            prioritizedTasks: List<PrioritizedTask>,
            contextLabel: String,
            languageTag: String = "en",
            isAppLockEnabled: Boolean = false,
            maskAllWhenAppLocked: Boolean = false,
            nowEpochMs: Long = System.currentTimeMillis()
        ): WearHereNowSnapshot {
            val summaries = prioritizedTasks
                .asSequence()
                .filter { it.task.status == TaskStatus.ACTIVE || it.task.status == TaskStatus.SNOOZED }
                .take(MAX_WATCH_TASKS)
                .map { item ->
                    val task = item.task
                    val shouldMask = task.isPrivate || (isAppLockEnabled && maskAllWhenAppLocked)
                    if (shouldMask) {
                        WearTaskSummary(
                            id = task.id,
                            title = WearSyncPaths.MASKED_PRIVATE_TITLE,
                            emoji = "🔒",
                            colorHex = task.colorHex,
                            contextBadge = null,
                            isPrivateMasked = true
                        )
                    } else {
                        WearTaskSummary(
                            id = task.id,
                            title = task.title,
                            emoji = task.emoji,
                            colorHex = task.colorHex,
                            contextBadge = item.contextBadges.firstOrNull(),
                            isPrivateMasked = false
                        )
                    }
                }
                .toList()

            return WearHereNowSnapshot(
                contextLabel = contextLabel,
                languageTag = languageTag,
                updatedAtEpochMs = nowEpochMs,
                tasks = summaries
            )
        }
    }
}
