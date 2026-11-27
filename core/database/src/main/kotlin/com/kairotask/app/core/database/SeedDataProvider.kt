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
                emoji = "🛒",
                notes = "Auto-triggers at FreshMart (1100 Polk St) on Fri/Sat evenings if not done in 4 days. Store hours: https://freshmart.local/hours",
                priority = TaskPriority.HIGH,
                energyLevel = EnergyLevel.MEDIUM,
                estimatedMinutes = 25,
                schedulingMode = TaskSchedulingMode.PLANNED,
                scheduledStartMinute = 14 * 60, // 14:00 (creates clean free-time gap after 09:00 block)
                colorHex = "#10B981", // Emerald
                actualMinutesSpent = 20,
                dueAtEpochMs = nowMs + 4 * hour,
                checklist = listOf(
                    ChecklistItem(text = "Oat milk & espresso beans", isCompleted = true, sortOrder = 0, resetOnRecurrence = true),
                    ChecklistItem(text = "Avocados & sourdough", isCompleted = true, sortOrder = 1, resetOnRecurrence = true),
                    ChecklistItem(text = "Sparkling water (12-pack)", isCompleted = false, sortOrder = 2, resetOnRecurrence = true),
                    ChecklistItem(text = "Olive oil refill", isCompleted = false, sortOrder = 3, resetOnRecurrence = true)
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
                emoji = "📞",
                notes = "Confirm multi-car discount & renewal date. Broker direct line: +1-555-019-2834.",
                priority = TaskPriority.HIGH,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 10,
                schedulingMode = TaskSchedulingMode.ALL_DAY,
                colorHex = "#F59E0B", // Amber
                actualMinutesSpent = 12,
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
                emoji = "🚗",
                notes = "Fires 45 seconds after turning off Civic engine once walking starts.",
                priority = TaskPriority.URGENT,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 5,
                schedulingMode = TaskSchedulingMode.INBOX,
                colorHex = "#EF4444", // Coral
                triggerRule = TriggerRule(
                    rootNode = RuleNode.Leaf(
                        TriggerCondition.CarExit(
                            carProfileId = CAR_CIVIC_ID,
                            postDisconnectDelaySeconds = 45,
                            waitForWalking = true
                        )
                    ),
                    cooldownMinutes = 60,
                    postTriggerAction = RuleActionType.AUTO_MOVE_TO_TODAY
                )
            ),
            Task(
                id = "task_home_sunset",
                title = "Close patio blinds & check porch lights",
                emoji = "🌅",
                notes = "Offline NOAA sunset trigger when anchored to Home Wi-Fi (742 Evergreen Terrace).",
                priority = TaskPriority.MEDIUM,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 5,
                schedulingMode = TaskSchedulingMode.PLANNED,
                scheduledStartMinute = 18 * 60 + 30, // 18:30
                colorHex = "#8B5CF6", // Violet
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
                emoji = "🏋️",
                notes = "Visit-Counter Modulo Recurrence: every 3rd arrival at Ironworks Gym (210 Valencia St).",
                priority = TaskPriority.LOW,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 10,
                schedulingMode = TaskSchedulingMode.INBOX,
                colorHex = "#14B8A6", // Teal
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
                emoji = "💧",
                notes = "Relative-to-Completion recurrence: schedules 30 days after you mark it done. Spec guide: https://filter.example.org/manual",
                priority = TaskPriority.MEDIUM,
                energyLevel = EnergyLevel.MEDIUM,
                estimatedMinutes = 15,
                schedulingMode = TaskSchedulingMode.INBOX,
                colorHex = "#14B8A6",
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
                emoji = "💼",
                notes = "Auto-rolls to next workday 09:00 if still incomplete Friday 18:00. Office address: 500 Market St.",
                priority = TaskPriority.HIGH,
                energyLevel = EnergyLevel.DEEP_FOCUS,
                estimatedMinutes = 45,
                schedulingMode = TaskSchedulingMode.PLANNED,
                scheduledStartMinute = 9 * 60, // 09:00
                colorHex = "#4F46E5", // Sapphire
                actualMinutesSpent = 35,
                isWorkRelated = true,
                dueAtEpochMs = nowMs - 2 * hour,
                triggerRule = TriggerRule(
                    rootNode = RuleNode.Leaf(
                        TriggerCondition.LocationArrive(
                            placeId = PLACE_WORK_ID,
                            placeNameHint = "Office HQ",
                            minDwellSeconds = 180
                        )
                    ),
                    cooldownMinutes = 480,
                    postTriggerAction = RuleActionType.AUTO_RESCHEDULE_NEXT_WORKDAY
                )
            ),
            Task(
                id = "task_msg_delivery",
                title = "Collect parcel & check invoice receipt",
                emoji = "📦",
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
            // Calm To-Do Inbox items (zero trigger / zero notification pressure)
            Task(
                id = "task_todo_books",
                title = "Organize weekend reading list",
                emoji = "📚",
                notes = "Calm To-Do item with no clock or location pressure. Notes link: https://kairotask.local/books",
                priority = TaskPriority.LOW,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 10,
                checklist = listOf(
                    ChecklistItem(text = "Designing Data-Intensive Applications", isCompleted = true, sortOrder = 0),
                    ChecklistItem(text = "The Design of Everyday Things", isCompleted = false, sortOrder = 1)
                )
            ),
            Task(
                id = "task_todo_gift",
                title = "Brainstorm birthday gift ideas for Elena",
                emoji = "🎁",
                notes = "Check artisan ceramics studio at 88 Twin Peaks Blvd or call +1-555-014-8899.",
                priority = TaskPriority.MEDIUM,
                energyLevel = EnergyLevel.LOW,
                estimatedMinutes = 15
            ),
            Task(
                id = "task_decay_workbench",
                title = "Sort garage tool drawer & label cables",
                emoji = "🏠",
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

    fun demoCompletions(nowMs: Long = System.currentTimeMillis()): List<TaskCompletionRecord> {
        val day = 86_400_000L
        val hour = 3_600_000L
        return listOf(
            TaskCompletionRecord(taskId = "h1", taskTitle = "Morning espresso & vitamins", completedAtEpochMs = nowMs - 2 * hour, contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "h2", taskTitle = "Drop dry cleaning on commute", completedAtEpochMs = nowMs - 4 * hour, contextSummary = "@Car"),
            TaskCompletionRecord(taskId = "h3", taskTitle = "Pick up allergy prescription", completedAtEpochMs = nowMs - 1 * day - 2 * hour, contextSummary = "@Market"),
            TaskCompletionRecord(taskId = "h4", taskTitle = "Pay electric utility bill", completedAtEpochMs = nowMs - 1 * day - 5 * hour, contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "h5", taskTitle = "Check tire pressure before trip", completedAtEpochMs = nowMs - 2 * day - 3 * hour, contextSummary = "@Car"),
            TaskCompletionRecord(taskId = "h6", taskTitle = "Review pull requests", completedAtEpochMs = nowMs - 2 * day - 6 * hour, contextSummary = "@Work"),
            TaskCompletionRecord(taskId = "h7", taskTitle = "Restock pantry staples", completedAtEpochMs = nowMs - 2 * day - 7 * hour, contextSummary = "@Market"),
            TaskCompletionRecord(taskId = "h8", taskTitle = "Water patio herbs", completedAtEpochMs = nowMs - 3 * day - 2 * hour, contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "h9", taskTitle = "Call dentist for cleaning", completedAtEpochMs = nowMs - 3 * day - 4 * hour, contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "h10", taskTitle = "Fill gasoline tank", completedAtEpochMs = nowMs - 4 * day - 3 * hour, contextSummary = "@Car"),
            TaskCompletionRecord(taskId = "h11", taskTitle = "Wash gym towel & wraps", completedAtEpochMs = nowMs - 5 * day - 4 * hour, contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "h12", taskTitle = "Submit sprint roadmap", completedAtEpochMs = nowMs - 5 * day - 6 * hour, contextSummary = "@Work"),
            TaskCompletionRecord(taskId = "h13", taskTitle = "Weekly grocery run", completedAtEpochMs = nowMs - 6 * day - 3 * hour, contextSummary = "@Market"),
            TaskCompletionRecord(taskId = "h14", taskTitle = "Backup family photos locally", completedAtEpochMs = nowMs - 8 * day - 2 * hour, contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "h15", taskTitle = "Grab jumper cables from trunk", completedAtEpochMs = nowMs - 9 * day - 5 * hour, contextSummary = "@Car"),
            TaskCompletionRecord(taskId = "h16", taskTitle = "Check monthly budget sheet", completedAtEpochMs = nowMs - 10 * day - 4 * hour, contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "h17", taskTitle = "Buy fresh produce", completedAtEpochMs = nowMs - 12 * day - 3 * hour, contextSummary = "@Market"),
            TaskCompletionRecord(taskId = "h18", taskTitle = "Clean coffee grinder", completedAtEpochMs = nowMs - 14 * day - 2 * hour, contextSummary = "@Home")
        )
    }

    /**
     * Benign tasks shown strictly when the user unlocks with their Decoy PIN (Duress Mode).
     */
    fun decoyTasks(nowMs: Long = System.currentTimeMillis()): List<Task> = listOf(
        Task(
            id = "decoy_1",
            title = "Buy milk, eggs, and whole-wheat bread",
            emoji = "🥛",
            notes = "Corner market on the way back.",
            priority = TaskPriority.MEDIUM,
            energyLevel = EnergyLevel.LOW,
            estimatedMinutes = 10,
            dueAtEpochMs = nowMs + 3 * 3_600_000L
        ),
        Task(
            id = "decoy_2",
            title = "Water indoor ferns & monstera",
            emoji = "🏠",
            priority = TaskPriority.LOW,
            energyLevel = EnergyLevel.LOW,
            estimatedMinutes = 5,
            dueAtEpochMs = nowMs + 8 * 3_600_000L
        ),
        Task(
            id = "decoy_3",
            title = "Return library book before Friday",
            emoji = "📚",
            priority = TaskPriority.MEDIUM,
            energyLevel = EnergyLevel.LOW,
            estimatedMinutes = 15,
            dueAtEpochMs = nowMs + 36 * 3_600_000L
        )
    )

    fun demoBirthdays(): List<Birthday> {
        val today = java.time.LocalDate.now()
        val inTwoDays = today.plusDays(2)
        val inNineDays = today.plusDays(9)
        return listOf(
            Birthday(
                id = "bday_elena",
                personName = "Elena Vance",
                phoneNumber = "+15550148899",
                birthMonth = inTwoDays.monthValue,
                birthDay = inTwoDays.dayOfMonth,
                birthYear = 1994,
                giftReminderDaysBefore = 3,
                preferredTriggerContext = BirthdayTriggerContext.CAR_OR_MORNING.key,
                notes = "Loves handmade espresso ceramics & pistachio croissants."
            ),
            Birthday(
                id = "bday_dad",
                personName = "Dad",
                phoneNumber = "+15550192834",
                birthMonth = inNineDays.monthValue,
                birthDay = inNineDays.dayOfMonth,
                birthYear = 1962,
                giftReminderDaysBefore = 5,
                preferredTriggerContext = BirthdayTriggerContext.CAR_ENTER.key,
                notes = "Prefers phone call during morning drive; enjoys jazz vinyl."
            ),
            Birthday(
                id = "bday_marco",
                personName = "Marco Rossi",
                phoneNumber = "+15550127744",
                birthMonth = 2,
                birthDay = 29,
                birthYear = 1992,
                giftReminderDaysBefore = 3,
                preferredTriggerContext = BirthdayTriggerContext.HOME_ARRIVE.key,
                notes = "Leap-year birthday! Celebrates on Feb 28 in non-leap years."
            )
        )
    }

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
