package com.yuvaranjan.foundherdesk.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import com.yuvaranjan.foundherdesk.data.AppLanguage
import com.yuvaranjan.foundherdesk.data.BackendClient
import com.yuvaranjan.foundherdesk.data.EntrepreneurProfile
import com.yuvaranjan.foundherdesk.data.VoiceTurnResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

class TurnBasedVoiceEngine(
    private val context: Context,
    private val backendClient: BackendClient,
    private val scope: CoroutineScope,
    private val baseUrlProvider: () -> String,
    private val languageProvider: () -> AppLanguage,
    private val profileProvider: () -> EntrepreneurProfile,
    private val currentStepProvider: () -> Int,
    private val autoReopenMicProvider: () -> Boolean,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onBusyChanged: (Boolean) -> Unit,
    private val onTurnSuccess: (VoiceTurnResponse, () -> Unit) -> Unit,
    private val onError: (String) -> Unit
) : VoiceEngine, TextToSpeech.OnInitListener {

    private val sampleRate = 16000
    private var audioRecord: AudioRecord? = null
    private var recordJob: Job? = null
    private var pcmBuffer = ByteArrayOutputStream()
    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ttsReady = false
    private var pendingTtsCallback: (() -> Unit)? = null
    var customWavHandler: ((ByteArray) -> Unit)? = null

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    onSpeakingChanged(true)
                }

                override fun onDone(utteranceId: String?) {
                    onSpeakingChanged(false)
                    val cb = pendingTtsCallback
                    pendingTtsCallback = null
                    cb?.invoke()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    onSpeakingChanged(false)
                    val cb = pendingTtsCallback
                    pendingTtsCallback = null
                    cb?.invoke()
                }
            })
        }
    }

    @SuppressLint("MissingPermission")
    override fun startListening() {
        if (recordJob?.isActive == true) return
        stopSpeaking()
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (e: Exception) {
            onError("Microphone unavailable: ${e.message}")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("Could not initialize microphone. Check audio permission.")
            return
        }

        pcmBuffer = ByteArrayOutputStream()
        audioRecord = recorder
        recorder.startRecording()
        onListeningChanged(true)

        // Manual Tap-to-Stop (no aggressive VAD cutoff so speech is never clipped mid-sentence)
        recordJob = scope.launch(Dispatchers.IO) {
            val chunk = ByteArray(minBuf)
            while (isActive) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read > 0) {
                    synchronized(pcmBuffer) {
                        pcmBuffer.write(chunk, 0, read)
                    }
                }
            }
        }
    }

    override fun stopListening() {
        val job = recordJob ?: return
        recordJob = null
        job.cancel()
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        onListeningChanged(false)

        val rawPcm = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
        if (rawPcm.size < 3200) {
            onError("Audio too short — please speak clearly before tapping stop.")
            return
        }

        val wavBytes = wrapWav(rawPcm, sampleRate, 1, 16)
        val override = customWavHandler
        if (override != null) {
            customWavHandler = null
            override(wavBytes)
            return
        }
        onBusyChanged(true)
        scope.launch {
            try {
                val resp = backendClient.sendVoiceTurn(
                    baseUrl = baseUrlProvider(),
                    wavBytes = wavBytes,
                    language = languageProvider(),
                    profile = profileProvider(),
                    currentStep = currentStepProvider()
                )
                onTurnSuccess(resp) {
                    val textToSpeak = resp.spokenReply.ifBlank { resp.assistantReply }
                    playAudioOrFallback(
                        base64Wav = resp.audioBase64,
                        fallbackText = textToSpeak,
                        language = languageProvider(),
                        onComplete = {
                            if (autoReopenMicProvider() && resp.advanceToStep == null && resp.requestedAction == "none") {
                                scope.launch {
                                    delay(350)
                                    startListening()
                                }
                            }
                        }
                    )
                }
            } catch (e: Exception) {
                onError(e.message ?: "Voice turn failed")
            } finally {
                onBusyChanged(false)
            }
        }
    }

    override fun speak(text: String, language: AppLanguage) {
        speakWithSarvam(text, language, onComplete = {})
    }

    fun speakWithSarvam(text: String, language: AppLanguage, onComplete: () -> Unit) {
        if (text.isBlank()) {
            onComplete()
            return
        }
        scope.launch {
            val b64 = runCatching {
                backendClient.synthesizeSpeech(baseUrlProvider(), text, language).audioBase64
            }.getOrNull()
            playAudioOrFallback(b64, text, language, onComplete)
        }
    }

    fun playAudioOrFallback(
        base64Wav: String?,
        fallbackText: String,
        language: AppLanguage,
        onComplete: () -> Unit
    ) {
        stopSpeaking()
        if (!base64Wav.isNullOrBlank()) {
            val played = runCatching {
                val bytes = Base64.decode(base64Wav, Base64.DEFAULT)
                val tempFile = File(context.cacheDir, "sarvam_tts_${System.currentTimeMillis()}.wav")
                tempFile.writeBytes(bytes)
                val player = MediaPlayer().apply {
                    setDataSource(tempFile.absolutePath)
                    prepare()
                    setOnCompletionListener { mp ->
                        onSpeakingChanged(false)
                        runCatching { mp.release() }
                        if (mediaPlayer === mp) mediaPlayer = null
                        runCatching { tempFile.delete() }
                        onComplete()
                    }
                    setOnErrorListener { mp, _, _ ->
                        onSpeakingChanged(false)
                        runCatching { mp.release() }
                        if (mediaPlayer === mp) mediaPlayer = null
                        runCatching { tempFile.delete() }
                        speakInbuiltTts(fallbackText, language, onComplete)
                        true
                    }
                }
                mediaPlayer = player
                onSpeakingChanged(true)
                player.start()
            }.isSuccess
            if (played) return
        }
        speakInbuiltTts(fallbackText, language, onComplete)
    }

    private fun speakInbuiltTts(text: String, language: AppLanguage, onComplete: () -> Unit) {
        if (!ttsReady || text.isBlank()) {
            onSpeakingChanged(false)
            onComplete()
            return
        }
        val locale = when (language) {
            AppLanguage.TAMIL -> Locale.forLanguageTag("ta-IN")
            AppLanguage.TANGLISH, AppLanguage.ENGLISH -> Locale.forLanguageTag("en-IN")
        }
        pendingTtsCallback = onComplete
        tts?.language = locale
        onSpeakingChanged(true)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "foundher_${System.currentTimeMillis()}")
    }

    override fun stopSpeaking() {
        pendingTtsCallback = null
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching { tts?.stop() }
        onSpeakingChanged(false)
    }

    override fun close() {
        recordJob?.cancel()
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun wrapWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val dataSize = pcm.size
        val totalSize = 36 + dataSize

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1.toShort())
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign.toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)

        return header.array() + pcm
    }
}
