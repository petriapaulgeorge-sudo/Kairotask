package com.kairotask.app.core.security

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.*
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.AEADBadTagException

class BackupCryptoTest {

    @Test
    fun `encrypts and decrypts full kairotask vault archive and rejects wrong password`() {
        val payload = VaultBackupPayload(
            tasks = listOf(Task(title = "Renew passport", isPrivate = true)),
            places = listOf(SmartPlace(name = "Home", latitude = 37.77, longitude = -122.41)),
            carProfiles = emptyList(),
            nfcTags = emptyList(),
            settings = GlobalAutomationSettings(onboardingCompleted = true)
        )

        val encrypted = BackupCrypto.encryptBackup(payload, "vault-secret-2026")
        val decrypted = BackupCrypto.decryptBackup(encrypted, "vault-secret-2026")

        assertThat(decrypted.tasks).hasSize(1)
        assertThat(decrypted.tasks.first().title).isEqualTo("Renew passport")
        assertThat(decrypted.places.first().name).isEqualTo("Home")

        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decryptBackup(encrypted, "wrong-password")
        }
    }

    @Test
    fun `encrypts and decrypts P2P QR ktask snippet`() {
        val snippet = SharedTaskSnippet(
            title = "Pick up birthday cake",
            checklistItems = listOf("Candles", "Matches"),
            placeName = "Artisan Bakery",
            placeLatitude = 37.781,
            placeLongitude = -122.412,
            placeRadiusMeters = 90f
        )

        val qrPayload = BackupCrypto.encryptSnippetForQr(snippet, "family-pin")
        assertThat(qrPayload).startsWith(BackupCrypto.QR_PREFIX)

        val decoded = BackupCrypto.decryptSnippetFromQr(qrPayload, "family-pin")
        assertThat(decoded.title).isEqualTo("Pick up birthday cake")
        assertThat(decoded.placeName).isEqualTo("Artisan Bakery")
        assertThat(decoded.checklistItems).containsExactly("Candles", "Matches")
    }
}
