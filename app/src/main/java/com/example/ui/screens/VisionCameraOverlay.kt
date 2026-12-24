package com.example.ui.screens

import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassPrimaryButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.StarkAmber
import com.example.ui.theme.StarkCrimson
import com.example.ui.theme.StarkEmerald
import com.example.ui.theme.TextMuted
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.max

private const val TAG = "VisionCameraOverlay"
private const val VISION_MAX_EDGE_PX = 640

@Composable
fun VisionCameraOverlay(
    hasCameraPermission: Boolean,
    isAnalyzing: Boolean,
    isListening: Boolean,
    replyText: String,
    errorText: String?,
    latencyMs: Long?,
    useFrontCamera: Boolean,
    autoScanTrigger: Boolean,
    pendingPrompt: String,
    onRequestCameraPermission: () -> Unit,
    onConsumeAutoScan: () -> Unit,
    onCaptureAndAnalyze: (Bitmap, String) -> Unit,
    onSwitchCamera: () -> Unit,
    onMicTap: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var cameraReady by remember { mutableStateOf(false) }

    val triggerScan: (String) -> Unit = { prompt ->
        val view = previewViewRef
        val rawBitmap = try {
            view?.bitmap
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read preview frame", e)
            null
        }
        if (rawBitmap != null) {
            val scaled = downscaleForSpeed(rawBitmap, VISION_MAX_EDGE_PX)
            onCaptureAndAnalyze(scaled, prompt)
        }
    }

    // Bind CameraX whenever camera lens or permission changes
    DisposableEffect(hasCameraPermission, useFrontCamera, previewViewRef, lifecycleOwner) {
        if (!hasCameraPermission || previewViewRef == null) {
            cameraReady = false
            return@DisposableEffect onDispose {}
        }
        val view = previewViewRef!!
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = view.surfaceProvider
                }
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
                cameraReady = true
            } catch (e: Exception) {
                Log.e(TAG, "CameraX bind failed", e)
                cameraReady = false
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            try {
                if (providerFuture.isDone) {
                    providerFuture.get().unbindAll()
                }
            } catch (_: Exception) {
            }
            cameraReady = false
        }
    }

    // Auto-scan when opened via voice ("Jarvis use camera to look and see and greet him")
    LaunchedEffect(autoScanTrigger, cameraReady, hasCameraPermission) {
        if (!autoScanTrigger || !hasCameraPermission || !cameraReady) return@LaunchedEffect
        // Brief warm-up so camera exposure settles before grabbing frame
        var attempts = 0
        while (attempts < 18) {
            delay(140L)
            val frame = try {
                previewViewRef?.bitmap
            } catch (_: Exception) {
                null
            }
            if (frame != null && attempts >= 3) {
                onConsumeAutoScan()
                onCaptureAndAnalyze(downscaleForSpeed(frame, VISION_MAX_EDGE_PX), pendingPrompt)
                return@LaunchedEffect
            }
            attempts++
        }
        onConsumeAutoScan()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianDeep)
    ) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        previewViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Visibility,
                    contentDescription = null,
                    tint = ArcCyan,
                    modifier = Modifier.size(60.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "ENABLE LIVE VISION",
                    style = MaterialTheme.typography.headlineMedium,
                    color = ArcCyan,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Allow camera access so Friday can see what's in front of you and respond in real time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                LiquidGlassPrimaryButton(
                    accentColor = ArcCyan,
                    isActive = true,
                    tag = "grant_camera_permission_button",
                    onClick = onRequestCameraPermission
                ) {
                    Text(
                        text = "ALLOW CAMERA",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
                    )
                }
            }
        }

        // Subtle dark vignette at top & bottom for crisp HUD readability
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianDeep.copy(alpha = 0.62f),
                        0.22f to Color.Transparent,
                        0.62f to Color.Transparent,
                        1.0f to ObsidianDeep.copy(alpha = 0.88f)
                    )
                )
        )

        // Jarvis Gold Targeting Reticle & Live Scan Beam
        if (hasCameraPermission) {
            VisionReticleHud(isAnalyzing = isAnalyzing)
        }

        // Top HUD Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(99.dp),
                accentColor = if (isAnalyzing) StarkAmber else ArcCyan,
                elevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isAnalyzing) StarkAmber else StarkEmerald)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isAnalyzing -> "SCANNING…"
                            latencyMs != null -> "VISION · ${formatVisionMs(latencyMs)}"
                            else -> "GEMINI VISION · LIVE"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            LiquidGlassIconButton(
                icon = Icons.Filled.Close,
                contentDescription = "Close live vision",
                accentColor = StarkCrimson,
                tag = "close_vision_button",
                onClick = onClose
            )
        }

        // Bottom Reply HUD + Liquid Glass Camera Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AnimatedVisibility(
                visible = replyText.isNotBlank() || errorText != null || isAnalyzing || isListening,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LiquidGlassSurface(
                    shape = RoundedCornerShape(20.dp),
                    accentColor = if (errorText != null) StarkCrimson else ArcCyan,
                    isActive = true,
                    elevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .background(ObsidianDeep.copy(alpha = 0.72f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = when {
                                errorText != null -> "VISION ERROR"
                                isListening -> "LISTENING…"
                                isAnalyzing -> "ANALYZING FRAME…"
                                else -> "GEMINI VISION"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (errorText != null) StarkCrimson else ArcCyan
                        )
                        Text(
                            text = errorText
                                ?: replyText.ifBlank {
                                    if (isListening) "Ask what you see or say \"greet him\"…" else "Reading live scene…"
                                },
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            LiquidGlassSurface(
                shape = RoundedCornerShape(99.dp),
                accentColor = ArcCyan,
                elevation = 14.dp,
                modifier = Modifier.widthIn(max = 420.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassIconButton(
                        icon = Icons.Filled.Cameraswitch,
                        contentDescription = "Switch front or rear camera",
                        accentColor = ArcCyan,
                        tag = "vision_switch_camera_button",
                        onClick = onSwitchCamera
                    )

                    LiquidGlassPrimaryButton(
                        accentColor = if (isAnalyzing) StarkAmber else ArcCyan,
                        isActive = true,
                        tag = "vision_scan_button",
                        onClick = {
                            if (hasCameraPermission) {
                                triggerScan(pendingPrompt)
                            } else {
                                onRequestCameraPermission()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Visibility,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isAnalyzing) "SCANNING…" else "LOOK & GREET",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    LiquidGlassIconButton(
                        icon = Icons.Filled.Mic,
                        contentDescription = "Ask a question about what the camera sees",
                        accentColor = if (isListening) StarkEmerald else ArcCyan,
                        tag = "vision_mic_button",
                        onClick = onMicTap
                    )
                }
            }

            if (replyText.isBlank() && !isAnalyzing && errorText == null && hasCameraPermission) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = ObsidianDeep.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, ArcCyan.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "Tap LOOK & GREET to scan & respond in ~1 second",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VisionReticleHud(isAnalyzing: Boolean) {
    val infinite = rememberInfiniteTransition(label = "visionScan")
    val scanY by infinite.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scanBeam"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val bracketLen = 30.dp.toPx()
        val stroke = 2.5.dp.toPx()
        val color = (if (isAnalyzing) StarkAmber else ArcCyan).copy(alpha = 0.72f)
        val mx = w * 0.12f
        val top = h * 0.22f
        val bottom = h * 0.72f

        // Reticle corner brackets
        drawLine(color, Offset(mx, top), Offset(mx + bracketLen, top), stroke, StrokeCap.Round)
        drawLine(color, Offset(mx, top), Offset(mx, top + bracketLen), stroke, StrokeCap.Round)

        drawLine(color, Offset(w - mx, top), Offset(w - mx - bracketLen, top), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - mx, top), Offset(w - mx, top + bracketLen), stroke, StrokeCap.Round)

        drawLine(color, Offset(mx, bottom), Offset(mx + bracketLen, bottom), stroke, StrokeCap.Round)
        drawLine(color, Offset(mx, bottom), Offset(mx, bottom - bracketLen), stroke, StrokeCap.Round)

        drawLine(color, Offset(w - mx, bottom), Offset(w - mx - bracketLen, bottom), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - mx, bottom), Offset(w - mx, bottom - bracketLen), stroke, StrokeCap.Round)

        // Subtle center crosshair
        val cx = w / 2f
        val cy = (top + bottom) / 2f
        val cross = 12.dp.toPx()
        drawLine(color.copy(alpha = 0.4f), Offset(cx - cross, cy), Offset(cx + cross, cy), 1.5.dp.toPx())
        drawLine(color.copy(alpha = 0.4f), Offset(cx, cy - cross), Offset(cx, cy + cross), 1.5.dp.toPx())

        if (isAnalyzing) {
            val y = h * scanY
            drawLine(
                color = StarkEmerald,
                start = Offset(mx + 6.dp.toPx(), y),
                end = Offset(w - mx - 6.dp.toPx(), y),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

private fun downscaleForSpeed(src: Bitmap, maxEdge: Int): Bitmap {
    val largest = max(src.width, src.height)
    if (largest <= maxEdge) return src
    val scale = maxEdge.toFloat() / largest.toFloat()
    val w = (src.width * scale).toInt().coerceAtLeast(1)
    val h = (src.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(src, w, h, true)
}

private fun formatVisionMs(ms: Long): String {
    return if (ms < 1000L) "${ms}ms" else String.format(Locale.US, "%.1fs", ms / 1000f)
}
