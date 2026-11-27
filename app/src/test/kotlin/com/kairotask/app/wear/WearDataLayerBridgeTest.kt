package com.kairotask.app.wear

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.engine.PrioritizedTask
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.model.WearSyncPaths
import org.junit.Test

class WearDataLayerBridgeTest {

    @Test
    fun buildSanitizedSnapshot_strictlyMasksPrivateTasksAndCapsToTop5() {
        val tasks = listOf(
            PrioritizedTask(
                task = Task(
                    id = "t_private",
                    title = "Secret medical diagnosis & bank PIN",
                    emoji = "💊",
                    colorHex = "#EF4444",
                    isPrivate = true
                ),
                score = 200,
                contextBadges = listOf("At Home")
            ),
            PrioritizedTask(
                task = Task(
                    id = "t_public_1",
                    title = "Buy oat milk",
                    emoji = "🥛",
                    colorHex = "#10B981",
                    isPrivate = false
                ),
                score = 150,
                contextBadges = listOf("At FreshMart")
            ),
            PrioritizedTask(
                task = Task(id = "t_public_2", title = "Task 2", emoji = "📌"),
                score = 120,
                contextBadges = emptyList()
            ),
            PrioritizedTask(
                task = Task(id = "t_public_3", title = "Task 3", emoji = "🚗"),
                score = 110,
                contextBadges = listOf("In Car")
            ),
            PrioritizedTask(
                task = Task(id = "t_public_4", title = "Task 4", emoji = "💼"),
                score = 100,
                contextBadges = emptyList()
            ),
            PrioritizedTask(
                task = Task(id = "t_public_5_overflow", title = "Task 5 overflow", emoji = "🏋️"),
                score = 90,
                contextBadges = emptyList()
            )
        )

        val snapshot = WearDataLayerBridge.buildSanitizedSnapshot(
            prioritizedTasks = tasks,
            contextLabel = "@Home",
            isAppLockEnabled = false,
            maskAllWhenAppLocked = true,
            nowEpochMs = 1_764_260_000_000L
        )

        assertThat(snapshot.contextLabel).isEqualTo("@Home")
        assertThat(snapshot.tasks).hasSize(5)
        assertThat(snapshot.tasks.map { it.id }).doesNotContain("t_public_5_overflow")

        // Private task title, emoji, and context badge MUST be completely sanitized
        val privateSummary = snapshot.tasks.first { it.id == "t_private" }
        assertThat(privateSummary.title).isEqualTo(WearSyncPaths.MASKED_PRIVATE_TITLE)
        assertThat(privateSummary.title).doesNotContain("Secret")
        assertThat(privateSummary.emoji).isEqualTo("🔒")
        assertThat(privateSummary.contextBadge).isNull()
        assertThat(privateSummary.isPrivateMasked).isTrue()

        // Non-private task retains its emoji, title, color, and context badge
        val publicSummary = snapshot.tasks.first { it.id == "t_public_1" }
        assertThat(publicSummary.title).isEqualTo("Buy oat milk")
        assertThat(publicSummary.emoji).isEqualTo("🥛")
        assertThat(publicSummary.colorHex).isEqualTo("#10B981")
        assertThat(publicSummary.contextBadge).isEqualTo("At FreshMart")
        assertThat(publicSummary.isPrivateMasked).isFalse()
    }

    @Test
    fun buildSanitizedSnapshot_masksAllTasksWhenAppLockAndMaskSettingEnabled() {
        val publicItem = PrioritizedTask(
            task = Task(id = "t_pub", title = "Pick up dry cleaning", emoji = "🧺", isPrivate = false),
            score = 100,
            contextBadges = listOf("En-Route")
        )

        val lockedSnapshot = WearDataLayerBridge.buildSanitizedSnapshot(
            prioritizedTasks = listOf(publicItem),
            contextLabel = "@Car",
            isAppLockEnabled = true,
            maskAllWhenAppLocked = true
        )

        assertThat(lockedSnapshot.tasks).hasSize(1)
        assertThat(lockedSnapshot.tasks.first().title).isEqualTo(WearSyncPaths.MASKED_PRIVATE_TITLE)
        assertThat(lockedSnapshot.tasks.first().isPrivateMasked).isTrue()
    }

    @Test
    fun buildSanitizedSnapshot_propagatesActiveLanguageTagToWearCompanion() {
        val item = PrioritizedTask(
            task = Task(id = "t_ar", title = "شراء الحليب", emoji = "🥛", isPrivate = false),
            score = 120,
            contextBadges = listOf("At Market")
        )

        val arabicSnapshot = WearDataLayerBridge.buildSanitizedSnapshot(
            prioritizedTasks = listOf(item),
            contextLabel = "@Market",
            languageTag = "ar"
        )

        assertThat(arabicSnapshot.languageTag).isEqualTo("ar")
        assertThat(arabicSnapshot.tasks.first().emoji).isEqualTo("🥛")
    }
}
