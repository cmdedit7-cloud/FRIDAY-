package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.GeminiBlue
import com.example.ui.theme.GeminiCyan
import com.example.ui.theme.GeminiViolet

/**
 * Gemini-styled cool frosted obsidian surface with subtle specular sheen and blue-violet rim.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(99.dp),
    accentColor: Color = ArcCyan,
    tintAlpha: Float = 0.14f,
    isActive: Boolean = false,
    elevation: Dp = 8.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val borderBrush = remember(accentColor, isActive) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = if (isActive) 0.44f else 0.22f),
                0.4f to accentColor.copy(alpha = if (isActive) 0.70f else 0.30f),
                0.75f to GeminiViolet.copy(alpha = if (isActive) 0.42f else 0.16f),
                1.0f to Color.White.copy(alpha = if (isActive) 0.24f else 0.12f)
            )
        )
    }

    val fillBrush = remember(accentColor, tintAlpha, isActive) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to (if (isActive) accentColor.copy(alpha = 0.28f) else Color(0xFF262013).copy(alpha = 0.88f)),
                0.5f to (if (isActive) GeminiViolet.copy(alpha = 0.18f) else Color(0xFF1A150C).copy(alpha = 0.90f)),
                1.0f to (if (isActive) Color(0xFF141008).copy(alpha = 0.92f) else Color(0xFF120E07).copy(alpha = 0.94f))
            )
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = ripple(color = accentColor.copy(alpha = 0.38f)),
            role = Role.Button,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = GeminiBlue.copy(alpha = 0.22f),
                spotColor = GeminiViolet.copy(alpha = 0.28f)
            )
            .clip(shape)
            .background(fillBrush)
            .drawBehind {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isActive) 0.16f else 0.08f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.46f
                    ),
                    topLeft = Offset(size.width * 0.06f, 1.5f),
                    size = Size(size.width * 0.88f, size.height * 0.40f),
                    cornerRadius = CornerRadius(size.height * 0.40f, size.height * 0.40f)
                )
            }
            .border(
                border = BorderStroke(if (isActive) 1.25.dp else 1.0.dp, borderBrush),
                shape = shape
            )
            .then(clickableModifier),
        content = content
    )
}

@Composable
fun LiquidGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    accentColor: Color = ArcCyan,
    isActive: Boolean = false,
    tag: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        shape = CircleShape,
        accentColor = accentColor,
        isActive = isActive,
        elevation = 2.dp,
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .then(if (tag.isNotBlank()) Modifier.testTag(tag) else Modifier)
            .semantics { this.contentDescription = contentDescription }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isActive) Color.White else accentColor,
            modifier = Modifier
                .align(Alignment.Center)
                .size(21.dp)
        )
    }
}

@Composable
fun LiquidGlassPrimaryButton(
    accentColor: Color,
    isActive: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val activeFill = remember(accentColor, isActive) {
        if (isActive) {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to accentColor.copy(alpha = 0.92f),
                    0.55f to accentColor.copy(alpha = 0.78f),
                    1.0f to accentColor.copy(alpha = 0.68f)
                )
            )
        } else {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to GeminiCyan,
                    0.48f to GeminiBlue,
                    1.0f to GeminiViolet
                )
            )
        }
    }
    val borderBrush = remember(accentColor, isActive) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = if (isActive) 0.55f else 0.45f),
                0.5f to accentColor.copy(alpha = 0.65f),
                1.0f to Color.White.copy(alpha = 0.25f)
            )
        )
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pillShape = RoundedCornerShape(99.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .heightIn(min = 52.dp)
            .shadow(
                elevation = if (isActive) 12.dp else 10.dp,
                shape = pillShape,
                ambientColor = GeminiBlue.copy(alpha = 0.40f),
                spotColor = GeminiViolet.copy(alpha = 0.48f)
            )
            .clip(pillShape)
            .background(activeFill)
            .drawBehind {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isActive) 0.20f else 0.26f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.48f
                    ),
                    topLeft = Offset(size.width * 0.06f, 2f),
                    size = Size(size.width * 0.88f, size.height * 0.42f),
                    cornerRadius = CornerRadius(size.height * 0.42f, size.height * 0.42f)
                )
            }
            .border(BorderStroke(1.1.dp, borderBrush), pillShape)
            .testTag(tag)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.35f)),
                role = Role.Button,
                onClick = onClick
            ),
        content = content
    )
}
