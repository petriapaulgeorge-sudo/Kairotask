package com.kairotask.app.wear

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.kairotask.app.R
import com.kairotask.app.core.model.SupportedLanguage
import kotlinx.coroutines.launch

/**
 * Lightweight on-watch Speech Capture Activity launched from [KairotaskMicTileService]
 * or the main Watch UI. Captures voice via [RecognizerIntent.ACTION_RECOGNIZE_SPEECH]
 * configured with the phone's active language tag, and transmits the spoken task over
 * Bluetooth to the phone's `HybridVoiceTaskProcessor` (`/task/voice_create`).
 */
class WearVoiceInputActivity : ComponentActivity() {

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = if (result.resultCode == Activity.RESULT_OK) {
            result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
        } else {
            ""
        }

        if (spoken.isNotBlank()) {
            lifecycleScope.launch {
                val sent = WearSyncRepository.sendVoiceTranscript(applicationContext, spoken)
                Toast.makeText(
                    applicationContext,
                    if (sent) "Sent to Kairotask" else "Queued — phone disconnected",
                    Toast.LENGTH_SHORT
                ).show()
                finish()
            }
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearSyncRepository.loadCached(applicationContext)
        val activeLang = SupportedLanguage.fromTagOrNull(
            WearSyncRepository.snapshot.value.languageTag
        ) ?: SupportedLanguage.ENGLISH
        val localizedCtx = applicationContext.localizedForWear(activeLang.tag)

        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLang.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLang.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, localizedCtx.getString(R.string.wear_tap_to_speak))
        }
        runCatching {
            speechLauncher.launch(speechIntent)
        }.onFailure {
            Toast.makeText(this, "Speech input unavailable on watch", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
