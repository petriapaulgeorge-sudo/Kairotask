package com.kairotask.app.nfc

import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import com.kairotask.app.engine.ContextRuntimeCoordinator
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads and writes NDEF NFC stickers (`application/vnd.kairotask.tag`) so tapping a physical tag
 * (car dashboard, washing machine, front door, medicine cabinet) triggers or completes linked tasks.
 */
@Singleton
class NfcAnchorManager @Inject constructor(
    private val runtimeCoordinator: ContextRuntimeCoordinator
) {
    fun isNfcIntent(intent: Intent): Boolean {
        return intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED ||
            intent.action == NfcAdapter.ACTION_TAG_DISCOVERED ||
            intent.action == NfcAdapter.ACTION_TECH_DISCOVERED
    }

    suspend fun handleNfcIntent(intent: Intent): String? {
        val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
        val uidHex = tag?.id?.joinToString(":") { "%02X".format(it) } ?: return null
        runtimeCoordinator.onNfcTagTapped(uidHex)
        return uidHex
    }

    fun writeKairotaskNdefTag(tag: Tag, anchorLabel: String): Result<Unit> = runCatching {
        val mimeRecord = NdefRecord.createMime(
            KAIROTASK_NFC_MIME,
            anchorLabel.toByteArray(Charsets.UTF_8)
        )
        val message = NdefMessage(arrayOf(mimeRecord))
        val ndef = Ndef.get(tag) ?: error("Tag does not support NDEF writing")
        ndef.connect()
        try {
            require(ndef.isWritable) { "NFC tag is read-only" }
            require(ndef.maxSize >= message.toByteArray().size) { "NFC tag capacity too small" }
            ndef.writeNdefMessage(message)
        } finally {
            ndef.close()
        }
    }

    companion object {
        const val KAIROTASK_NFC_MIME = "application/vnd.kairotask.tag"
    }
}
