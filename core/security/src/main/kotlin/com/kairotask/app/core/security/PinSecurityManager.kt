package com.kairotask.app.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

enum class VaultMode {
    PRIMARY,
    DECOY
}

enum class AutoLockTimeout(val label: String, val millis: Long) {
    IMMEDIATE("Immediate", 0L),
    SECONDS_30("30 seconds", 30_000L),
    MINUTE_1("1 minute", 60_000L),
    MINUTES_5("5 minutes", 300_000L)
}

sealed interface PinVerificationResult {
    data class Success(val vaultMode: VaultMode) : PinVerificationResult
    data class Invalid(val failedAttempts: Int, val remainingAttemptsBeforeLockout: Int) : PinVerificationResult
    data class LockedOut(val lockoutRemainingMs: Long, val failedAttempts: Int) : PinVerificationResult
}

sealed interface PinSetupResult {
    data object Success : PinSetupResult
    data class Error(val message: String) : PinSetupResult
}

data class SecurityUiState(
    val isAppLockEnabled: Boolean = false,
    val isLocked: Boolean = false,
    val isBiometricEnabled: Boolean = false,
    val hasDecoyPin: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.MINUTE_1,
    val activeVaultMode: VaultMode = VaultMode.PRIMARY,
    val failedAttempts: Int = 0,
    val lockoutUntilEpochMs: Long = 0L
)

/**
 * Abstraction over EncryptedSharedPreferences so PinSecurityManager can be thoroughly unit-tested on JVM.
 */
interface PinCredentialStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun getBoolean(key: String, default: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getInt(key: String, default: Int): Int
    fun putInt(key: String, value: Int)
    fun getLong(key: String, default: Long): Long
    fun putLong(key: String, value: Long)
}

@Singleton
class EncryptedPinCredentialStore @Inject constructor(
    private val secureMetaStore: SecureMetaStore
) : PinCredentialStore {
    override fun getString(key: String): String? = secureMetaStore.prefs.getString(key, null)
    override fun putString(key: String, value: String?) {
        val ed = secureMetaStore.prefs.edit()
        if (value == null) ed.remove(key) else ed.putString(key, value)
        ed.apply()
    }
    override fun getBoolean(key: String, default: Boolean): Boolean = secureMetaStore.prefs.getBoolean(key, default)
    override fun putBoolean(key: String, value: Boolean) {
        secureMetaStore.prefs.edit().putBoolean(key, value).apply()
    }
    override fun getInt(key: String, default: Int): Int = secureMetaStore.prefs.getInt(key, default)
    override fun putInt(key: String, value: Int) {
        secureMetaStore.prefs.edit().putInt(key, value).apply()
    }
    override fun getLong(key: String, default: Long): Long = secureMetaStore.prefs.getLong(key, default)
    override fun putLong(key: String, value: Long) {
        secureMetaStore.prefs.edit().putLong(key, value).apply()
    }
}

/**
 * Opt-in App PIN, Decoy PIN (Duress Mode), PBKDF2-HMAC-SHA256 hashing (120,000 iterations + 16-byte salt),
 * constant-time verification via MessageDigest.isEqual, and progressive brute-force lockout after 5 failures.
 */
