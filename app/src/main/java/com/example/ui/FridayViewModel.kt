package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ApiKeyStore
import com.example.core.DeviceTaskExecutor
import com.example.core.LocalCommandRouter
import com.example.core.VoiceController
import com.example.core.WeatherService
import com.example.data.ActionBadge
import com.example.data.ChatMessage
import com.example.data.CommandOutcome
import com.example.data.FridayAiRepository
import com.example.data.FridayLanguage
import com.example.data.FridayUiState
import com.example.data.FridayVoiceProfile
import com.example.data.LiveSheet
import com.example.data.MessageRole
import com.example.data.ResponseMode
import com.example.service.FridayBackgroundService
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "FridayViewModel"
private const val MAX_CONSECUTIVE_EMPTY_LISTENS = 3

class FridayViewModel(application: Application) : AndroidViewModel(application) {

    private val executor = DeviceTaskExecutor(application.applicationContext)
    private val router = LocalCommandRouter(executor)
    private val weatherService = WeatherService(application.applicationContext)
    private val aiRepository = FridayAiRepository(
        customApiKeyProvider = { ApiKeyStore.loadApiKey(application.applicationContext) }
    )
    private val chatHistory = mutableListOf<Content>()

    private val prefs = application.getSharedPreferences("friday_prefs", Context.MODE_PRIVATE)
    private var activeAiJob: Job? = null
    private var rearmListenJob: Job? = null
    private var listenForTaskAfterGreeting = false
    private var emptyListenStreak = 0
    private var setupDialogDismissed = false

    private val _uiState = MutableStateFlow(
        FridayUiState(
            activeModelTag = aiRepository.activeModelName(ResponseMode.TACTICAL),
            alwaysActiveEnabled = prefs.getBoolean("always_active_enabled", true),
            unlimitedDeviceVoice = prefs.getBoolean("unlimited_device_voice", true),
            hasCustomApiKey = ApiKeyStore.hasApiKey(application.applicationContext),
            customApiKeyHint = ApiKeyStore.getMaskedHint(application.applicationContext)
        )
    )
    val uiState: StateFlow<FridayUiState> = _uiState.asStateFlow()

    private val voiceController = VoiceController(
        context = application.applicationContext,
        onListeningChanged = { listening ->
            _uiState.update { it.copy(isListening = listening) }
        },
        onAudioLevel = { level ->
            _uiState.update { it.copy(audioLevel = level) }
        },
        onPartialTranscript = { partial ->
            emptyListenStreak = 0
            _uiState.update { it.copy(liveHeardText = partial) }
        },
        onFinalTranscript = { finalText ->
            emptyListenStreak = 0
            _uiState.update { it.copy(liveHeardText = finalText) }
            handleCommand(finalText, fromVoice = true)
        },
        onSpeechTimeoutNoInput = {
            handleSilentListen()
        },
        onSpeechError = { err ->
            _uiState.update { it.copy(errorMessage = err, isListening = false) }
            showNotice(err)
        },
        onSpeakingChanged = { speaking ->
            _uiState.update { it.copy(isSpeaking = speaking) }
        },
        onSpeechFinished = {
            scheduleAutoRelistenIfLive()
        },
        onActiveVoiceChanged = { badge ->
            _uiState.update { it.copy(activeVoiceBadge = badge) }
        },
        onVoiceFallback = { reason ->
            showNotice(
                when (reason) {
                    "APP CHECK 403" -> "Cloud voice unavailable (403) — using unlimited device voice."
                    "RATE LIMIT", "QUOTA LIMIT" -> "Cloud voice quota full — switched to unlimited device voice."
                    "MODEL 404" -> "Cloud voice unavailable — using unlimited device voice."
                    "CONTENT BLOCKED" -> "Using unlimited device voice for that phrase."
                    "OFFLINE", "TIMEOUT" -> "Connection slow — using instant device voice."
                    else -> "Switched to unlimited device voice."
                }
            )
        }
    )

