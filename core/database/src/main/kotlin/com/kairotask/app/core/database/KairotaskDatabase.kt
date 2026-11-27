package com.kairotask.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kairotask.app.core.model.GlobalAutomationSettings
import com.kairotask.app.core.security.PinSecurityManager
import com.kairotask.app.core.security.SecureMetaStore
import com.kairotask.app.core.security.VaultMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Inject
import javax.inject.Singleton

@Database(
    entities = [
        TaskEntity::class,
        SmartPlaceEntity::class,
        CarBluetoothProfileEntity::class,
        NfcTagAnchorEntity::class,
        ParkingPinEntity::class,
        TriggerAuditLogEntity::class,
        TaskCompletionEntity::class,
        AppConfigEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(KairotaskTypeConverters::class)
abstract class KairotaskDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun smartPlaceDao(): SmartPlaceDao
    abstract fun carProfileDao(): CarProfileDao
    abstract fun nfcTagDao(): NfcTagDao
    abstract fun parkingPinDao(): ParkingPinDao
    abstract fun triggerAuditDao(): TriggerAuditDao
    abstract fun taskCompletionDao(): TaskCompletionDao
    abstract fun appConfigDao(): AppConfigDao

    companion object {
        /**
         * Clean non-destructive SQLCipher migration adding live multilingual emoji metadata
         * to existing encrypted tasks tables.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN emoji TEXT NOT NULL DEFAULT '📌'")
                db.execSQL("ALTER TABLE tasks ADD COLUMN isEmojiUserLocked INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}

/**
 * Manages SQLCipher AES-256 encrypted Room instances for both:
 * - Primary Vault (`kairotask_vault.db`)
 * - Decoy Duress Vault (`decoy_vault.db`)
 *
 * Passphrases are 256-bit random keys wrapped via Android Keystore (`kairotask_sqlcipher_passphrase_key`)
 * inside `EncryptedSharedPreferences` (`kt_secure_meta`).
 */
@Singleton
class DatabaseSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val secureMetaStore: SecureMetaStore,
    private val pinSecurityManager: PinSecurityManager
) {
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var sqlCipherLoaded = false

    private val lock = Any()
    private var primaryDb: KairotaskDatabase? = null
    private var decoyDb: KairotaskDatabase? = null

    val activeVaultMode: StateFlow<VaultMode> = pinSecurityManager.state
        .map { it.activeVaultMode }
        .distinctUntilChanged()
        .stateIn(initScope, SharingStarted.Eagerly, VaultMode.PRIMARY)

    val activeDatabaseFlow: Flow<KairotaskDatabase> = activeVaultMode.map { mode ->
        getDatabase(mode)
    }

    fun getActiveDatabase(): KairotaskDatabase = getDatabase(pinSecurityManager.state.value.activeVaultMode)

    fun getDatabase(mode: VaultMode): KairotaskDatabase {
        ensureSqlCipherLoaded()
        return synchronized(lock) {
            when (mode) {
                VaultMode.PRIMARY -> primaryDb ?: buildEncryptedDb(PRIMARY_DB_NAME, VaultMode.PRIMARY).also {
                    primaryDb = it
                }
                VaultMode.DECOY -> decoyDb ?: buildEncryptedDb(DECOY_DB_NAME, VaultMode.DECOY).also { db ->
                    decoyDb = db
                    initScope.launch { ensureDecoySeeded(db) }
                }
            }
        }
    }

    private fun ensureSqlCipherLoaded() {
        if (!sqlCipherLoaded) {
            synchronized(lock) {
                if (!sqlCipherLoaded) {
                    System.loadLibrary("sqlcipher")
                    sqlCipherLoaded = true
                }
            }
        }
    }

    private fun buildEncryptedDb(dbName: String, mode: VaultMode): KairotaskDatabase {
        val passphrase = secureMetaStore.getOrCreateDatabasePassphrase(mode)
        val factory = SupportOpenHelperFactory(passphrase)
        return Room.databaseBuilder(context, KairotaskDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .addMigrations(KairotaskDatabase.MIGRATION_1_2)
            .build()
    }

    private suspend fun ensureDecoySeeded(db: KairotaskDatabase) {
        if (db.taskDao().getAll().isEmpty()) {
            db.taskDao().upsertAll(SeedDataProvider.decoyTasks().map { it.toEntity() })
            db.smartPlaceDao().upsertAll(SeedDataProvider.decoyPlaces().map { it.toEntity() })
            db.appConfigDao().upsert(
                AppConfigEntity(
                    id = 1,
                    settings = GlobalAutomationSettings(onboardingCompleted = true)
                )
            )
        }
    }

    companion object {
        const val PRIMARY_DB_NAME = "kairotask_vault.db"
        const val DECOY_DB_NAME = "decoy_vault.db"
    }
}
