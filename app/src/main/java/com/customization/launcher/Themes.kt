package com.customization.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

class MinimalTheme(
    val name: String, val top: Color, val bottom: Color,
    val glow1: Color, val glow2: Color, val text: Color, val accent: Color,
    val light: Boolean = false
)

val MinimalThemes = listOf(
    MinimalTheme("Raat", Color(0xFF0B1026), Color(0xFF05060D), Color(0xFF3B4CCA), Color(0xFF7B2FF7), Color(0xFFF2F3FF), Color(0xFF9DB2FF)),
    MinimalTheme("Bhor", Color(0xFF2B1B3D), Color(0xFF7A3B4E), Color(0xFFFF9A62), Color(0xFFFF5E8A), Color(0xFFFFF4EC), Color(0xFFFFC49B)),
    MinimalTheme("Bon", Color(0xFF0C241C), Color(0xFF06120E), Color(0xFF1F8A5B), Color(0xFFB5C94C), Color(0xFFEEF7EF), Color(0xFFB8E0A0)),
    MinimalTheme("Kagoj", Color(0xFFF7F1E6), Color(0xFFEADFCB), Color(0xFFE8A87C), Color(0xFF9CC5B0), Color(0xFF2A2520), Color(0xFF9A4F2C), light = true)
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
        glow(t.glow1, 0.95f, 0.18f, 0.9f)
        glow(t.glow2, 0.05f, 0.82f, 1.0f)
    }
}
