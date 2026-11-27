package com.kairotask.app.wear

import android.content.Context
import com.google.android.gms.wearable.Wearable
import com.kairotask.app.core.model.WearHereNowSnapshot
import com.kairotask.app.core.model.WearSyncPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Watch-local offline cache and Bluetooth Wearable Data Layer transmitter (`MessageClient`).
 * Never uses internet or cloud endpoints.
 */
object WearSyncRepository {

    private const val PREFS_NAME = "kairotask_wear_cache"
    private const val KEY_SNAPSHOT = "here_now_snapshot_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _snapshot = MutableStateFlow(WearHereNowSnapshot())
    val snapshot: StateFlow<WearHereNowSnapshot> = _snapshot.asStateFlow()

    fun loadCached(context: Context) {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SNAPSHOT, null) ?: return
        runCatching { json.decodeFromString<WearHereNowSnapshot>(raw) }
            .onSuccess { _snapshot.value = it }
    }

    fun saveSnapshotJson(context: Context, rawJson: String) {
        runCatching { json.decodeFromString<WearHereNowSnapshot>(rawJson) }
            .onSuccess { parsed ->
                _snapshot.value = parsed
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_SNAPSHOT, rawJson)
                    .apply()
            }
    }

    suspend fun sendTaskComplete(context: Context, taskId: String): Boolean = withContext(Dispatchers.IO) {
        // Optimistically remove completed item on watch
        val current = _snapshot.value
        val updated = current.copy(tasks = current.tasks.filterNot { it.id == taskId })
        _snapshot.value = updated
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SNAPSHOT, json.encodeToString(updated))
            .apply()

        sendMessageToConnectedNodes(
            context = context,
            path = WearSyncPaths.MSG_TASK_COMPLETE,
            payload = taskId.toByteArray(Charsets.UTF_8)
        )
    }

    suspend fun sendVoiceTranscript(context: Context, transcript: String): Boolean = withContext(Dispatchers.IO) {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return@withContext false
        sendMessageToConnectedNodes(
            context = context,
            path = WearSyncPaths.MSG_VOICE_CREATE,
            payload = trimmed.toByteArray(Charsets.UTF_8)
        )
    }

    private suspend fun sendMessageToConnectedNodes(
        context: Context,
        path: String,
        payload: ByteArray
    ): Boolean = runCatching {
        val nodes = Wearable.getNodeClient(context).connectedNodes.await()
        if (nodes.isEmpty()) return@runCatching false
        val messageClient = Wearable.getMessageClient(context)
        nodes.forEach { node ->
            messageClient.sendMessage(node.id, path, payload).await()
        }
        true
    }.getOrDefault(false)
}
