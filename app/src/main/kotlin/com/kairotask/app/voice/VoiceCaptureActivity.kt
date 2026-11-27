package com.kairotask.app.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.HybridVoiceTaskProcessor
import com.kairotask.app.core.model.AttachmentType
import com.kairotask.app.core.model.VaultAttachment
import com.kairotask.app.core.security.AppLockLifecycleObserver
import com.kairotask.app.core.security.VaultEncryptionManager
import com.kairotask.app.core.ui.theme.KairotaskColors
import com.kairotask.app.core.ui.theme.KairotaskTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

private data class VoiceOverlayState(
    val isListening: Boolean = false,
    val isSaving: Boolean = false,
    val permissionMissing: Boolean = false,
    val liveTranscript: String = "",
    val amplitudeBars: List<Float> = List(20) { 0.15f },
    val statusHint: String = "Listening... speak naturally (auto-stops after 2.5s silence)"
)

/**
 * Lightweight transparent bottom-sheet Activity launched from:
 * - 1x1 Quick-Voice Microphone Glance Widget
 * - Quick Settings Tile (`KairotaskVoiceTileService`)
 * - Main FAB / Dashboard Mic Button
 *
 * Dual pipeline:
 * 1) Android SpeechRecognizer with `EXTRA_PREFER_OFFLINE = true` for live partial transcripts
 * 2) Compressed AAC `.m4a` recording encrypted straight into `VaultEncryptionManager` (`filesDir/vault`)
 *
 * Safe when App Lock is enabled: calls `suppressNextBackgroundLock()` and never displays existing private tasks.
 */
@AndroidEntryPoint
class VoiceCaptureActivity : androidx.appcompat.app.AppCompatActivity() {

    @Inject lateinit var repository: KairotaskRepository
    @Inject lateinit var vaultEncryptionManager: VaultEncryptionManager
    @Inject lateinit var appLockLifecycleObserver: AppLockLifecycleObserver
    @Inject lateinit var languageManager: com.kairotask.app.core.security.LanguageManager