    init {
        executor.setTorchListener { isOn ->
            _uiState.update { state ->
                state.copy(telemetry = state.telemetry.copy(torchOn = isOn))
            }
        }
        viewModelScope.launch {
            FridayBackgroundService.isRunning.collect { running ->
                _uiState.update { it.copy(backgroundRunning = running) }
            }
        }
        viewModelScope.launch {
            FridayBackgroundService.wakeWordActive.collect { active ->
                _uiState.update { it.copy(wakeWordEnabled = active) }
            }
        }
        val unlimitedVoice = prefs.getBoolean("unlimited_device_voice", true)
        voiceController.setUnlimitedDeviceVoice(unlimitedVoice)
        _uiState.update {
            it.copy(
                customVoiceConfigured = true,
                unlimitedDeviceVoice = unlimitedVoice,
                activeVoiceBadge = if (unlimitedVoice) {
                    "UNLIMITED · ${it.voiceProfile.label.uppercase(java.util.Locale.US)}"
                } else {
                    "GEMINI · ${it.voiceProfile.geminiVoiceName.uppercase(java.util.Locale.US)}"
                }
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            aiRepository.prewarm()
            if (!unlimitedVoice) {
                voiceController.prewarm()
            }
        }
        viewModelScope.launch {
            // Defer initial permission dialog until after MainActivity completes its first SurfaceSyncGroup frame
            delay(450L)
            refreshPermissions()
        }
        refreshTelemetry()
    }

    fun isSpeechAvailable(): Boolean = voiceController.isRecognitionAvailable()

    fun openSheet(sheet: LiveSheet) {
        _uiState.update { it.copy(activeSheet = sheet) }
        if (sheet == LiveSheet.ACTIONS) refreshTelemetry()
    }

    fun closeSheet() {
        _uiState.update { it.copy(activeSheet = LiveSheet.NONE) }
    }

    fun updateChatInput(text: String) {
        _uiState.update { it.copy(chatInput = text) }
    }

    fun submitChatMessage(raw: String) {
        val text = raw.trim()
        if (text.isBlank() || _uiState.value.isThinking) return
        _uiState.update { it.copy(chatInput = "", liveHeardText = text) }
        handleCommand(text, fromVoice = false)
    }

    fun speakChatMessage(msg: ChatMessage) {
        voiceController.speak(
            msg.text,
            languageTag = msg.languageTag ?: _uiState.value.detectedLanguageTag,
            notifyDoneIfUnavailable = false
        )
    }

    fun clearChatOnly() {
        chatHistory.clear()
        _uiState.update {
            it.copy(
                chatMessages = emptyList(),
                liveReplyText = "",
                liveHeardText = "",
                lastActionBadge = null,
                errorMessage = null
            )
        }
        showNotice("Chat cleared.")
    }

    fun selectLanguage(language: FridayLanguage) {
        voiceController.setListenLanguage(language.code)
        _uiState.update {
            it.copy(
                selectedLanguage = language,
                detectedLanguageTag = if (language == FridayLanguage.AUTO) null else language.code,
                activeSheet = LiveSheet.NONE
            )
        }
        showNotice("Language: ${language.displayName}")
    }

    fun setResponseMode(mode: ResponseMode) {
        _uiState.update {
            it.copy(
                responseMode = mode,
                activeModelTag = aiRepository.activeModelName(mode)
            )
        }
    }

    fun selectVoiceProfile(profile: FridayVoiceProfile) {
        voiceController.setVoiceProfile(profile)
        _uiState.update {
            it.copy(
                voiceProfile = profile,
                speechRate = profile.defaultRate
            )
        }
        val preview = when (profile) {
            FridayVoiceProfile.FILM_FRIDAY -> "Hello, I am Friday. Kore voice is online and ready to help."
            FridayVoiceProfile.BRITISH_AI -> "Hello, I am Friday. How can I assist you today?"
            FridayVoiceProfile.TACTICAL -> "Friday is online and ready for your command."
            FridayVoiceProfile.WARM_STUDIO -> "Hello, I am Friday. All systems are running smoothly."
        }
        voiceController.speak(
            preview,
            languageTag = if (_uiState.value.selectedLanguage == FridayLanguage.AUTO) "en-IE" else _uiState.value.selectedLanguage.code,
            notifyDoneIfUnavailable = false
        )
    }

    fun setAutoSpeak(enabled: Boolean) {
        _uiState.update { it.copy(autoSpeak = enabled) }
        if (!enabled) voiceController.stopSpeaking()
    }

    fun setUnlimitedDeviceVoice(enabled: Boolean) {
        prefs.edit().putBoolean("unlimited_device_voice", enabled).apply()
        voiceController.setUnlimitedDeviceVoice(enabled)
        _uiState.update {
            it.copy(
                unlimitedDeviceVoice = enabled,
                activeVoiceBadge = if (enabled) {
                    "UNLIMITED · ${it.voiceProfile.label.uppercase(java.util.Locale.US)}"
                } else {
                    "GEMINI · ${it.voiceProfile.geminiVoiceName.uppercase(java.util.Locale.US)}"
                }
            )
        }
        showNotice(
            if (enabled) "Unlimited device voice ON (zero API quota)"
            else "Gemini cloud voice ON (uses API quota)"
        )
    }

    fun saveCustomApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.length < 10) {
            showNotice("Please enter a valid Gemini API key.")
            return
        }
        val ok = ApiKeyStore.saveApiKey(getApplication<Application>().applicationContext, clean)
        if (ok) {
            val hint = ApiKeyStore.buildMaskedHint(clean)
            _uiState.update {
                it.copy(
                    hasCustomApiKey = true,
                    customApiKeyHint = hint,
                    errorMessage = null
                )
            }
            showNotice("Custom API key saved ($hint) — encrypted on phone.")
        } else {
            showNotice("Could not save API key securely on this device.")
        }
    }

    fun clearCustomApiKey() {
        ApiKeyStore.clearApiKey(getApplication<Application>().applicationContext)
        _uiState.update {
            it.copy(
                hasCustomApiKey = false,
                customApiKeyHint = null,
                errorMessage = null
            )
        }
        showNotice("API key removed — using built-in keyless mode.")
    }

    fun setAutoLoopLiveTalk(enabled: Boolean) {
        _uiState.update { it.copy(autoLoopLiveTalk = enabled) }
    }

    fun setLocalInstantRouting(enabled: Boolean) {
        _uiState.update { it.copy(localInstantRouting = enabled) }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.6f)
        voiceController.setSpeechRate(clamped)
        _uiState.update { it.copy(speechRate = clamped) }
    }

    fun testVoice() {
        val lang = _uiState.value.selectedLanguage
        val sample = when (lang) {
            FridayLanguage.HINDI -> "फ़्राइडे ऑनलाइन है। मैं आपकी मदद के लिए तैयार हूँ।"
            FridayLanguage.SPANISH -> "Friday en línea. Todos los sistemas están listos."
            FridayLanguage.FRENCH -> "Friday en ligne. Tous les systèmes sont prêts."
            FridayLanguage.GERMAN -> "Friday ist online. Alle Systeme sind bereit."
            FridayLanguage.JAPANESE -> "フライデー、オンラインです。いつでもどうぞ。"
            FridayLanguage.ARABIC -> "فرايداي متصل وجاهز لمساعدتك."
            else -> "Right here, boss. All systems nominal and standing by."
        }
        voiceController.speak(
            sample,
            languageTag = if (lang == FridayLanguage.AUTO) "en-IE" else lang.code,
            notifyDoneIfUnavailable = false
        )
    }

    fun resetContext() {
        chatHistory.clear()
        _uiState.update {
            it.copy(
                chatMessages = emptyList(),
                liveHeardText = "",
                liveReplyText = "",
                lastActionBadge = null,
                errorMessage = null,
                lastLatencyMs = null,
                detectedLanguageTag = null
            )
        }
        showNotice("Memory cleared.")
    }

    fun refreshTelemetry() {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                executor.readTelemetry()
            }
            _uiState.update { it.copy(telemetry = snapshot) }
        }
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>().applicationContext
        val overlay = Settings.canDrawOverlays(ctx)
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryUnrestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        } else {
            true
        }
        val location = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val needsSetup = !overlay || !batteryUnrestricted
        val shouldShowDialog = needsSetup && !setupDialogDismissed
        val wasOverlayGranted = _uiState.value.hasOverlayPermission
        _uiState.update {
            it.copy(
                hasOverlayPermission = overlay,
                hasBatteryUnrestricted = batteryUnrestricted,
                hasLocationPermission = location,
                hasNotificationPermission = notifications,
                showSetupDialog = shouldShowDialog
            )
        }
        if (!wasOverlayGranted && overlay && FridayBackgroundService.isRunning.value) {
            FridayBackgroundService.start(ctx, enableWakeWord = FridayBackgroundService.wakeWordActive.value)
        }
    }

    fun dismissSetupDialog() {
        setupDialogDismissed = true
        _uiState.update { it.copy(showSetupDialog = false) }
    }

    fun setAlwaysActiveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("always_active_enabled", enabled).apply()
        _uiState.update { it.copy(alwaysActiveEnabled = enabled) }
        val ctx = getApplication<Application>().applicationContext
        if (!enabled) {
            FridayBackgroundService.stop(ctx)
            showNotice("Always-active \"Hey Friday\" paused.")
        } else {
            val hasMic = ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                FridayBackgroundService.start(ctx, enableWakeWord = true)
            }
            showNotice("Always-active enabled — say \"Hey Friday\" in any app.")
        }
    }

    fun startBackgroundMode(enableWakeWord: Boolean) {
        prefs.edit().putBoolean("always_active_enabled", enableWakeWord).apply()
        _uiState.update { it.copy(alwaysActiveEnabled = enableWakeWord) }
        val ctx = getApplication<Application>().applicationContext
        pauseForBackground()
        FridayBackgroundService.start(ctx, enableWakeWord = enableWakeWord)
        showNotice(
            if (enableWakeWord) {
                "Always-active on — say \"Hey Friday\" over any app."
            } else {
                "Floating orb active — tap it anytime over any app."
            }
        )
    }

    fun setBackgroundWakeWord(enabled: Boolean) {
        prefs.edit().putBoolean("always_active_enabled", enabled).apply()
        _uiState.update { it.copy(alwaysActiveEnabled = enabled) }
        val ctx = getApplication<Application>().applicationContext
        FridayBackgroundService.setWakeWord(ctx, enabled)
    }

    fun stopBackgroundMode() {
        prefs.edit().putBoolean("always_active_enabled", false).apply()
        _uiState.update { it.copy(alwaysActiveEnabled = false) }
        val ctx = getApplication<Application>().applicationContext
        FridayBackgroundService.stop(ctx)
        showNotice("Floating orb & background listener stopped.")
    }

    fun ensureBackgroundActiveOnLeave() {
        val ctx = getApplication<Application>().applicationContext
        if (!_uiState.value.alwaysActiveEnabled) return
        val hasMic = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            FridayBackgroundService.start(ctx, enableWakeWord = true)
        }
    }

    fun handleWakeLaunchPrompt(
        prompt: String,
        pendingSearch: String?,
        openVision: Boolean = false
    ) {
        if (openVision) {
            openVision(prompt = prompt, autoScan = true)
        } else if (!pendingSearch.isNullOrBlank()) {
            executor.searchWeb(pendingSearch)
            showNotice("Searching \"$pendingSearch\"…")
        } else if (prompt.isNotBlank()) {
            handleCommand(prompt, fromVoice = false)
        }
    }

    fun openVision(prompt: String = "", autoScan: Boolean = false) {
        rearmListenJob?.cancel()
        activeAiJob?.cancel()
        voiceController.stopListening()
        _uiState.update {
            it.copy(
                activeSheet = LiveSheet.NONE,
                visionOpen = true,
                visionAnalyzing = false,
                visionReply = "",
                visionError = null,
                visionLatencyMs = null,
                visionPrompt = prompt,
                visionAutoScan = autoScan
            )
        }
    }

    fun closeVision() {
        activeAiJob?.cancel()
        voiceController.stopSpeaking()
        _uiState.update {
            it.copy(
                visionOpen = false,
                visionAnalyzing = false,
                visionAutoScan = false,
                visionError = null
            )
        }
    }

    fun switchVisionCamera() {
        _uiState.update { it.copy(visionUseFrontCamera = !it.visionUseFrontCamera) }
    }

    fun consumeVisionAutoScan() {
        _uiState.update { it.copy(visionAutoScan = false) }
    }

    fun analyzeVisionFrame(bitmap: Bitmap, prompt: String) {
        activeAiJob?.cancel()
        val startMs = System.currentTimeMillis()
        activeAiJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    visionAnalyzing = true,
                    visionReply = "",
                    visionError = null
                )
            }
            try {
                val lang = _uiState.value.selectedLanguage
                val fullRaw = aiRepository.streamVisionReply(
                    bitmap = bitmap,
                    userPrompt = prompt,
                    language = lang,
                    onDelta = { partial ->
                        val cleaned = router.stripTagsForStreaming(partial)
                        if (cleaned.isNotBlank()) {
                            _uiState.update { it.copy(visionReply = cleaned) }
                        }
                    }
                )
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val parsed = router.extractAndExecuteAiAction(fullRaw)
                val finalText = parsed.displayText.ifBlank { "I can see you clearly!" }
                val speakLang = parsed.detectedLanguageTag
                    ?: if (lang == FridayLanguage.AUTO) "en-IE" else lang.code
                val badge = ActionBadge(
                    label = "VISION",
                    succeeded = true,
                    detail = if (elapsed < 1000L) "${elapsed}ms" else String.format(java.util.Locale.US, "%.1fs", elapsed / 1000f)
                )
                _uiState.update { state ->
                    state.copy(
                        visionAnalyzing = false,
                        visionReply = finalText,
                        visionLatencyMs = elapsed,
                        liveReplyText = finalText,
                        lastActionBadge = badge,
                        lastLatencyMs = elapsed,
                        lastWasInstant = false,
                        detectedLanguageTag = speakLang,
                        chatMessages = state.chatMessages + ChatMessage(
                            role = MessageRole.ASSISTANT,
                            text = finalText,
                            latencyMs = elapsed,
                            actionBadge = badge,
                            languageTag = speakLang
                        )
                    )
                }
                if (_uiState.value.autoSpeak && finalText.isNotBlank()) {
                    voiceController.speak(
                        finalText,
                        languageTag = speakLang,
                        notifyDoneIfUnavailable = false
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Vision scan timed out", e)
                _uiState.update {
                    it.copy(
                        visionAnalyzing = false,
                        visionError = "Vision timed out. Tap LOOK & GREET to retry."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision scan failed", e)
                _uiState.update {
                    it.copy(
                        visionAnalyzing = false,
                        visionError = e.localizedMessage?.takeIf { m -> m.isNotBlank() }
                            ?: "Could not analyze camera frame."
                    )
                }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun showNotice(message: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusNotice = message) }
            delay(2400L)
            _uiState.update { state ->
                if (state.statusNotice == message) state.copy(statusNotice = null) else state
            }
        }
    }

    fun onSphereOrLiveTap() {
        val state = _uiState.value
        rearmListenJob?.cancel()
        when {
            state.isSpeaking -> {
                voiceController.stopSpeaking()
                if (state.liveModeActive) {
                    emptyListenStreak = 0
                    voiceController.startListening()
                }
            }
            state.isThinking -> {
                activeAiJob?.cancel()
                _uiState.update { it.copy(isThinking = false, liveModeActive = false) }
            }
            state.liveModeActive || state.isListening -> {
                endLiveTalk()
            }
            else -> {
                startLiveTalk()
            }
        }
    }

    fun startLiveTalk() {
        rearmListenJob?.cancel()
        emptyListenStreak = 0
        // Pause background wake mic temporarily so in-app mic has clean exclusive access
        if (FridayBackgroundService.isRunning.value && FridayBackgroundService.wakeWordActive.value) {
            FridayBackgroundService.setWakeWord(getApplication<Application>().applicationContext, false)
        }
        _uiState.update {
            it.copy(
                liveModeActive = true,
                errorMessage = null,
                liveHeardText = "",
                actionPulseKey = it.actionPulseKey + 1
            )
        }
        voiceController.startListening()
    }

    fun endLiveTalk() {
        rearmListenJob?.cancel()
        activeAiJob?.cancel()
        voiceController.stopListening()
        voiceController.stopSpeaking()
        _uiState.update {
            it.copy(
                liveModeActive = false,
                isListening = false,
                isThinking = false,
                isSpeaking = false,
                audioLevel = 0f
            )
        }
    }

    fun pauseForBackground() {
        rearmListenJob?.cancel()
        voiceController.stopListening()
        voiceController.stopSpeaking()
        _uiState.update {
            it.copy(
                liveModeActive = false,
                isListening = false,
                isSpeaking = false,
                audioLevel = 0f
            )
        }
    }

    private fun handleSilentListen() {
        val state = _uiState.value
        if (!state.liveModeActive || !state.autoLoopLiveTalk) {
            _uiState.update { it.copy(liveModeActive = false) }
            return
        }
        emptyListenStreak++
        if (emptyListenStreak >= MAX_CONSECUTIVE_EMPTY_LISTENS) {
            endLiveTalk()
            showNotice("Standby — tap the sphere to talk again.")
            return
        }
        rearmListenJob?.cancel()
        rearmListenJob = viewModelScope.launch {
            delay(220L)
            if (_uiState.value.liveModeActive && !_uiState.value.isThinking && !_uiState.value.isSpeaking) {
                voiceController.startListening()
            }
        }
    }

    private fun scheduleAutoRelistenIfLive() {
        // After asking "हाँ, आपको क्या काम है?", listen immediately for the user's task!
        if (listenForTaskAfterGreeting) {
            listenForTaskAfterGreeting = false
            rearmListenJob?.cancel()
            rearmListenJob = viewModelScope.launch {
                delay(200L)
                val current = _uiState.value
                if (!current.isThinking && !current.isSpeaking && !current.isListening) {
                    _uiState.update { it.copy(liveModeActive = true, liveHeardText = "") }
                    voiceController.startListening(forceReset = true)
                }
            }
            return
        }

        val state = _uiState.value
        if (!state.liveModeActive || !state.autoLoopLiveTalk) {
            // Task completed -> automatically go quiet & standby!
            _uiState.update {
                it.copy(
                    liveModeActive = false,
                    isListening = false,
                    audioLevel = 0f
                )
            }
            return
        }
        rearmListenJob?.cancel()
        rearmListenJob = viewModelScope.launch {
            delay(250L)
            val current = _uiState.value
            if (current.liveModeActive && !current.isThinking && !current.isSpeaking && !current.isListening) {
                _uiState.update { it.copy(liveHeardText = "") }
                voiceController.startListening()
            }
        }
    }

    fun runQuickAction(action: () -> CommandOutcome.Handled) {
        val startMs = System.currentTimeMillis()
        _uiState.update { it.copy(isExecuting = true, errorMessage = null, activeSheet = LiveSheet.NONE) }
        val outcome = action()
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val badge = ActionBadge(
            label = outcome.actionLabel,
            succeeded = outcome.succeeded,
            detail = outcome.detail
        )
        _uiState.update { state ->
            state.copy(
                isExecuting = false,
                telemetry = executor.readTelemetry(),
                liveReplyText = outcome.reply,
                lastActionBadge = badge,
                lastLatencyMs = elapsed,
                lastWasInstant = true,
                totalCommands = state.totalCommands + 1,
                actionPulseKey = state.actionPulseKey + 1
            )
        }
        if (_uiState.value.autoSpeak) {
            voiceController.speak(
                outcome.reply,
                languageTag = "en-US",
                notifyDoneIfUnavailable = _uiState.value.liveModeActive
            )
        }
    }

    fun toggleFlashlight() = runQuickAction { executor.setTorch(null) }
    fun startQuickTimer(seconds: Int, label: String) = runQuickAction { executor.startTimer(seconds, label) }
    fun setQuickAlarm(hour: Int, minute: Int, label: String) = runQuickAction { executor.setAlarm(hour, minute, label) }
    fun openCamera() = runQuickAction { executor.openCamera() }
    fun openDialer(number: String) = runQuickAction { executor.openDialer(number) }
    fun searchWeb(query: String) = runQuickAction { executor.searchWeb(query) }
    fun openSettings(target: String) = runQuickAction { executor.openSettings(target) }
    fun openMaps(query: String) = runQuickAction { executor.openMaps(query) }
    fun runDiagnostics() = runQuickAction { executor.reportDiagnostics() }

    private fun handleCommand(raw: String, fromVoice: Boolean) {
        val text = raw.trim()
        if (text.isBlank()) {
            if (fromVoice) scheduleAutoRelistenIfLive()
            return
        }

        // If the user only said "Hey Friday" / "हे फ्राइडे", activate & ask what task they have!
        val (matchedWake, strippedWake) = router.extractWakeCommand(text)
        if (matchedWake && strippedWake.isBlank()) {
            val greeting = "हाँ, आपको क्या काम है?"
            listenForTaskAfterGreeting = true
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    liveModeActive = true,
                    liveReplyText = greeting,
                    actionPulseKey = it.actionPulseKey + 1
                )
            }
            voiceController.speak(
                greeting,
                languageTag = "hi-IN",
                notifyDoneIfUnavailable = true
            )
            return
        }

        val startMs = System.currentTimeMillis()
        val userMsg = ChatMessage(role = MessageRole.USER, text = text)
        _uiState.update {
            it.copy(
                errorMessage = null,
                totalCommands = it.totalCommands + 1,
                lastActionBadge = null,
                chatMessages = it.chatMessages + userMsg
            )
        }

        if (router.isVisionCommand(text)) {
            if (_uiState.value.visionOpen) {
                _uiState.update { it.copy(visionPrompt = text, visionAutoScan = true) }
            } else {
                openVision(prompt = text, autoScan = true)
            }
            return
        }

        if (weatherService.isWeatherQuery(text)) {
            activeAiJob?.cancel()
            activeAiJob = viewModelScope.launch {
                _uiState.update { it.copy(isThinking = true, liveReplyText = "Checking live weather…") }
                try {
                    val outcome = weatherService.getLiveWeather(text)
                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val badge = ActionBadge(
                        label = outcome.actionLabel,
                        succeeded = outcome.succeeded,
                        detail = outcome.detail
                    )
                    val speakLang = if (outcome.reply.contains("mein abhi", ignoreCase = true)) "hi-IN" else "en-IE"
                    val replyMsg = ChatMessage(
                        role = MessageRole.ASSISTANT,
                        text = outcome.reply,
                        latencyMs = elapsed,
                        actionBadge = badge,
                        isLocalInstant = false,
                        languageTag = speakLang
                    )
                    _uiState.update { state ->
                        state.copy(
                            isThinking = false,
                            liveReplyText = outcome.reply,
                            lastActionBadge = badge,
                            detectedLanguageTag = speakLang,
                            lastLatencyMs = elapsed,
                            lastWasInstant = false,
                            actionPulseKey = state.actionPulseKey + 1,
                            chatMessages = state.chatMessages + replyMsg
                        )
                    }
                    if (_uiState.value.autoSpeak) {
                        voiceController.speak(
                            outcome.reply,
                            languageTag = speakLang,
                            notifyDoneIfUnavailable = fromVoice
                        )
                    } else if (fromVoice) {
                        scheduleAutoRelistenIfLive()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFailure(e.localizedMessage ?: "Could not fetch live weather.")
                }
            }
            return
        }

        if (_uiState.value.localInstantRouting) {
            val localOutcome = router.tryHandleInstant(text)
            if (localOutcome != null) {
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val badge = ActionBadge(
                    label = localOutcome.actionLabel,
                    succeeded = localOutcome.succeeded,
                    detail = localOutcome.detail
                )
                val replyMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = localOutcome.reply,
                    latencyMs = elapsed,
                    actionBadge = badge,
                    isLocalInstant = true,
                    languageTag = "en-US"
                )
                _uiState.update { state ->
                    state.copy(
                        telemetry = executor.readTelemetry(),
                        liveReplyText = localOutcome.reply,
                        lastActionBadge = badge,
                        lastLatencyMs = elapsed,
                        lastWasInstant = true,
                        actionPulseKey = state.actionPulseKey + 1,
                        chatMessages = state.chatMessages + replyMsg
                    )
                }
                if (_uiState.value.autoSpeak) {
                    voiceController.speak(
                        localOutcome.reply,
                        languageTag = "en-US",
                        notifyDoneIfUnavailable = fromVoice
                    )
                } else if (fromVoice) {
                    scheduleAutoRelistenIfLive()
                }
                return
            }
        }

        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _uiState.update { it.copy(isThinking = true, liveReplyText = "") }
            try {
                val mode = _uiState.value.responseMode
                val selectedLang = _uiState.value.selectedLanguage
                val historyLimit = if (mode == ResponseMode.TACTICAL) 6 else 12
                val fullRaw = aiRepository.streamReply(
                    history = chatHistory.takeLast(historyLimit),
                    userPrompt = text,
                    mode = mode,
                    language = selectedLang,
                    onDelta = { partial ->
                        val cleaned = router.stripTagsForStreaming(partial)
                        if (cleaned.isNotEmpty()) {
                            _uiState.update { it.copy(liveReplyText = cleaned) }
                        }
                    }
                )
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (fullRaw.isBlank()) {
                    handleFailure("Received an empty response. Tap to retry.")
                    return@launch
                }

                val parsed = router.extractAndExecuteAiAction(fullRaw)
                val finalText = parsed.displayText.ifBlank { parsed.actionOutcome?.reply.orEmpty() }
                val badge = parsed.actionOutcome?.let {
                    ActionBadge(label = it.actionLabel, succeeded = it.succeeded, detail = it.detail)
                }
                val speakLang = parsed.detectedLanguageTag
                    ?: if (selectedLang == FridayLanguage.AUTO) null else selectedLang.code

                chatHistory.add(content("user") { text(text) })
                chatHistory.add(content("model") { text(finalText) })

                val assistantMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = finalText,
                    latencyMs = elapsed,
                    actionBadge = badge,
                    isLocalInstant = false,
                    languageTag = speakLang
                )

                _uiState.update { state ->
                    state.copy(
                        isThinking = false,
                        telemetry = executor.readTelemetry(),
                        liveReplyText = finalText,
                        lastActionBadge = badge,
                        detectedLanguageTag = speakLang,
                        lastLatencyMs = elapsed,
                        lastWasInstant = false,
                        actionPulseKey = if (badge != null) state.actionPulseKey + 1 else state.actionPulseKey,
                        chatMessages = state.chatMessages + assistantMsg
                    )
                }

                if (_uiState.value.autoSpeak && finalText.isNotBlank()) {
                    voiceController.speak(
                        finalText,
                        languageTag = speakLang,
                        notifyDoneIfUnavailable = fromVoice
                    )
                } else if (fromVoice) {
                    scheduleAutoRelistenIfLive()
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI live reply timed out", e)
                handleFailure("Response timed out. Tap to retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI live reply failed", e)
                val rawMsg = e.localizedMessage.orEmpty()
                val friendlyMsg = when {
                    rawMsg.contains("quota", ignoreCase = true) ||
                        rawMsg.contains("429") ||
                        rawMsg.contains("resource_exhausted", ignoreCase = true) ||
                        rawMsg.contains("rate limit", ignoreCase = true) ->
                        "AI text quota is temporarily full. Voice & phone tasks still work with zero limit — please try AI chat again shortly."
                    rawMsg.isNotBlank() -> rawMsg
                    else -> "Could not reach Friday backend."
                }
                handleFailure(friendlyMsg)
            }
        }
    }

    private fun handleFailure(message: String) {
        _uiState.update {
            it.copy(
                isThinking = false,
                isListening = false,
                liveModeActive = false,
                errorMessage = message,
                chatMessages = it.chatMessages + ChatMessage(
                    role = MessageRole.SYSTEM_ERROR,
                    text = message
                )
            )
        }
    }

    override fun onCleared() {
        rearmListenJob?.cancel()
        activeAiJob?.cancel()
        voiceController.release()
        executor.release()
        super.onCleared()
    }
}
