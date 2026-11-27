package com.kairotask.app.core.database

import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.VaultBackupPayload
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified zero-cloud encrypted repository automatically scoped to the active SQLCipher database
 * (`kairotask_vault.db` in Primary Mode, `decoy_vault.db` in Duress/Decoy Mode).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class KairotaskRepository @Inject constructor(
    private val sessionManager: DatabaseSessionManager
) {
    private val dbFlow: Flow<KairotaskDatabase> = sessionManager.activeDatabaseFlow
    private fun db(): KairotaskDatabase = sessionManager.getActiveDatabase()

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

    val settingsFlow: Flow<GlobalAutomationSettings> = dbFlow.flatMapLatest { db ->
        db.appConfigDao().observe().map { it?.settings ?: GlobalAutomationSettings() }
    }

    suspend fun getAllTasks(): List<Task> = db().taskDao().getAll().map { it.toDomain() }
    suspend fun getTaskById(id: String): Task? = db().taskDao().getById(id)?.toDomain()
    suspend fun upsertTask(task: Task) = db().taskDao().upsert(task.toEntity())
    suspend fun deleteTask(id: String) = db().taskDao().deleteById(id)

    suspend fun getAllPlaces(): List<SmartPlace> = db().smartPlaceDao().getAll().map { it.toDomain() }
    suspend fun getPlaceById(id: String): SmartPlace? = db().smartPlaceDao().getById(id)?.toDomain()
    suspend fun getPlaceCount(): Int = db().smartPlaceDao().count()
    suspend fun upsertPlace(place: SmartPlace) = db().smartPlaceDao().upsert(place.toEntity())
    suspend fun deletePlace(id: String) = db().smartPlaceDao().deleteById(id)

    suspend fun getAllCarProfiles(): List<CarBluetoothProfile> = db().carProfileDao().getAll().map { it.toDomain() }
    suspend fun upsertCarProfile(profile: CarBluetoothProfile) = db().carProfileDao().upsert(profile.toEntity())
    suspend fun deleteCarProfile(id: String) = db().carProfileDao().deleteById(id)

    suspend fun getAllNfcTags(): List<NfcTagAnchor> = db().nfcTagDao().getAll().map { it.toDomain() }
    suspend fun findNfcTagByUid(uid: String): NfcTagAnchor? = db().nfcTagDao().findByUid(uid)?.toDomain()
    suspend fun upsertNfcTag(tag: NfcTagAnchor) = db().nfcTagDao().upsert(tag.toEntity())
    suspend fun deleteNfcTag(id: String) = db().nfcTagDao().deleteById(id)

    suspend fun getActiveParkingPin(): ParkingPin? = db().parkingPinDao().getActivePin()?.toDomain()
    suspend fun saveActiveParkingPin(pin: ParkingPin) {
        db().parkingPinDao().deactivateAll()
        db().parkingPinDao().upsert(pin.copy(isActive = true).toEntity())
    }
    suspend fun clearParkingPin() = db().parkingPinDao().deactivateAll()

    suspend fun recordAuditEntry(entry: TriggerAuditEntry) = db().triggerAuditDao().insert(entry.toEntity())
    suspend fun clearAuditLogs() = db().triggerAuditDao().clearAll()

    suspend fun recordCompletion(record: TaskCompletionRecord) = db().taskCompletionDao().insert(record.toEntity())

    suspend fun getSettings(): GlobalAutomationSettings =
        db().appConfigDao().get()?.settings ?: GlobalAutomationSettings()

    suspend fun updateSettings(transform: (GlobalAutomationSettings) -> GlobalAutomationSettings) {
        val current = getSettings()
        db().appConfigDao().upsert(AppConfigEntity(id = 1, settings = transform(current)))
    }

    suspend fun loadDemoSeedData() {
        val now = System.currentTimeMillis()
        db().smartPlaceDao().upsertAll(SeedDataProvider.demoPlaces(now).map { it.toEntity() })
        db().carProfileDao().upsertAll(SeedDataProvider.demoCarProfiles(now).map { it.toEntity() })
        db().nfcTagDao().upsertAll(SeedDataProvider.demoNfcTags().map { it.toEntity() })
        db().parkingPinDao().deactivateAll()
        db().parkingPinDao().upsert(SeedDataProvider.demoParkingPin(now).toEntity())
        db().taskDao().upsertAll(SeedDataProvider.demoTasks(now).map { it.toEntity() })
        db().triggerAuditDao().insertAll(SeedDataProvider.demoAuditLogs(now).map { it.toEntity() })
        db().taskCompletionDao().insertAll(SeedDataProvider.demoCompletions(now).map { it.toEntity() })
        updateSettings { it.copy(demoSeedLoaded = true) }
    }

    suspend fun clearAllUserData() {
        db().taskDao().deleteAll()
        db().smartPlaceDao().deleteAll()
        db().carProfileDao().deleteAll()
        db().nfcTagDao().deleteAll()
        db().parkingPinDao().deactivateAll()
        db().triggerAuditDao().clearAll()
        updateSettings { it.copy(demoSeedLoaded = false) }
    }

    suspend fun exportBackupPayload(): VaultBackupPayload = VaultBackupPayload(
        tasks = getAllTasks(),
        places = getAllPlaces(),
        carProfiles = getAllCarProfiles(),
        nfcTags = getAllNfcTags(),
        settings = getSettings()
    )

    suspend fun importBackupPayload(payload: VaultBackupPayload) {
        db().smartPlaceDao().upsertAll(payload.places.map { it.toEntity() })
        db().carProfileDao().upsertAll(payload.carProfiles.map { it.toEntity() })
        db().nfcTagDao().upsertAll(payload.nfcTags.map { it.toEntity() })
        db().taskDao().upsertAll(payload.tasks.map { it.toEntity() })
        db().appConfigDao().upsert(AppConfigEntity(id = 1, settings = payload.settings))
    }
}
