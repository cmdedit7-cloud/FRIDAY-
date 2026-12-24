package com.example.service

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.ApiKeyStore
import com.example.core.DeviceTaskExecutor
import com.example.core.LocalCommandRouter
import com.example.core.VoiceController
import com.example.core.WeatherService
import com.example.data.FridayAiRepository
import com.example.data.FridayLanguage
import com.example.data.ResponseMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val TAG = "FridayBgService"
private const val CHANNEL_ID = "friday_live_channel"
private const val NOTIFICATION_ID = 7001
private const val WAKE_LOCK_TIMEOUT_MS = 4 * 60 * 60 * 1000L // 4 hours safety cap

class FridayBackgroundService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.FRIDAY_BG_START"
        const val ACTION_STOP = "com.example.action.FRIDAY_BG_STOP"
        const val ACTION_TOGGLE_WAKE = "com.example.action.FRIDAY_BG_TOGGLE_WAKE"
        const val EXTRA_ENABLE_WAKE_WORD = "extra_enable_wake_word"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _wakeWordActive = MutableStateFlow(false)
        val wakeWordActive: StateFlow<Boolean> = _wakeWordActive.asStateFlow()

        private val _lastStatus = MutableStateFlow("")
        val lastStatus: StateFlow<String> = _lastStatus.asStateFlow()

        fun start(context: Context, enableWakeWord: Boolean = true) {
            val intent = Intent(context, FridayBackgroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ENABLE_WAKE_WORD, enableWakeWord)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun setWakeWord(context: Context, enabled: Boolean) {
            if (!_isRunning.value) {
                start(context, enableWakeWord = enabled)
                return
            }
            val intent = Intent(context, FridayBackgroundService::class.java).apply {
                action = ACTION_TOGGLE_WAKE
                putExtra(EXTRA_ENABLE_WAKE_WORD, enabled)
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FridayBackgroundService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                context.stopService(Intent(context, FridayBackgroundService::class.java))
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var executor: DeviceTaskExecutor
    private lateinit var router: LocalCommandRouter
    private lateinit var weatherService: WeatherService
    private lateinit var aiRepository: FridayAiRepository
    private lateinit var voiceController: VoiceController
    private var windowManager: WindowManager? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var orbView: FrameLayout? = null
    private var orbRingDrawable: GradientDrawable? = null
    private var orbLayoutParams: WindowManager.LayoutParams? = null

    private var captionView: LinearLayout? = null
    private var captionBadge: TextView? = null
    private var captionBody: TextView? = null
    private var captionLayoutParams: WindowManager.LayoutParams? = null

    private var wakeWordEnabled: Boolean = true
    private var awaitingDirectCommand: Boolean = false
    private var listenForTaskAfterGreeting: Boolean = false
    private var taskCompletedStandby: Boolean = false
    private var isThinking: Boolean = false
    private var isSpeaking: Boolean = false
    private var isListening: Boolean = false
    private var rearmJob: Job? = null
    private var hideCaptionJob: Job? = null
    private var activeAiJob: Job? = null

    private val goldColor = Color.parseColor("#FFCA28")
    private val solarYellow = Color.parseColor("#FFE082")
    private val amberColor = Color.parseColor("#FFB300")
    private val crimsonColor = Color.parseColor("#FF7A70")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        executor = DeviceTaskExecutor(applicationContext)
        router = LocalCommandRouter(executor)
        weatherService = WeatherService(applicationContext)
        aiRepository = FridayAiRepository(
            customApiKeyProvider = { ApiKeyStore.loadApiKey(applicationContext) }
        )
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        voiceController = VoiceController(
            context = applicationContext,
            onListeningChanged = { listening ->
                isListening = listening
                if (listening) {
                    if (awaitingDirectCommand) {
                        updateOrbRing(solarYellow, 1.12f)
                        showCaption("सुन रही हूँ…", "अपना काम बताइए…")
                    }
                } else if (!isThinking && !isSpeaking) {
                    updateOrbRing(goldColor, 1.0f)
                }
            },
            onAudioLevel = { level ->
                if (isListening && awaitingDirectCommand && orbView != null) {
                    val s = 1.0f + (level * 0.16f)
                    orbView?.scaleX = s
                    orbView?.scaleY = s
                }
            },
            onPartialTranscript = { partial ->
                if (awaitingDirectCommand) {
                    showCaption("सुन रही हूँ…", partial)
                } else {
                    val (matched, rest) = router.extractWakeCommand(partial)
                    if (matched) {
                        updateOrbRing(solarYellow, 1.12f)
                        showCaption("FRIDAY · AWAKE", rest.ifBlank { "हाँ, आपको क्या काम है?" })
                    }
                }
            },
            onFinalTranscript = { finalText ->
                handleIncomingSpeech(finalText)
            },
            onSpeechTimeoutNoInput = {
                if (!listenForTaskAfterGreeting) {
                    if (awaitingDirectCommand) {
                        awaitingDirectCommand = false
                        updateOrbRing(goldColor, 1.0f)
                        scheduleHideCaption(1000L)
                    }
                    scheduleWakeRearm(800L)
                }
            },
            onSpeechError = { err ->
                Log.w(TAG, "Speech error in background service: $err")
                listenForTaskAfterGreeting = false
                if (awaitingDirectCommand) {
                    awaitingDirectCommand = false
                    updateOrbRing(goldColor, 1.0f)
                    showCaption("MIC", err)
                    scheduleHideCaption(2500L)
                }
                scheduleWakeRearm(1600L)
            },
            onSpeakingChanged = { speaking ->
                isSpeaking = speaking
                if (speaking) {
                    updateOrbRing(solarYellow, 1.08f)
                } else if (!isThinking && !isListening) {
                    updateOrbRing(goldColor, 1.0f)
                }
            },
            onSpeechFinished = {
                isSpeaking = false
                if (listenForTaskAfterGreeting) {
                    // Greeting ("हाँ, आपको क्या काम है?") finished -> NOW listen for the user's task!
                    listenForTaskAfterGreeting = false
                    awaitingDirectCommand = true
                    updateOrbRing(solarYellow, 1.12f)
                    showCaption("सुन रही हूँ…", "अपना काम बताइए…")
                    rearmJob?.cancel()
                    rearmJob = serviceScope.launch {
                        delay(200L)
                        if (awaitingDirectCommand && !isSpeaking && !isThinking) {
                            voiceController.startListening(forceReset = true)
                        }
                    }
                } else if (taskCompletedStandby) {
                    // Task completed & spoken -> automatically go quiet/standby!
                    taskCompletedStandby = false
                    awaitingDirectCommand = false
                    updateOrbRing(goldColor, 1.0f)
                    scheduleHideCaption(2200L)
                    scheduleWakeRearm(1100L)
                } else {
                    scheduleHideCaption(2500L)
                    scheduleWakeRearm(900L)
                }
            }
        )

        val bgPrefs = getSharedPreferences("friday_prefs", Context.MODE_PRIVATE)
        val unlimitedVoice = bgPrefs.getBoolean("unlimited_device_voice", true)
        voiceController.setUnlimitedDeviceVoice(unlimitedVoice)

        createNotificationChannel()
        serviceScope.launch(Dispatchers.IO) {
            aiRepository.prewarm(ResponseMode.TACTICAL)
            if (!unlimitedVoice) {
                voiceController.prewarm()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_WAKE -> {
                val target = if (intent.hasExtra(EXTRA_ENABLE_WAKE_WORD)) {
                    intent.getBooleanExtra(EXTRA_ENABLE_WAKE_WORD, !wakeWordEnabled)
                } else {
                    !wakeWordEnabled
                }
                applyWakeWordMode(target)
                updateNotification()
                return START_STICKY
            }
            else -> {
                val enableWake = intent?.getBooleanExtra(EXTRA_ENABLE_WAKE_WORD, true) ?: true
                promoteToForeground(enableWake)
                _isRunning.value = true
                ensureOverlayAttached()
                applyWakeWordMode(enableWake)
                showCaption(
                    badge = if (enableWake) "OVER APPS · READY" else "FLOATING ORB",
                    text = if (enableWake) {
                        "Say \"Hey Friday\" or tap the orb anytime."
                    } else {
                        "Tap the orb anytime without leaving your app."
                    }
                )
                scheduleHideCaption(4500L)
                return START_STICKY
            }
        }
    }

    private fun promoteToForeground(enableWake: Boolean) {
        val notification = buildNotification(enableWake)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground with microphone type", e)
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (inner: Exception) {
                Log.e(TAG, "Fallback startForeground failed", inner)
            }
        }
    }

    private fun applyWakeWordMode(enabled: Boolean) {
        wakeWordEnabled = enabled
        _wakeWordActive.value = enabled
        if (enabled) {
            acquireWakeLock()
            scheduleWakeRearm(550L)
        } else {
            rearmJob?.cancel()
            if (!awaitingDirectCommand) {
                voiceController.stopListening()
            }
            releaseWakeLock()
        }
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Friday:WakeListen"
                ).apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not acquire wake lock", e)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun handleIncomingSpeech(raw: String) {
        val text = raw.trim()
        if (text.isBlank()) {
            scheduleWakeRearm(900L)
            return
        }

        if (awaitingDirectCommand) {
            awaitingDirectCommand = false
            listenForTaskAfterGreeting = false
            val (matched, stripped) = router.extractWakeCommand(text)
            if (matched && stripped.isBlank()) {
                // User repeated "Hey Friday" — ask again nicely!
                triggerWakeGreeting()
                return
            }
            val cmd = if (matched && stripped.isNotBlank()) stripped else text
            executeCommand(cmd)
            return
        }

        val (matchedWake, remaining) = router.extractWakeCommand(text)
        if (!matchedWake) {
            // Ignore background speech that didn't call Friday/Jarvis
            scheduleWakeRearm(650L)
            return
        }

        if (remaining.isBlank()) {
            // User said "Hey Friday" / "हे फ्राइडे" — activate & ask what task they have!
            triggerWakeGreeting()
            return
        }

        executeCommand(remaining)
    }

    private fun triggerWakeGreeting() {
        rearmJob?.cancel()
        hideCaptionJob?.cancel()
        taskCompletedStandby = false
        awaitingDirectCommand = true
        listenForTaskAfterGreeting = true
        updateOrbRing(solarYellow, 1.12f)
        showCaption("FRIDAY · AWAKE", "हाँ, आपको क्या काम है?")
        voiceController.speak(
            "हाँ, आपको क्या काम है?",
            languageTag = "hi-IN",
            notifyDoneIfUnavailable = true
        )
    }

    private fun executeCommand(commandText: String) {
        rearmJob?.cancel()
        activeAiJob?.cancel()
        hideCaptionJob?.cancel()
        awaitingDirectCommand = false
        listenForTaskAfterGreeting = false
        taskCompletedStandby = true

        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = keyguard?.isKeyguardLocked == true

        // 0. Live Camera Vision commands ("Jarvis use camera to look and see and greet him")
        if (router.isVisionCommand(commandText)) {
            showCaption("GEMINI VISION", "Opening live camera to look & greet…")
            wakeScreenWithMainActivity(
                prompt = commandText,
                pendingSearch = null,
                openVision = true
            )
            voiceController.speak("Opening live vision now.", languageTag = "en-IE", notifyDoneIfUnavailable = true)
            return
        }

        // 1. Live real-time weather (Open-Meteo, zero key!)
        if (weatherService.isWeatherQuery(commandText)) {
            isThinking = true
            updateOrbRing(amberColor, 1.08f)
            showCaption("WEATHER · LIVE", "Checking today's forecast…")
            activeAiJob = serviceScope.launch {
                try {
                    val outcome = weatherService.getLiveWeather(commandText)
                    isThinking = false
                    _lastStatus.value = outcome.reply
                    showCaption(outcome.actionLabel, outcome.reply)
                    val speakLang = if (outcome.reply.contains("mein abhi", ignoreCase = true)) "hi-IN" else "en-IE"
                    voiceController.speak(outcome.reply, languageTag = speakLang, notifyDoneIfUnavailable = true)
                } catch (e: Exception) {
                    isThinking = false
                    showCaption("WEATHER", e.localizedMessage ?: "Weather lookup failed.")
                    scheduleHideCaption(4200L)
                    scheduleWakeRearm(1000L)
                }
            }
            return
        }

        // 2. Instant local phone tasks (search, torch, timer, alarm, math, diagnostics, apps)
        val localOutcome = router.tryHandleInstant(commandText)
        if (localOutcome != null) {
            _lastStatus.value = localOutcome.reply
            showCaption(localOutcome.actionLabel, localOutcome.reply)
            if (isLocked && (localOutcome.actionLabel == "SEARCH" || localOutcome.actionLabel.startsWith("LAUNCH"))) {
                wakeScreenWithMainActivity(
                    prompt = commandText,
                    pendingSearch = if (localOutcome.actionLabel == "SEARCH") localOutcome.detail else null
                )
            }
            voiceController.speak(localOutcome.reply, languageTag = "en-IE", notifyDoneIfUnavailable = true)
            return
        }

        // 3. Full streaming Gemini reply right over current app (never closes active app!)
        isThinking = true
        updateOrbRing(amberColor, 1.08f)
        showCaption("FRIDAY", "Thinking…")
        activeAiJob = serviceScope.launch {
            try {
                val rawReply = aiRepository.streamReply(
                    history = emptyList(),
                    userPrompt = commandText,
                    mode = ResponseMode.TACTICAL,
                    language = FridayLanguage.AUTO,
                    onDelta = { partial ->
                        val cleaned = router.stripTagsForStreaming(partial)
                        if (cleaned.isNotBlank()) {
                            showCaption("FRIDAY", cleaned)
                        }
                    }
                )
                isThinking = false
                val parsed = router.extractAndExecuteAiAction(rawReply)
                val finalText = parsed.displayText.ifBlank { parsed.actionOutcome?.reply.orEmpty() }
                val badge = parsed.actionOutcome?.actionLabel ?: "FRIDAY"
                _lastStatus.value = finalText
                showCaption(badge, finalText.ifBlank { "Done." })

                if (isLocked && parsed.actionOutcome?.actionLabel == "SEARCH") {
                    wakeScreenWithMainActivity(
                        prompt = commandText,
                        pendingSearch = parsed.actionOutcome.detail
                    )
                }

                voiceController.speak(
                    finalText.ifBlank { "Done, boss." },
                    languageTag = parsed.detectedLanguageTag,
                    notifyDoneIfUnavailable = true
                )
            } catch (e: CancellationException) {
                isThinking = false
                throw e
            } catch (e: Exception) {
                isThinking = false
                updateOrbRing(crimsonColor, 1.0f)
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not reach Friday backend."
                showCaption("ERROR", msg)
                scheduleHideCaption(4500L)
                scheduleWakeRearm(1500L)
            }
        }
    }

    private fun wakeScreenWithMainActivity(
        prompt: String,
        pendingSearch: String? = null,
        openVision: Boolean = false
    ) {
        try {
            val wakeIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
                putExtra(MainActivity.EXTRA_FROM_WAKE_WORD, true)
                putExtra(MainActivity.EXTRA_WAKE_PROMPT, prompt)
                if (openVision) {
                    putExtra(MainActivity.EXTRA_OPEN_VISION, true)
                }
                if (!pendingSearch.isNullOrBlank()) {
                    putExtra(MainActivity.EXTRA_PENDING_SEARCH, pendingSearch)
                }
            }
            startActivity(wakeIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to wake screen activity", e)
        }
    }

    private fun scheduleWakeRearm(delayMs: Long) {
        rearmJob?.cancel()
        if (!wakeWordEnabled && !awaitingDirectCommand) return
        rearmJob = serviceScope.launch {
            delay(delayMs)
            if ((wakeWordEnabled || awaitingDirectCommand) && !isThinking && !isSpeaking && !isListening) {
                voiceController.startListening()
            }
        }
    }

    private fun scheduleHideCaption(delayMs: Long) {
        hideCaptionJob?.cancel()
        hideCaptionJob = serviceScope.launch {
            delay(delayMs)
            if (!isListening && !isThinking && !isSpeaking && !awaitingDirectCommand) {
                captionView?.visibility = View.GONE
            }
        }
    }

    private fun updateOrbRing(color: Int, scale: Float) {
        mainHandler.post {
            orbRingDrawable?.setStroke(dp(2.5f), color)
            orbView?.animate()?.scaleX(scale)?.scaleY(scale)?.setDuration(180L)?.start()
        }
    }

    private fun showCaption(badge: String, text: String) {
        mainHandler.post {
            if (captionView == null) return@post
            captionBadge?.text = badge
            captionBody?.text = text
            positionCaptionRelativeToOrb()
            captionView?.visibility = View.VISIBLE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOverlayAttached() {
        if (!Settings.canDrawOverlays(this)) return
        val wm = windowManager ?: return
        if (orbView != null) return

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val metrics = resources.displayMetrics
        val orbSizePx = dp(58f)

        val ring = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#E614110A"))
            setStroke(dp(2.5f), goldColor)
        }
        orbRingDrawable = ring

        val imageView = ImageView(this).apply {
            setImageResource(R.drawable.orb_golden_yellow_1798097160802)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }

        val container = FrameLayout(this).apply {
            background = ring
            elevation = dp(10f).toFloat()
            val pad = dp(4f)
            setPadding(pad, pad, pad, pad)
            contentDescription = "Friday floating voice orb"
            addView(
                imageView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        val orbParams = WindowManager.LayoutParams(
            orbSizePx,
            orbSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - orbSizePx - dp(14f)
            y = (metrics.heightPixels * 0.34f).toInt()
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        val slop = dp(10f)

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = orbParams.x
                    startY = orbParams.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > slop || abs(dy) > slop) {
                        dragged = true
                        orbParams.x = (startX + dx).coerceIn(0, (metrics.widthPixels - orbSizePx).coerceAtLeast(0))
                        orbParams.y = (startY + dy).coerceIn(dp(24f), (metrics.heightPixels - orbSizePx - dp(40f)).coerceAtLeast(dp(24f)))
                        try {
                            wm.updateViewLayout(container, orbParams)
                            if (captionView?.visibility == View.VISIBLE) {
                                positionCaptionRelativeToOrb()
                            }
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        onOrbTapped()
                    } else {
                        val snapRight = orbParams.x + orbSizePx / 2 > metrics.widthPixels / 2
                        orbParams.x = if (snapRight) {
                            metrics.widthPixels - orbSizePx - dp(12f)
                        } else {
                            dp(12f)
                        }
                        try {
                            wm.updateViewLayout(container, orbParams)
                            if (captionView?.visibility == View.VISIBLE) {
                                positionCaptionRelativeToOrb()
                            }
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                else -> false
            }
        }

        // Floating frosted Gemini caption pill (never steals focus, never closes underlying app)
        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20f).toFloat()
            setColor(Color.parseColor("#F014110A"))
            setStroke(dp(1.2f), Color.parseColor("#AAFFCA28"))
        }

        val badgeTv = TextView(this).apply {
            setTextColor(solarYellow)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }

        val closeTv = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#D8FFE082"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(10f), 0, dp(2f), 0)
            setOnClickListener {
                hideCaptionJob?.cancel()
                captionView?.visibility = View.GONE
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(badgeTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(closeTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val bodyTv = TextView(this).apply {
            setTextColor(Color.parseColor("#FAF6EB"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 8
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3f), 0, 0)
        }

        val captionContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pillBg
            elevation = dp(12f).toFloat()
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            visibility = View.GONE
            addView(headerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(bodyTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val capWidth = (metrics.widthPixels - dp(40f)).coerceAtMost(dp(320f))
        val capParams = WindowManager.LayoutParams(
            capWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(90f)
        }

        try {
            wm.addView(captionContainer, capParams)
            wm.addView(container, orbParams)
            orbView = container
            orbLayoutParams = orbParams
            captionView = captionContainer
            captionBadge = badgeTv
            captionBody = bodyTv
            captionLayoutParams = capParams
        } catch (e: Exception) {
            Log.e(TAG, "Unable to attach overlay views", e)
        }
    }

    private fun positionCaptionRelativeToOrb() {
        val wm = windowManager ?: return
        val orbP = orbLayoutParams ?: return
        val cap = captionView ?: return
        val capP = captionLayoutParams ?: return
        val metrics = resources.displayMetrics
        val targetY = if (orbP.y > metrics.heightPixels / 2) {
            (orbP.y - dp(124f)).coerceAtLeast(dp(48f))
        } else {
            (orbP.y + dp(72f)).coerceAtMost(metrics.heightPixels - dp(160f))
        }
        capP.y = targetY
        try {
            wm.updateViewLayout(cap, capP)
        } catch (_: Exception) {
        }
    }

    private fun onOrbTapped() {
        rearmJob?.cancel()
        hideCaptionJob?.cancel()
        if (isSpeaking) {
            voiceController.stopSpeaking()
            isSpeaking = false
        }
        triggerWakeGreeting()
    }

    private fun removeOverlay() {
        val wm = windowManager ?: return
        orbView?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        captionView?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        orbView = null
        captionView = null
        captionBadge = null
        captionBody = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Friday Live Overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Friday ready over other apps for instant voice commands and weather."
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(wakeEnabled: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FridayBackgroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleWakeIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FridayBackgroundService::class.java).apply {
                action = ACTION_TOGGLE_WAKE
                putExtra(EXTRA_ENABLE_WAKE_WORD, !wakeEnabled)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (wakeEnabled) {
            "Listening for \"Friday\" or \"Jarvis\" over apps"
        } else {
            "Floating orb active — tap orb to speak"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Friday Active")
            .setContentText(statusText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                if (wakeEnabled) "Pause Mic" else "Wake ON",
                toggleWakeIntent
            )
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(wakeWordEnabled))
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    override fun onDestroy() {
        _isRunning.value = false
        _wakeWordActive.value = false
        rearmJob?.cancel()
        hideCaptionJob?.cancel()
        activeAiJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        removeOverlay()
        voiceController.release()
        executor.release()
        super.onDestroy()
    }
}
