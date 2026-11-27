package com.kairotask.app.core.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Attached to ProcessLifecycleOwner in KairotaskApp to enforce configurable auto-lock timeouts
 * while intelligently suppressing false locks during internal camera/file/contact picker intents.
 */
@Singleton
class AppLockLifecycleObserver @Inject constructor(
    private val pinSecurityManager: PinSecurityManager
) : DefaultLifecycleObserver {

    private val suppressNextLock = AtomicBoolean(false)
    private var backgroundedAtEpochMs: Long? = null

    /**
     * Call immediately before launching an internal camera, document picker, or contact picker intent
     * so returning to Kairotask does not trigger an unwanted lock screen.
     */
    fun suppressNextBackgroundLock() {
        suppressNextLock.set(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        if (!pinSecurityManager.state.value.isAppLockEnabled) return
        if (suppressNextLock.get()) {
            backgroundedAtEpochMs = null
            return
        }
        backgroundedAtEpochMs = System.currentTimeMillis()
    }

    override fun onStart(owner: LifecycleOwner) {
        if (suppressNextLock.getAndSet(false)) {
            backgroundedAtEpochMs = null
            return
        }
        val secState = pinSecurityManager.state.value
        if (!secState.isAppLockEnabled) return
        val bgAt = backgroundedAtEpochMs ?: return
        backgroundedAtEpochMs = null

        val elapsedMs = (System.currentTimeMillis() - bgAt).coerceAtLeast(0L)
        if (elapsedMs >= secState.autoLockTimeout.millis) {
            pinSecurityManager.lockNow()
        }
    }
}
