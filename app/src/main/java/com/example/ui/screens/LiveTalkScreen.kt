package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ChatMessage
import com.example.data.FridayLanguage
import com.example.data.FridayUiState
import com.example.data.FridayVoiceProfile
import com.example.data.LiveSheet
import com.example.data.ResponseMode
import com.example.ui.components.FridayNeuralSphere
import com.example.ui.components.GeminiSpark
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassPrimaryButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.SpherePhase
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.GeminiBlue
import com.example.ui.theme.GeminiCyan
import com.example.ui.theme.GeminiRose
import com.example.ui.theme.GeminiViolet
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.StarkAmber
import com.example.ui.theme.StarkCrimson
import com.example.ui.theme.StarkEmerald
import com.example.ui.theme.TextMuted
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTalkScreen(
    uiState: FridayUiState,
    onSphereTap: () -> Unit,
    onOpenSheet: (LiveSheet) -> Unit,
    onCloseSheet: () -> Unit,
    onDismissError: () -> Unit,
    onToggleTorch: () -> Unit,
    onQuickTimer: (Int, String) -> Unit,
    onSetAlarm: (Int, Int, String) -> Unit,
    onOpenCamera: () -> Unit,
    onOpenDialer: (String) -> Unit,
    onOpenSettings: (String) -> Unit,
    onOpenMaps: (String) -> Unit,
    onRunDiagnostics: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onSelectMode: (ResponseMode) -> Unit,
    onSelectVoiceProfile: (FridayVoiceProfile) -> Unit,
    onSelectLanguage: (FridayLanguage) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleUnlimitedVoice: (Boolean) -> Unit,
    onSaveCustomApiKey: (String) -> Unit,
    onClearCustomApiKey: () -> Unit,
    onToggleAutoLoop: (Boolean) -> Unit,
    onToggleLocalRouting: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onResetContext: () -> Unit,
    onChatInputChange: (String) -> Unit,
    onSendChat: (String) -> Unit,
    onSpeakChatMessage: (ChatMessage) -> Unit,
    onClearChat: () -> Unit,
    onNotice: (String) -> Unit,
    onToggleBackgroundMode: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onDismissSetupDialog: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenAssistantSettings: () -> Unit,
    onCheckWeather: () -> Unit,
    onOpenVision: () -> Unit,
    modifier: Modifier = Modifier
) {
    val phase = when {
        uiState.isListening -> SpherePhase.LISTENING
        uiState.isExecuting -> SpherePhase.EXECUTING
        uiState.isThinking -> SpherePhase.THINKING
        uiState.isSpeaking -> SpherePhase.SPEAKING
        uiState.errorMessage != null -> SpherePhase.ERROR
        else -> SpherePhase.STANDBY
    }

    val accent = when (phase) {
        SpherePhase.LISTENING -> StarkEmerald
        SpherePhase.THINKING, SpherePhase.EXECUTING -> StarkAmber
        SpherePhase.ERROR -> StarkCrimson
        else -> ArcCyan
    }

    val stateLabel = when (phase) {
        SpherePhase.LISTENING -> "LISTENING"
        SpherePhase.THINKING -> "PROCESSING"
        SpherePhase.SPEAKING -> "SPEAKING"
        SpherePhase.EXECUTING -> "EXECUTING"
        SpherePhase.ERROR -> "FAULT"
        SpherePhase.STANDBY -> "STANDBY"
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Clean minimal Gemini-style top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GeminiSpark(size = 24.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Friday",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = accent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stateLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                        }
                    }
                    Text(
                        text = when {
                            uiState.liveModeActive -> "Gemini Live · Listening"
                            uiState.alwaysActiveEnabled -> "Say \"Hey Friday\" anytime"
                            else -> "Gemini · ${uiState.voiceProfile.geminiVoiceName}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.padding(start = 32.dp)
                    )
                }

                // Compact live telemetry pills
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.backgroundRunning) {
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(99.dp),
                            accentColor = StarkEmerald,
                            elevation = 4.dp,
                            onClick = { onOpenSheet(LiveSheet.ACTIONS) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("over_apps_status_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = "Floating orb active over apps",
                                    tint = StarkEmerald,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (uiState.wakeWordEnabled) "WAKE" else "ORB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StarkEmerald
                                )
                            }
                        }
                    }
                    if (uiState.telemetry.torchOn) {
                        Surface(
                            shape = CircleShape,
                            color = StarkAmber.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, StarkAmber.copy(alpha = 0.7f))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FlashlightOn,
                                contentDescription = "Flashlight active",
                                tint = StarkAmber,
                                modifier = Modifier.padding(6.dp).size(14.dp)
                            )
                        }
                    }
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(99.dp),
                        accentColor = if (uiState.selectedLanguage == FridayLanguage.AUTO) StarkEmerald else ArcCyan,
                        elevation = 4.dp,
                        onClick = { onOpenSheet(LiveSheet.LANGUAGE) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("open_language_sheet")
                    ) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = "Select language",
                                tint = if (uiState.selectedLanguage == FridayLanguage.AUTO) StarkEmerald else ArcCyan,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = uiState.selectedLanguage.shortBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    HudMiniChip(
                        icon = if (uiState.telemetry.isCharging) {
                            Icons.Filled.BatteryChargingFull
                        } else {
                            Icons.Filled.BatteryStd
                        },
                        text = "${uiState.telemetry.batteryPercent}%",
                        color = if (uiState.telemetry.batteryPercent <= 20) StarkCrimson else ArcCyan
                    )
                }
            }

            // Centerpiece: ALL AI BALL (maximizes available space responsively)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val sphereSize = min(maxWidth * 0.94f, maxHeight * 0.76f).coerceIn(220.dp, 380.dp)

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    FridayNeuralSphere(
                        phase = phase,
                        audioLevel = uiState.audioLevel,
                        pulseKey = uiState.actionPulseKey,
                        contentDesc = if (uiState.liveModeActive) {
                            "Stop Friday live talk"
                        } else {
                            "Tap sphere to start live talk with Friday"
                        },
                        onClick = onSphereTap,
                        sphereSize = sphereSize
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Executed Action Glow Pill (only when a phone action just ran)
                    AnimatedVisibility(
                        visible = uiState.lastActionBadge != null,
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut()
                    ) {
                        uiState.lastActionBadge?.let { badge ->
                            val badgeColor = if (badge.succeeded) StarkEmerald else StarkCrimson
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = badgeColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f)),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (badge.succeeded) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = badge.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor
                                    )
                                    uiState.lastLatencyMs?.let { ms ->
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = formatMs(ms),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = badgeColor.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Clean Gemini Live Caption + gradient standby greeting
                    AnimatedContent(
                        targetState = buildCaptionDisplay(uiState, phase),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "liveCaption"
                    ) { (primaryCaption, subCaption) ->
                        val isStandbyGreeting = phase == SpherePhase.STANDBY && uiState.liveReplyText.isBlank()
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 520.dp)
                                .padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = primaryCaption,
                                style = if (isStandbyGreeting) {
                                    MaterialTheme.typography.headlineMedium.merge(
                                        TextStyle(
                                            brush = Brush.linearGradient(
                                                colors = listOf(GeminiCyan, GeminiBlue, GeminiViolet, GeminiRose)
                                            ),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                } else {
                                    MaterialTheme.typography.titleLarge
                                },
                                color = if (phase == SpherePhase.ERROR) {
                                    StarkCrimson
                                } else {
                                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.94f)
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subCaption.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = subCaption,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isStandbyGreeting) TextMuted else accent.copy(alpha = 0.85f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Compact Gemini quick suggestion chips when standing by
                    AnimatedVisibility(
                        visible = phase == SpherePhase.STANDBY && uiState.liveReplyText.isBlank(),
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(top = 14.dp)
                                .widthIn(max = 420.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            GeminiPromptChip(
                                label = "Weather",
                                icon = Icons.Filled.Cloud,
                                accent = GeminiCyan,
                                onClick = onCheckWeather
                            )
                            GeminiPromptChip(
                                label = "Open YouTube",
                                icon = Icons.Filled.Bolt,
                                accent = GeminiBlue,
                                onClick = { onSendChat("open the youtube") }
                            )
                            GeminiPromptChip(
                                label = "Camera",
                                icon = Icons.Filled.Visibility,
                                accent = GeminiViolet,
                                onClick = onOpenVision
                            )
                        }
                    }

                    AnimatedVisibility(visible = uiState.errorMessage != null) {
                        Text(
                            text = "Tap to dismiss",
                            style = MaterialTheme.typography.labelSmall,
                            color = StarkCrimson.copy(alpha = 0.8f),
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clickable(onClick = onDismissError)
                        )
                    }
                }
            }

            // iPhone / Android Liquid Glass Floating Bottom Control Dock
            val isLiveActive = uiState.liveModeActive || uiState.isListening || uiState.isSpeaking
            LiquidGlassSurface(
                shape = RoundedCornerShape(99.dp),
                accentColor = accent,
                elevation = 16.dp,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LiquidGlassIconButton(
                        icon = Icons.Filled.Bolt,
                        contentDescription = "Quick phone actions",
                        accentColor = ArcCyan,
                        tag = "open_actions_sheet",
                        onClick = { onOpenSheet(LiveSheet.ACTIONS) }
                    )

                    LiquidGlassIconButton(
                        icon = Icons.Filled.Visibility,
                        contentDescription = "Open live camera vision",
                        accentColor = StarkEmerald,
                        tag = "open_vision_button",
                        onClick = onOpenVision
                    )

                    LiquidGlassPrimaryButton(
                        accentColor = if (isLiveActive) accent else ArcCyan,
                        isActive = isLiveActive,
                        tag = "live_talk_button",
                        onClick = onSphereTap,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    uiState.isSpeaking -> Icons.Filled.GraphicEq
                                    uiState.liveModeActive || uiState.isListening -> Icons.Filled.Stop
                                    else -> Icons.Filled.Mic
                                },
                                contentDescription = null,
                                tint = if (isLiveActive && accent == StarkCrimson) Color.White else MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = when {
                                    uiState.isSpeaking -> "MUTE"
                                    uiState.liveModeActive || uiState.isListening -> "STOP"
                                    else -> "LIVE"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isLiveActive && accent == StarkCrimson) Color.White else MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    LiquidGlassIconButton(
                        icon = Icons.Filled.ChatBubbleOutline,
                        contentDescription = "Open chat",
                        accentColor = ArcCyan,
                        tag = "open_chat_sheet",
                        onClick = { onOpenSheet(LiveSheet.CHAT) }
                    )

                    LiquidGlassIconButton(
                        icon = Icons.Filled.Tune,
                        contentDescription = "Voice and speed settings",
                        accentColor = ArcCyan,
                        tag = "open_tuning_sheet",
                        onClick = { onOpenSheet(LiveSheet.TUNING) }
                    )
                }
            }
        }

        // Slide-up Quick Actions Sheet
        if (uiState.activeSheet == LiveSheet.ACTIONS) {
            ModalBottomSheet(
                onDismissRequest = onCloseSheet,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                ActionsSheetContent(
                    uiState = uiState,
                    onRefreshTelemetry = onRefreshTelemetry,
                    onToggleTorch = onToggleTorch,
                    onQuickTimer = onQuickTimer,
                    onSetAlarm = onSetAlarm,
                    onOpenCamera = onOpenCamera,
                    onOpenDialer = onOpenDialer,
                    onOpenSettings = onOpenSettings,
                    onOpenMaps = onOpenMaps,
                    onRunDiagnostics = onRunDiagnostics,
                    onToggleBackgroundMode = onToggleBackgroundMode,
                    onToggleWakeWord = onToggleWakeWord,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onRequestBatteryOptimization = onRequestBatteryOptimization,
                    onRequestLocationPermission = onRequestLocationPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onOpenAssistantSettings = onOpenAssistantSettings,
                    onCheckWeather = onCheckWeather,
                    onOpenVision = onOpenVision
                )
            }
        }

        // Slide-up Voice & Speed Tuning Sheet
        if (uiState.activeSheet == LiveSheet.TUNING) {
            ModalBottomSheet(
                onDismissRequest = onCloseSheet,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                TuningSheetContent(
                    uiState = uiState,
                    onSelectMode = onSelectMode,
                    onSelectVoiceProfile = onSelectVoiceProfile,
                    onToggleAutoSpeak = onToggleAutoSpeak,
                    onToggleUnlimitedVoice = onToggleUnlimitedVoice,
                    onSaveCustomApiKey = onSaveCustomApiKey,
                    onClearCustomApiKey = onClearCustomApiKey,
                    onToggleAutoLoop = onToggleAutoLoop,
                    onToggleLocalRouting = onToggleLocalRouting,
                    onSpeechRateChange = onSpeechRateChange,
                    onTestVoice = onTestVoice,
                    onResetContext = onResetContext,
                    onClose = onCloseSheet
                )
            }
        }

        // Slide-up Multilingual Language Picker Sheet
        if (uiState.activeSheet == LiveSheet.LANGUAGE) {
            ModalBottomSheet(
                onDismissRequest = onCloseSheet,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                LanguageSheetContent(
                    selected = uiState.selectedLanguage,
                    onSelect = onSelectLanguage,
                    onClose = onCloseSheet
                )
            }
        }

        // Slide-up Jarvis Gold Chat Sheet
        if (uiState.activeSheet == LiveSheet.CHAT) {
            ModalBottomSheet(
                onDismissRequest = onCloseSheet,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                ChatSheetContent(
                    uiState = uiState,
                    onInputChange = onChatInputChange,
                    onSend = onSendChat,
                    onSpeakMessage = onSpeakChatMessage,
                    onClearChat = onClearChat,
                    onNotice = onNotice,
                    onClose = onCloseSheet
                )
            }
        }

        // First-Launch Always-Awake Permission Setup Dialog
        if (uiState.showSetupDialog) {
            AlwaysAwakeSetupDialog(
                hasOverlay = uiState.hasOverlayPermission,
                hasBatteryUnrestricted = uiState.hasBatteryUnrestricted,
                onRequestOverlay = onRequestOverlayPermission,
                onRequestBattery = onRequestBatteryOptimization,
                onDismiss = onDismissSetupDialog
            )
        }
    }
}

