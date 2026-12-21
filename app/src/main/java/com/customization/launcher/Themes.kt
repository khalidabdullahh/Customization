package com.customization.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size

class MinimalTheme(
    val name: String, val top: Color, val bottom: Color,
    val glow1: Color, val glow2: Color, val text: Color, val accent: Color,
    val light: Boolean = false, val scene: Int = 0
)

val MinimalThemes = listOf(
    MinimalTheme("Raat", Color(0xFF0B1026), Color(0xFF05060D), Color(0xFF3B4CCA), Color(0xFF7B2FF7), Color(0xFFF2F3FF), Color(0xFF9DB2FF)),
    MinimalTheme("Bhor", Color(0xFF2B1B3D), Color(0xFF7A3B4E), Color(0xFFFF9A62), Color(0xFFFF5E8A), Color(0xFFFFF4EC), Color(0xFFFFC49B)),
    MinimalTheme("Bon", Color(0xFF0C241C), Color(0xFF06120E), Color(0xFF1F8A5B), Color(0xFFB5C94C), Color(0xFFEEF7EF), Color(0xFFB8E0A0)),
    MinimalTheme("Kagoj", Color(0xFFF7F1E6), Color(0xFFEADFCB), Color(0xFFE8A87C), Color(0xFF9CC5B0), Color(0xFF2A2520), Color(0xFF9A4F2C), light = true),
    MinimalTheme("Pahar", Color(0xFFEFF1E6), Color(0xFFDCE5D3), Color(0xFFE9B44C), Color(0xFF52796F), Color(0xFF203029), Color(0xFF3F6656), light = true, scene = 1),
    MinimalTheme("Shagor", Color(0xFFE8F1F5), Color(0xFFCFE3EA), Color(0xFFF28C6B), Color(0xFF23788C), Color(0xFF12333D), Color(0xFF1C6374), light = true, scene = 2),
    MinimalTheme("Shondha", Color(0xFF253A66), Color(0xFFF07C7C), Color(0xFFFFD19A), Color(0xFF302A52), Color(0xFFFFF3EE), Color(0xFFFFD19A), scene = 3),
    MinimalTheme("Chand Raat", Color(0xFF101735), Color(0xFF39427A), Color(0xFFF4E9C1), Color(0xFF0A0E22), Color(0xFFF1F2FF), Color(0xFFF4E9C1), scene = 4)
)

@Composable
fun ThemeWallpaper(t: MinimalTheme) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(t.top, t.bottom)))
        fun glow(c: Color, x: Float, y: Float, r: Float) {
            val center = Offset(size.width * x, size.height * y)
            drawCircle(
                Brush.radialGradient(listOf(c.copy(alpha = 0.55f), Color.Transparent), center, size.width * r),
                size.width * r, center
            )
        }
        val w = size.width
        val h = size.height
        fun at(x: Float, y: Float) = Offset(w * x, h * y)
        // A rolling ridge from edge to edge, filled down to the bottom
        fun ridge(c: Color, y: Float, a: Float, b: Float) = drawPath(Path().apply {
            moveTo(0f, h * y)
            cubicTo(w * 0.3f, h * (y + a), w * 0.65f, h * (y + b), w, h * y)
            lineTo(w, h); lineTo(0f, h); close()
        }, c)
        fun line(c: Color, x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(c, at(x1, y1), at(x2, y2), w * 0.006f)
        when (t.scene) {
            1 -> {
                drawCircle(t.glow1, w * 0.13f, at(0.72f, 0.62f))
                ridge(t.glow2.copy(alpha = 0.45f), 0.74f, -0.12f, 0.02f)
                ridge(t.glow2.copy(alpha = 0.75f), 0.80f, 0.03f, -0.09f)
                ridge(t.glow2, 0.89f, -0.05f, 0.03f)
            }
            2 -> {
                drawCircle(t.glow1, w * 0.11f, at(0.28f, 0.66f))
                ridge(t.glow2.copy(alpha = 0.55f), 0.74f, -0.015f, 0.015f)
                drawPath(Path().apply {
                    moveTo(w * 0.66f, h * 0.67f); lineTo(w * 0.66f, h * 0.765f); lineTo(w * 0.78f, h * 0.765f); close()
                }, Color.White)
                line(t.text, 0.59f, 0.775f, 0.80f, 0.775f)
                ridge(t.glow2, 0.84f, 0.025f, -0.025f)
                for ((x, y) in listOf(0.55f to 0.56f, 0.66f to 0.53f, 0.74f to 0.58f)) {
                    line(t.text, x - 0.025f, y - 0.006f, x, y)
                    line(t.text, x, y, x + 0.025f, y - 0.006f)
                }
            }
            3 -> {
                drawCircle(t.glow1, w * 0.2f, at(0.5f, 0.76f))
                ridge(t.glow2.copy(alpha = 0.6f), 0.78f, -0.07f, 0.04f)
                ridge(t.glow2, 0.87f, 0.02f, -0.07f)
                for (x in listOf(0.14f, 0.23f, 0.84f)) {
                    line(t.glow2, x, 0.78f, x, 0.90f)
                    drawCircle(t.glow2, w * 0.045f, at(x, 0.79f))
                }
            }
            4 -> {
                drawCircle(t.glow1, w * 0.12f, at(0.74f, 0.58f))
                drawCircle(Color(0xFF242C5A), w * 0.11f, at(0.69f, 0.565f))
                for (i in 1..24) drawCircle(t.glow1, w * 0.004f, at((i * 37 % 100) / 100f, (i * 53 % 60) / 100f))
                listOf(0.82f, 0.77f, 0.85f, 0.80f, 0.74f, 0.83f, 0.79f).forEachIndexed { i, y ->
                    drawRect(t.glow2, at(i / 7f, y), Size(w / 7f + 1f, h * (1f - y)))
                    drawRect(t.glow1, at(i / 7f + 0.05f, y + 0.04f), Size(w * 0.025f, w * 0.035f))
                }
            }
            else -> {
                glow(t.glow1, 0.95f, 0.18f, 0.9f)
                glow(t.glow2, 0.05f, 0.82f, 1.0f)
            }
        }
    }
}
