package com.kairotask.app.core.sync

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.Birthday
import com.kairotask.app.core.model.GlobalAutomationSettings
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.security.VaultBackupPayload
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64
import javax.crypto.AEADBadTagException

class DriveEncryptedSyncManagerTest {

    private fun sampleBundle(): DriveEncryptedVaultBundle {
        val manifest = DriveSyncManifest(
            deviceId = "kt_dev_pixel9",
            schemaVersion = 3,
            updatedAtMillis = 1_764_260_000_000L,
            vaultFileCount = 1
        )
        val payload = VaultBackupPayload(
            exportedAtEpochMs = 1_764_260_000_000L,
            schemaVersion = 3,
            tasks = listOf(
                Task(
                    id = "t_1",
                    title = "Pick up dry cleaning",
                    emoji = "🧺",
                    isPrivate = true
                )
            ),
            places = emptyList(),
            carProfiles = emptyList(),
            nfcTags = emptyList(),
            birthdays = listOf(
                Birthday(
                    id = "b_1",
                    personName = "Elena Vance",
                    birthMonth = 11,
                    birthDay = 27,
                    birthYear = 1996
                )
            ),
            settings = GlobalAutomationSettings()
        )
        return DriveEncryptedVaultBundle(
            manifest = manifest,
            payload = payload,
            sqlCipherDbSnapshotBase64 = Base64.getEncoder().encodeToString("SQLCIPHER_BYTES".toByteArray()),
            encryptedVaultFilesBase64 = mapOf(
                "voice_1.m4a.enc" to Base64.getEncoder().encodeToString("ENC_AUDIO_BYTES".toByteArray())
            )
        )
    }

    @Test
    fun encryptAndDecryptBundle_roundTripWithPbkdf2AndAes256Gcm() {
        val bundle = sampleBundle()
        val passphrase = "ZeroKnowledgePassphrase!2026"

        assertThat(DriveSyncCrypto.PBKDF2_ITERATIONS).isEqualTo(150_000)

        val blob1 = DriveSyncCrypto.encryptBundle(bundle, passphrase)
        val blob2 = DriveSyncCrypto.encryptBundle(bundle, passphrase)

        // Header magic is "KTSV" and fresh random salt/IV guarantees distinct ciphertexts
        assertThat(String(blob1.copyOfRange(0, 4), Charsets.US_ASCII)).isEqualTo("KTSV")
        assertThat(blob1).isNotEqualTo(blob2)

        val decrypted = DriveSyncCrypto.decryptBundle(blob1, passphrase)
        assertThat(decrypted.manifest).isEqualTo(bundle.manifest)
        assertThat(decrypted.payload.tasks).hasSize(1)
        assertThat(decrypted.payload.tasks.first().title).isEqualTo("Pick up dry cleaning")
        assertThat(decrypted.payload.birthdays).hasSize(1)
        assertThat(decrypted.payload.birthdays.first().personName).isEqualTo("Elena Vance")
        assertThat(decrypted.sqlCipherDbSnapshotBase64).isEqualTo(bundle.sqlCipherDbSnapshotBase64)
        assertThat(decrypted.encryptedVaultFilesBase64).containsKey("voice_1.m4a.enc")
    }

    @Test
    fun decryptBundle_withWrongPassphraseOrTamperedCiphertext_failsGcmAuthentication() {
        val bundle = sampleBundle()
        val blob = DriveSyncCrypto.encryptBundle(bundle, "CorrectSyncSecret#99")

        assertThrows(AEADBadTagException::class.java) {
            DriveSyncCrypto.decryptBundle(blob, "WrongSyncSecret#00")
        }

        val tampered = blob.copyOf().apply {
            this[lastIndex] = (this[lastIndex].toInt() xor 0xFF).toByte()
        }
        assertThrows(AEADBadTagException::class.java) {
            DriveSyncCrypto.decryptBundle(tampered, "CorrectSyncSecret#99")
        }
    }

    @Test
    fun encryptBundle_rejectsShortPassphrase() {
        assertThrows(IllegalArgumentException::class.java) {
            DriveSyncCrypto.encryptBundle(sampleBundle(), "short")
        }
    }

    @Test
    fun evaluateConflict_detectsNewerRemoteSnapshotFromAnotherDevice() {
        val remoteNewer = DriveSyncManifest(
            deviceId = "kt_dev_tablet",
            schemaVersion = 3,
            updatedAtMillis = 2_000_000L
        )

        // Another device uploaded a newer snapshot -> MUST prompt user before overwriting
        assertThat(
            DriveSyncCrypto.evaluateConflict(
                remoteManifest = remoteNewer,
                localDeviceId = "kt_dev_phone",
                localUpdatedAtMillis = 1_500_000L,
                lastSyncedAtMillis = 1_000_000L
            )
        ).isEqualTo(SyncConflictDecision.PROMPT_REMOTE_NEWER)

        // Local device has newer mutations than remote -> safe to upload
        assertThat(
            DriveSyncCrypto.evaluateConflict(
                remoteManifest = remoteNewer.copy(updatedAtMillis = 1_200_000L),
                localDeviceId = "kt_dev_phone",
                localUpdatedAtMillis = 1_800_000L,
                lastSyncedAtMillis = 1_000_000L
            )
        ).isEqualTo(SyncConflictDecision.UPLOAD_LOCAL)

        // Same device & matching timestamp -> already up to date
        assertThat(
            DriveSyncCrypto.evaluateConflict(
                remoteManifest = remoteNewer.copy(deviceId = "kt_dev_phone", updatedAtMillis = 1_800_000L),
                localDeviceId = "kt_dev_phone",
                localUpdatedAtMillis = 1_800_000L,
                lastSyncedAtMillis = 1_800_000L
            )
        ).isEqualTo(SyncConflictDecision.UP_TO_DATE)

        // No remote snapshot exists yet -> upload local
        assertThat(
            DriveSyncCrypto.evaluateConflict(
                remoteManifest = null,
                localDeviceId = "kt_dev_phone",
                localUpdatedAtMillis = 1_800_000L,
                lastSyncedAtMillis = null
            )
        ).isEqualTo(SyncConflictDecision.UPLOAD_LOCAL)
    }
}
