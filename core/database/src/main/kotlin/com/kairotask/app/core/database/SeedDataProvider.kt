package com.kairotask.app.core.database

import com.kairotask.app.core.model.*

/**
 * Provides toggleable realistic demo/seed data on first launch for immediate exploration,
 * plus benign seed tasks for the isolated Decoy SQLCipher database (`decoy_vault.db`).
 */
object SeedDataProvider {

    const val PLACE_HOME_ID = "place_home"
    const val PLACE_WORK_ID = "place_work"
    const val PLACE_GYM_ID = "place_gym"
    const val PLACE_MARKET_ID = "place_supermarket"
    const val PLACE_PARENTS_ID = "place_parents"
    const val CAR_CIVIC_ID = "car_primary_civic"

    fun demoPlaces(nowMs: Long = System.currentTimeMillis()): List<SmartPlace> = listOf(
        SmartPlace(
            id = PLACE_HOME_ID,
            name = "Home",
            category = PlaceCategory.HOME,
            latitude = 37.7749,
            longitude = -122.4194,
            entryRadiusMeters = 80f,
            wifiSsid = "Home_Mesh_5G",
            wifiBssid = "AA:BB:CC:11:22:33",
            address = "742 Evergreen Terrace",
            visitCount = 14,
            lastEnteredAtEpochMs = nowMs - 45 * 60_000L,
            isCurrentlyInside = true
        ),
        SmartPlace(
            id = PLACE_WORK_ID,
            name = "Office HQ",
            category = PlaceCategory.WORK,
            latitude = 37.7897,
            longitude = -122.4014,
            entryRadiusMeters = 120f,
            wifiSsid = "Corp_Secure",
            wifiBssid = "DD:EE:FF:44:55:66",
            address = "500 Market St, Suite 1200",
            visitCount = 9,
            lastExitedAtEpochMs = nowMs - 14 * 3_600_000L
        ),
        SmartPlace(
            id = PLACE_GYM_ID,
            name = "Ironworks Gym",
            category = PlaceCategory.GYM,
            latitude = 37.7685,
            longitude = -122.4290,
            entryRadiusMeters = 90f,
            address = "210 Valencia St",
            visitCount = 3
        ),
        SmartPlace(
            id = PLACE_MARKET_ID,
            name = "FreshMart",
            category = PlaceCategory.SUPERMARKET,
            latitude = 37.7795,
            longitude = -122.4140,
            entryRadiusMeters = 110f,
            address = "1100 Polk St",
            visitCount = 5
        ),
        SmartPlace(
            id = PLACE_PARENTS_ID,
            name = "Parents",
            category = PlaceCategory.PARENTS,
            latitude = 37.7560,
            longitude = -122.4420,
            entryRadiusMeters = 100f,
            address = "88 Twin Peaks Blvd",
            visitCount = 4
        )
    )

    fun demoCarProfiles(nowMs: Long = System.currentTimeMillis()): List<CarBluetoothProfile> = listOf(
        CarBluetoothProfile(
            id = CAR_CIVIC_ID,
            name = "Civic Touring Head-Unit",
            macAddress = "00:1A:7D:DA:71:13",
            isHeadUnit = true,
            exitDelaySeconds = 45,
            autoParkingPinEnabled = true,
            isConnected = false,
            lastDisconnectedAtEpochMs = nowMs - 50 * 60_000L
        )
    )

    fun demoNfcTags(): List<NfcTagAnchor> = listOf(
        NfcTagAnchor(
            id = "nfc_front_door",
            tagUid = "04:A1:22:9F:7C:5B:80",
            label = "Front Door Sticker",
            actionType = NfcActionType.TRIGGER_TASKS,
            linkedPlaceId = PLACE_HOME_ID
        ),
        NfcTagAnchor(
            id = "nfc_car_dash",
            tagUid = "04:B2:44:1E:9A:2D:11",
            label = "Car Dashboard Tag",
            actionType = NfcActionType.TRIGGER_TASKS
        ),
        NfcTagAnchor(
            id = "nfc_medicine",
            tagUid = "04:C9:88:3A:4F:10:E2",
            label = "Medicine Cabinet",
            actionType = NfcActionType.COMPLETE_TASKS
        )
    )

