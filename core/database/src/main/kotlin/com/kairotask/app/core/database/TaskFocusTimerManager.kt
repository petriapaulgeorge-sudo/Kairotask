package com.kairotask.app.core.database

import com.kairotask.app.core.model.Task
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

data class FocusTimerSession(
    val taskId: String,
    val taskTitle: String,
    val taskEmoji: String,
    val colorHex: String,
    val targetMinutes: Int,
    val elapsedSeconds: Int = 0,
    val isPaused: Boolean = false
) {
    val elapsedFormatted: String
        get() {
            val mins = elapsedSeconds / 60
            val secs = elapsedSeconds % 60
            return "%02d:%02d".format(mins, secs)
        }

    val remainingSeconds: Int
        get() = (targetMinutes * 60 - elapsedSeconds).coerceAtLeast(0)

    val remainingFormatted: String
        get() {
            val mins = remainingSeconds / 60
            val secs = remainingSeconds % 60
            return "%02d:%02d".format(mins, secs)
        }
}

/**
 * Built-in Focus & Time-Tracking Timer singleton shared across Task Detail sheets,
 * Dashboard header pill, and the ongoing notification channel.
 * Commits accumulated elapsed minutes directly to `TaskEntity.actualMinutesSpent`.
 */
@Singleton
class TaskFocusTimerManager @Inject constructor(
    private val repository: KairotaskRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null

    private val _activeSession = MutableStateFlow<FocusTimerSession?>(null)
    val activeSession: StateFlow<FocusTimerSession?> = _activeSession.asStateFlow()

    @Volatile
    private var onNotificationUpdate: ((FocusTimerSession?) -> Unit)? = null

    fun setNotificationListener(listener: (FocusTimerSession?) -> Unit) {
        onNotificationUpdate = listener
    }

    fun start(task: Task) {
        val current = _activeSession.value
        if (current != null && current.taskId != task.id) {
            val prev = current
            scope.launch { commitSessionMinutes(prev) }
        }
        tickerJob?.cancel()
        val session = FocusTimerSession(
            taskId = task.id,
            taskTitle = if (task.isPrivate) "🔒 Private Task" else task.title,
            taskEmoji = if (task.isPrivate) "🔒" else task.emoji,
            colorHex = task.colorHex,
            targetMinutes = task.estimatedMinutes.coerceAtLeast(5),
            elapsedSeconds = 0,
            isPaused = false
        )
        _activeSession.value = session
        onNotificationUpdate?.invoke(session)
        launchTicker()
    }

    fun pause() {
        val current = _activeSession.value ?: return
        if (current.isPaused) return
        tickerJob?.cancel()
        val paused = current.copy(isPaused = true)
        _activeSession.value = paused
        onNotificationUpdate?.invoke(paused)
    }

    fun resume() {
        val current = _activeSession.value ?: return
        if (!current.isPaused) return
        val resumed = current.copy(isPaused = false)
        _activeSession.value = resumed
        onNotificationUpdate?.invoke(resumed)
        launchTicker()
    }

    suspend fun stopAndCommit(): Int {
        tickerJob?.cancel()
        val finished = _activeSession.value ?: return 0
        _activeSession.value = null
        onNotificationUpdate?.invoke(null)
        return commitSessionMinutes(finished)
    }

    private fun launchTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val curr = _activeSession.value ?: break
                if (!curr.isPaused) {
                    val next = curr.copy(elapsedSeconds = curr.elapsedSeconds + 1)
                    _activeSession.value = next
                    if (next.elapsedSeconds % 5 == 0 || next.elapsedSeconds == 1) {
                        onNotificationUpdate?.invoke(next)
                    }
                }
            }
        }
    }

    private suspend fun commitSessionMinutes(session: FocusTimerSession): Int {
        if (session.elapsedSeconds <= 0) return 0
        val earnedMinutes = ceil(session.elapsedSeconds / 60.0).toInt().coerceAtLeast(1)
        repository.addFocusMinutes(session.taskId, earnedMinutes)
        return earnedMinutes
    }
}