private fun buildCaptionDisplay(
    uiState: FridayUiState,
    phase: SpherePhase
): Pair<String, String> {
    return when (phase) {
        SpherePhase.LISTENING -> {
            val heard = uiState.liveHeardText.ifBlank { "Speak your command…" }
            heard to "MIC HOT · SAY \"TORCH ON\", \"TIMER 5 MIN\", OR ASK ANYTHING"
        }
        SpherePhase.THINKING -> {
            val partial = uiState.liveReplyText.ifBlank { "Thinking…" }
            val heardSub = if (uiState.liveHeardText.isNotBlank()) "“${uiState.liveHeardText}”" else ""
            partial to heardSub
        }
        SpherePhase.SPEAKING -> {
            val reply = uiState.liveReplyText.ifBlank { "Speaking…" }
            val speedTag = uiState.lastLatencyMs?.let {
                if (uiState.lastWasInstant) "INSTANT · ${formatMs(it)}" else "REPLY · ${formatMs(it)}"
            }.orEmpty()
            reply to speedTag
        }
        SpherePhase.EXECUTING -> {
            "Executing command…" to uiState.liveHeardText
        }
        SpherePhase.ERROR -> {
            (uiState.errorMessage ?: "Connection issue") to "CHECK NETWORK OR TAP SPHERE"
        }
        SpherePhase.STANDBY -> {
            if (uiState.liveReplyText.isNotBlank()) {
                val speed = uiState.lastLatencyMs?.let { "LAST · ${formatMs(it)}" }.orEmpty()
                uiState.liveReplyText to speed
            } else {
                "Hi, I'm Friday" to "Tap the orb or ask anything"
            }
        }
    }
}