    fun demoParkingPin(nowMs: Long = System.currentTimeMillis()): ParkingPin = ParkingPin(
        id = "parking_active_demo",
        carProfileId = CAR_CIVIC_ID,
        carName = "Civic Touring Head-Unit",
        latitude = 37.7753,
        longitude = -122.4186,
        parkedAtEpochMs = nowMs - 50 * 60_000L,
        floorOrZoneNote = "Level B2 • Row C • Near Elevator",
        meterExpiresAtEpochMs = nowMs + 70 * 60_000L,
        isActive = true
    )

    fun demoTasks(nowMs: Long = System.currentTimeMillis()): List<Task> {
        val hour = 3_600_000L
        val day = 24 * hour
        return listOf(
            Task(
                id = "task_market_compound",
                title = "Weekend grocery restock",
                notes = "Auto-triggers at FreshMart on Fri/Sat evenings if not done in 4 days.",
                priority = TaskPriority.HIGH,
                energyLevel = EnergyLevel.MEDIUM,
                estimatedMinutes = 25,
                dueAtEpochMs = nowMs + 4 * hour,
                checklist = listOf(
                    ChecklistItem(text = "Oat milk & espresso beans", sortOrder = 0),
                    ChecklistItem(text = "Avocados & sourdough", sortOrder = 1),
                    ChecklistItem(text = "Sparkling water (12-pack)", sortOrder = 2),
                    ChecklistItem(text = "Olive oil refill", sortOrder = 3)
                ),
                autoResetChecklistOnRecur = true,
                actionLink = TaskActionLink(
                    type = ActionLinkType.NAVIGATE_TO_PLACE,
                    label = "Navigate to FreshMart",
                    targetValue = "37.7795,-122.4140"
                ),
                triggerRule = TriggerRule(
                    rootNode = RuleNode.AllOf(
                        listOf(
                            RuleNode.Leaf(
                                TriggerCondition.LocationArrive(
                                    placeId = PLACE_MARKET_ID,
                                    placeNameHint = "FreshMart",
                                    minDwellSeconds = 120,
                                    maxVehicleSpeedKmh = 15f
                                )
                            ),
                            RuleNode.Leaf(TriggerCondition.DaysOfWeek(setOf(5, 6))),
                            RuleNode.Leaf(TriggerCondition.TimeWindow(16 * 60, 21 * 60)),
                            RuleNode.Leaf(TriggerCondition.NotCompletedWithinHours(96))
                        )
                    ),
                    cooldownMinutes = 360
                ),
                recurrence = RecurrenceSpec(mode = RecurrenceMode.DAYS_OF_WEEK, daysOfWeekIso = setOf(5, 6))
            ),
            Task(
                id = "task_call_dad_insurance",
                title = "Ask Dad about car insurance renewal",
                notes = "Confirm multi-car discount & policy renewal date. Private vault note.",
                priority = TaskPriority.HIGH,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 10,
                isPrivate = true,
                dueAtEpochMs = nowMs + 2 * hour,
                checklist = listOf(
                    ChecklistItem(text = "Verify deductible amount", sortOrder = 0),
                    ChecklistItem(text = "Ask for broker phone number", sortOrder = 1)
                ),
                actionLink = TaskActionLink(
                    type = ActionLinkType.DIAL_CONTACT,
                    label = "Call Dad",
                    targetValue = "+15550192834"
                ),
                triggerRule = TriggerRule(
                    rootNode = RuleNode.AnyOf(
                        listOf(
                            RuleNode.Leaf(
                                TriggerCondition.PhoneCall(
                                    direction = CallDirection.ANY,
                                    contactNameOrNumber = "Dad",
                                    contactGroup = "Parents"
                                )
                            ),
                            RuleNode.Leaf(
                                TriggerCondition.LocationArrive(
                                    placeId = PLACE_PARENTS_ID,
                                    placeNameHint = "Parents",
                                    minDwellSeconds = 60
                                )
                            )
                        )
                    ),
                    cooldownMinutes = 240
                )
            ),
            Task(
                id = "task_car_exit_trunk",
                title = "Grab cooler bag & packages from trunk",
                notes = "Fires 45 seconds after turning off Civic engine once walking starts.",
                priority = TaskPriority.URGENT,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 5,
                triggerRule = TriggerRule(
                    rootNode = RuleNode.Leaf(
                        TriggerCondition.CarExit(
                            carProfileId = CAR_CIVIC_ID,
                            postDisconnectDelaySeconds = 45,
                            waitForWalking = true
                        )
                    ),
                    cooldownMinutes = 60
                )
            ),
            Task(
                id = "task_home_sunset",
                title = "Close patio blinds & check porch lights",
                notes = "Offline NOAA sunset trigger when anchored to Home Wi-Fi.",
                priority = TaskPriority.MEDIUM,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 5,
                dueAtEpochMs = nowMs + 6 * hour,
                triggerRule = TriggerRule(
                    rootNode = RuleNode.AllOf(
                        listOf(
                            RuleNode.Leaf(
                                TriggerCondition.LocationArrive(
                                    placeId = PLACE_HOME_ID,
                                    placeNameHint = "Home",
                                    minDwellSeconds = 0
                                )
                            ),
                            RuleNode.Leaf(TriggerCondition.SolarEvent(SolarEventType.SUNSET, offsetMinutes = 0))
                        )
                    ),
                    cooldownMinutes = 720
                ),
                recurrence = RecurrenceSpec(mode = RecurrenceMode.SOLAR_DAILY)
            ),
            Task(
                id = "task_gym_modulo",
                title = "Wash gym wraps & refill chalk bag",
                notes = "Visit-Counter Modulo Recurrence: every 3rd arrival at Ironworks Gym.",
                priority = TaskPriority.LOW,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 10,
                triggerRule = TriggerRule(
                    rootNode = RuleNode.AllOf(
                        listOf(
                            RuleNode.Leaf(
                                TriggerCondition.LocationArrive(
                                    placeId = PLACE_GYM_ID,
                                    placeNameHint = "Ironworks Gym",
                                    minDwellSeconds = 120
                                )
                            ),
                            RuleNode.Leaf(TriggerCondition.VisitModulo(PLACE_GYM_ID, everyNVisits = 3))
                        )
                    ),
                    cooldownMinutes = 720
                ),
                recurrence = RecurrenceSpec(
                    mode = RecurrenceMode.VISIT_COUNTER_MODULO,
                    visitPlaceId = PLACE_GYM_ID,
                    visitModuloN = 3
                )
            ),
            Task(
                id = "task_water_filter",
                title = "Replace under-sink water filter cartridge",
                notes = "Relative-to-Completion recurrence: schedules 30 days after you mark it done.",
                priority = TaskPriority.MEDIUM,
                energyLevel = EnergyLevel.MEDIUM,
                estimatedMinutes = 15,
                dueAtEpochMs = nowMs + 3 * day,
                recurrence = RecurrenceSpec(
                    mode = RecurrenceMode.RELATIVE_TO_COMPLETION,
                    intervalValue = 30,
                    intervalUnit = IntervalUnit.DAYS
                )
            ),
            Task(
                id = "task_work_rfc",
                title = "Finalize Q4 zero-trust architecture RFC",
                notes = "Paused automatically whenever Vacation / Focus Mode is toggled ON.",
                priority = TaskPriority.HIGH,
                energyLevel = EnergyLevel.DEEP_FOCUS,
                estimatedMinutes = 45,
                isWorkRelated = true,
                dueAtEpochMs = nowMs - 2 * hour, // Overdue for immediate dashboard demo
                triggerRule = TriggerRule(
                    rootNode = RuleNode.Leaf(
                        TriggerCondition.LocationArrive(
                            placeId = PLACE_WORK_ID,
                            placeNameHint = "Office HQ",
                            minDwellSeconds = 120
                        )
                    ),
                    cooldownMinutes = 360
                )
            ),
            Task(
                id = "task_msg_delivery",
                title = "Collect parcel & check invoice receipt",
                notes = "Local-only messaging notification match for 'delivery' or 'invoice'.",
                priority = TaskPriority.MEDIUM,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 5,
                triggerRule = TriggerRule(
                    rootNode = RuleNode.Leaf(
                        TriggerCondition.MessagingKeyword(keywords = listOf("delivery", "invoice", "package"))
                    ),
                    cooldownMinutes = 120
                )
            ),
            Task(
                id = "task_decay_workbench",
                title = "Sort garage tool drawer & label cables",
                notes = "Dismissed 3 times — triggers Smart Task Decay prompt to reschedule or archive.",
                priority = TaskPriority.LOW,
                energyLevel = EnergyLevel.DEEP_FOCUS,
                estimatedMinutes = 40,
                ignoredCount = 3,
                dueAtEpochMs = nowMs + day
            )
        )
    }

