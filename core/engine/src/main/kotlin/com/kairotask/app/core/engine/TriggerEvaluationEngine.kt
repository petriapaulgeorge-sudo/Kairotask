package com.kairotask.app.core.engine

import com.kairotask.app.core.model.*
import kotlin.math.abs

data class LeafEvalResult(
    val matched: Boolean,
    val label: String,
    val detail: String
)

data class TriggerEvaluationResult(
    val taskId: String,
    val shouldFire: Boolean,
    val reason: String,
    val matchedConditions: List<String>,
    val auditEntry: TriggerAuditEntry,
    val mutatedTask: Task? = null,
    val appliedActionSummary: String? = null
)

/**
 * Pure, deterministic multi-dimensional Context & Compound Rule Evaluation Engine.
 * Supports:
 * - Compound AND / OR / NOT rule trees
 * - Location Arrive (Drive-By speed gate + Dwell time + Wi-Fi BSSID override)
 * - Location Leave (hysteresis-verified)
 * - Location Dwell & Return-After-Absence
 * - En-Route Corridor Alerts (500m detour along heading while Car BT connected)
 * - Car Enter & Car Exit (post-disconnect delay + optional walking confirmation)
 * - Phone Calls (Incoming/Outgoing/Missed by contact/group/unknown)
 * - Local Messaging Keyword triggers (SMS/WhatsApp/Telegram/Signal)
 * - NFC Tap triggers
 * - Time Window, Days of Week, Sunrise/Sunset solar events, Visit-Modulo, Not-Completed-Within
 * - Automated post-trigger Rule Actions (`AUTO_RESCHEDULE_NEXT_WORKDAY`, `AUTO_MOVE_TO_TODAY`, etc.)
 * - Cooldown periods, Quiet Hours, Vacation/Focus Mode, and dynamic context snooze
 */