@Composable
private fun GeminiPromptChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(99.dp),
        accentColor = accent,
        elevation = 2.dp,
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HudMiniChip(icon: ImageVector, text: String, color: Color) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(99.dp),
        accentColor = color,
        elevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun ActionsSheetContent(
    uiState: FridayUiState,
    onRefreshTelemetry: () -> Unit,
    onToggleTorch: () -> Unit,
    onQuickTimer: (Int, String) -> Unit,
    onSetAlarm: (Int, Int, String) -> Unit,
    onOpenCamera: () -> Unit,
    onOpenDialer: (String) -> Unit,
    onOpenSettings: (String) -> Unit,
    onOpenMaps: (String) -> Unit,
    onRunDiagnostics: () -> Unit,
    onToggleBackgroundMode: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenAssistantSettings: () -> Unit,
    onCheckWeather: () -> Unit,
    onOpenVision: () -> Unit
) {
    val t = uiState.telemetry
    val batColor = when {
        t.batteryPercent <= 20 -> StarkCrimson
        t.isCharging -> StarkEmerald
        else -> ArcCyan
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("QUICK TASKS", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${t.deviceModel} · ${t.androidVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            IconButton(onClick = onRefreshTelemetry) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh device stats", tint = ArcCyan)
            }
        }

        // Compact Battery & RAM bar
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (t.isCharging) "POWER · CHARGING" else "POWER · ${t.freeRamMb} MB RAM FREE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("${t.batteryPercent}%", style = MaterialTheme.typography.labelMedium, color = batColor)
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (t.batteryPercent / 100f).coerceIn(0f, 1f) },
                    color = batColor,
                    trackColor = batColor.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                )
            }
        }

        // Floating Orb & Background Wake-Word Controls
        LiquidGlassSurface(
            shape = RoundedCornerShape(18.dp),
            accentColor = if (uiState.backgroundRunning) StarkEmerald else ArcCyan,
            isActive = uiState.backgroundRunning,
            elevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = null,
                            tint = if (uiState.backgroundRunning) StarkEmerald else ArcCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "OVER APPS & WAKE WORD",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Say \"Hey Friday\" without leaving your app",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                }

                LiquidGlassPrimaryButton(
                    accentColor = if (uiState.backgroundRunning) StarkCrimson else ArcCyan,
                    isActive = uiState.backgroundRunning,
                    tag = "toggle_floating_orb_button",
                    onClick = onToggleBackgroundMode,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (uiState.backgroundRunning) Icons.Filled.Stop else Icons.Filled.Layers,
                            contentDescription = null,
                            tint = if (uiState.backgroundRunning) Color.White else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (uiState.backgroundRunning) "STOP FLOATING ORB" else "START FLOATING ORB",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (uiState.backgroundRunning) Color.White else MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                SheetSwitchRow(
                    title = "Always-Active \"Hey Friday\"",
                    subtitle = "Auto-stays awake over other apps & opens apps like YouTube",
                    checked = uiState.alwaysActiveEnabled,
                    onCheckedChange = onToggleWakeWord
                )

                // Compact Permission Status Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PermissionStatusChip(
                        label = "Overlay",
                        granted = uiState.hasOverlayPermission,
                        icon = Icons.Filled.Layers,
                        modifier = Modifier.weight(1f),
                        onClick = onRequestOverlayPermission
                    )
                    PermissionStatusChip(
                        label = "Battery",
                        granted = uiState.hasBatteryUnrestricted,
                        icon = Icons.Filled.BatteryChargingFull,
                        modifier = Modifier.weight(1f),
                        onClick = onRequestBatteryOptimization
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PermissionStatusChip(
                        label = "Weather Loc",
                        granted = uiState.hasLocationPermission,
                        icon = Icons.Filled.LocationOn,
                        modifier = Modifier.weight(1f),
                        onClick = onRequestLocationPermission
                    )
                    PermissionStatusChip(
                        label = "Alerts",
                        granted = uiState.hasNotificationPermission,
                        icon = Icons.Filled.Notifications,
                        modifier = Modifier.weight(1f),
                        onClick = onRequestNotificationPermission
                    )
                }

                Text(
                    text = "Tip: Android limits low-power screen-off hotwords to the system assistant. Keep Always-Listen ON for locked voice wake, or set Friday as your Digital Assistant.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )

                OutlinedButton(
                    onClick = onOpenAssistantSettings,
                    border = BorderStroke(1.dp, ArcCyan.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ArcCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_assistant_settings_button")
                ) {
                    Text("Set as Digital Assistant Shortcut")
                }
            }
        }

        // Live Vision & Weather quick row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetActionBtn(
                label = "Live Vision",
                icon = Icons.Filled.Visibility,
                accent = StarkAmber,
                modifier = Modifier.weight(1f),
                onClick = onOpenVision
            )
            SheetActionBtn(
                label = "Today Weather",
                icon = Icons.Filled.Cloud,
                accent = StarkEmerald,
                modifier = Modifier.weight(1f),
                onClick = onCheckWeather
            )
        }

        // Instant timers row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetTimerChip("1m", Modifier.weight(1f)) { onQuickTimer(60, "1 min timer") }
            SheetTimerChip("5m", Modifier.weight(1f)) { onQuickTimer(300, "5 min timer") }
            SheetTimerChip("10m", Modifier.weight(1f)) { onQuickTimer(600, "10 min timer") }
            SheetTimerChip("25m", Modifier.weight(1f)) { onQuickTimer(1500, "Focus timer") }
        }

        // 2-column action buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetActionBtn(
                label = if (t.torchOn) "Torch ON" else "Flashlight",
                icon = if (t.torchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                accent = if (t.torchOn) StarkAmber else ArcCyan,
                modifier = Modifier.weight(1f),
                onClick = onToggleTorch
            )
            SheetActionBtn("Camera", Icons.Filled.CameraAlt, ArcCyan, Modifier.weight(1f), onOpenCamera)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetActionBtn("Alarm 7:00", Icons.Filled.Alarm, StarkAmber, Modifier.weight(1f)) {
                onSetAlarm(7, 0, "Morning Alarm")
            }
            SheetActionBtn("Dialer", Icons.Filled.Phone, StarkEmerald, Modifier.weight(1f)) {
                onOpenDialer("")
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetActionBtn("Wi-Fi", Icons.Filled.Wifi, ArcCyan, Modifier.weight(1f)) { onOpenSettings("wifi") }
            SheetActionBtn("Bluetooth", Icons.Filled.Bluetooth, ArcCyan, Modifier.weight(1f)) { onOpenSettings("bluetooth") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetActionBtn("Maps", Icons.Filled.Map, StarkEmerald, Modifier.weight(1f)) { onOpenMaps("") }
            SheetActionBtn("Diagnostics", Icons.Filled.Speed, StarkAmber, Modifier.weight(1f), onRunDiagnostics)
        }
        SheetActionBtn("System Settings", Icons.Filled.Settings, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.fillMaxWidth()) {
            onOpenSettings("main")
        }
    }
}

