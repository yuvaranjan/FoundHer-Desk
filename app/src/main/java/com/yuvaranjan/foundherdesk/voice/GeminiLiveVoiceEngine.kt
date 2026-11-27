package com.yuvaranjan.foundherdesk.voice

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.yuvaranjan.foundherdesk.data.AppLanguage
import com.yuvaranjan.foundherdesk.data.BackendClient
import com.yuvaranjan.foundherdesk.data.EligibilityResult
import com.yuvaranjan.foundherdesk.data.EntrepreneurProfile
import com.yuvaranjan.foundherdesk.data.ReadinessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

class GeminiLiveVoiceEngine(
    private val backendClient: BackendClient,
    private val scope: CoroutineScope,
    private val baseUrlProvider: () -> String,
    private val languageProvider: () -> AppLanguage,
    private val profileProvider: () -> EntrepreneurProfile,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onTranscript: (role: String, text: String) -> Unit,
    private val onProfileUpdate: (EntrepreneurProfile, EligibilityResult?, ReadinessResult) -> Unit,
    private val onError: (String) -> Unit
) : VoiceEngine {

    private val gson = Gson()
    private val inRate = 16000
    private val outRate = 24000
    private var webSocket: WebSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var streamJob: Job? = null
    private var isConnected = false

    @SuppressLint("MissingPermission")
    override fun startListening() {
        if (streamJob?.isActive == true) return
        ensureSocketConnected()
        initAudioTrack()

        val minBuf = AudioRecord.getMinBufferSize(
            inRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                inRate,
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
            onError("Could not initialize microphone for Live Voice.")
            return
        }

        audioRecord = recorder
        recorder.startRecording()
        onListeningChanged(true)

        streamJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(minBuf)
            while (isActive) {
                val read = recorder.read(buf, 0, buf.size)
                if (read > 0 && isConnected) {
                    val b64 = Base64.encodeToString(buf.copyOf(read), Base64.NO_WRAP)
                    val json = gson.toJson(mapOf("type" to "audio", "data" to b64))
                    webSocket?.send(json)
                }
            }
        }
    }

    override fun stopListening() {
        streamJob?.cancel()
        streamJob = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        onListeningChanged(false)
    }

    override fun speak(text: String, language: AppLanguage) {
        if (text.isBlank()) return
        ensureSocketConnected()
        webSocket?.send(gson.toJson(mapOf("type" to "text", "text" to "Read aloud to the user: $text")))
    }

    override fun stopSpeaking() {
        runCatching { audioTrack?.pause(); audioTrack?.flush(); audioTrack?.play() }
    }

    override fun close() {
        stopListening()
        isConnected = false
        runCatching { webSocket?.close(1000, "Closed") }
        webSocket = null
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
    }

    private fun ensureSocketConnected() {
        if (webSocket != null && isConnected) return
        val httpBase = baseUrlProvider().trimEnd('/')
        val wsBase = when {
            httpBase.startsWith("https://") -> "wss://" + httpBase.removePrefix("https://")
            httpBase.startsWith("http://") -> "ws://" + httpBase.removePrefix("http://")
            else -> "ws://$httpBase"
        }
        val req = Request.Builder()
            .url("$wsBase/ws/voice/live?language=${languageProvider().code}")
            .build()

        webSocket = backendClient.okHttp.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isConnected = true
                val syncMsg = gson.toJson(mapOf("type" to "sync_profile", "profile" to profileProvider()))
                webSocket.send(syncMsg)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val obj = JsonParser.parseString(text).asJsonObject
                    when (obj.get("type")?.asString) {
                        "audio" -> {
                            val data = obj.get("data")?.asString ?: return
                            val pcm = Base64.decode(data, Base64.DEFAULT)
                            audioTrack?.write(pcm, 0, pcm.size)
                        }
                        "transcript" -> {
                            val role = obj.get("role")?.asString ?: "assistant"
                            val tx = obj.get("text")?.asString ?: ""
                            if (tx.isNotBlank()) onTranscript(role, tx)
                        }
                        "profile_update" -> {
                            val prof = gson.fromJson(obj.get("profile"), EntrepreneurProfile::class.java)
                            val elig = obj.get("eligibility")?.takeIf { !it.isJsonNull }?.let {
                                gson.fromJson(it, EligibilityResult::class.java)
                            }
                            val ready = gson.fromJson(obj.get("readiness"), ReadinessResult::class.java)
                            onProfileUpdate(prof, elig, ready)
                        }
                        "error" -> {
                            onError(obj.get("message")?.asString ?: "Live Voice error")
                        }
                    }
                }.onFailure { err ->
                    onError(err.message ?: "Live WebSocket parse error")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isConnected = false
                this@GeminiLiveVoiceEngine.webSocket = null
                onError(t.message ?: "Live Voice connection failed")
                stopListening()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isConnected = false
                this@GeminiLiveVoiceEngine.webSocket = null
            }
        })
    }

    private fun initAudioTrack() {
        if (audioTrack != null) return
        val minBuf = AudioTrack.getMinBufferSize(
            outRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(outRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack?.play()
    }
}