@Singleton
class PinSecurityManager(
    private val store: PinCredentialStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    @Inject
    constructor(store: PinCredentialStore) : this(store, { System.currentTimeMillis() })

    private val secureRandom = SecureRandom()

    private val _state = MutableStateFlow(loadStateFromStore())
    val state: StateFlow<SecurityUiState> = _state.asStateFlow()

    fun isAppLockEnabled(): Boolean = _state.value.isAppLockEnabled

    private fun loadStateFromStore(): SecurityUiState {
        val enabled = store.getBoolean(KEY_APP_LOCK_ENABLED, false)
        val timeoutName = store.getString(KEY_AUTO_LOCK_TIMEOUT)
        val timeout = AutoLockTimeout.entries.firstOrNull { it.name == timeoutName }
            ?: AutoLockTimeout.MINUTE_1
        return SecurityUiState(
            isAppLockEnabled = enabled,
            // Lock on cold launch ONLY if user opted in to App Lock
            isLocked = enabled,
            isBiometricEnabled = store.getBoolean(KEY_BIOMETRIC_ENABLED, false),
            hasDecoyPin = store.getString(KEY_DECOY_HASH) != null,
            autoLockTimeout = timeout,
            activeVaultMode = VaultMode.PRIMARY,
            failedAttempts = store.getInt(KEY_FAILED_ATTEMPTS, 0),
            lockoutUntilEpochMs = store.getLong(KEY_LOCKOUT_UNTIL, 0L)
        )
    }

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }

    /**
     * Enables App Lock for the first time (or updates primary PIN).
     * Automatically enables Biometrics if [biometricHardwareEnrolled] is true.
     */
    fun setPrimaryPin(pin: String, biometricHardwareEnrolled: Boolean): PinSetupResult {
        if (!isValidPinFormat(pin)) {
            return PinSetupResult.Error("PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits.")
        }
        // Prevent primary PIN from colliding with an existing Decoy PIN
        if (matchesStoredHash(pin, KEY_DECOY_HASH, KEY_DECOY_SALT)) {
            return PinSetupResult.Error("Primary PIN cannot match your Decoy PIN.")
        }

        val salt = generateSalt()
        val hash = pbkdf2(pin, salt)
        store.putString(KEY_PRIMARY_SALT, encode(salt))
        store.putString(KEY_PRIMARY_HASH, encode(hash))
        store.putBoolean(KEY_APP_LOCK_ENABLED, true)
        store.putBoolean(KEY_BIOMETRIC_ENABLED, biometricHardwareEnrolled)
        store.putInt(KEY_FAILED_ATTEMPTS, 0)
        store.putLong(KEY_LOCKOUT_UNTIL, 0L)

        _state.value = _state.value.copy(
            isAppLockEnabled = true,
            isLocked = false,
            isBiometricEnabled = biometricHardwareEnrolled,
            failedAttempts = 0,
            lockoutUntilEpochMs = 0L
        )
        return PinSetupResult.Success
    }

    fun setDecoyPin(decoyPin: String): PinSetupResult {
        if (!_state.value.isAppLockEnabled) {
            return PinSetupResult.Error("Enable App Lock with a Primary PIN before configuring a Decoy PIN.")
        }
        if (!isValidPinFormat(decoyPin)) {
            return PinSetupResult.Error("Decoy PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits.")
        }
        if (matchesStoredHash(decoyPin, KEY_PRIMARY_HASH, KEY_PRIMARY_SALT)) {
            return PinSetupResult.Error("Decoy PIN must be different from your Primary PIN.")
        }

        val salt = generateSalt()
        val hash = pbkdf2(decoyPin, salt)
        store.putString(KEY_DECOY_SALT, encode(salt))
        store.putString(KEY_DECOY_HASH, encode(hash))
        _state.value = _state.value.copy(hasDecoyPin = true)
        return PinSetupResult.Success
    }

    fun clearDecoyPin() {
        store.putString(KEY_DECOY_SALT, null)
        store.putString(KEY_DECOY_HASH, null)
        _state.value = _state.value.copy(hasDecoyPin = false)
    }

    fun setBiometricEnabled(enabled: Boolean) {
        if (!_state.value.isAppLockEnabled && enabled) return
        store.putBoolean(KEY_BIOMETRIC_ENABLED, enabled)
        _state.value = _state.value.copy(isBiometricEnabled = enabled)
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        store.putString(KEY_AUTO_LOCK_TIMEOUT, timeout.name)
        _state.value = _state.value.copy(autoLockTimeout = timeout)
    }

    fun lockNow() {
        if (_state.value.isAppLockEnabled) {
            _state.value = _state.value.copy(isLocked = true)
        }
    }

    fun unlockWithBiometric() {
        store.putInt(KEY_FAILED_ATTEMPTS, 0)
        store.putLong(KEY_LOCKOUT_UNTIL, 0L)
        _state.value = _state.value.copy(
            isLocked = false,
            activeVaultMode = VaultMode.PRIMARY,
            failedAttempts = 0,
            lockoutUntilEpochMs = 0L
        )
    }

    /**
     * Verifies entered PIN in constant time.
     * Supports Primary PIN -> VaultMode.PRIMARY and Decoy PIN -> VaultMode.DECOY.
     * Enforces progressive brute-force lockout starting on the 5th failed attempt.
     */
    fun verifyPin(pin: String, unlockAppOnSuccess: Boolean = true): PinVerificationResult {
        val now = clock()
        val lockoutUntil = store.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val currentFailures = store.getInt(KEY_FAILED_ATTEMPTS, 0)
        if (now < lockoutUntil) {
            return PinVerificationResult.LockedOut(
                lockoutRemainingMs = lockoutUntil - now,
                failedAttempts = currentFailures
            )
        }

        val primaryMatched = matchesStoredHash(pin, KEY_PRIMARY_HASH, KEY_PRIMARY_SALT)
        val decoyMatched = !primaryMatched && matchesStoredHash(pin, KEY_DECOY_HASH, KEY_DECOY_SALT)

        if (primaryMatched || decoyMatched) {
            val mode = if (decoyMatched) VaultMode.DECOY else VaultMode.PRIMARY
            store.putInt(KEY_FAILED_ATTEMPTS, 0)
            store.putLong(KEY_LOCKOUT_UNTIL, 0L)
            _state.value = _state.value.copy(
                isLocked = if (unlockAppOnSuccess) false else _state.value.isLocked,
                activeVaultMode = mode,
                failedAttempts = 0,
                lockoutUntilEpochMs = 0L
            )
            return PinVerificationResult.Success(mode)
        }

        val updatedFailures = currentFailures + 1
        store.putInt(KEY_FAILED_ATTEMPTS, updatedFailures)
        val lockoutDurationMs = computeLockoutDurationMs(updatedFailures)
        return if (lockoutDurationMs > 0L) {
            val until = now + lockoutDurationMs
            store.putLong(KEY_LOCKOUT_UNTIL, until)
            _state.value = _state.value.copy(
                failedAttempts = updatedFailures,
                lockoutUntilEpochMs = until
            )
            PinVerificationResult.LockedOut(
                lockoutRemainingMs = lockoutDurationMs,
                failedAttempts = updatedFailures
            )
        } else {
            _state.value = _state.value.copy(
                failedAttempts = updatedFailures,
                lockoutUntilEpochMs = 0L
            )
            PinVerificationResult.Invalid(
                failedAttempts = updatedFailures,
                remainingAttemptsBeforeLockout = (LOCKOUT_THRESHOLD_ATTEMPTS - updatedFailures).coerceAtLeast(0)
            )
        }
    }

    /**
     * Disabling App Lock requires verifying the Primary PIN so an unauthorized person
     * cannot turn off protection on an unattended unlocked device.
     */
    fun disableAppLockWithPin(currentPin: String): PinVerificationResult {
        val result = verifyPin(currentPin, unlockAppOnSuccess = true)
        if (result is PinVerificationResult.Success && result.vaultMode == VaultMode.PRIMARY) {
            clearAppLockInternal()
            return result
        }
        if (result is PinVerificationResult.Success && result.vaultMode == VaultMode.DECOY) {
            return PinVerificationResult.Invalid(
                failedAttempts = _state.value.failedAttempts,
                remainingAttemptsBeforeLockout = LOCKOUT_THRESHOLD_ATTEMPTS
            )
        }
        return result
    }

    /**
     * Called strictly after BiometricAuthManager reports BIOMETRIC_STRONG confirmation.
     */
    fun disableAppLockAfterBiometricConfirmation() {
        clearAppLockInternal()
    }

    private fun clearAppLockInternal() {
        store.putBoolean(KEY_APP_LOCK_ENABLED, false)
        store.putBoolean(KEY_BIOMETRIC_ENABLED, false)
        store.putString(KEY_PRIMARY_HASH, null)
        store.putString(KEY_PRIMARY_SALT, null)
        store.putString(KEY_DECOY_HASH, null)
        store.putString(KEY_DECOY_SALT, null)
        store.putInt(KEY_FAILED_ATTEMPTS, 0)
        store.putLong(KEY_LOCKOUT_UNTIL, 0L)
        _state.value = _state.value.copy(
            isAppLockEnabled = false,
            isLocked = false,
            isBiometricEnabled = false,
            hasDecoyPin = false,
            activeVaultMode = VaultMode.PRIMARY,
            failedAttempts = 0,
            lockoutUntilEpochMs = 0L
        )
    }

    private fun matchesStoredHash(candidatePin: String, hashKey: String, saltKey: String): Boolean {
        val storedHashB64 = store.getString(hashKey) ?: return false
        val storedSaltB64 = store.getString(saltKey) ?: return false
        val expectedHash = decode(storedHashB64)
        val salt = decode(storedSaltB64)
        val computedHash = pbkdf2(candidatePin, salt)
        return MessageDigest.isEqual(computedHash, expectedHash)
    }

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, HASH_BIT_LENGTH)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun decode(encoded: String): ByteArray = Base64.getDecoder().decode(encoded)

    companion object {
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 6
        const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val PBKDF2_ITERATIONS = 120_000
        const val SALT_BYTES = 16
        const val HASH_BIT_LENGTH = 256
        const val LOCKOUT_THRESHOLD_ATTEMPTS = 5

        fun computeLockoutDurationMs(failedAttempts: Int): Long = when {
            failedAttempts < LOCKOUT_THRESHOLD_ATTEMPTS -> 0L
            failedAttempts == 5 -> 30_000L       // 30 seconds
            failedAttempts == 6 -> 60_000L       // 1 minute
            failedAttempts == 7 -> 300_000L      // 5 minutes
            failedAttempts == 8 -> 900_000L      // 15 minutes
            else -> 1_800_000L                   // 30 minutes
        }

        private const val KEY_APP_LOCK_ENABLED = "pin_app_lock_enabled"
        private const val KEY_BIOMETRIC_ENABLED = "pin_biometric_enabled"
        private const val KEY_AUTO_LOCK_TIMEOUT = "pin_auto_lock_timeout"
        private const val KEY_PRIMARY_HASH = "pin_primary_hash_v1"
        private const val KEY_PRIMARY_SALT = "pin_primary_salt_v1"
        private const val KEY_DECOY_HASH = "pin_decoy_hash_v1"
        private const val KEY_DECOY_SALT = "pin_decoy_salt_v1"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "pin_lockout_until"
    }
}
