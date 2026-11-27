package com.kairotask.app.core.engine

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.*
import org.junit.Test

class TriggerEvaluationEngineTest {

    private val tracker = HysteresisGeofenceTracker()
    private val engine = TriggerEvaluationEngine(tracker)

    private val baseNowMs = 1_730_000_000_000L

    private val marketPlace = SmartPlace(
        id = "place_market",
        name = "FreshMart",
        category = PlaceCategory.SUPERMARKET,
        latitude = 37.7795,
        longitude = -122.4140,
        entryRadiusMeters = 100f,
        wifiSsid = "FreshMart_Guest",
        wifiBssid = "AA:BB:CC:DD:EE:01"
    )

    private val gymPlace = SmartPlace(
        id = "place_gym",
        name = "Ironworks Gym",
        category = PlaceCategory.GYM,
        latitude = 37.7685,
        longitude = -122.4290,
        entryRadiusMeters = 80f,
        visitCount = 3
    )

    @Test
    fun `compound AND rule with Market + Fri or Sat + 16-21 window + NOT completed in 4 days fires when all match`() {
        val task = Task(
            id = "t_compound",
            title = "Weekend Groceries",
            lastCompletedAtEpochMs = baseNowMs - (100L * 3_600_000L), // 100h ago (> 96h)
            triggerRule = TriggerRule(
                rootNode = RuleNode.AllOf(
                    listOf(
                        RuleNode.Leaf(TriggerCondition.LocationArrive("place_market", minDwellSeconds = 120)),
                        RuleNode.Leaf(TriggerCondition.DaysOfWeek(setOf(5, 6))),
                        RuleNode.Leaf(TriggerCondition.TimeWindow(16 * 60, 21 * 60)),
                        RuleNode.Leaf(TriggerCondition.NotCompletedWithinHours(96))
                    )
                ),
                cooldownMinutes = 360
            )
        )

        val snapshot = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 18 * 60, // 18:00
            dayOfWeekIso = 5,      // Friday
            detectedActivity = DetectedActivityType.WALKING,
            currentLocation = LocationFix(marketPlace.latitude, marketPlace.longitude, speedKmh = 4f),
            places = mapOf(marketPlace.id to marketPlace),
            placePresence = mapOf(
                marketPlace.id to PlacePresenceState(
                    placeId = marketPlace.id,
                    isInside = true,
                    enteredAtEpochMs = baseNowMs - 150_000L // 150s dwell (>= 120s)
                )
            )
        )

