package com.kairotask.app.core.database

import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.VaultBackupPayload
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified encrypted repository automatically scoped to the active SQLCipher database
 * (`kairotask_vault.db` in Primary Mode, `decoy_vault.db` in Duress/Decoy Mode).
 * Emits [localMutationsFlow] on local writes so Glance widgets and debounced DriveSyncWorker refresh.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class KairotaskRepository @Inject constructor(
    private val sessionManager: DatabaseSessionManager
) {
    private val dbFlow: Flow<KairotaskDatabase> = sessionManager.activeDatabaseFlow
    private fun db(): KairotaskDatabase = sessionManager.getActiveDatabase()

    private val _localMutationsFlow = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    val localMutationsFlow: SharedFlow<Long> = _localMutationsFlow.asSharedFlow()

    @Volatile
    var lastLocalMutationEpochMs: Long = 0L
        private set

    private fun notifyMutation() {
        val now = System.currentTimeMillis()
        lastLocalMutationEpochMs = now
        _localMutationsFlow.tryEmit(now)
    }

    val tasksFlow: Flow<List<Task>> = dbFlow.flatMapLatest { db ->
        db.taskDao().observeAll().map { list -> list.map { it.toDomain() } }
    }

    val placesFlow: Flow<List<SmartPlace>> = dbFlow.flatMapLatest { db ->
        db.smartPlaceDao().observeAll().map { list -> list.map { it.toDomain() } }
    }

    val carProfilesFlow: Flow<List<CarBluetoothProfile>> = dbFlow.flatMapLatest { db ->
        db.carProfileDao().observeAll().map { list -> list.map { it.toDomain() } }
    }

    val nfcTagsFlow: Flow<List<NfcTagAnchor>> = dbFlow.flatMapLatest { db ->
        db.nfcTagDao().observeAll().map { list -> list.map { it.toDomain() } }
    }

    val activeParkingPinFlow: Flow<ParkingPin?> = dbFlow.flatMapLatest { db ->
        db.parkingPinDao().observeActivePin().map { it?.toDomain() }
    }

    val auditLogsFlow: Flow<List<TriggerAuditEntry>> = dbFlow.flatMapLatest { db ->
        db.triggerAuditDao().observeRecent().map { list -> list.map { it.toDomain() } }
    }

    val completionsFlow: Flow<List<TaskCompletionRecord>> = dbFlow.flatMapLatest { db ->
        db.taskCompletionDao().observeAll().map { list -> list.map { it.toDomain() } }
    }

    val birthdaysFlow: Flow<List<Birthday>> = dbFlow.flatMapLatest { db ->
        db.birthdayDao().observeAll().map { list -> list.map { it.toDomain() } }
    }

    val settingsFlow: Flow<GlobalAutomationSettings> = dbFlow.flatMapLatest { db ->
        db.appConfigDao().observe().map { it?.settings ?: GlobalAutomationSettings() }
    }

    private val triggerRuleJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun getAllTasks(): List<Task> = db().taskDao().getAll().map { it.toDomain() }
    suspend fun getTaskById(id: String): Task? = db().taskDao().getById(id)?.toDomain()
    suspend fun upsertTask(task: Task) {
        db().taskDao().upsert(task.toEntity())
        val rule = task.triggerRule
        if (rule != null) {
            db().triggerGroupDao().upsert(
                TriggerGroupEntity(
                    id = "tg_${task.id}",
                    taskId = task.id,
                    ruleJson = triggerRuleJson.encodeToString(TriggerRule.serializer(), rule),
                    postTriggerAction = rule.postTriggerAction,
                    actionPayload = rule.actionPayload
                )
            )
        } else {
            db().triggerGroupDao().deleteForTask(task.id)
        }
        notifyMutation()
    }
    suspend fun deleteTask(id: String) {
        db().taskDao().deleteById(id)
        db().triggerGroupDao().deleteForTask(id)
        notifyMutation()
    }

    suspend fun duplicateTask(taskId: String): Task? {
        val original = getTaskById(taskId) ?: return null
        val cloned = original.duplicateForReuse(System.currentTimeMillis())
        upsertTask(cloned)
        return cloned
    }

    suspend fun addFocusMinutes(taskId: String, minutesDelta: Int) {
        if (minutesDelta <= 0) return
        val existing = getTaskById(taskId) ?: return
        upsertTask(
            existing.copy(
                actualMinutesSpent = existing.actualMinutesSpent + minutesDelta,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateTab1DisplayPrefs(prefs: TabDisplayPreferences) {
        updateSettings { it.copy(tab1DisplayPrefs = prefs) }
    }

    suspend fun updateTab2DisplayPrefs(prefs: TabDisplayPreferences) {
        updateSettings { it.copy(tab2DisplayPrefs = prefs) }
    }

    suspend fun getAllPlaces(): List<SmartPlace> = db().smartPlaceDao().getAll().map { it.toDomain() }
    suspend fun getPlaceById(id: String): SmartPlace? = db().smartPlaceDao().getById(id)?.toDomain()
    suspend fun getPlaceCount(): Int = db().smartPlaceDao().count()
    suspend fun upsertPlace(place: SmartPlace) {
        db().smartPlaceDao().upsert(place.toEntity())
        notifyMutation()
    }
    suspend fun deletePlace(id: String) {
        db().smartPlaceDao().deleteById(id)
        notifyMutation()
    }

    suspend fun getAllCarProfiles(): List<CarBluetoothProfile> = db().carProfileDao().getAll().map { it.toDomain() }
    suspend fun upsertCarProfile(profile: CarBluetoothProfile) {
        db().carProfileDao().upsert(profile.toEntity())
        notifyMutation()
    }
    suspend fun deleteCarProfile(id: String) {
        db().carProfileDao().deleteById(id)
        notifyMutation()
    }

    suspend fun getAllNfcTags(): List<NfcTagAnchor> = db().nfcTagDao().getAll().map { it.toDomain() }
    suspend fun findNfcTagByUid(uid: String): NfcTagAnchor? = db().nfcTagDao().findByUid(uid)?.toDomain()
    suspend fun upsertNfcTag(tag: NfcTagAnchor) {
        db().nfcTagDao().upsert(tag.toEntity())
        notifyMutation()
    }
    suspend fun deleteNfcTag(id: String) {
        db().nfcTagDao().deleteById(id)
        notifyMutation()
    }

    suspend fun getAllBirthdays(): List<Birthday> = db().birthdayDao().getAll().map { it.toDomain() }
    suspend fun getBirthdayById(id: String): Birthday? = db().birthdayDao().getById(id)?.toDomain()
    suspend fun findBirthdayByLookupKey(lookupKey: String): Birthday? =
        db().birthdayDao().findByLookupKey(lookupKey)?.toDomain()
    suspend fun upsertBirthday(birthday: Birthday) {
        db().birthdayDao().upsert(birthday.toEntity())
        notifyMutation()
    }
    suspend fun upsertBirthdays(list: List<Birthday>) {
        db().birthdayDao().upsertAll(list.map { it.toEntity() })
        notifyMutation()
    }
    suspend fun deleteBirthday(id: String) {
        db().birthdayDao().deleteById(id)
        notifyMutation()
    }
    suspend fun markBirthdayWished(birthdayId: String, year: Int) {
        val current = getBirthdayById(birthdayId) ?: return
        db().birthdayDao().upsert(current.copy(lastWishedYear = year).toEntity())
        notifyMutation()
    }

    suspend fun getActiveParkingPin(): ParkingPin? = db().parkingPinDao().getActivePin()?.toDomain()
    suspend fun saveActiveParkingPin(pin: ParkingPin) {
        db().parkingPinDao().deactivateAll()
        db().parkingPinDao().upsert(pin.copy(isActive = true).toEntity())
        notifyMutation()
    }
    suspend fun clearParkingPin() {
        db().parkingPinDao().deactivateAll()
        notifyMutation()
    }

    suspend fun recordAuditEntry(entry: TriggerAuditEntry) = db().triggerAuditDao().insert(entry.toEntity())
    suspend fun clearAuditLogs() = db().triggerAuditDao().clearAll()

    suspend fun recordCompletion(record: TaskCompletionRecord) {
        db().taskCompletionDao().insert(record.toEntity())
        notifyMutation()
    }

    suspend fun getSettings(): GlobalAutomationSettings =
        db().appConfigDao().get()?.settings ?: GlobalAutomationSettings()

    suspend fun updateSettings(transform: (GlobalAutomationSettings) -> GlobalAutomationSettings) {
        val current = getSettings()
        db().appConfigDao().upsert(AppConfigEntity(id = 1, settings = transform(current)))
        notifyMutation()
    }

    suspend fun loadDemoSeedData() {
        val now = System.currentTimeMillis()
        db().smartPlaceDao().upsertAll(SeedDataProvider.demoPlaces(now).map { it.toEntity() })
        db().carProfileDao().upsertAll(SeedDataProvider.demoCarProfiles(now).map { it.toEntity() })
        db().nfcTagDao().upsertAll(SeedDataProvider.demoNfcTags().map { it.toEntity() })
        db().parkingPinDao().deactivateAll()
        db().parkingPinDao().upsert(SeedDataProvider.demoParkingPin(now).toEntity())
        db().taskDao().upsertAll(SeedDataProvider.demoTasks(now).map { it.toEntity() })
        db().birthdayDao().upsertAll(SeedDataProvider.demoBirthdays().map { it.toEntity() })
        db().triggerAuditDao().insertAll(SeedDataProvider.demoAuditLogs(now).map { it.toEntity() })
        db().taskCompletionDao().insertAll(SeedDataProvider.demoCompletions(now).map { it.toEntity() })
        updateSettings { it.copy(demoSeedLoaded = true) }
    }

    suspend fun clearAllUserData() {
        db().taskDao().deleteAll()
        db().smartPlaceDao().deleteAll()
        db().carProfileDao().deleteAll()
        db().nfcTagDao().deleteAll()
        db().birthdayDao().deleteAll()
        db().parkingPinDao().deactivateAll()
        db().triggerAuditDao().clearAll()
        updateSettings { it.copy(demoSeedLoaded = false) }
    }

    suspend fun exportBackupPayload(): VaultBackupPayload = VaultBackupPayload(
        tasks = getAllTasks(),
        places = getAllPlaces(),
        carProfiles = getAllCarProfiles(),
        nfcTags = getAllNfcTags(),
        birthdays = getAllBirthdays(),
        settings = getSettings()
    )

    suspend fun importBackupPayload(payload: VaultBackupPayload) {
        db().smartPlaceDao().upsertAll(payload.places.map { it.toEntity() })
        db().carProfileDao().upsertAll(payload.carProfiles.map { it.toEntity() })
        db().nfcTagDao().upsertAll(payload.nfcTags.map { it.toEntity() })
        db().birthdayDao().upsertAll(payload.birthdays.map { it.toEntity() })
        db().taskDao().upsertAll(payload.tasks.map { it.toEntity() })
        db().appConfigDao().upsert(AppConfigEntity(id = 1, settings = payload.settings))
        notifyMutation()
    }
}
