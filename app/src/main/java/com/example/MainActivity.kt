package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.ui.FridayViewModel
import com.example.ui.components.HudBackground
import com.example.ui.screens.LiveTalkScreen
import com.example.ui.screens.VisionCameraOverlay
import com.example.ui.theme.FridayTheme
import com.example.ui.theme.ObsidianDeep

private data class WakePayload(
    val prompt: String,
    val pendingSearch: String?,
    val isAssist: Boolean,
    val openVision: Boolean
)

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FROM_WAKE_WORD = "extra_from_wake_word"
        const val EXTRA_WAKE_PROMPT = "extra_wake_prompt"
        const val EXTRA_PENDING_SEARCH = "extra_pending_search"
        const val EXTRA_OPEN_VISION = "extra_open_vision"
        const val EXTRA_VISION_PROMPT = "extra_vision_prompt"
    }

    private var pendingWakeAction by mutableStateOf<WakePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI or Firebase operations.
        configureAppCheck(this, intent)
        applyWakeFlagsIfNeeded(intent)
        captureWakeIntent(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ObsidianDeep.toArgb())
        )

        setContent {
            FridayTheme {
                FridayLiveApp(
                    wakeLaunch = pendingWakeAction,
                    onConsumeWakeLaunch = { pendingWakeAction = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyWakeFlagsIfNeeded(intent)
        captureWakeIntent(intent)
    }

    private fun applyWakeFlagsIfNeeded(intent: Intent?) {
        val shouldWake = intent?.getBooleanExtra(EXTRA_FROM_WAKE_WORD, false) == true ||
            intent?.getBooleanExtra(EXTRA_OPEN_VISION, false) == true ||
            intent?.action == Intent.ACTION_ASSIST
        if (!shouldWake) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    private fun captureWakeIntent(intent: Intent?) {
        if (intent == null) return
        val fromWake = intent.getBooleanExtra(EXTRA_FROM_WAKE_WORD, false)
        val openVision = intent.getBooleanExtra(EXTRA_OPEN_VISION, false)
        val prompt = intent.getStringExtra(EXTRA_VISION_PROMPT)
            ?: intent.getStringExtra(EXTRA_WAKE_PROMPT).orEmpty()
        val pendingSearch = intent.getStringExtra(EXTRA_PENDING_SEARCH)
        val isAssist = intent.action == Intent.ACTION_ASSIST
        if (fromWake || openVision || isAssist) {
            pendingWakeAction = WakePayload(prompt, pendingSearch, isAssist, openVision)
        }
    }
}

@Composable
private fun FridayLiveApp(
    wakeLaunch: WakePayload?,
    onConsumeWakeLaunch: () -> Unit,
    viewModel: FridayViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingStartBgAfterMic by remember { mutableStateOf(false) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            viewModel.showNotice("Camera permission is needed for live vision.")
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingStartBgAfterMic) {
                pendingStartBgAfterMic = false
                viewModel.startBackgroundMode(enableWakeWord = true)
            } else {
                viewModel.startLiveTalk()
            }
        } else {
            pendingStartBgAfterMic = false
            viewModel.showNotice(context.getString(R.string.error_mic_permission))
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshPermissions()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        viewModel.showNotice(
            if (granted) "Location enabled for local live weather."
            else "Location skipped — say a city name like \"Delhi weather\"."
        )
    }

    val requestOverlayPermission: () -> Unit = {
        if (Settings.canDrawOverlays(context)) {
            viewModel.refreshPermissions()
            viewModel.showNotice("Overlay permission is already enabled.")
        } else {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (_: Exception) {
                viewModel.showNotice("Enable \"Display over other apps\" for Friday in Settings.")
            }
        }
    }

    val requestBatteryOptimization: () -> Unit = {
        val pm = context.getSystemService(PowerManager::class.java)
        val alreadyIgnoring = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } else {
            true
        }
        if (alreadyIgnoring) {
            viewModel.refreshPermissions()
            viewModel.showNotice("Battery is already set to Not Optimized.")
        } else {
            val launchedDirect = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val intent = Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
            if (!launchedDirect) {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    viewModel.showNotice("Open Settings → Apps → Friday → Battery → Unrestricted.")
                }
            }
        }
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.refreshPermissions()
        }
    }

    val requestLocationPermission: () -> Unit = {
        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    val openAssistantSettings: () -> Unit = {
        val launched = try {
            context.startActivity(
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Exception) {
            false
        }
        if (!launched) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                viewModel.showNotice("Open Android Settings → Apps → Default apps → Digital assistant.")
            }
        }
    }

    val handleSphereTap: () -> Unit = {
        when {
            uiState.isSpeaking || uiState.isListening || uiState.liveModeActive || uiState.isThinking ->
                viewModel.onSphereOrLiveTap()
            !viewModel.isSpeechAvailable() ->
                viewModel.showNotice(context.getString(R.string.error_speech_unavailable))
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED -> viewModel.startLiveTalk()
            else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val handleToggleBackgroundMode: () -> Unit = {
        if (uiState.backgroundRunning) {
            viewModel.stopBackgroundMode()
        } else if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStartBgAfterMic = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            if (!Settings.canDrawOverlays(context)) {
                requestOverlayPermission()
                viewModel.showNotice("Allow Display Over Other Apps to show the floating orb.")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            viewModel.startBackgroundMode(enableWakeWord = true)
        }
    }

    val handleToggleWakeWord: (Boolean) -> Unit = { enabled ->
        if (enabled && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStartBgAfterMic = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.setAlwaysActiveEnabled(enabled)
        }
    }

    LaunchedEffect(wakeLaunch) {
        val payload = wakeLaunch ?: return@LaunchedEffect
        if (payload.openVision) {
            if (!hasCameraPermission) {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
            viewModel.handleWakeLaunchPrompt(payload.prompt, null, openVision = true)
        } else if (payload.prompt.isNotBlank() || !payload.pendingSearch.isNullOrBlank()) {
            viewModel.handleWakeLaunchPrompt(payload.prompt, payload.pendingSearch, openVision = false)
        } else if (payload.isAssist) {
            handleSphereTap()
        }
        onConsumeWakeLaunch()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.pauseForBackground()
                    viewModel.ensureBackgroundActiveOnLeave()
                }
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshPermissions()
                    hasCameraPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusNotice) {
        uiState.statusNotice?.let { notice ->
            snackbarHostState.showSnackbar(notice)
        }
    }

    HudBackground {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            LiveTalkScreen(
                uiState = uiState,
                onSphereTap = handleSphereTap,
                onOpenSheet = viewModel::openSheet,
                onCloseSheet = viewModel::closeSheet,
                onDismissError = viewModel::dismissError,
                onToggleTorch = viewModel::toggleFlashlight,
                onQuickTimer = viewModel::startQuickTimer,
                onSetAlarm = viewModel::setQuickAlarm,
                onOpenCamera = viewModel::openCamera,
                onOpenDialer = viewModel::openDialer,
                onOpenSettings = viewModel::openSettings,
                onOpenMaps = viewModel::openMaps,
                onRunDiagnostics = viewModel::runDiagnostics,
                onRefreshTelemetry = viewModel::refreshTelemetry,
                onSelectMode = viewModel::setResponseMode,
                onSelectVoiceProfile = viewModel::selectVoiceProfile,
                onSelectLanguage = viewModel::selectLanguage,
                onToggleAutoSpeak = viewModel::setAutoSpeak,
                onToggleUnlimitedVoice = viewModel::setUnlimitedDeviceVoice,
                onSaveCustomApiKey = viewModel::saveCustomApiKey,
                onClearCustomApiKey = viewModel::clearCustomApiKey,
                onToggleAutoLoop = viewModel::setAutoLoopLiveTalk,
                onToggleLocalRouting = viewModel::setLocalInstantRouting,
                onSpeechRateChange = viewModel::setSpeechRate,
                onTestVoice = viewModel::testVoice,
                onResetContext = viewModel::resetContext,
                onChatInputChange = viewModel::updateChatInput,
                onSendChat = viewModel::submitChatMessage,
                onSpeakChatMessage = viewModel::speakChatMessage,
                onClearChat = viewModel::clearChatOnly,
                onNotice = viewModel::showNotice,
                onToggleBackgroundMode = handleToggleBackgroundMode,
                onToggleWakeWord = handleToggleWakeWord,
                onRequestOverlayPermission = requestOverlayPermission,
                onRequestBatteryOptimization = requestBatteryOptimization,
                onDismissSetupDialog = viewModel::dismissSetupDialog,
                onRequestLocationPermission = requestLocationPermission,
                onRequestNotificationPermission = requestNotificationPermission,
                onOpenAssistantSettings = openAssistantSettings,
                onCheckWeather = {
                    viewModel.closeSheet()
                    viewModel.submitChatMessage("aaj ka weather batao")
                },
                onOpenVision = {
                    if (!hasCameraPermission) {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                    viewModel.openVision(prompt = "", autoScan = false)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            if (uiState.visionOpen) {
                VisionCameraOverlay(
                    hasCameraPermission = hasCameraPermission,
                    isAnalyzing = uiState.visionAnalyzing,
                    isListening = uiState.isListening,
                    replyText = uiState.visionReply,
                    errorText = uiState.visionError,
                    latencyMs = uiState.visionLatencyMs,
                    useFrontCamera = uiState.visionUseFrontCamera,
                    autoScanTrigger = uiState.visionAutoScan,
                    pendingPrompt = uiState.visionPrompt,
                    onRequestCameraPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    onConsumeAutoScan = viewModel::consumeVisionAutoScan,
                    onCaptureAndAnalyze = viewModel::analyzeVisionFrame,
                    onSwitchCamera = viewModel::switchVisionCamera,
                    onMicTap = handleSphereTap,
                    onClose = viewModel::closeVision,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }
    }
}
