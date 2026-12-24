package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.GeminiBlue
import com.example.ui.theme.GeminiCyan
import com.example.ui.theme.GeminiRose
import com.example.ui.theme.GeminiViolet
import com.example.ui.theme.StarkCrimson
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class SpherePhase {
    STANDBY,
    LISTENING,
    THINKING,
    SPEAKING,
    EXECUTING,
    ERROR
}

private data class LightMote(
    val angleOffset: Float,
    val radiusFactor: Float,
    val speed: Float,
    val sizeDp: Float,
    val depthBias: Float,
    val verticalTilt: Float,
    val phaseSeed: Float
)

/**
 * Gemini Live-inspired luminous aurora orb with soft blue/violet/cyan/rose harmonic rings
 * and smooth voice-reactive breathing motion (zero offscreen masks for 60fps fluidity).
 */
@Composable
fun FridayNeuralSphere(
    phase: SpherePhase,
    audioLevel: Float,
    pulseKey: Int,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sphereSize: Dp = 300.dp
) {
    val targetGlow = when (phase) {
        SpherePhase.STANDBY -> GeminiBlue
        SpherePhase.LISTENING -> GeminiCyan
        SpherePhase.THINKING -> GeminiViolet
        SpherePhase.SPEAKING -> Color(0xFFFFE57F)
        SpherePhase.EXECUTING -> GeminiRose
        SpherePhase.ERROR -> StarkCrimson
    }
    val targetSecondary = when (phase) {
        SpherePhase.STANDBY -> GeminiViolet
        SpherePhase.LISTENING -> GeminiBlue
        SpherePhase.THINKING -> GeminiRose
        SpherePhase.SPEAKING -> GeminiCyan
        SpherePhase.EXECUTING -> GeminiViolet
        SpherePhase.ERROR -> Color(0xFFFF8A80)
    }

    val glowColor by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = tween(durationMillis = 360),
        label = "geminiGlow"
    )
    val secondaryColor by animateColorAsState(
        targetValue = targetSecondary,
        animationSpec = tween(durationMillis = 360),
        label = "geminiSecondary"
    )

    val smoothedAudio by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80),
        label = "geminiAudio"
    )

    val shockwave = remember { Animatable(1f) }
    LaunchedEffect(pulseKey, phase) {
        if (pulseKey > 0 || phase == SpherePhase.EXECUTING || phase == SpherePhase.LISTENING) {
            shockwave.snapTo(0f)
            shockwave.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "geminiOrbAnim")
    val slowSpin by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "slowSpin"
    )
    val reverseSpin by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "reverseSpin"
    )
    val fastSpin by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fastSpin"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    val motes = remember {
        val rng = Random(19)
        List(28) {
            LightMote(
                angleOffset = rng.nextFloat() * 360f,
                radiusFactor = 0.36f + rng.nextFloat() * 0.54f,
                speed = 0.35f + rng.nextFloat() * 0.85f,
                sizeDp = 1.0f + rng.nextFloat() * 2.0f,
                depthBias = rng.nextFloat(),
                verticalTilt = (rng.nextFloat() - 0.5f) * 0.5f,
                phaseSeed = rng.nextFloat() * (2f * PI.toFloat())
            )
        }
    }
    val backMotes = remember(motes) { motes.filter { it.depthBias < 0.5f } }
    val frontMotes = remember(motes) { motes.filter { it.depthBias >= 0.5f } }
    val auraPath = remember { Path() }

    val energy = when (phase) {
        SpherePhase.LISTENING -> 0.30f + smoothedAudio * 0.70f
        SpherePhase.SPEAKING -> 0.36f + (sin(wavePhase * 2.6f) * 0.5f + 0.5f) * 0.52f
        SpherePhase.THINKING, SpherePhase.EXECUTING -> 0.44f + breath * 0.32f
        SpherePhase.ERROR -> 0.28f + breath * 0.28f
        SpherePhase.STANDBY -> 0.12f + breath * 0.14f
    }

    val coreScale = 0.78f + when (phase) {
        SpherePhase.LISTENING -> 0.03f + smoothedAudio * 0.10f
        SpherePhase.SPEAKING -> 0.04f + (sin(wavePhase * 2.4f) * 0.5f + 0.5f) * 0.065f
        SpherePhase.THINKING, SpherePhase.EXECUTING -> 0.035f + breath * 0.055f
        SpherePhase.ERROR -> 0.02f + breath * 0.04f
        SpherePhase.STANDBY -> breath * 0.03f
    }

    val baseRotation = if (phase == SpherePhase.THINKING || phase == SpherePhase.EXECUTING) fastSpin else slowSpin
    val secondaryRotation = if (phase == SpherePhase.THINKING || phase == SpherePhase.EXECUTING) -fastSpin * 0.75f else reverseSpin

    val orbPainter = painterResource(id = R.drawable.orb_golden_yellow_1798097160802)
    val errorTint = if (phase == SpherePhase.ERROR) ColorFilter.tint(Color(0xFFFF8A80), BlendMode.Modulate) else null
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sphereSize)
            .testTag("friday_sphere_button")
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = sphereSize * 0.48f),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        // Layer 1: Soft diffused Gemini aurora halo + background starlight motes
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = 0.36f + energy * 0.22f),
                        secondaryColor.copy(alpha = 0.18f + energy * 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                radius = maxR,
                center = center
            )

            drawMotes(backMotes, center, maxR, slowSpin, wavePhase, energy, secondaryColor)
        }

        // Layer 2: Smooth luminous Gemini Aurora Orb (fast hardware-clipped circle)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize(0.76f)
                .clip(CircleShape)
        ) {
            Image(
                painter = orbPainter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = errorTint,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = (coreScale / 0.76f) * 1.24f
                        scaleY = (coreScale / 0.76f) * 1.24f
                        rotationZ = baseRotation * 0.35f
                        alpha = 0.98f
                    }
            )
            // Soft counter-rotating aurora veil for flowing iridescent motion
            Image(
                painter = orbPainter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = errorTint,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = (coreScale / 0.76f) * 1.18f
                        scaleY = (coreScale / 0.76f) * 1.18f
                        rotationZ = secondaryRotation * 0.28f
                        alpha = 0.22f + energy * 0.18f
                    }
            )
        }

        // Layer 3: Voice-reactive fluid aurora waveform ring, subtle shockwave & front motes
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            val sphereR = maxR * (0.76f * coreScale + 0.08f)

            val waveProgress = shockwave.value
            if (waveProgress < 0.99f) {
                val waveR = sphereR + (maxR - sphereR) * waveProgress * 1.10f
                drawCircle(
                    brush = Brush.linearGradient(listOf(glowColor, secondaryColor)),
                    radius = waveR,
                    center = center,
                    alpha = (1f - waveProgress) * 0.65f,
                    style = Stroke(width = (1f - waveProgress) * 4.5f + 0.8f)
                )
            }

            // Smooth iridescent Gemini acoustic wave border
            drawAcousticAura(
                path = auraPath,
                center = center,
                baseRadius = sphereR * 1.10f,
                amplitude = maxR * (0.010f + energy * 0.052f),
                wavePhase = wavePhase,
                primary = glowColor,
                secondary = secondaryColor,
                alpha = when (phase) {
                    SpherePhase.LISTENING, SpherePhase.SPEAKING -> 0.82f
                    SpherePhase.THINKING, SpherePhase.EXECUTING -> 0.62f
                    else -> 0.24f
                },
                strokeWidth = if (phase == SpherePhase.LISTENING || phase == SpherePhase.SPEAKING) 2.8f else 1.5f
            )

            // Crisp soft white inner spark pulse during speech/listening
            if (phase == SpherePhase.SPEAKING || phase == SpherePhase.LISTENING) {
                val corePulseR = maxR * (0.14f + energy * 0.11f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f + energy * 0.24f),
                            glowColor.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = corePulseR
                    ),
                    radius = corePulseR,
                    center = center,
                    blendMode = BlendMode.Plus
                )
            }

            drawMotes(frontMotes, center, maxR, slowSpin, wavePhase, energy, glowColor)
        }
    }
}

