package com.kairotask.app.core.security

import com.google.common.truth.Truth.assertThat
import org.junit.Test

private class InMemoryPinCredentialStore : PinCredentialStore {
    private val map = mutableMapOf<String, Any>()
    override fun getString(key: String): String? = map[key] as? String
    override fun putString(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
    override fun getBoolean(key: String, default: Boolean): Boolean = (map[key] as? Boolean) ?: default
    override fun putBoolean(key: String, value: Boolean) { map[key] = value }
    override fun getInt(key: String, default: Int): Int = (map[key] as? Int) ?: default
    override fun putInt(key: String, value: Int) { map[key] = value }
    override fun getLong(key: String, default: Long): Long = (map[key] as? Long) ?: default
    override fun putLong(key: String, value: Long) { map[key] = value }
}

class PinSecurityManagerTest {

    @Test
    fun `fresh install has app lock disabled by default for zero onboarding friction`() {
        val manager = PinSecurityManager(InMemoryPinCredentialStore())
        assertThat(manager.state.value.isAppLockEnabled).isFalse()
        assertThat(manager.state.value.isLocked).isFalse()
        assertThat(manager.state.value.activeVaultMode).isEqualTo(VaultMode.PRIMARY)
    }

    @Test
    fun `pbkdf2 verification succeeds for primary PIN and routes decoy PIN to DECOY vault mode`() {
        val store = InMemoryPinCredentialStore()
        val manager = PinSecurityManager(store)

        assertThat(manager.setPrimaryPin("2580", biometricHardwareEnrolled = true)).isEqualTo(PinSetupResult.Success)
        assertThat(manager.state.value.isAppLockEnabled).isTrue()
        assertThat(manager.state.value.isBiometricEnabled).isTrue()

        // Decoy PIN cannot equal Primary PIN
        val samePinResult = manager.setDecoyPin("2580")
        assertThat(samePinResult).isInstanceOf(PinSetupResult.Error::class.java)

        // Configure distinct Decoy PIN
        assertThat(manager.setDecoyPin("9911")).isEqualTo(PinSetupResult.Success)
        assertThat(manager.state.value.hasDecoyPin).isTrue()

        // Lock and verify Decoy PIN -> switches activeVaultMode to DECOY
        manager.lockNow()
        assertThat(manager.state.value.isLocked).isTrue()

        val decoyResult = manager.verifyPin("9911")
        assertThat(decoyResult).isEqualTo(PinVerificationResult.Success(VaultMode.DECOY))
        assertThat(manager.state.value.isLocked).isFalse()
        assertThat(manager.state.value.activeVaultMode).isEqualTo(VaultMode.DECOY)

        // Primary PIN switches back to PRIMARY vault
        manager.lockNow()
        val primaryResult = manager.verifyPin("2580")
        assertThat(primaryResult).isEqualTo(PinVerificationResult.Success(VaultMode.PRIMARY))
        assertThat(manager.state.value.activeVaultMode).isEqualTo(VaultMode.PRIMARY)
    }

    @Test
    fun `progressive brute-force lockout triggers on 5th failed attempt and expires after cooldown`() {
        var fakeNow = 1_000_000L
        val manager = PinSecurityManager(InMemoryPinCredentialStore(), clock = { fakeNow })
        manager.setPrimaryPin("13579", biometricHardwareEnrolled = false)
        manager.lockNow()

        // Attempts 1..4 fail without lockout
        for (attempt in 1..4) {
            val res = manager.verifyPin("00000")
            assertThat(res).isInstanceOf(PinVerificationResult.Invalid::class.java)
            assertThat((res as PinVerificationResult.Invalid).failedAttempts).isEqualTo(attempt)
        }

        // 5th attempt triggers 30s lockout
        val fifth = manager.verifyPin("00000")
        assertThat(fifth).isInstanceOf(PinVerificationResult.LockedOut::class.java)
        assertThat((fifth as PinVerificationResult.LockedOut).lockoutRemainingMs).isEqualTo(30_000L)

        // Even correct PIN is rejected while locked out
        fakeNow += 10_000L
        val duringLockout = manager.verifyPin("13579")
        assertThat(duringLockout).isInstanceOf(PinVerificationResult.LockedOut::class.java)

        // Advance past 30s lockout -> correct PIN now succeeds and resets counter
        fakeNow += 25_000L
        val afterLockout = manager.verifyPin("13579")
        assertThat(afterLockout).isEqualTo(PinVerificationResult.Success(VaultMode.PRIMARY))
        assertThat(manager.state.value.failedAttempts).isEqualTo(0)
    }

    @Test
    fun `disabling app lock requires verifying primary PIN and rejects decoy PIN`() {
        val manager = PinSecurityManager(InMemoryPinCredentialStore())
        manager.setPrimaryPin("4422", biometricHardwareEnrolled = false)
        manager.setDecoyPin("7788")

        // Wrong PIN fails
        assertThat(manager.disableAppLockWithPin("0000")).isInstanceOf(PinVerificationResult.Invalid::class.java)
        assertThat(manager.state.value.isAppLockEnabled).isTrue()

        // Decoy PIN must NOT disable protection
        assertThat(manager.disableAppLockWithPin("7788")).isInstanceOf(PinVerificationResult.Invalid::class.java)
        assertThat(manager.state.value.isAppLockEnabled).isTrue()

        // Primary PIN disables App Lock cleanly
        assertThat(manager.disableAppLockWithPin("4422")).isEqualTo(PinVerificationResult.Success(VaultMode.PRIMARY))
        assertThat(manager.state.value.isAppLockEnabled).isFalse()
    }
}
