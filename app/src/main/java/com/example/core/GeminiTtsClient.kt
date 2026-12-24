package com.example.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

private const val TAG = "GeminiTtsClient"
const val GEMINI_TTS_MODEL = "gemini-3.8-flash-lite-tts"
const val DEFAULT_GEMINI_FEMALE_VOICE = "Kore"
private const val TTS_FIRST_CHUNK_TIMEOUT_MS = 10_000L
private val SAMPLE_RATE_REGEX = Regex("""rate=(\d+)""", RegexOption.IGNORE_CASE)

/**
 * Streams natural female neural speech via Firebase AI Logic (Gemini TTS) with zero API keys.
 * Uses live AudioTrack PCM streaming so speech starts on the very first audio packet (~0.5s).
 */
class GeminiTtsClient(
    private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val modelCache = mutableMapOf<String, GenerativeModel>()

    @Volatile
    private var activeJob: Job? = null
    @Volatile
    private var isReleased = false
    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    private var mediaPlayer: MediaPlayer? = null
    private var activeTempFile: File? = null
    private var focusRequest: AudioFocusRequest? = null

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateModel(voiceName: String): GenerativeModel {
        val normalized = voiceName.ifBlank { DEFAULT_GEMINI_FEMALE_VOICE }
        return synchronized(modelCache) {
            modelCache.getOrPut(normalized) {
                Firebase.ai.generativeModel(
                    modelName = GEMINI_TTS_MODEL,
                    generationConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.AUDIO)
                        speechConfig = SpeechConfig(voice = Voice(normalized))
                    }
                )
            }
        }
    }

    /** Pre-initializes the default TTS model handle in background so first reply is instant. */
    fun prewarm(voiceName: String = DEFAULT_GEMINI_FEMALE_VOICE) {
        scope.launch {
            try {
                getOrCreateModel(voiceName)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Streams synthesized speech for [text] using Gemini prebuilt female [voiceName].
     * Starts playing PCM immediately via AudioTrack on the first chunk; falls back to MediaPlayer for encoded audio.
     */
    fun speak(
        text: String,
        voiceName: String = DEFAULT_GEMINI_FEMALE_VOICE,
        speed: Float = 1.0f,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onFallback: (reason: String) -> Unit
    ) {
        if (isReleased) return
        stop()

        val job = scope.launch {
            var track: AudioTrack? = null
            var encodedBuffer: ByteArrayOutputStream? = null
            var encodedMime = ""
            var startedSpeaking = false
            var totalBytes = 0
            var sampleRate = 24000

            try {
                val model = getOrCreateModel(voiceName)
                withTimeout(TTS_FIRST_CHUNK_TIMEOUT_MS) {
                    model.generateContentStream(text).collect { chunk ->
                        val parts = chunk.candidates.firstOrNull()?.content?.parts.orEmpty()
                        val inlineParts = parts.filterIsInstance<InlineDataPart>()
                            .filter { it.inlineData.isNotEmpty() }

                        for (part in inlineParts) {
                            val data = part.inlineData
                            val mime = part.mimeType.lowercase(Locale.US)
                            val hasWavHeader = data.size >= 12 &&
                                data[0] == 'R'.code.toByte() &&
                                data[1] == 'I'.code.toByte() &&
                                data[2] == 'F'.code.toByte() &&
                                data[3] == 'F'.code.toByte()
                            val isEncoded = hasWavHeader ||
                                mime.contains("mpeg") || mime.contains("mp3") ||
                                mime.contains("ogg") || mime.contains("opus") ||
                                mime.contains("mp4") || mime.contains("m4a") ||
                                mime.contains("aac") || mime.contains("wav")

                            if (isEncoded && track == null) {
                                if (encodedBuffer == null) {
                                    encodedBuffer = ByteArrayOutputStream()
                                    encodedMime = mime
                                }
                                encodedBuffer?.write(data)
                                totalBytes += data.size
                            } else {
                                // Raw 16-bit signed little-endian mono PCM (audio/L16;rate=24000) -> play LIVE!
                                if (track == null) {
                                    sampleRate = SAMPLE_RATE_REGEX.find(mime)?.groupValues?.getOrNull(1)
                                        ?.toIntOrNull()?.takeIf { it in 8000..48000 } ?: 24000
                                    requestSpeechFocus()
                                    track = createStreamingAudioTrack(sampleRate, speed)
                                    activeAudioTrack = track
                                    track?.play()
                                    startedSpeaking = true
                                    mainHandler.post {
                                        if (!isReleased && activeAudioTrack === track) {
                                            onStart()
                                        }
                                    }
                                }
                                val currentTrack = track
                                if (currentTrack != null && !isReleased) {
                                    var offset = 0
                                    while (offset < data.size && activeAudioTrack === currentTrack && !isReleased) {
                                        val written = currentTrack.write(data, offset, data.size - offset)
                                        if (written <= 0) break
                                        offset += written
                                        totalBytes += written
                                    }
                                }
                            }
                        }
                    }
                }

                // Case 1: Live PCM AudioTrack finished streaming cleanly
                if (track != null) {
                    val finishedTrack = track
                    if (totalBytes < 64) {
                        releaseAudioTrackOnly()
                        abandonSpeechFocus()
                        postFallback("EMPTY AUDIO", onFallback)
                        return@launch
                    }
                    // Allow final buffered frames in AudioTrack to drain cleanly before notifying done
                    val tailMs = if (sampleRate > 0) ((totalBytes / 2L) * 1000L / sampleRate).coerceIn(60L, 450L) else 120L
                    // Wait only for remaining drain window (AudioTrack plays concurrently while chunks arrive)
                    try {
                        kotlinx.coroutines.delay(tailMs.coerceAtMost(220L))
                    } catch (_: Exception) {
                    }
                    if (activeAudioTrack === finishedTrack) {
                        releaseAudioTrackOnly()
                        abandonSpeechFocus()
                        mainHandler.post {
                            if (!isReleased) onDone()
                        }
                    }
                    return@launch
                }

                // Case 2: Encoded audio (WAV/MP3/OGG) buffered -> play via MediaPlayer
                val encoded = encodedBuffer?.toByteArray()
                if (encoded == null || encoded.size < 64) {
                    postFallback("EMPTY AUDIO", onFallback)
                    return@launch
                }
                val ext = when {
                    encodedMime.contains("wav") -> "wav"
                    encodedMime.contains("ogg") || encodedMime.contains("opus") -> "ogg"
                    encodedMime.contains("mp4") || encodedMime.contains("m4a") || encodedMime.contains("aac") -> "m4a"
                    else -> "mp3"
                }
                val tempFile = File(context.cacheDir, "friday_gemini_${UUID.randomUUID()}.$ext")
                FileOutputStream(tempFile).use { it.write(encoded) }
                mainHandler.post {
                    if (isReleased || activeJob?.isCancelled == true) {
                        tempFile.delete()
                        return@post
                    }
                    playAudioFile(tempFile, speed, onStart, onDone, onFallback)
                }
            } catch (e: TimeoutCancellationException) {
                releaseAudioTrackOnly()
                abandonSpeechFocus()
                if (startedSpeaking) {
                    Log.w(TAG, "Gemini TTS stream reached timeout after audio started")
                    mainHandler.post { if (!isReleased) onDone() }
                } else {
                    Log.w(TAG, "Gemini TTS timed out waiting for first chunk")
                    postFallback("TIMEOUT", onFallback)
                }
            } catch (e: CancellationException) {
                releaseAudioTrackOnly()
                abandonSpeechFocus()
                throw e
            } catch (e: PromptBlockedException) {
                releaseAudioTrackOnly()
                abandonSpeechFocus()
                Log.w(TAG, "Gemini TTS blocked prompt for voice=$voiceName (${e.message}); falling back")
                postFallback("CONTENT BLOCKED", onFallback)
            } catch (e: QuotaExceededException) {
                releaseAudioTrackOnly()
                abandonSpeechFocus()
                Log.w(TAG, "Gemini TTS quota exceeded", e)
                postFallback("QUOTA LIMIT", onFallback)
            } catch (e: Exception) {
                releaseAudioTrackOnly()
                abandonSpeechFocus()
                Log.e(TAG, "Gemini TTS failed for voice=$voiceName", e)
                if (startedSpeaking) {
                    mainHandler.post { if (!isReleased) onDone() }
                } else {
                    postFallback(classifyError(e), onFallback)
                }
            }
        }
        activeJob = job
    }

    private fun createStreamingAudioTrack(sampleRate: Int, speed: Float): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        return AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .apply {
                setVolume(1.0f)
                try {
                    val safeSpeed = speed.coerceIn(0.85f, 1.45f)
                    if (kotlin.math.abs(safeSpeed - 1.0f) > 0.04f) {
                        playbackParams = playbackParams.setSpeed(safeSpeed)
                    }
                } catch (_: Exception) {
                }
            }
    }

    private fun postFallback(reason: String, onFallback: (String) -> Unit) {
        mainHandler.post {
            if (!isReleased && activeJob?.isCancelled != true) {
                activeJob = null
                onFallback(reason)
            }
        }
    }

    private fun classifyError(e: Exception): String {
        val msg = e.message.orEmpty().lowercase(Locale.US)
        return when {
            "app check" in msg || "403" in msg -> "APP CHECK 403"
            "429" in msg || "quota" in msg || "resource_exhausted" in msg -> "RATE LIMIT"
            "404" in msg || "not found" in msg -> "MODEL 404"
            "503" in msg || "unavailable" in msg -> "SERVICE BUSY"
            "unable to resolve host" in msg || "network" in msg || "timeout" in msg -> "OFFLINE"
            else -> "TTS ERROR"
        }
    }

    private fun requestSpeechFocus() {
        val am = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        } catch (_: Exception) {
        }
    }

    private fun abandonSpeechFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }

    private fun playAudioFile(
        file: File,
        speed: Float,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onFallback: (String) -> Unit
    ) {
        releasePlayerOnly()
        activeTempFile = file
        requestSpeechFocus()
        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setVolume(1.0f, 1.0f)
                setDataSource(file.absolutePath)
                setOnPreparedListener { mp ->
                    if (isReleased || mediaPlayer !== mp) {
                        releasePlayerOnly()
                        return@setOnPreparedListener
                    }
                    try {
                        val safeSpeed = speed.coerceIn(0.8f, 1.5f)
                        if (kotlin.math.abs(safeSpeed - 1.0f) > 0.04f) {
                            mp.playbackParams = mp.playbackParams.setSpeed(safeSpeed)
                        }
                    } catch (_: Exception) {
                    }
                    onStart()
                    mp.start()
                }
                setOnCompletionListener {
                    releasePlayerOnly()
                    if (!isReleased) onDone()
                }
                setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "MediaPlayer error ($what, $extra), falling back to local TTS")
                    releasePlayerOnly()
                    if (!isReleased) onFallback("PLAYBACK ERROR")
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (e: Exception) {
            Log.w(TAG, "MediaPlayer setup failed", e)
            releasePlayerOnly()
            onFallback("SETUP FAILED")
        }
    }

    fun stop() {
        try {
            activeJob?.cancel()
        } catch (_: Exception) {
        } finally {
            activeJob = null
        }
        releaseAudioTrackOnly()
        releasePlayerOnly()
    }

    private fun releaseAudioTrackOnly() {
        val track = activeAudioTrack
        activeAudioTrack = null
        if (track != null) {
            try {
                track.pause()
                track.flush()
            } catch (_: Exception) {
            }
            try {
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun releasePlayerOnly() {
        abandonSpeechFocus()
        try {
            mediaPlayer?.setOnPreparedListener(null)
            mediaPlayer?.setOnCompletionListener(null)
            mediaPlayer?.setOnErrorListener(null)
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
        try {
            activeTempFile?.delete()
        } catch (_: Exception) {
        } finally {
            activeTempFile = null
        }
    }

    fun release() {
        isReleased = true
        mainHandler.removeCallbacksAndMessages(null)
        scope.cancel()
        stop()
    }
}