class TriggerEvaluationEngine(
    private val geofenceTracker: HysteresisGeofenceTracker = HysteresisGeofenceTracker()
) {

    fun evaluate(
        task: Task,
        snapshot: ContextSnapshot,
        isDryRun: Boolean = false,
        zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): TriggerEvaluationResult {
        fun buildResult(
            fired: Boolean,
            reason: String,
            matched: List<String> = emptyList(),
            mutatedTask: Task? = null,
            actionSummary: String? = null
        ): TriggerEvaluationResult {
            val fullReason = if (actionSummary != null) "$reason • Action: $actionSummary" else reason
            val entry = TriggerAuditEntry(
                taskId = task.id,
                taskTitle = task.title,
                timestampEpochMs = snapshot.nowEpochMs,
                outcome = if (fired) AuditOutcome.FIRED else AuditOutcome.SUPPRESSED,
                reason = fullReason,
                matchedConditions = matched,
                isDryRun = isDryRun
            )
            return TriggerEvaluationResult(
                taskId = task.id,
                shouldFire = fired,
                reason = fullReason,
                matchedConditions = matched,
                auditEntry = entry,
                mutatedTask = mutatedTask,
                appliedActionSummary = actionSummary
            )
        }

        // 1. Check status & dynamic context snooze
        if (task.status == TaskStatus.COMPLETED || task.status == TaskStatus.ARCHIVED) {
            return buildResult(false, "Suppressed: Task status is ${task.status}")
        }

        if (task.status == TaskStatus.SNOOZED) {
            val contextSnoozeMatched = evaluateContextSnooze(task, snapshot)
            if (contextSnoozeMatched != null) {
                return buildResult(
                    fired = true,
                    reason = "Fired: $contextSnoozeMatched",
                    matched = listOf(contextSnoozeMatched)
                )
            }
            val snoozeUntil = task.snoozedUntilEpochMs
            if (snoozeUntil != null && snapshot.nowEpochMs < snoozeUntil) {
                val minsLeft = ((snoozeUntil - snapshot.nowEpochMs) / 60_000L).coerceAtLeast(1L)
                return buildResult(false, "Suppressed: Snoozed for ${minsLeft}m more")
            }
            if (task.snoozeTargetPlaceId != null || task.snoozeUntilCar) {
                return buildResult(false, "Suppressed: Waiting for snooze target context")
            }
        }

        // 2. Vacation / Focus Mode global filter
        if (snapshot.globalSettings.vacationFocusModeEnabled && (task.isWorkRelated || task.isCommuteOrSchool)) {
            return buildResult(
                false,
                "Suppressed: Vacation/Focus Mode active (work/commute trigger paused)"
            )
        }

        val rule = task.triggerRule
            ?: return evaluateFallbackDueTime(task, snapshot) { f, r, m -> buildResult(f, r, m) }

        // 3. Quiet Hours gate
        if (rule.respectQuietHours && snapshot.globalSettings.quietHours.isWithinQuietHours(snapshot.minuteOfDay)) {
            return buildResult(
                false,
                "Suppressed: Quiet Hours active (${formatMinute(snapshot.minuteOfDay)})"
            )
        }

        // 4. Cooldown gate
        val lastTriggered = task.lastTriggeredAtEpochMs
        if (rule.cooldownMinutes > 0 && lastTriggered != null) {
            val elapsedMs = snapshot.nowEpochMs - lastTriggered
            val cooldownMs = rule.cooldownMinutes * 60_000L
            if (elapsedMs in 0 until cooldownMs) {
                val remainMin = ((cooldownMs - elapsedMs) / 60_000L).coerceAtLeast(1L)
                return buildResult(
                    false,
                    "Suppressed: Cooldown active (${remainMin}m remaining of ${rule.cooldownMinutes}m)"
                )
            }
        }

        // 5. Evaluate compound AST
        val matchedLabels = mutableListOf<String>()
        val failureReasons = mutableListOf<String>()
        val matched = evaluateNode(rule.rootNode, task, snapshot, matchedLabels, failureReasons)

        return if (matched) {
            val actionOutcome = RuleActionExecutor.applyAction(
                task = task,
                rule = rule,
                nowEpochMs = snapshot.nowEpochMs,
                zoneId = zoneId
            )
            buildResult(
                fired = true,
                reason = "Fired: ${matchedLabels.joinToString(" + ").ifBlank { "All rule conditions satisfied" }}",
                matched = matchedLabels.toList(),
                mutatedTask = actionOutcome?.mutatedTask,
                actionSummary = actionOutcome?.summary
            )
        } else {
            buildResult(
                fired = false,
                reason = failureReasons.firstOrNull() ?: "Suppressed: Rule conditions not met",
                matched = matchedLabels.toList()
            )
        }
    }

    fun evaluateBatch(
        tasks: List<Task>,
        snapshot: ContextSnapshot,
        isDryRun: Boolean = false
    ): List<TriggerEvaluationResult> = tasks.map { evaluate(it, snapshot, isDryRun) }

    private fun evaluateContextSnooze(task: Task, snapshot: ContextSnapshot): String? {
        val targetPlaceId = task.snoozeTargetPlaceId
        if (targetPlaceId != null) {
            val presence = snapshot.placePresence[targetPlaceId]
            if (presence?.isInside == true || targetPlaceId in snapshot.justArrivedPlaceIds) {
                val name = snapshot.places[targetPlaceId]?.name ?: targetPlaceId
                return "Snoozed task reactivated upon arriving at $name"
            }
        }
        if (task.snoozeUntilCar &&
            (snapshot.carJustConnectedProfileId != null || snapshot.carState.connectedProfileId != null)
        ) {
            return "Snoozed task reactivated upon entering Car"
        }
        return null
    }

    private fun evaluateFallbackDueTime(
        task: Task,
        snapshot: ContextSnapshot,
        builder: (Boolean, String, List<String>) -> TriggerEvaluationResult
    ): TriggerEvaluationResult {
        val due = task.dueAtEpochMs
            ?: return builder(false, "Suppressed: Task has no trigger rule or due timestamp", emptyList())
        return if (abs(snapshot.nowEpochMs - due) <= 5 * 60_000L) {
            builder(true, "Fired: Task due time reached", listOf("Due Time"))
        } else {
            builder(false, "Suppressed: Not yet within due time window", emptyList())
        }
    }

    private fun evaluateNode(
        node: RuleNode,
        task: Task,
        snapshot: ContextSnapshot,
        matchedLabels: MutableList<String>,
        failureReasons: MutableList<String>
    ): Boolean = when (node) {
        is RuleNode.Leaf -> {
            val res = evaluateCondition(node.condition, task, snapshot)
            if (res.matched) {
                matchedLabels += res.label
            } else {
                failureReasons += res.detail
            }
            res.matched
        }

        is RuleNode.AllOf -> {
            if (node.children.isEmpty()) {
                false
            } else {
                var allTrue = true
                for (child in node.children) {
                    val childMatched = evaluateNode(child, task, snapshot, matchedLabels, failureReasons)
                    if (!childMatched) {
                        allTrue = false
                    }
                }
                allTrue
            }
        }

        is RuleNode.AnyOf -> {
            if (node.children.isEmpty()) {
                false
            } else {
                val subFailures = mutableListOf<String>()
                var anyTrue = false
                for (child in node.children) {
                    val childMatched = evaluateNode(child, task, snapshot, matchedLabels, subFailures)
                    if (childMatched) {
                        anyTrue = true
                    }
                }
                if (!anyTrue) {
                    failureReasons += subFailures.firstOrNull() ?: "Suppressed: None of OR branches matched"
                }
                anyTrue
            }
        }

        is RuleNode.Not -> {
            val subMatched = mutableListOf<String>()
            val subFailures = mutableListOf<String>()
            val innerResult = evaluateNode(node.child, task, snapshot, subMatched, subFailures)
            if (!innerResult) {
                matchedLabels += "NOT(${subFailures.firstOrNull()?.removePrefix("Suppressed: ") ?: "condition"})"
                true
            } else {
                failureReasons += "Suppressed: Negated condition matched (${subMatched.joinToString()})"
                false
            }
        }
    }

    private fun evaluateCondition(
        condition: TriggerCondition,
        task: Task,
        snapshot: ContextSnapshot
    ): LeafEvalResult = when (condition) {
        is TriggerCondition.LocationArrive -> evalLocationArrive(condition, snapshot)
        is TriggerCondition.LocationLeave -> evalLocationLeave(condition, snapshot)
        is TriggerCondition.LocationDwell -> evalLocationDwell(condition, snapshot)
        is TriggerCondition.LocationReturnAfterAbsence -> evalReturnAfterAbsence(condition, snapshot)
        is TriggerCondition.EnRouteCorridor -> evalEnRouteCorridor(condition, snapshot)
        is TriggerCondition.CarEnter -> evalCarEnter(condition, snapshot)
        is TriggerCondition.CarExit -> evalCarExit(condition, snapshot)
        is TriggerCondition.PhoneCall -> evalPhoneCall(condition, snapshot)
        is TriggerCondition.MessagingKeyword -> evalMessagingKeyword(condition, snapshot)
        is TriggerCondition.NfcTap -> evalNfcTap(condition, snapshot)
        is TriggerCondition.TimeWindow -> evalTimeWindow(condition, snapshot)
        is TriggerCondition.DaysOfWeek -> evalDaysOfWeek(condition, snapshot)
        is TriggerCondition.SolarEvent -> evalSolarEvent(condition, snapshot)
        is TriggerCondition.NotCompletedWithinHours -> evalNotCompletedWithin(condition, task, snapshot)
        is TriggerCondition.VisitModulo -> evalVisitModulo(condition, snapshot)
        is TriggerCondition.ExactTime -> evalExactTime(condition, snapshot)
    }

    private fun evalLocationArrive(
        cond: TriggerCondition.LocationArrive,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val place = snapshot.places[cond.placeId]
        val placeLabel = place?.name ?: cond.placeNameHint.ifBlank { cond.placeId }
        val presence = snapshot.placePresence[cond.placeId]
        val wifiConfirmed = (presence?.confirmedByWifiBssid == true) ||
            (place != null && geofenceTracker.matchesWifiAnchor(place, snapshot.connectedWifiBssid, snapshot.connectedWifiSsid))

        val isInside = presence?.isInside == true || cond.placeId in snapshot.justArrivedPlaceIds || wifiConfirmed
        if (!isInside) {
            return LeafEvalResult(false, "Arrive:$placeLabel", "Suppressed: Not at $placeLabel")
        }

        // Drive-By Protection: Speed / Activity Gate (bypassed if anchored Wi-Fi BSSID confirms indoor presence)
        val speedKmh = snapshot.currentLocation?.speedKmh ?: 0f
        if (snapshot.detectedActivity == DetectedActivityType.IN_VEHICLE && speedKmh > cond.maxVehicleSpeedKmh) {
            if (!(cond.allowWifiBssidOverride && wifiConfirmed)) {
                return LeafEvalResult(
                    false,
                    "Arrive:$placeLabel",
                    "Suppressed: Vehicle speed %.1f km/h > %.1f km/h (drive-by protection)".format(
                        speedKmh,
                        cond.maxVehicleSpeedKmh
                    )
                )
            }
        }

        // Configurable Dwell Time (bypassed if anchored Wi-Fi BSSID confirms indoor arrival)
        if (!wifiConfirmed && cond.minDwellSeconds > 0) {
            val enteredAt = presence?.enteredAtEpochMs
            if (enteredAt == null) {
                return LeafEvalResult(
                    false,
                    "Arrive:$placeLabel",
                    "Suppressed: Dwell timer starting for $placeLabel (${cond.minDwellSeconds}s required)"
                )
            }
            val dwellSec = ((snapshot.nowEpochMs - enteredAt) / 1000L).coerceAtLeast(0L)
            if (dwellSec < cond.minDwellSeconds) {
                return LeafEvalResult(
                    false,
                    "Arrive:$placeLabel",
                    "Suppressed: Dwell time ${dwellSec}s < ${cond.minDwellSeconds}s minimum at $placeLabel"
                )
            }
        }

        val method = if (wifiConfirmed) "Wi-Fi BSSID confirmed" else "GPS + dwell confirmed"
        return LeafEvalResult(true, "Arrive at $placeLabel ($method)", "Matched")
    }

    private fun evalLocationLeave(
        cond: TriggerCondition.LocationLeave,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val placeLabel = snapshot.places[cond.placeId]?.name ?: cond.placeNameHint.ifBlank { cond.placeId }
        return if (cond.placeId in snapshot.justLeftPlaceIds) {
            LeafEvalResult(true, "Left $placeLabel (hysteresis verified)", "Matched")
        } else {
            LeafEvalResult(false, "Leave:$placeLabel", "Suppressed: Have not exited $placeLabel (+50m buffer)")
        }
    }

    private fun evalLocationDwell(
        cond: TriggerCondition.LocationDwell,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val placeLabel = snapshot.places[cond.placeId]?.name ?: cond.placeNameHint.ifBlank { cond.placeId }
        val presence = snapshot.placePresence[cond.placeId]
        if (presence?.isInside != true || presence.enteredAtEpochMs == null) {
            return LeafEvalResult(false, "Dwell:$placeLabel", "Suppressed: Not currently inside $placeLabel")
        }
        val elapsedSec = (snapshot.nowEpochMs - presence.enteredAtEpochMs) / 1000L
        return if (elapsedSec >= cond.dwellSeconds) {
            LeafEvalResult(true, "Dwelled ${elapsedSec}s at $placeLabel", "Matched")
        } else {
            LeafEvalResult(
                false,
                "Dwell:$placeLabel",
                "Suppressed: Dwell time ${elapsedSec}s < ${cond.dwellSeconds}s at $placeLabel"
            )
        }
    }

    private fun evalReturnAfterAbsence(
        cond: TriggerCondition.LocationReturnAfterAbsence,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val placeLabel = snapshot.places[cond.placeId]?.name ?: cond.placeNameHint.ifBlank { cond.placeId }
        val presence = snapshot.placePresence[cond.placeId]
        val isHere = presence?.isInside == true || cond.placeId in snapshot.justArrivedPlaceIds
        if (!isHere || presence?.enteredAtEpochMs == null) {
            return LeafEvalResult(false, "Return:$placeLabel", "Suppressed: Not returning to $placeLabel")
        }
        val prevExit = presence.previousExitBeforeArrivalEpochMs
            ?: return LeafEvalResult(false, "Return:$placeLabel", "Suppressed: No prior departure recorded for $placeLabel")

        val absenceHours = (presence.enteredAtEpochMs - prevExit) / 3_600_000.0
        return if (absenceHours >= cond.minAbsenceHours) {
            LeafEvalResult(
                true,
                "Returned to $placeLabel after %.1fh absence".format(absenceHours),
                "Matched"
            )
        } else {
            LeafEvalResult(
                false,
                "Return:$placeLabel",
                "Suppressed: Absence %.1fh < %dh required for $placeLabel".format(absenceHours, cond.minAbsenceHours)
            )
        }
    }

    private fun evalEnRouteCorridor(
        cond: TriggerCondition.EnRouteCorridor,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val place = snapshot.places[cond.placeId]
            ?: return LeafEvalResult(false, "EnRoute:${cond.placeId}", "Suppressed: Saved place not found")
        if (snapshot.carState.connectedProfileId == null) {
            return LeafEvalResult(false, "EnRoute:${place.name}", "Suppressed: En-route alert requires active Car Bluetooth")
        }
        if (snapshot.placePresence[cond.placeId]?.isInside == true) {
            return LeafEvalResult(false, "EnRoute:${place.name}", "Suppressed: Already inside ${place.name}")
        }
        val fix = snapshot.currentLocation
        val heading = fix?.bearingDegrees
        if (fix == null || heading == null) {
            return LeafEvalResult(false, "EnRoute:${place.name}", "Suppressed: Missing GPS fix or travel heading")
        }
        val detour = GeoMath.forwardCorridorDetourMeters(
            currentLat = fix.latitude,
            currentLon = fix.longitude,
            headingDegrees = heading.toDouble(),
            targetLat = place.latitude,
            targetLon = place.longitude
        ) ?: return LeafEvalResult(
            false,
            "EnRoute:${place.name}",
            "Suppressed: ${place.name} is behind current heading or >5 km away"
        )

        return if (detour <= cond.maxDetourMeters) {
            LeafEvalResult(
                true,
                "En-route near ${place.name} (${detour.toInt()}m detour)",
                "Matched"
            )
        } else {
            LeafEvalResult(
                false,
                "EnRoute:${place.name}",
                "Suppressed: Corridor detour ${detour.toInt()}m > ${cond.maxDetourMeters.toInt()}m max"
            )
        }
    }

    private fun evalCarEnter(
        cond: TriggerCondition.CarEnter,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val connectedId = snapshot.carJustConnectedProfileId
            ?: return LeafEvalResult(false, "CarEnter", "Suppressed: No Car Bluetooth connection event")
        val matches = cond.carProfileId == null || cond.carProfileId == connectedId
        return if (matches) {
            LeafEvalResult(true, "Entered Car ($connectedId)", "Matched")
        } else {
            LeafEvalResult(false, "CarEnter", "Suppressed: Connected car $connectedId != target ${cond.carProfileId}")
        }
    }

    private fun evalCarExit(
        cond: TriggerCondition.CarExit,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val disconnectedId = snapshot.carState.disconnectedProfileId
        val disconnectedAt = snapshot.carState.disconnectedAtEpochMs
        if (disconnectedId == null || disconnectedAt == null) {
            return LeafEvalResult(false, "CarExit", "Suppressed: No Car Bluetooth disconnect event")
        }
        if (cond.carProfileId != null && cond.carProfileId != disconnectedId) {
            return LeafEvalResult(false, "CarExit", "Suppressed: Disconnected car $disconnectedId != target ${cond.carProfileId}")
        }
        val elapsedSec = (snapshot.nowEpochMs - disconnectedAt) / 1000L
        if (elapsedSec < cond.postDisconnectDelaySeconds) {
            return LeafEvalResult(
                false,
                "CarExit",
                "Suppressed: Post-disconnect delay ${elapsedSec}s < ${cond.postDisconnectDelaySeconds}s"
            )
        }
        if (cond.waitForWalking && snapshot.detectedActivity != DetectedActivityType.WALKING) {
            return LeafEvalResult(
                false,
                "CarExit",
                "Suppressed: Waiting for WALKING activity (currently ${snapshot.detectedActivity.displayName})"
            )
        }
        return LeafEvalResult(true, "Exited Car (+${elapsedSec}s)", "Matched")
    }

    private fun evalPhoneCall(
        cond: TriggerCondition.PhoneCall,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val call = snapshot.activeCall
            ?: return LeafEvalResult(false, "PhoneCall", "Suppressed: No active/recent call event")
        if (cond.direction != CallDirection.ANY && call.direction != cond.direction) {
            return LeafEvalResult(
                false,
                "PhoneCall",
                "Suppressed: Call direction ${call.direction} != ${cond.direction}"
            )
        }
        if (cond.matchUnknownCaller) {
            return if (call.isUnknownCaller) {
                LeafEvalResult(true, "Unknown Caller (${call.direction.displayName})", "Matched")
            } else {
                LeafEvalResult(false, "PhoneCall", "Suppressed: Caller is a known contact")
            }
        }
        val groupFilter = cond.contactGroup
        if (!groupFilter.isNullOrBlank()) {
            val matchedGroup = call.contactGroups.any { it.equals(groupFilter, ignoreCase = true) }
            return if (matchedGroup) {
                LeafEvalResult(true, "Call from group '$groupFilter'", "Matched")
            } else {
                LeafEvalResult(false, "PhoneCall", "Suppressed: Caller not in group '$groupFilter'")
            }
        }
        val target = cond.contactNameOrNumber
        if (!target.isNullOrBlank()) {
            val nameMatch = call.contactName?.contains(target, ignoreCase = true) == true
            val normalizedTarget = target.filter { it.isDigit() }
            val normalizedPhone = call.phoneNumber?.filter { it.isDigit() } ?: ""
            val phoneMatch = normalizedTarget.isNotEmpty() && normalizedPhone.endsWith(normalizedTarget)
            return if (nameMatch || phoneMatch) {
                LeafEvalResult(true, "${call.direction.displayName}: ${call.contactName ?: call.phoneNumber}", "Matched")
            } else {
                LeafEvalResult(false, "PhoneCall", "Suppressed: Caller did not match '$target'")
            }
        }
        return LeafEvalResult(true, "${call.direction.displayName} detected", "Matched")
    }

    private fun evalMessagingKeyword(
        cond: TriggerCondition.MessagingKeyword,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val msg = snapshot.incomingMessage
            ?: return LeafEvalResult(false, "Messaging", "Suppressed: No local message notification")
        if (cond.allowedPackages.isNotEmpty() && msg.packageName !in cond.allowedPackages) {
            return LeafEvalResult(false, "Messaging", "Suppressed: App ${msg.packageName} not in allowed messaging apps")
        }
        val senderFilter = cond.senderFilter
        if (!senderFilter.isNullOrBlank() && !msg.senderName.contains(senderFilter, ignoreCase = true)) {
            return LeafEvalResult(false, "Messaging", "Suppressed: Sender '${msg.senderName}' != '$senderFilter'")
        }
        if (cond.keywords.isEmpty()) {
            return LeafEvalResult(true, "Message from ${msg.senderName}", "Matched")
        }
        val matchedKeyword = cond.keywords.firstOrNull { kw ->
            msg.messageBody.contains(kw, ignoreCase = true)
        }
        return if (matchedKeyword != null) {
            LeafEvalResult(true, "Message matched keyword '$matchedKeyword' from ${msg.senderName}", "Matched")
        } else {
            LeafEvalResult(false, "Messaging", "Suppressed: Message did not contain keywords ${cond.keywords}")
        }
    }

    private fun evalNfcTap(
        cond: TriggerCondition.NfcTap,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val tap = snapshot.nfcTap
            ?: return LeafEvalResult(false, "NFC", "Suppressed: No NFC tag tapped")
        return if (tap.tagUid.equals(cond.tagUid, ignoreCase = true)) {
            LeafEvalResult(true, "NFC Tag '${cond.tagLabelHint.ifBlank { cond.tagUid }}' tapped", "Matched")
        } else {
            LeafEvalResult(false, "NFC", "Suppressed: Tapped tag ${tap.tagUid} != ${cond.tagUid}")
        }
    }

    private fun evalTimeWindow(
        cond: TriggerCondition.TimeWindow,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val m = snapshot.minuteOfDay
        val inWindow = if (cond.startMinuteOfDay <= cond.endMinuteOfDay) {
            m in cond.startMinuteOfDay..cond.endMinuteOfDay
        } else {
            m >= cond.startMinuteOfDay || m <= cond.endMinuteOfDay
        }
        val label = "${formatMinute(cond.startMinuteOfDay)}–${formatMinute(cond.endMinuteOfDay)}"
        return if (inWindow) {
            LeafEvalResult(true, "Time Window ($label)", "Matched")
        } else {
            LeafEvalResult(
                false,
                "TimeWindow",
                "Suppressed: Current time ${formatMinute(m)} outside window $label"
            )
        }
    }

    private fun evalDaysOfWeek(
        cond: TriggerCondition.DaysOfWeek,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        return if (snapshot.dayOfWeekIso in cond.daysIso) {
            LeafEvalResult(true, "Day of week #${snapshot.dayOfWeekIso}", "Matched")
        } else {
            LeafEvalResult(
                false,
                "DaysOfWeek",
                "Suppressed: Day #${snapshot.dayOfWeekIso} not in ${cond.daysIso.sorted()}"
            )
        }
    }

    private fun evalSolarEvent(
        cond: TriggerCondition.SolarEvent,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val lat = snapshot.currentLocation?.latitude
            ?: snapshot.places.values.firstOrNull()?.latitude
            ?: 37.7749
        val lon = snapshot.currentLocation?.longitude
            ?: snapshot.places.values.firstOrNull()?.longitude
            ?: -122.4194

        val solar = SolarCalculator.calculateSolarTimes(
            latitude = lat,
            longitude = lon,
            dayOfYear = snapshot.dayOfYear,
            timezoneOffsetHours = snapshot.timezoneOffsetHours
        )
        val baseMinute = when (cond.event) {
            SolarEventType.SUNRISE -> solar.sunriseMinuteOfDay
            SolarEventType.SUNSET -> solar.sunsetMinuteOfDay
        }
        val targetMinute = ((baseMinute + cond.offsetMinutes) % 1440 + 1440) % 1440
        val diff = minOf(
            abs(snapshot.minuteOfDay - targetMinute),
            1440 - abs(snapshot.minuteOfDay - targetMinute)
        )
        return if (diff <= cond.toleranceMinutes) {
            LeafEvalResult(true, "${cond.event.displayName} (${formatMinute(targetMinute)})", "Matched")
        } else {
            LeafEvalResult(
                false,
                "SolarEvent",
                "Suppressed: ${cond.event.displayName} at ${formatMinute(targetMinute)} (${diff}m away)"
            )
        }
    }

    private fun evalNotCompletedWithin(
        cond: TriggerCondition.NotCompletedWithinHours,
        task: Task,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val lastDone = task.lastCompletedAtEpochMs
            ?: return LeafEvalResult(true, "Not completed in last ${cond.hours}h", "Matched")
        val hoursSince = (snapshot.nowEpochMs - lastDone) / 3_600_000.0
        return if (hoursSince >= cond.hours) {
            LeafEvalResult(true, "Last completed %.1fh ago (≥%dh)".format(hoursSince, cond.hours), "Matched")
        } else {
            LeafEvalResult(
                false,
                "NotCompletedWithin",
                "Suppressed: Completed %.1fh ago (< %dh guard)".format(hoursSince, cond.hours)
            )
        }
    }

    private fun evalVisitModulo(
        cond: TriggerCondition.VisitModulo,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val visits = snapshot.placePresence[cond.placeId]?.visitCount
            ?: snapshot.places[cond.placeId]?.visitCount
            ?: 0
        if (cond.everyNVisits <= 0) {
            return LeafEvalResult(false, "VisitModulo", "Suppressed: Invalid visit modulo")
        }
        return if (visits > 0 && visits % cond.everyNVisits == 0) {
            LeafEvalResult(true, "Visit #$visits (every ${cond.everyNVisits}th visit)", "Matched")
        } else {
            LeafEvalResult(
                false,
                "VisitModulo",
                "Suppressed: Visit count $visits is not a multiple of ${cond.everyNVisits}"
            )
        }
    }

    private fun evalExactTime(
        cond: TriggerCondition.ExactTime,
        snapshot: ContextSnapshot
    ): LeafEvalResult {
        val diffMin = abs(snapshot.nowEpochMs - cond.triggerAtEpochMs) / 60_000L
        return if (diffMin <= cond.toleranceMinutes) {
            LeafEvalResult(true, "Exact scheduled time reached", "Matched")
        } else {
            LeafEvalResult(false, "ExactTime", "Suppressed: ${diffMin}m from scheduled trigger time")
        }
    }

    private fun formatMinute(totalMinutes: Int): String =
        "%02d:%02d".format((totalMinutes / 60) % 24, totalMinutes % 60)
}