@Composable
private fun SheetTimerChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(14.dp),
        accentColor = ArcCyan,
        elevation = 3.dp,
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Timer, contentDescription = null, tint = ArcCyan, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun SheetActionBtn(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(16.dp),
        accentColor = accent,
        elevation = 4.dp,
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun TuningSheetContent(
    uiState: FridayUiState,
    onSelectMode: (ResponseMode) -> Unit,
    onSelectVoiceProfile: (FridayVoiceProfile) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleUnlimitedVoice: (Boolean) -> Unit,
    onSaveCustomApiKey: (String) -> Unit,
    onClearCustomApiKey: () -> Unit,
    onToggleAutoLoop: (Boolean) -> Unit,
    onToggleLocalRouting: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onResetContext: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("VOICE & SPEED", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Active voice: ${uiState.activeVoiceBadge}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcCyan
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close settings")
            }
        }

        // Voice Engine status card
        val isUnlimited = uiState.unlimitedDeviceVoice
        val isFallback = uiState.activeVoiceBadge.startsWith("FALLBACK")
        val cardAccent = when {
            isUnlimited -> StarkEmerald
            isFallback -> StarkCrimson
            else -> ArcCyan
        }
        val statusLabel = when {
            isUnlimited -> "NO LIMIT"
            isFallback -> uiState.activeVoiceBadge.removePrefix("FALLBACK · ").ifBlank { "FALLBACK" }
            else -> "CLOUD"
        }
        LiquidGlassSurface(
            shape = RoundedCornerShape(14.dp),
            accentColor = cardAccent,
            isActive = isUnlimited || !isFallback,
            elevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUnlimited) "UNLIMITED DEVICE VOICE" else "GEMINI CLOUD VOICE",
                        style = MaterialTheme.typography.labelSmall,
                        color = cardAccent
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = cardAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${uiState.voiceProfile.label} · ${uiState.voiceProfile.subtitle}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        isUnlimited -> "Uses your phone's built-in female voice — zero Gemini API limit, instant & offline."
                        isFallback -> "Cloud voice returned $statusLabel. Playing unlimited device voice automatically."
                        else -> "Optional Gemini cloud voice active (uses your API quota). Turn on Unlimited Voice below anytime."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        // Gemini Female Voice selector
        Text(
            text = "GEMINI FEMALE PERSONA",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FridayVoiceProfile.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { profile ->
                        val selected = uiState.voiceProfile == profile
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(14.dp),
                            accentColor = ArcCyan,
                            isActive = selected,
                            elevation = if (selected) 6.dp else 2.dp,
                            onClick = { onSelectVoiceProfile(profile) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 58.dp)
                                .testTag("voice_${profile.name.lowercase(Locale.US)}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = profile.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = profile.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) ArcCyan else TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        // Response Speed selector
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResponseMode.entries.forEach { mode ->
                val selected = uiState.responseMode == mode
                val color = when (mode) {
                    ResponseMode.TACTICAL -> StarkEmerald
                    ResponseMode.STANDARD -> ArcCyan
                    ResponseMode.BRIEFING -> StarkAmber
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) color.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) color else Color.Transparent),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable { onSelectMode(mode) }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        SheetSwitchRow(
            title = "Hands-Free Live Loop",
            subtitle = "Keep listening automatically after Friday speaks",
            checked = uiState.autoLoopLiveTalk,
            onCheckedChange = onToggleAutoLoop
        )
        SheetSwitchRow(
            title = "Unlimited Voice (No Limit)",
            subtitle = "On-device female voice — never hits Gemini API quota",
            checked = uiState.unlimitedDeviceVoice,
            onCheckedChange = onToggleUnlimitedVoice
        )
        SheetSwitchRow(
            title = "Voice Replies (TTS)",
            subtitle = "Speak answers aloud automatically",
            checked = uiState.autoSpeak,
            onCheckedChange = onToggleAutoSpeak
        )
        SheetSwitchRow(
            title = "Instant Local Tasks",
            subtitle = "Execute torch, timers, math & apps in <10ms",
            checked = uiState.localInstantRouting,
            onCheckedChange = onToggleLocalRouting
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Speech Speed", style = MaterialTheme.typography.titleMedium)
            Text(
                String.format(Locale.US, "%.2fx", uiState.speechRate),
                style = MaterialTheme.typography.labelLarge,
                color = ArcCyan
            )
        }
        Slider(
            value = uiState.speechRate,
            onValueChange = onSpeechRateChange,
            valueRange = 0.8f..1.5f,
            colors = SliderDefaults.colors(
                thumbColor = ArcCyan,
                activeTrackColor = ArcCyan
            )
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onTestVoice,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = ArcCyan
                ),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Test Voice")
            }
            OutlinedButton(
                onClick = onResetContext,
                border = BorderStroke(1.dp, StarkCrimson.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = StarkCrimson),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Text("Reset Memory")
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        // Optional User API Key Card (Use with your own key OR without any key!)
        var keyDraft by remember { mutableStateOf("") }
        var showKey by remember { mutableStateOf(false) }
        val hasKey = uiState.hasCustomApiKey
        val keyAccent = if (hasKey) ArcCyan else StarkEmerald
        LiquidGlassSurface(
            shape = RoundedCornerShape(16.dp),
            accentColor = keyAccent,
            isActive = hasKey,
            elevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = keyAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "GEMINI API KEY (OPTIONAL)",
                            style = MaterialTheme.typography.labelSmall,
                            color = keyAccent
                        )
                    }
                    Text(
                        text = if (hasKey) (uiState.customApiKeyHint ?: "ACTIVE") else "NO KEY NEEDED",
                        style = MaterialTheme.typography.labelSmall,
                        color = keyAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (hasKey) {
                        "Using your own encrypted Gemini API key on this phone. Tap 'Use Without Key' anytime."
                    } else {
                        "Currently working without any API key (built-in mode). Paste your own key only if you want."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    placeholder = {
                        Text(
                            text = if (hasKey) "Paste new key to replace…" else "Paste Gemini API key (optional)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showKey) "Hide API key" else "Show API key",
                                tint = TextMuted
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ArcCyan,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        cursorColor = ArcCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_api_key_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveCustomApiKey(keyDraft)
                            keyDraft = ""
                            showKey = false
                        },
                        enabled = keyDraft.trim().length >= 10,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ArcCyan,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_api_key_button")
                    ) {
                        Text("Save Key", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            onClearCustomApiKey()
                            keyDraft = ""
                        },
                        enabled = hasKey,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_api_key_button")
                    ) {
                        Text("Use Without Key", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = ArcCyan
            )
        )
    }
}

@Composable
private fun PermissionStatusChip(
    label: String,
    granted: Boolean,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tint = if (granted) StarkEmerald else StarkAmber
    LiquidGlassSurface(
        shape = RoundedCornerShape(12.dp),
        accentColor = tint,
        isActive = granted,
        elevation = 2.dp,
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else icon,
                contentDescription = "$label permission",
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AlwaysAwakeSetupDialog(
    hasOverlay: Boolean,
    hasBatteryUnrestricted: Boolean,
    onRequestOverlay: () -> Unit,
    onRequestBattery: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(24.dp),
            accentColor = ArcCyan,
            isActive = true,
            elevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
        ) {
            Column(
                modifier = Modifier
                    .background(ObsidianDeep.copy(alpha = 0.88f))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "ENABLE ALWAYS-AWAKE FRIDAY",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ArcCyan
                )
                Text(
                    text = "Allow these 2 permissions first so Friday stays awake over other apps and responds instantly.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                )

                SetupPermissionRow(
                    title = "Display Over Other Apps",
                    subtitle = "Float Friday orb & answers without closing your app",
                    granted = hasOverlay,
                    icon = Icons.Filled.Layers,
                    tag = "setup_overlay_button",
                    onClick = onRequestOverlay
                )

                SetupPermissionRow(
                    title = "Battery: Not Optimized",
                    subtitle = "Keep Friday awake in background every time",
                    granted = hasBatteryUnrestricted,
                    icon = Icons.Filled.BatteryChargingFull,
                    tag = "setup_battery_button",
                    onClick = onRequestBattery
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, ArcCyan.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextMuted),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("setup_later_button")
                    ) {
                        Text(if (hasOverlay && hasBatteryUnrestricted) "Done" else "Later")
                    }
                    LiquidGlassPrimaryButton(
                        accentColor = if (!hasOverlay || !hasBatteryUnrestricted) ArcCyan else StarkEmerald,
                        isActive = true,
                        tag = "setup_primary_button",
                        onClick = {
                            when {
                                !hasOverlay -> onRequestOverlay()
                                !hasBatteryUnrestricted -> onRequestBattery()
                                else -> onDismiss()
                            }
                        },
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text(
                            text = when {
                                !hasOverlay -> "ALLOW OVERLAY"
                                !hasBatteryUnrestricted -> "ALLOW BATTERY"
                                else -> "START FRIDAY"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupPermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    val tint = if (granted) StarkEmerald else ArcCyan
    LiquidGlassSurface(
        shape = RoundedCornerShape(16.dp),
        accentColor = tint,
        isActive = granted,
        elevation = 4.dp,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else icon,
                contentDescription = title,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
            Text(
                text = if (granted) "ON" else "ALLOW",
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun formatMs(ms: Long): String {
    return if (ms < 1000L) "${ms}ms" else String.format(Locale.US, "%.1fs", ms / 1000f)
}
