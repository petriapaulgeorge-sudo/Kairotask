package com.kairotask.app.core.engine

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class RuleActionAndDuplicateTest {

    private val engine = TriggerEvaluationEngine()

    @Test
    fun duplicateForReuse_clonesSubtasksColorEmojiAndRulesIntoFreshActiveCopy() {
        val original = Task(
            id = "task_orig_1",
            title = "Weekly grocery run",
            emoji = "🛒",
            isEmojiUserLocked = true,
            notes = "Check oat milk & produce",
            priority = TaskPriority.HIGH,
            energyLevel = EnergyLevel.MEDIUM,
            estimatedMinutes = 30,
            schedulingMode = TaskSchedulingMode.PLANNED,
            scheduledStartMinute = 17 * 60,
            colorHex = "#10B981",
            actualMinutesSpent = 28,
            status = TaskStatus.COMPLETED,
            ignoredCount = 4,
            lastCompletedAtEpochMs = 1_700_000_000_000L,
            checklist = listOf(
                ChecklistItem(id = "c1", text = "Oat milk", isCompleted = true, sortOrder = 0),
                ChecklistItem(id = "c2", text = "Sourdough", isCompleted = true, sortOrder = 1)
            ),
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(TriggerCondition.LocationArrive("place_market", "FreshMart")),
                postTriggerAction = RuleActionType.AUTO_MOVE_TO_TODAY
            )
        )

        val copy = original.duplicateForReuse(nowEpochMs = 1_750_000_000_000L)

        assertThat(copy.id).isNotEqualTo(original.id)
        assertThat(copy.title).isEqualTo("Weekly grocery run (Copy)")
        assertThat(copy.status).isEqualTo(TaskStatus.ACTIVE)
        assertThat(copy.emoji).isEqualTo("🛒")
        assertThat(copy.isEmojiUserLocked).isTrue()
        assertThat(copy.colorHex).isEqualTo("#10B981")
        assertThat(copy.schedulingMode).isEqualTo(TaskSchedulingMode.PLANNED)
        assertThat(copy.scheduledStartMinute).isEqualTo(17 * 60)
        assertThat(copy.triggerRule).isEqualTo(original.triggerRule)
        assertThat(copy.actualMinutesSpent).isEqualTo(0)
        assertThat(copy.ignoredCount).isEqualTo(0)
        assertThat(copy.lastCompletedAtEpochMs).isNull()
        assertThat(copy.checklist).hasSize(2)
        assertThat(copy.checklist.all { !it.isCompleted }).isTrue()
        assertThat(copy.checklist.map { it.id }).doesNotContain("c1")
        assertThat(copy.checklist.map { it.text }).containsExactly("Oat milk", "Sourdough").inOrder()
    }

    @Test
    fun triggerEvaluationEngine_fridayWorkRuleWithAutoRescheduleNextWorkday_rollsToMonday0900AndLogsAudit() {
        // Friday, Nov 27, 2026 at 18:00 UTC
        val friday1800 = LocalDateTime.of(2026, 11, 27, 18, 0)
        assertThat(friday1800.dayOfWeek).isEqualTo(DayOfWeek.FRIDAY)
        val fridayMs = friday1800.toInstant(ZoneOffset.UTC).toEpochMilli()

        val workPlace = SmartPlace(
            id = "place_work",
            name = "Office HQ",
            category = PlaceCategory.WORK,
            latitude = 37.78,
            longitude = -122.40
        )

        val workTask = Task(
            id = "task_rfc_rollover",
            title = "Finalize Q4 RFC",
            isWorkRelated = true,
            schedulingMode = TaskSchedulingMode.PLANNED,
            scheduledStartMinute = 15 * 60,
            triggerRule = TriggerRule(
                rootNode = RuleNode.AllOf(
                    listOf(
                        RuleNode.Leaf(TriggerCondition.DaysOfWeek(setOf(5))), // Friday
                        RuleNode.Leaf(TriggerCondition.TimeWindow(18 * 60, 18 * 60 + 30))
                    )
                ),
                postTriggerAction = RuleActionType.AUTO_RESCHEDULE_NEXT_WORKDAY
            )
        )

        val snapshot = ContextSnapshot(
            nowEpochMs = fridayMs,
            minuteOfDay = 18 * 60,
            dayOfWeekIso = 5,
            dayOfYear = friday1800.dayOfYear,
            places = mapOf(workPlace.id to workPlace)
        )

        val result = engine.evaluate(workTask, snapshot, isDryRun = false, zoneId = ZoneOffset.UTC)

        assertThat(result.shouldFire).isTrue()
        assertThat(result.mutatedTask).isNotNull()
        val rescheduled = result.mutatedTask!!
        val rescheduledDateTime = Instant.ofEpochMilli(rescheduled.dueAtEpochMs!!)
            .atZone(ZoneOffset.UTC)
            .toLocalDateTime()

        // Friday 18:00 rolls cleanly over weekend to Monday Nov 30, 2026 at 09:00!
        assertThat(rescheduledDateTime.dayOfWeek).isEqualTo(DayOfWeek.MONDAY)
        assertThat(rescheduledDateTime.toLocalDate().toString()).isEqualTo("2026-11-30")
        assertThat(rescheduledDateTime.hour).isEqualTo(9)
        assertThat(rescheduledDateTime.minute).isEqualTo(0)
        assertThat(rescheduled.schedulingMode).isEqualTo(TaskSchedulingMode.PLANNED)
        assertThat(rescheduled.scheduledStartMinute).isEqualTo(540)
        assertThat(result.auditEntry.outcome).isEqualTo(AuditOutcome.FIRED)
        assertThat(result.auditEntry.reason).contains("Auto-rescheduled")
    }

    @Test
    fun ruleActionExecutor_handlesCarEnterMoveToTodayAndAppendTag() {
        val nowMs = LocalDateTime.of(2026, 11, 27, 8, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        val inboxTask = Task(
            id = "t_car",
            title = "Drop off parcel",
            schedulingMode = TaskSchedulingMode.INBOX,
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(TriggerCondition.CarEnter()),
                postTriggerAction = RuleActionType.AUTO_MOVE_TO_TODAY
            )
        )
        val snapshot = ContextSnapshot(
            nowEpochMs = nowMs,
            minuteOfDay = 8 * 60 + 30,
            dayOfWeekIso = 5,
            dayOfYear = 331,
            carJustConnectedProfileId = "car_1"
        )

        val eval = engine.evaluate(inboxTask, snapshot, zoneId = ZoneOffset.UTC)
        assertThat(eval.shouldFire).isTrue()
        assertThat(eval.mutatedTask?.schedulingMode).isEqualTo(TaskSchedulingMode.ALL_DAY)
        assertThat(eval.mutatedTask?.dueAtEpochMs).isNotNull()

        val tagRule = TriggerRule(
            rootNode = RuleNode.Leaf(TriggerCondition.CarEnter()),
            postTriggerAction = RuleActionType.APPEND_TAG,
            actionPayload = "follow-up"
        )
        val tagged = RuleActionExecutor.applyAction(inboxTask, tagRule, nowMs, ZoneOffset.UTC)
        assertThat(tagged?.mutatedTask?.notes).contains("#follow-up")
    }
}
