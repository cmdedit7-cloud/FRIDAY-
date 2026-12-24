package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.GeminiBlue
import com.example.ui.theme.GeminiCyan
import com.example.ui.theme.GeminiRose
import com.example.ui.theme.GeminiViolet
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianDeep

/**
 * Ultra-clean warm obsidian backdrop with soft radiant golden yellow, amber & champagne ambient blooms.
 */
@Composable
fun HudBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ObsidianDeep, ObsidianBg, Color(0xFF141007))
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Soft upper-left Golden Yellow ambient bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GeminiBlue.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.28f, size.height * 0.34f),
                    radius = size.maxDimension * 0.52f
                ),
                radius = size.maxDimension * 0.52f,
                center = Offset(size.width * 0.28f, size.height * 0.34f)
            )
            // Soft center-right Amber Gold bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GeminiViolet.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.72f, size.height * 0.44f),
                    radius = size.maxDimension * 0.50f
                ),
                radius = size.maxDimension * 0.50f,
                center = Offset(size.width * 0.72f, size.height * 0.44f)
            )
            // Subtle bottom Champagne Gold horizon glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        GeminiCyan.copy(alpha = 0.11f),
                        GeminiRose.copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.94f),
                    radius = size.maxDimension * 0.52f
                ),
                radius = size.maxDimension * 0.52f,
                center = Offset(size.width * 0.5f, size.height * 0.94f)
            )
        }
        content()
    }
}
