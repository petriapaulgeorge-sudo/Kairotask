package com.kairotask.app.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY updatedAtEpochMs DESC")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TaskEntity?

    @Upsert
    suspend fun upsert(entity: TaskEntity)

    @Upsert
    suspend fun upsertAll(entities: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}

@Dao
interface SmartPlaceDao {
    @Query("SELECT * FROM smart_places ORDER BY name ASC")
    fun observeAll(): Flow<List<SmartPlaceEntity>>

    @Query("SELECT * FROM smart_places ORDER BY name ASC")
    suspend fun getAll(): List<SmartPlaceEntity>

    @Query("SELECT * FROM smart_places WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SmartPlaceEntity?

    @Query("SELECT COUNT(*) FROM smart_places")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(entity: SmartPlaceEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SmartPlaceEntity>)

    @Query("DELETE FROM smart_places WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM smart_places")
    suspend fun deleteAll()
}

@Dao
interface CarProfileDao {
    @Query("SELECT * FROM car_profiles ORDER BY name ASC")
    fun observeAll(): Flow<List<CarBluetoothProfileEntity>>

    @Query("SELECT * FROM car_profiles ORDER BY name ASC")
    suspend fun getAll(): List<CarBluetoothProfileEntity>

    @Upsert
    suspend fun upsert(entity: CarBluetoothProfileEntity)

    @Upsert
    suspend fun upsertAll(entities: List<CarBluetoothProfileEntity>)

    @Query("DELETE FROM car_profiles WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM car_profiles")
    suspend fun deleteAll()
}

@Dao
interface NfcTagDao {
    @Query("SELECT * FROM nfc_tags ORDER BY label ASC")
    fun observeAll(): Flow<List<NfcTagAnchorEntity>>

    @Query("SELECT * FROM nfc_tags ORDER BY label ASC")
    suspend fun getAll(): List<NfcTagAnchorEntity>

    @Query("SELECT * FROM nfc_tags WHERE LOWER(tagUid) = LOWER(:uid) LIMIT 1")
    suspend fun findByUid(uid: String): NfcTagAnchorEntity?

    @Upsert
    suspend fun upsert(entity: NfcTagAnchorEntity)

    @Upsert
    suspend fun upsertAll(entities: List<NfcTagAnchorEntity>)

    @Query("DELETE FROM nfc_tags WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM nfc_tags")
    suspend fun deleteAll()
}

@Dao
interface ParkingPinDao {
    @Query("SELECT * FROM parking_pins WHERE isActive = 1 ORDER BY parkedAtEpochMs DESC LIMIT 1")
    fun observeActivePin(): Flow<ParkingPinEntity?>

    @Query("SELECT * FROM parking_pins WHERE isActive = 1 ORDER BY parkedAtEpochMs DESC LIMIT 1")
    suspend fun getActivePin(): ParkingPinEntity?

    @Query("UPDATE parking_pins SET isActive = 0")
    suspend fun deactivateAll()

    @Upsert
    suspend fun upsert(entity: ParkingPinEntity)
}

@Dao
interface TriggerAuditDao {
    @Query("SELECT * FROM trigger_audit_logs ORDER BY timestampEpochMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<TriggerAuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TriggerAuditLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<TriggerAuditLogEntity>)

    @Query("DELETE FROM trigger_audit_logs")
    suspend fun clearAll()
}

@Dao
interface TaskCompletionDao {
    @Query("SELECT * FROM task_completions ORDER BY completedAtEpochMs DESC LIMIT 500")
    fun observeAll(): Flow<List<TaskCompletionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TaskCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<TaskCompletionEntity>)
}

@Dao
interface AppConfigDao {
    @Query("SELECT * FROM app_config WHERE id = 1 LIMIT 1")
    fun observe(): Flow<AppConfigEntity?>

    @Query("SELECT * FROM app_config WHERE id = 1 LIMIT 1")
    suspend fun get(): AppConfigEntity?

    @Upsert
    suspend fun upsert(entity: AppConfigEntity)
}

@Dao
interface BirthdayDao {
    @Query("SELECT * FROM birthdays ORDER BY birthMonth ASC, birthDay ASC, personName ASC")
    fun observeAll(): Flow<List<BirthdayEntity>>

    @Query("SELECT * FROM birthdays ORDER BY birthMonth ASC, birthDay ASC, personName ASC")
    suspend fun getAll(): List<BirthdayEntity>

    @Query("SELECT * FROM birthdays WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BirthdayEntity?

    @Query("SELECT * FROM birthdays WHERE contactLookupKey = :lookupKey LIMIT 1")
    suspend fun findByLookupKey(lookupKey: String): BirthdayEntity?

    @Upsert
    suspend fun upsert(entity: BirthdayEntity)

    @Upsert
    suspend fun upsertAll(entities: List<BirthdayEntity>)

    @Query("DELETE FROM birthdays WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM birthdays")
    suspend fun deleteAll()
}

@Dao
interface TriggerGroupDao {
    @Query("SELECT * FROM trigger_groups WHERE taskId = :taskId")
    suspend fun getForTask(taskId: String): List<TriggerGroupEntity>

    @Query("SELECT * FROM trigger_groups")
    suspend fun getAll(): List<TriggerGroupEntity>

    @Upsert
    suspend fun upsert(entity: TriggerGroupEntity)

    @Query("DELETE FROM trigger_groups WHERE taskId = :taskId")
    suspend fun deleteForTask(taskId: String)

    @Query("DELETE FROM trigger_groups")
    suspend fun deleteAll()
}