    fun demoAuditLogs(nowMs: Long = System.currentTimeMillis()): List<TriggerAuditEntry> = listOf(
        TriggerAuditEntry(
            taskId = "task_market_compound",
            taskTitle = "Weekend grocery restock",
            timestampEpochMs = nowMs - 18 * 60_000L,
            outcome = AuditOutcome.SUPPRESSED,
            reason = "Suppressed: Vehicle speed 54.0 km/h > 15.0 km/h (drive-by protection)"
        ),
        TriggerAuditEntry(
            taskId = "task_home_sunset",
            taskTitle = "Close patio blinds & check porch lights",
            timestampEpochMs = nowMs - 45 * 60_000L,
            outcome = AuditOutcome.FIRED,
            reason = "Fired: Arrive at Home (Wi-Fi BSSID confirmed) + Sunset",
            matchedConditions = listOf("Arrive at Home (Wi-Fi BSSID confirmed)", "Sunset")
        ),
        TriggerAuditEntry(
            taskId = "task_car_exit_trunk",
            taskTitle = "Grab cooler bag & packages from trunk",
            timestampEpochMs = nowMs - 49 * 60_000L,
            outcome = AuditOutcome.FIRED,
            reason = "Fired: Exited Car (+45s) + Walking detected",
            matchedConditions = listOf("Exited Car (+45s)")
        )
    )