    private val uiState = MutableStateFlow(VoiceOverlayState())
    private var speechRecognizer: SpeechRecognizer? = null
    private var mediaRecorder: MediaRecorder? = null
    private var stagingAudioFile: File? = null
    private var silenceAutoStopJob: Job? = null
    private var waveformSamplerJob: Job? = null
    private var finalized = false

    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            uiState.value = uiState.value.copy(permissionMissing = false)
            startDualVoicePipeline()
        } else {
            uiState.value = uiState.value.copy(
                permissionMissing = true,
                statusHint = "Microphone permission is required for instant voice capture."
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appLockLifecycleObserver.suppressNextBackgroundLock()

        setContent {
            val state by uiState.collectAsState()
            KairotaskTheme(darkTheme = true) {
                VoiceBottomSheetOverlay(
                    state = state,
                    onDone = { finishAndSaveVoiceTask() },
                    onCancel = { cancelAndClose() },
                    onRequestPermission = { audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startDualVoicePipeline()
        } else {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startDualVoicePipeline() {
        if (finalized) return
        uiState.value = uiState.value.copy(
            isListening = true,
            statusHint = "Listening... (offline speech + encrypted AAC recording)"
        )
        startEncryptedAacRecorder()
        startOfflineSpeechRecognizer()
        armSilenceAutoStop()
        startWaveformTicker()
    }

    private fun startEncryptedAacRecorder() {
        runCatching {
            val tempFile = vaultEncryptionManager.createPrivateCaptureTempFile("m4a")
            stagingAudioFile = tempFile
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64_000)
                setAudioSamplingRate(22_050)
                setOutputFile(tempFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
        }
    }

    private fun startOfflineSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        runCatching {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() {
                    armSilenceAutoStop()
                }
                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.1f, 1f)
                    pushWaveformLevel(normalized)
                    if (normalized > 0.32f) {
                        armSilenceAutoStop()
                    }
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    armSilenceAutoStop(delayMs = 800L)
                }
                override fun onError(error: Int) {
                    // Offline/noisy fallback: keep recording AAC audio cleanly!
                    uiState.value = uiState.value.copy(
                        statusHint = "Offline audio capture active — tap Done to save encrypted voice task"
                    )
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) {
                        uiState.value = uiState.value.copy(liveTranscript = text)
                    }
                    finishAndSaveVoiceTask()
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!partial.isNullOrBlank()) {
                        uiState.value = uiState.value.copy(liveTranscript = partial)
                        armSilenceAutoStop()
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val speechLocaleTag = languageManager.getSpeechRecognitionLocaleTag()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLocaleTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLocaleTag)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_TIMEOUT_MS)
            }
            recognizer.startListening(intent)
        }
    }

    private fun startWaveformTicker() {
        waveformSamplerJob?.cancel()
        waveformSamplerJob = lifecycleScope.launch {
            while (uiState.value.isListening && !finalized) {
                val amp = runCatching { (mediaRecorder?.maxAmplitude ?: 0) / 16000f }.getOrDefault(0f)
                if (amp > 0.05f) {
                    pushWaveformLevel(amp.coerceIn(0.12f, 1f))
                }
                delay(90L)
            }
        }
    }

    private fun pushWaveformLevel(level: Float) {
        val current = uiState.value.amplitudeBars
        val updated = current.drop(1) + level
        uiState.value = uiState.value.copy(amplitudeBars = updated)
    }

    private fun armSilenceAutoStop(delayMs: Long = SILENCE_TIMEOUT_MS) {
        silenceAutoStopJob?.cancel()
        silenceAutoStopJob = lifecycleScope.launch {
            delay(delayMs)
            if (!finalized) {
                finishAndSaveVoiceTask()
            }
        }
    }

    private fun finishAndSaveVoiceTask() {
        if (finalized) return
        finalized = true
        silenceAutoStopJob?.cancel()
        waveformSamplerJob?.cancel()
        uiState.value = uiState.value.copy(isListening = false, isSaving = true)

        stopSpeechAndRecorder()

        lifecycleScope.launch {
            val capturedMs = System.currentTimeMillis()
            val taskId = UUID.randomUUID().toString()

            val encryptedAudio: VaultAttachment? = withContext(Dispatchers.IO) {
                val file = stagingAudioFile
                stagingAudioFile = null
                if (file != null && file.exists() && file.length() > 0L) {
                    runCatching {
                        val enc = vaultEncryptionManager.ingestAndWipeTempFile(file, "m4a")
                        val stamp = Instant.ofEpochMilli(capturedMs)
                            .atZone(ZoneId.systemDefault())
                            .toLocalTime()
                            .format(DateTimeFormatter.ofPattern("HHmm"))
                        VaultAttachment(
                            taskId = taskId,
                            fileName = "Voice_$stamp.m4a",
                            mimeType = "audio/mp4",
                            attachmentType = AttachmentType.VOICE_MEMO,
                            vaultFileName = enc.vaultFileName,
                            fileSizeBytes = enc.plainSizeBytes,
                            createdAtEpochMs = capturedMs
                        )
                    }.getOrNull()
                } else {
                    file?.delete()
                    null
                }
            }

            val places = repository.getAllPlaces()
            val nfcTags = repository.getAllNfcTags()
            val processed = HybridVoiceTaskProcessor.process(
                transcript = uiState.value.liveTranscript,
                encryptedAudioAttachment = encryptedAudio,
                knownPlaces = places,
                knownNfcTags = nfcTags,
                capturedAtEpochMs = capturedMs,
                preferredLanguageTag = languageManager.currentLanguageTag.value
            )
            repository.upsertTask(processed.task)
            finish()
        }
    }

    private fun cancelAndClose() {
        finalized = true
        silenceAutoStopJob?.cancel()
        waveformSamplerJob?.cancel()
        stopSpeechAndRecorder()
        stagingAudioFile?.delete()
        stagingAudioFile = null
        finish()
    }

    private fun stopSpeechAndRecorder() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null

        runCatching {
            mediaRecorder?.stop()
        }
        runCatching {
            mediaRecorder?.release()
        }
        mediaRecorder = null
    }

    override fun onDestroy() {
        if (!finalized) {
            stopSpeechAndRecorder()
            stagingAudioFile?.delete()
        }
        super.onDestroy()
    }

    companion object {
        const val SILENCE_TIMEOUT_MS = 2_500L
    }
}

@Composable
private fun VoiceBottomSheetOverlay(
    state: VoiceOverlayState,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    onRequestPermission: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onCancel
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = KairotaskColors.VaultObsidian,
            tonalElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = KairotaskColors.KairosAmber)
                        Text(
                            text = "Kairotask Instant Voice",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = Color.White)
                    }
                }

                // Live animated audio waveform bars
                LiveAudioWaveform(bars = state.amplitudeBars)

                Text(
                    text = state.liveTranscript.ifBlank { state.statusHint },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (state.liveTranscript.isNotBlank()) Color.White else KairotaskColors.SlateTextMuted
                )

                if (state.permissionMissing) {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Allow Microphone")
                    }
                } else {
                    Button(
                        enabled = !state.isSaving,
                        onClick = onDone,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KairotaskColors.KairosAmber,
                            contentColor = KairotaskColors.VaultObsidian
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.isSaving) "Encrypting & Saving..." else "Done",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveAudioWaveform(bars: List<Float>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        bars.forEachIndexed { idx, level ->
            val smooth by animateFloatAsState(targetValue = level.coerceIn(0.12f, 1f), label = "bar_$idx")
            val barColor = if (idx % 3 == 0) KairotaskColors.KairosAmber else KairotaskColors.ElectricIndigo
            Canvas(modifier = Modifier.width(7.dp).fillMaxHeight()) {
                val h = size.height * smooth
                val top = (size.height - h) / 2f
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, h),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
        }
    }
}