        val result = engine.evaluate(task, snapshot)
        assertThat(result.shouldFire).isTrue()
        assertThat(result.auditEntry.outcome).isEqualTo(AuditOutcome.FIRED)
    }

    @Test
    fun `compound AND rule suppresses if completed within last 4 days`() {
        val task = Task(
            id = "t_compound_recent",
            title = "Weekend Groceries",
            lastCompletedAtEpochMs = baseNowMs - (24L * 3_600_000L), // only 24h ago (< 96h)
            triggerRule = TriggerRule(
                rootNode = RuleNode.AllOf(
                    listOf(
                        RuleNode.Leaf(TriggerCondition.LocationArrive("place_market", minDwellSeconds = 120)),
                        RuleNode.Leaf(TriggerCondition.NotCompletedWithinHours(96))
                    )
                )
            )
        )

        val snapshot = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 18 * 60,
            dayOfWeekIso = 5,
            places = mapOf(marketPlace.id to marketPlace),
            placePresence = mapOf(
                marketPlace.id to PlacePresenceState(
                    placeId = marketPlace.id,
                    isInside = true,
                    enteredAtEpochMs = baseNowMs - 200_000L
                )
            )
        )

        val result = engine.evaluate(task, snapshot)
        assertThat(result.shouldFire).isFalse()
        assertThat(result.reason).contains("guard")
    }

    @Test
    fun `compound OR and NOT rule evaluates properly`() {
        val task = Task(
            id = "t_or_not",
            title = "Ask Dad",
            triggerRule = TriggerRule(
                rootNode = RuleNode.AllOf(
                    listOf(
                        RuleNode.AnyOf(
                            listOf(
                                RuleNode.Leaf(TriggerCondition.PhoneCall(CallDirection.ANY, contactNameOrNumber = "Dad")),
                                RuleNode.Leaf(TriggerCondition.LocationArrive("place_parents", minDwellSeconds = 0))
                            )
                        ),
                        RuleNode.Not(RuleNode.Leaf(TriggerCondition.CarEnter()))
                    )
                )
            )
        )

        val snapshot = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 14 * 60,
            dayOfWeekIso = 3,
            activeCall = ActiveCallEvent(CallDirection.INCOMING, contactName = "Dad", phoneNumber = "5551234")
        )

        val fired = engine.evaluate(task, snapshot)
        assertThat(fired.shouldFire).isTrue()

        val negatedBlocked = engine.evaluate(task, snapshot.copy(carJustConnectedProfileId = "car_1"))
        assertThat(negatedBlocked.shouldFire).isFalse()
        assertThat(negatedBlocked.reason).contains("Negated condition matched")
    }

    @Test
    fun `drive-by speed gate suppresses arrival when IN_VEHICLE above 15 kmh unless Wi-Fi BSSID confirms`() {
        val task = Task(
            id = "t_driveby",
            title = "Pick up groceries",
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(
                    TriggerCondition.LocationArrive(
                        placeId = marketPlace.id,
                        minDwellSeconds = 0,
                        maxVehicleSpeedKmh = 15f,
                        allowWifiBssidOverride = true
                    )
                )
            )
        )

        val drivingPast = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 17 * 60,
            dayOfWeekIso = 5,
            detectedActivity = DetectedActivityType.IN_VEHICLE,
            currentLocation = LocationFix(marketPlace.latitude, marketPlace.longitude, speedKmh = 54f),
            places = mapOf(marketPlace.id to marketPlace),
            placePresence = mapOf(
                marketPlace.id to PlacePresenceState(marketPlace.id, isInside = true, enteredAtEpochMs = baseNowMs)
            )
        )

        val suppressed = engine.evaluate(task, drivingPast)
        assertThat(suppressed.shouldFire).isFalse()
        assertThat(suppressed.reason).contains("54.0 km/h")
        assertThat(suppressed.reason).contains("drive-by")

        // Anchored Wi-Fi BSSID confirms indoor presence -> overrides speed gate!
        val wifiConfirmed = drivingPast.copy(connectedWifiBssid = marketPlace.wifiBssid)
        val fired = engine.evaluate(task, wifiConfirmed)
        assertThat(fired.shouldFire).isTrue()
        assertThat(fired.reason).contains("Wi-Fi BSSID confirmed")
    }

    @Test
    fun `dwell time gate suppresses short GPS pass and fires once minimum dwell elapsed`() {
        val task = Task(
            id = "t_dwell",
            title = "Start workout timer",
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(
                    TriggerCondition.LocationArrive(gymPlace.id, minDwellSeconds = 120)
                )
            )
        )

        val snapshotTooEarly = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 10 * 60,
            dayOfWeekIso = 2,
            places = mapOf(gymPlace.id to gymPlace),
            placePresence = mapOf(
                gymPlace.id to PlacePresenceState(
                    placeId = gymPlace.id,
                    isInside = true,
                    enteredAtEpochMs = baseNowMs - 45_000L // 45s < 120s
                )
            )
        )

        assertThat(engine.evaluate(task, snapshotTooEarly).shouldFire).isFalse()

        val snapshotDwelled = snapshotTooEarly.copy(
            placePresence = mapOf(
                gymPlace.id to PlacePresenceState(
                    placeId = gymPlace.id,
                    isInside = true,
                    enteredAtEpochMs = baseNowMs - 125_000L // 125s >= 120s
                )
            )
        )
        assertThat(engine.evaluate(task, snapshotDwelled).shouldFire).isTrue()
    }

    @Test
    fun `hysteresis buffer keeps user inside between entryRadius and exitRadius (+50m) and exits past +50m`() {
        // Place at (37.7795, -122.4140), entryRadius=100m, exitRadius=150m
        val inside80m = LocationFix(37.7795 + 0.00072, -122.4140) // ~80m north
        val jitter125m = LocationFix(37.7795 + 0.00112, -122.4140) // ~125m north (within +50m buffer)
        val outside180m = LocationFix(37.7795 + 0.00162, -122.4140) // ~180m north (> 150m exit)

        val step1 = tracker.updatePlacePresence(marketPlace, null, inside80m, null, null, baseNowMs)
        assertThat(step1.transition).isEqualTo(PlaceTransition.ENTERED)
        assertThat(step1.state.isInside).isTrue()
        assertThat(step1.state.visitCount).isEqualTo(1)

        // Jitter inside [100m, 150m] must NOT trigger exit
        val step2 = tracker.updatePlacePresence(marketPlace, step1.state, jitter125m, null, null, baseNowMs + 10_000L)
        assertThat(step2.transition).isEqualTo(PlaceTransition.NONE)
        assertThat(step2.state.isInside).isTrue()

        // Wi-Fi BSSID lock prevents exit even when indoor GPS drifts 180m away
        val step2b = tracker.updatePlacePresence(
            marketPlace,
            step2.state,
            outside180m,
            connectedWifiBssid = marketPlace.wifiBssid,
            connectedWifiSsid = null,
            nowEpochMs = baseNowMs + 20_000L
        )
        assertThat(step2b.state.isInside).isTrue()
        assertThat(step2b.state.confirmedByWifiBssid).isTrue()

        // Moving 180m away WITHOUT Wi-Fi exits cleanly
        val step3 = tracker.updatePlacePresence(marketPlace, step2.state, outside180m, null, null, baseNowMs + 30_000L)
        assertThat(step3.transition).isEqualTo(PlaceTransition.EXITED)
        assertThat(step3.state.isInside).isFalse()
    }

    @Test
    fun `en-route corridor fires when driving along heading within 500m detour and suppresses when behind`() {
        val task = Task(
            id = "t_corridor",
            title = "Stop by FreshMart en-route",
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(TriggerCondition.EnRouteCorridor(marketPlace.id, maxDetourMeters = 500f))
            )
        )

        // Driver ~1km south of FreshMart heading North (0 deg) -> almost 0m detour
        val headingNorth = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 15 * 60,
            dayOfWeekIso = 4,
            currentLocation = LocationFix(marketPlace.latitude - 0.009, marketPlace.longitude + 0.001, speedKmh = 45f, bearingDegrees = 0f),
            carState = CarSessionState(connectedProfileId = "car_1"),
            places = mapOf(marketPlace.id to marketPlace)
        )
        assertThat(engine.evaluate(task, headingNorth).shouldFire).isTrue()

        // Driver heading South (180 deg) away from FreshMart -> suppressed
        val headingSouth = headingNorth.copy(
            currentLocation = headingNorth.currentLocation!!.copy(bearingDegrees = 180f)
        )
        assertThat(engine.evaluate(task, headingSouth).shouldFire).isFalse()
    }

    @Test
    fun `car exit delay and walking confirmation gate works accurately`() {
        val task = Task(
            id = "t_trunk",
            title = "Grab groceries from trunk",
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(
                    TriggerCondition.CarExit(carProfileId = "car_civic", postDisconnectDelaySeconds = 45, waitForWalking = true)
                )
            )
        )

        val tooSoon = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 17 * 60,
            dayOfWeekIso = 3,
            detectedActivity = DetectedActivityType.WALKING,
            carState = CarSessionState(disconnectedProfileId = "car_civic", disconnectedAtEpochMs = baseNowMs - 20_000L)
        )
        assertThat(engine.evaluate(task, tooSoon).shouldFire).isFalse()

        val readyButStill = tooSoon.copy(
            detectedActivity = DetectedActivityType.STILL,
            carState = CarSessionState(disconnectedProfileId = "car_civic", disconnectedAtEpochMs = baseNowMs - 50_000L)
        )
        assertThat(engine.evaluate(task, readyButStill).shouldFire).isFalse()

        val readyAndWalking = readyButStill.copy(detectedActivity = DetectedActivityType.WALKING)
        assertThat(engine.evaluate(task, readyAndWalking).shouldFire).isTrue()
    }

    @Test
    fun `cooldown, quiet hours, and vacation focus mode suppress triggers with transparent audit reasons`() {
        val workTask = Task(
            id = "t_work",
            title = "Submit Q4 RFC",
            isWorkRelated = true,
            lastTriggeredAtEpochMs = baseNowMs - 60 * 60_000L, // triggered 1h ago
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(TriggerCondition.NfcTap("TAG-1")),
                cooldownMinutes = 360,
                respectQuietHours = true
            )
        )

        val baseSnap = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 14 * 60,
            dayOfWeekIso = 2,
            nfcTap = NfcTapEvent("TAG-1", baseNowMs),
            globalSettings = GlobalAutomationSettings(
                vacationFocusModeEnabled = true,
                quietHours = QuietHoursConfig(enabled = true, startMinuteOfDay = 22 * 60 + 30, endMinuteOfDay = 7 * 60)
            )
        )

        // 1. Vacation mode suppresses work task
        val vacRes = engine.evaluate(workTask, baseSnap)
        assertThat(vacRes.shouldFire).isFalse()
        assertThat(vacRes.reason).contains("Vacation/Focus Mode")

        // 2. Quiet hours at 23:15 suppresses task
        val quietSnap = baseSnap.copy(
            minuteOfDay = 23 * 60 + 15,
            globalSettings = baseSnap.globalSettings.copy(vacationFocusModeEnabled = false)
        )
        val quietRes = engine.evaluate(workTask, quietSnap)
        assertThat(quietRes.shouldFire).isFalse()
        assertThat(quietRes.reason).contains("Quiet Hours")

        // 3. Cooldown (1h elapsed < 6h cooldown) suppresses task
        val cooldownSnap = quietSnap.copy(minuteOfDay = 14 * 60)
        val cdRes = engine.evaluate(workTask, cooldownSnap)
        assertThat(cdRes.shouldFire).isFalse()
        assertThat(cdRes.reason).contains("Cooldown")

        // 4. After 6h cooldown expires -> fires!
        val expiredCdTask = workTask.copy(lastTriggeredAtEpochMs = baseNowMs - 361 * 60_000L)
        assertThat(engine.evaluate(expiredCdTask, cooldownSnap).shouldFire).isTrue()
    }

    @Test
    fun `relative to completion recurrence resets smart checklist and schedules strictly relative to completion`() {
        val task = Task(
            id = "t_filter",
            title = "Replace water filter",
            dueAtEpochMs = baseNowMs - 10L * 86_400_000L,
            checklist = listOf(
                ChecklistItem(text = "Shut off valve", isCompleted = true),
                ChecklistItem(text = "Flush 2 minutes", isCompleted = true)
            ),
            autoResetChecklistOnRecur = true,
            recurrence = RecurrenceSpec(
                mode = RecurrenceMode.RELATIVE_TO_COMPLETION,
                intervalValue = 30,
                intervalUnit = IntervalUnit.DAYS
            )
        )

        val completed = RecurrenceCalculator.completeTask(task, completedAtEpochMs = baseNowMs)
        assertThat(completed.status).isEqualTo(TaskStatus.ACTIVE)
        assertThat(completed.dueAtEpochMs).isEqualTo(baseNowMs + 30L * 86_400_000L)
        assertThat(completed.checklist.all { !it.isCompleted }).isTrue()
    }

    @Test
    fun `visit counter modulo and messaging keyword triggers evaluate accurately`() {
        val gymTask = Task(
            id = "t_gym_mod",
            title = "Wash gym gloves",
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(TriggerCondition.VisitModulo(gymPlace.id, everyNVisits = 3))
            )
        )
        val snap3rdVisit = ContextSnapshot(
            nowEpochMs = baseNowMs,
            minuteOfDay = 11 * 60,
            dayOfWeekIso = 3,
            places = mapOf(gymPlace.id to gymPlace),
            placePresence = mapOf(gymPlace.id to PlacePresenceState(gymPlace.id, isInside = true, visitCount = 3))
        )
        assertThat(engine.evaluate(gymTask, snap3rdVisit).shouldFire).isTrue()

        val snap4thVisit = snap3rdVisit.copy(
            placePresence = mapOf(gymPlace.id to PlacePresenceState(gymPlace.id, isInside = true, visitCount = 4))
        )
        assertThat(engine.evaluate(gymTask, snap4thVisit).shouldFire).isFalse()

        val msgTask = Task(
            id = "t_msg",
            title = "Pay courier invoice",
            triggerRule = TriggerRule(
                rootNode = RuleNode.Leaf(TriggerCondition.MessagingKeyword(keywords = listOf("invoice", "delivery")))
            )
        )
        val msgSnap = snap3rdVisit.copy(
            incomingMessage = IncomingMessageEvent(
                packageName = "com.whatsapp",
                senderName = "Courier",
                messageBody = "Your delivery is outside with invoice #442",
                timestampEpochMs = baseNowMs
            )
        )
        assertThat(engine.evaluate(msgTask, msgSnap).shouldFire).isTrue()
    }

    @Test
    fun `context snooze reactivates task when arriving at snooze target place`() {
        val snoozedTask = Task(
            id = "t_snoozed_home",
            title = "Scan passport",
            status = TaskStatus.SNOOZED,
            snoozeTargetPlaceId = "place_home"
        )
        val snapAway = ContextSnapshot(nowEpochMs = baseNowMs, minuteOfDay = 15 * 60, dayOfWeekIso = 2)
        assertThat(engine.evaluate(snoozedTask, snapAway).shouldFire).isFalse()

        val snapHome = snapAway.copy(
            placePresence = mapOf("place_home" to PlacePresenceState("place_home", isInside = true))
        )
        assertThat(engine.evaluate(snoozedTask, snapHome).shouldFire).isTrue()
    }
}