    fun demoCompletions(nowMs: Long = System.currentTimeMillis()): List<TaskCompletionRecord> = listOf(
        TaskCompletionRecord(
            taskId = "task_hist_1",
            taskTitle = "Pick up allergy prescription",
            completedAtEpochMs = nowMs - 26 * 3_600_000L,
            contextSummary = "Pharmacy Arrival"
        ),
        TaskCompletionRecord(
            taskId = "task_hist_2",
            taskTitle = "Check tire pressure before road trip",
            completedAtEpochMs = nowMs - 52 * 3_600_000L,
            contextSummary = "Enter Car"
        )
    )

    /**
     * Benign tasks shown strictly when the user unlocks with their Decoy PIN (Duress Mode).
     */
    fun decoyTasks(nowMs: Long = System.currentTimeMillis()): List<Task> = listOf(
        Task(
            id = "decoy_1",
            title = "Buy milk, eggs, and whole-wheat bread",
            notes = "Corner market on the way back.",
            priority = TaskPriority.MEDIUM,
            energyLevel = EnergyLevel.LOW,
            estimatedMinutes = 10,
            dueAtEpochMs = nowMs + 3 * 3_600_000L
        ),
        Task(
            id = "decoy_2",
            title = "Water indoor ferns & monstera",
            priority = TaskPriority.LOW,
            energyLevel = EnergyLevel.LOW,
            estimatedMinutes = 5,
            dueAtEpochMs = nowMs + 8 * 3_600_000L
        ),
        Task(
            id = "decoy_3",
            title = "Return library book before Friday",
            priority = TaskPriority.MEDIUM,
            energyLevel = EnergyLevel.LOW,
            estimatedMinutes = 15,
            dueAtEpochMs = nowMs + 36 * 3_600_000L
        )
    )

    fun decoyPlaces(): List<SmartPlace> = listOf(
        SmartPlace(
            id = "decoy_home",
            name = "Home",
            category = PlaceCategory.HOME,
            latitude = 37.7749,
            longitude = -122.4194,
            entryRadiusMeters = 100f,
            address = "Home"
        )
    )
}
