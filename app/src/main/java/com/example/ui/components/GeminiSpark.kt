package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GeminiBlue
import com.example.ui.theme.GeminiCyan
import com.example.ui.theme.GeminiRose
import com.example.ui.theme.GeminiViolet

/**
 * Crisp 4-point Gemini aurora star spark rendered cleanly with a smooth vector Path.
 */
@Composable
fun GeminiSpark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tintBrush: Brush? = null
) {
    val path = remember { Path() }
    val defaultBrush = remember {
        Brush.linearGradient(
            colors = listOf(GeminiCyan, GeminiBlue, GeminiViolet, GeminiRose)
        )
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val waist = w * 0.14f

        path.reset()
        path.moveTo(cx, 0f)
        path.quadraticTo(cx + waist, cy - waist, w, cy)
        path.quadraticTo(cx + waist, cy + waist, cx, h)
        path.quadraticTo(cx - waist, cy + waist, 0f, cy)
        path.quadraticTo(cx - waist, cy - waist, cx, 0f)
        path.close()

        drawPath(
            path = path,
            brush = tintBrush ?: defaultBrush
        )
    }
}