private fun DrawScope.drawAcousticAura(
    path: Path,
    center: Offset,
    baseRadius: Float,
    amplitude: Float,
    wavePhase: Float,
    primary: Color,
    secondary: Color,
    alpha: Float,
    strokeWidth: Float
) {
    val segments = 64
    path.reset()
    for (i in 0..segments) {
        val theta = (i.toFloat() / segments.toFloat()) * (2.0 * PI)
        val wave = sin(theta * 4.0 + wavePhase * 2.0) * 0.58 +
            cos(theta * 7.0 - wavePhase * 2.6) * 0.42
        val r = baseRadius + (wave * amplitude).toFloat()
        val x = center.x + (r * cos(theta)).toFloat()
        val y = center.y + (r * sin(theta)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    val strokeBrush = Brush.linearGradient(
        colors = listOf(primary.copy(alpha = alpha), secondary.copy(alpha = alpha))
    )
    drawPath(
        path = path,
        brush = strokeBrush,
        alpha = 0.26f,
        style = Stroke(width = strokeWidth * 3.0f, cap = StrokeCap.Round)
    )
    drawPath(
        path = path,
        brush = strokeBrush,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawMotes(
    motes: List<LightMote>,
    center: Offset,
    maxR: Float,
    angleDeg: Float,
    wavePhase: Float,
    energy: Float,
    color: Color
) {
    motes.forEach { p ->
        val angleRad = ((p.angleOffset + angleDeg * p.speed) * PI / 180.0)
        val r = maxR * (p.radiusFactor + sin(wavePhase + p.phaseSeed) * 0.025f)
        val x = center.x + (r * cos(angleRad)).toFloat()
        val y = center.y + (r * sin(angleRad) * (0.48f + p.verticalTilt)).toFloat()
        val twinkle = (sin(wavePhase * 2.0f + p.phaseSeed) * 0.5f + 0.5f)
        val alpha = (0.14f + twinkle * 0.50f) * (0.60f + energy * 0.45f)
        val px = p.sizeDp.dp.toPx() * (0.85f + energy * 0.30f)
        drawCircle(
            color = color.copy(alpha = alpha * 0.32f),
            radius = px * 2.4f,
            center = Offset(x, y)
        )
        drawCircle(
            color = Color.White.copy(alpha = alpha * 0.88f),
            radius = px * 0.65f,
            center = Offset(x, y)
        )
    }
}
