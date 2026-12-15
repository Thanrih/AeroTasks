package app.casinha.feature.house

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Cores do personagem geradas a partir de UMA cor base, para a cor ser editável depois.
 * A parte de baixo do corpo "brilha" num tom vizinho (aqua → lima), como gelatina iluminada.
 */
data class JellyPalette(
    val base: Color,
    val light: Color,
    val deep: Color,
    val glow: Color,
    val eye: Color,
) {
    companion object {
        fun from(base: Color): JellyPalette {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(base.toArgb(), hsv)
            val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
            fun c(hue: Float, sat: Float, value: Float) =
                Color.hsv(((hue % 360f) + 360f) % 360f, sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
            return JellyPalette(
                base = base,
                light = c(h, s * 0.60f, v + 0.16f),
                deep = c(h + 8f, s * 1.1f, v * 0.62f),
                glow = c(h - 32f, s * 0.95f + 0.05f, v + 0.06f),
                eye = c(h, 0.85f, 0.26f),
            )
        }
    }
}

internal fun lerp(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)
