package app.casinha.ui.clay

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Uma sombra no formato do Figma: deslocamento x/y, desfoque e cor com opacidade. */
data class ClayShadow(val x: Dp, val y: Dp, val blur: Dp, val color: Color, val alpha: Float)

private fun s(x: Int, y: Int, blur: Int, hex: Long, alpha: Float) =
    ClayShadow(x.dp, y.dp, blur.dp, Color(hex), alpha)

/**
 * Estilos de efeito do Figma (página Fundamentos → "clay/…").
 * Cada estilo é uma sombra externa suave + uma luz interna no topo + uma sombra interna embaixo.
 */
enum class ClayStyle(val drop: ClayShadow?, val highlight: ClayShadow, val shade: ClayShadow) {
    Card(s(0, 14, 30, 0xFF3C6FB0, .14f), s(4, 6, 10, 0xFFFFFFFF, .9f), s(-4, -6, 14, 0xFFA9C1DD, .35f)),
    Soft(s(0, 6, 14, 0xFF3C6FB0, .12f), s(2, 3, 5, 0xFFFFFFFF, .9f), s(-2, -3, 7, 0xFFA9C1DD, .35f)),
    Primary(s(0, 14, 28, 0xFF0E67E7, .35f), s(4, 6, 12, 0xFFFFFFFF, .45f), s(-4, -8, 16, 0xFF0A4FB8, .55f)),
    Yellow(s(0, 8, 16, 0xFFE0A400, .35f), s(3, 4, 8, 0xFFFFFFFF, .6f), s(-3, -5, 10, 0xFFD99A00, .5f)),

    /** Superfície afundada (campos, filtro, card concluído). */
    Pressed(null, s(-3, -4, 8, 0xFFFFFFFF, .9f), s(4, 6, 12, 0xFFA9C1DD, .55f)),
}

/**
 * Superfície clay: sombra externa → preenchimento → luz interna → sombra interna.
 *
 * [press] vai de 0 (solto) a 1 (afundado) e é lido só na fase de desenho, então animar o
 * aperto não recompõe nada: a sombra externa some e a sombra interna escurece, como argila
 * sendo apertada.
 */
fun Modifier.clay(
    style: ClayStyle,
    shape: Shape,
    color: Color = Color.Unspecified,
    brush: Brush? = null,
    press: () -> Float = { 0f },
): Modifier {
    val drop = style.drop
    val base = if (drop == null) this else this.dropShadow(shape) {
        val p = press()
        radius = drop.blur.toPx() * (1f - 0.55f * p)
        offset = Offset(drop.x.toPx(), drop.y.toPx() * (1f - 0.7f * p))
        this.color = drop.color
        alpha = drop.alpha * (1f - 0.6f * p)
    }
    val filled = when {
        brush != null -> base.background(brush, shape)
        color != Color.Unspecified -> base.background(color, shape)
        else -> base
    }
    return filled
        .innerShadow(shape) {
            val h = style.highlight
            radius = h.blur.toPx()
            offset = Offset(h.x.toPx(), h.y.toPx())
            this.color = h.color
            alpha = h.alpha * (1f - 0.5f * press())
        }
        .innerShadow(shape) {
            val sh = style.shade
            val p = press()
            radius = sh.blur.toPx()
            // ao apertar, a sombra interna migra para o topo: o botão "afunda"
            offset = Offset(sh.x.toPx() * (1f - 2f * p), sh.y.toPx() * (1f - 2f * p))
            this.color = sh.color
            alpha = (sh.alpha + 0.25f * p).coerceAtMost(1f)
        }
}
