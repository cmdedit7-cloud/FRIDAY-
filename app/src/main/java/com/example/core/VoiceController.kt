package com.example.core

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.FridayVoiceProfile
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceController"

class VoiceController(
    private val context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onPartialTranscript: (String) -> Unit,
    private val onFinalTranscript: (String) -> Unit,
    private val onSpeechTimeoutNoInput: () -> Unit,
    private val onSpeechError: (String) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onSpeechFinished: () -> Unit,
    private val onActiveVoiceChanged: (String) -> Unit = {},
    private val onVoiceFallback: (String) -> Unit = {}
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var isReleased: Boolean = false
    private var activeProfile: FridayVoiceProfile = FridayVoiceProfile.FILM_FRIDAY
    private var pendingSpeechRate: Float = FridayVoiceProfile.FILM_FRIDAY.defaultRate
    private var pendingSpeakPair: Pair<String, String?>? = null
    private var isCurrentlyListening: Boolean = false
    private var activeListenLangCode: String = "auto"
    private var useUnlimitedDeviceVoice: Boolean = true
    private var cloudQuotaCooldownUntilMs: Long = 0L
    private val geminiTtsClient = GeminiTtsClient(context.applicationContext)

    init {
        initTts()
    }

    private fun initTts() {
        try {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                if (isReleased) return@TextToSpeech
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    val tts = textToSpeech ?: return@TextToSpeech
                    try {
                        tts.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                    } catch (_: Exception) {
                    }
                    applyVoiceForLocale(activeListenLangCode, updateBadge = false)
                    tts.setSpeechRate(pendingSpeechRate)
                    tts.setPitch(activeProfile.pitch)
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post {
                                if (!isReleased) onSpeakingChanged(true)
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                if (!isReleased) {
                                    onSpeakingChanged(false)
                                    onSpeechFinished()
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                if (!isReleased) {
                                    onSpeakingChanged(false)
                                    onSpeechFinished()
                                }
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post {
                                if (!isReleased) {
                                    onSpeakingChanged(false)
                                    onSpeechFinished()
                                }
                            }
                        }
                    })
                    pendingSpeakPair?.let { (queued, langTag) ->
                        pendingSpeakPair = null
                        speak(queued, languageTag = langTag)
                    }
                } else {
                    Log.w(TAG, "TextToSpeech failed to initialize (status=$status)")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to construct TextToSpeech", e)
        }
    }

    fun isCustomVoiceConfigured(): Boolean = true

    fun setUnlimitedDeviceVoice(enabled: Boolean) {
        useUnlimitedDeviceVoice = enabled
        if (enabled) {
            geminiTtsClient.stop()
            if (ttsReady) {
                applyVoiceForLocale(activeListenLangCode, updateBadge = true)
            } else {
                onActiveVoiceChanged("UNLIMITED · ${activeProfile.label.uppercase(Locale.US)}")
            }
        } else {
            onActiveVoiceChanged("GEMINI · ${activeProfile.geminiVoiceName.uppercase(Locale.US)}")
        }
    }

    fun isUnlimitedDeviceVoice(): Boolean = useUnlimitedDeviceVoice

    fun prewarm() {
        if (!useUnlimitedDeviceVoice) {
            geminiTtsClient.prewarm(activeProfile.geminiVoiceName)
        }
    }

    fun isRecognitionAvailable(): Boolean =
        try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Exception) {
            false
        }

    fun setListenLanguage(code: String) {
        activeListenLangCode = code.ifBlank { "auto" }
        if (ttsReady) {
            applyVoiceForLocale(activeListenLangCode, updateBadge = false)
        }
    }

    fun setVoiceProfile(profile: FridayVoiceProfile) {
        activeProfile = profile
        pendingSpeechRate = profile.defaultRate
        try {
            textToSpeech?.setPitch(profile.pitch)
            textToSpeech?.setSpeechRate(pendingSpeechRate)
        } catch (_: Exception) {
        }
        if (ttsReady) {
            applyVoiceForLocale(activeListenLangCode, updateBadge = useUnlimitedDeviceVoice)
        }
        if (useUnlimitedDeviceVoice) {
            onActiveVoiceChanged("UNLIMITED · ${profile.label.uppercase(Locale.US)}")
        } else {
            onActiveVoiceChanged("GEMINI · ${profile.geminiVoiceName.uppercase(Locale.US)}")
        }
    }

    fun setSpeechRate(rate: Float) {
        pendingSpeechRate = rate.coerceIn(0.75f, 1.6f)
        try {
            textToSpeech?.setSpeechRate(pendingSpeechRate)
        } catch (_: Exception) {
        }
    }

    /**
     * Picks the highest-quality installed neural voice matching the target language & film profile.
     * For English, Film Friday prioritizes Irish (en-IE) -> British (en-GB) -> Australian -> US.
     */
    private fun applyVoiceForLocale(languageTag: String?, updateBadge: Boolean = true) {
        val tts = textToSpeech ?: return
        val requested = if (languageTag.isNullOrBlank() || languageTag == "auto") {
            "en"
        } else {
            languageTag.trim().lowercase(Locale.US)
        }
        val baseLang = requested.substringBefore("-")

        val availableVoices = try {
            tts.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        val bestVoice = selectBestVoice(availableVoices, requested, baseLang, activeProfile)
        if (bestVoice != null) {
            try {
                val res = tts.setVoice(bestVoice)
                if (res != TextToSpeech.ERROR) {
                    tts.setPitch(activeProfile.pitch)
                    tts.setSpeechRate(pendingSpeechRate)
                    if (updateBadge) onActiveVoiceChanged(formatVoiceBadge(bestVoice))
                    return
                }
            } catch (_: Exception) {
            }
        }

        // Graceful fallback to Locale setter when specific Voice object isn't supported
        val fallbackLocale = when {
            languageTag.isNullOrBlank() || languageTag == "auto" -> Locale.forLanguageTag("en-IE")
            else -> Locale.forLanguageTag(languageTag)
        }
        try {
            var result = tts.setLanguage(fallbackLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                result = tts.setLanguage(Locale.UK)
            }
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                result = tts.setLanguage(Locale.US)
            }
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.forLanguageTag(baseLang))
            }
            tts.setPitch(activeProfile.pitch)
            tts.setSpeechRate(pendingSpeechRate)
            if (updateBadge) onActiveVoiceChanged("${activeProfile.label.uppercase(Locale.US)} · STD")
        } catch (_: Exception) {
            try {
                tts.setLanguage(Locale.US)
                if (updateBadge) onActiveVoiceChanged("EN-US · STD")
            } catch (_: Exception) {
            }
        }
    }

    private fun selectBestVoice(
        voices: List<Voice>,
        requestedTag: String,
        baseLang: String,
        profile: FridayVoiceProfile
    ): Voice? {
        if (voices.isEmpty()) return null

        val matching = voices.filter { v ->
            val vLang = v.locale.language.lowercase(Locale.US)
            vLang == baseLang
        }
        if (matching.isEmpty()) return null

        // Exclude voices that are listed in the TTS catalog but NOT actually downloaded on device
        val installed = matching.filter { v ->
            val feats = v.features ?: emptySet()
            !feats.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }
        val pool = if (installed.isNotEmpty()) installed else matching

        val femaleHints = listOf("female", "woman", "sfg", "tpf", "sfb", "iob", "rjs", "gba", "samantha", "karen", "moira", "tessa", "serena", "kate")
        val maleHints = listOf("male", "man", "tpd", "iom", "rjd", "gbb", "daniel", "oliver", "arthur", "fred")

        return pool.maxByOrNull { voice ->
            var score = 0
            val vTag = voice.locale.toLanguageTag().lowercase(Locale.US)
            val vName = voice.name.lowercase(Locale.US)

            // Locale match priority
            if (baseLang == "en") {
                val prefIndex = profile.preferredEnglishLocales.indexOfFirst { vTag.startsWith(it) }
                if (prefIndex >= 0) {
                    score += (profile.preferredEnglishLocales.size - prefIndex) * 40
                }
            } else if (vTag == requestedTag) {
                score += 120
            }

            // Quality boost (neural/high quality voices sound dramatically more cinematic)
            score += when {
                voice.quality >= Voice.QUALITY_VERY_HIGH -> 80
                voice.quality >= Voice.QUALITY_HIGH -> 55
                voice.quality >= Voice.QUALITY_NORMAL -> 25
                else -> -30
            }

            // Prefer offline/local HD voices so replies speak instantaneously with zero delay!
            if (!voice.isNetworkConnectionRequired) {
                score += 45
            } else {
                score -= 10
            }

            // Exclude novelty or robotic compact voices
            if (vName.contains("novelty") || vName.contains("espeak") || vName.contains("compact")) {
                score -= 60
            }

            // Gender preference matching profile
            val looksFemale = femaleHints.any { it in vName }
            val looksMale = maleHints.any { it in vName }
            if (profile.preferFemale) {
                if (looksFemale) score += 35
                if (looksMale && !looksFemale) score -= 25
            } else {
                if (looksMale) score += 35
                if (looksFemale) score -= 15
            }

            score
        }
    }

    private fun formatVoiceBadge(voice: Voice): String {
        val loc = voice.locale.toLanguageTag().uppercase(Locale.US)
        val tier = when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> "ULTRA"
            voice.quality >= Voice.QUALITY_HIGH -> "HD"
            else -> "STD"
        }
        return "$loc · $tier"
    }

    fun speak(
        rawText: String,
        languageTag: String? = null,
        notifyDoneIfUnavailable: Boolean = true
    ) {
        val clean = sanitizeForSpeech(rawText)
        if (clean.isBlank()) {
            if (notifyDoneIfUnavailable) onSpeechFinished()
            return
        }
        val effectiveLang = languageTag ?: activeListenLangCode
        val now = System.currentTimeMillis()

        // Default: Unlimited on-device female voice (zero Gemini API key quota, instant start, works offline!)
        if (useUnlimitedDeviceVoice || now < cloudQuotaCooldownUntilMs) {
            geminiTtsClient.stop()
            if (useUnlimitedDeviceVoice) {
                onActiveVoiceChanged("UNLIMITED · ${activeProfile.label.uppercase(Locale.US)}")
            }
            speakWithLocalTts(clean, effectiveLang, notifyDoneIfUnavailable, updateBadge = false)
            return
        }

        // Optional cloud Gemini TTS when explicitly enabled
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
        val geminiVoice = activeProfile.geminiVoiceName
        onActiveVoiceChanged("GEMINI · ${geminiVoice.uppercase(Locale.US)}")
        geminiTtsClient.speak(
            text = clean,
            voiceName = geminiVoice,
            speed = pendingSpeechRate,
            onStart = {
                if (!isReleased) onSpeakingChanged(true)
            },
            onDone = {
                if (!isReleased) {
                    onSpeakingChanged(false)
                    if (notifyDoneIfUnavailable) onSpeechFinished()
                }
            },
            onFallback = { reason ->
                Log.w(TAG, "Gemini TTS fallback ($reason); using unlimited female device voice")
                if (reason == "QUOTA LIMIT" || reason == "RATE LIMIT") {
                    // Pause cloud TTS retries for 5 minutes so replies stay fast & quota-free
                    cloudQuotaCooldownUntilMs = System.currentTimeMillis() + 5 * 60_000L
                    onActiveVoiceChanged("UNLIMITED · ${activeProfile.label.uppercase(Locale.US)}")
                } else {
                    onActiveVoiceChanged("FALLBACK · $reason")
                }
                onVoiceFallback(reason)
                speakWithLocalTts(clean, effectiveLang, notifyDoneIfUnavailable, updateBadge = false)
            }
        )
    }

    private fun speakWithLocalTts(
        clean: String,
        effectiveLang: String?,
        notifyDoneIfUnavailable: Boolean,
        updateBadge: Boolean = true
    ) {
        if (!ttsReady) {
            pendingSpeakPair = clean to effectiveLang
            if (notifyDoneIfUnavailable) {
                mainHandler.postDelayed({
                    if (!isReleased && !ttsReady) onSpeechFinished()
                }, 1400L)
            }
            return
        }
        applyVoiceForLocale(effectiveLang, updateBadge = updateBadge)
        val utteranceId = UUID.randomUUID().toString()
        try {
            val result = textToSpeech?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result == TextToSpeech.ERROR && notifyDoneIfUnavailable) {
                onSpeakingChanged(false)
                onSpeechFinished()
            }
        } catch (e: Exception) {
            Log.e(TAG, "TTS speak failed", e)
            onSpeakingChanged(false)
            if (notifyDoneIfUnavailable) onSpeechFinished()
        }
    }

    fun stopSpeaking() {
        pendingSpeakPair = null
        geminiTtsClient.stop()
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
        onSpeakingChanged(false)
    }

    fun startListening(forceReset: Boolean = false) {
        mainHandler.post {
            if (isReleased) return@post
            if (isCurrentlyListening && !forceReset) return@post
            stopSpeaking()
            if (!isRecognitionAvailable()) {
                onSpeechError("Voice recognition is unavailable on this device.")
                return@post
            }
            try {
                if (forceReset) {
                    destroyRecognizerInternal()
                }
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                        setRecognitionListener(buildListener())
                    }
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    if (activeListenLangCode == "auto") {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, Locale.getDefault().toLanguageTag())
                    } else {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeListenLangCode)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeListenLangCode)
                        putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    }
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 600L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 750L)
                }
                speechRecognizer?.startListening(intent)
                isCurrentlyListening = true
                onListeningChanged(true)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start listening", e)
                destroyRecognizerInternal()
                isCurrentlyListening = false
                onListeningChanged(false)
                onAudioLevel(0f)
                onSpeechError("Could not start microphone.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            isCurrentlyListening = false
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
            onListeningChanged(false)
            onAudioLevel(0f)
        }
    }

    fun release() {
        isReleased = true
        mainHandler.removeCallbacksAndMessages(null)
        geminiTtsClient.release()
        mainHandler.post {
            isCurrentlyListening = false
            destroyRecognizerInternal()
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
            } catch (_: Exception) {
            }
        }
    }

    private fun destroyRecognizerInternal() {
        try {
            speechRecognizer?.setRecognitionListener(null)
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    private fun buildListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (isReleased) return
            isCurrentlyListening = true
            onListeningChanged(true)
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            if (isReleased) return
            val normalized = ((rmsdB + 2f) / 11f).coerceIn(0f, 1f)
            this@VoiceController.onAudioLevel(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            if (isReleased) return
            isCurrentlyListening = false
            onListeningChanged(false)
            onAudioLevel(0f)
        }

        override fun onError(error: Int) {
            if (isReleased) return
            isCurrentlyListening = false
            onListeningChanged(false)
            onAudioLevel(0f)
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    onSpeechTimeoutNoInput()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT -> {
                    destroyRecognizerInternal()
                    onSpeechTimeoutNoInput()
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    onSpeechError("Microphone permission is required.")
                }
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                    onSpeechError("Network issue during voice capture.")
                }
                SpeechRecognizer.ERROR_AUDIO -> {
                    destroyRecognizerInternal()
                    onSpeechError("Audio capture interrupted.")
                }
                else -> {
                    onSpeechTimeoutNoInput()
                }
            }
        }

        override fun onResults(results: Bundle?) {
            if (isReleased) return
            isCurrentlyListening = false
            onListeningChanged(false)
            onAudioLevel(0f)
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
            if (!text.isNullOrBlank()) {
                onFinalTranscript(text)
            } else {
                onSpeechTimeoutNoInput()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (isReleased) return
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
            if (!partial.isNullOrBlank()) {
                onPartialTranscript(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("""\[\[(?:ACTION|LANG):[^\]]+]]"""), "")
            .replace(Regex("""[*_`#>]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(1200)
    }
}
