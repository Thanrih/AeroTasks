package app.casinha.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.casinha.ui.theme.CasinhaColors
import kotlin.math.PI
import kotlin.math.sin

/**
 * Esfera de vidro aqua: corpo translúcido, aro claro e reflexo especular no alto à esquerda.
 * É o elemento base do visual Frutiger Aero do app.
 */
fun DrawScope.aeroBubble(center: Offset, radius: Float, tint: Color = CasinhaColors.PrimarySoft, alpha: Float = 1f) {
    if (radius <= 0f || alpha <= 0f) return
    drawCircle(
        brush = Brush.radialGradient(
            0f to tint.copy(alpha = 0.18f * alpha),
            0.75f to tint.copy(alpha = 0.38f * alpha),
            1f to tint.copy(alpha = 0.62f * alpha),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
    drawCircle(Color.White.copy(alpha = 0.55f * alpha), radius, center, style = Stroke(width = radius * 0.035f + 1f))
    val hl = Offset(center.x - radius * 0.38f, center.y - radius * 0.42f)
    drawOval(
        brush = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.75f * alpha),
            1f to Color.White.copy(alpha = 0f),
            center = hl,
            radius = radius * 0.42f,
        ),
        topLeft = Offset(hl.x - radius * 0.42f, hl.y - radius * 0.28f),
        size = Size(radius * 0.84f, radius * 0.56f),
    )
}

/**
 * Bolhas decorativas do fundo (posições do Figma), derivando devagar.
 * Ciclos longos e amplitude pequena: presentes, sem disputar atenção com a lista.
 */
@Composable
fun AeroBackdrop(modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val drift = rememberInfiniteTransition(label = "backdrop")
    val a by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart), label = "a")
    val b by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(19_000, easing = LinearEasing), RepeatMode.Restart), label = "b")
    Canvas(modifier) {
        val amp = if (reduced) 0f else 10.dp.toPx()
        val ta = if (reduced) 0f else a * 2f * PI.toFloat()
        val tb = if (reduced) 0f else b * 2f * PI.toFloat()
        aeroBubble(
            center = Offset(size.width + 2.dp.toPx() + sin(ta) * amp, 0f + sin(ta * 2f + 1f) * amp * 0.6f),
            radius = 140.dp.toPx(),
        )
        aeroBubble(
            center = Offset(-4.dp.toPx() + sin(tb + 2f) * amp * 0.6f, 416.dp.toPx() + sin(tb) * amp),
            radius = 84.dp.toPx(),
        )
    }
}

/**
 * Bolhinhas que sobem e somem quando [trigger] muda (nunca na primeira composição).
 * Desenhada por cima do círculo de conclusão, sem ocupar layout.
 */
fun Modifier.bubbleBurst(trigger: Int): Modifier = composed {
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(1f) }
    var seen by remember { mutableIntStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger != seen) {
            seen = trigger
            if (!reduced) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(650, easing = Motion.EaseOut))
            }
        }
    }
    drawWithContent {
        drawContent()
        val p = progress.value
        if (p >= 1f) return@drawWithContent
        val c = Offset(size.width / 2f, size.height / 2f)
        // 5 bolhas com ângulos, alturas e tamanhos fixos (sem aleatoriedade: sempre o mesmo gesto)
        val spec = listOf(
            floatArrayOf(-0.9f, 26f, 5f), floatArrayOf(-0.35f, 22f, 3.5f), floatArrayOf(0.1f, 28f, 6f),
            floatArrayOf(0.55f, 20f, 4f), floatArrayOf(1.0f, 24f, 3f),
        )
        val fade = if (p < 0.6f) 1f else 1f - (p - 0.6f) / 0.4f
        spec.forEachIndexed { i, s ->
            val local = ((p - i * 0.04f) / 0.9f).coerceIn(0f, 1f)
            val rise = s[1].dp.toPx() * local
            val sway = sin(local * PI.toFloat() * 1.5f + i) * 6.dp.toPx() * 0.5f
            val x = c.x + s[0] * 14.dp.toPx() * local + sway
            val y = c.y - 8.dp.toPx() - rise
            aeroBubble(Offset(x, y), s[2].dp.toPx() * (0.6f + 0.4f * local), CasinhaColors.PrimaryBase, alpha = fade)
        }
    }
}

/** Faixa de brilho que atravessa o elemento uma vez; [progress] vai de 0 a 1 (>=1 = parado). */
fun Modifier.shineSweep(progress: () -> Float): Modifier = drawWithContent {
    drawContent()
    val p = progress()
    if (p <= 0f || p >= 1f) return@drawWithContent
    val band = size.width * 0.4f
    val x = -band + (size.width + band * 2f) * p
    drawRect(
        Brush.horizontalGradient(
            0f to Color.White.copy(alpha = 0f),
            0.5f to Color.White.copy(alpha = 0.55f),
            1f to Color.White.copy(alpha = 0f),
            startX = x - band / 2f,
            endX = x + band / 2f,
        ),
    )
}

/** ✓ desenhado pelo traço (Lucide "check": M20 6 9 17l-5-5), [progress] 0..1. */
@Composable
fun DrawnCheck(progress: () -> Float, color: Color, modifier: Modifier = Modifier) {
    val path = remember {
        Path().apply { moveTo(4f, 12f); lineTo(9f, 17f); lineTo(20f, 6f) }
    }
    val measure = remember { PathMeasure().apply { setPath(path, false) } }
    val segment = remember { Path() }
    Canvas(modifier) {
        val p = progress().coerceIn(0f, 1f)
        if (p <= 0f) return@Canvas
        segment.reset()
        // traço curto primeiro, depois o longo, como uma mão desenharia
        measure.getSegment(0f, measure.length * p, segment, true)
        val s = size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            drawPath(segment, color, style = Stroke(width = 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * Entrada única: sobe 14dp com fade, com atraso por [index]. Se [play] for falso
 * (já entrou antes), começa pronto: nada repete ao rolar ou voltar para a aba.
 */
fun Modifier.enterOnce(index: Int, play: Boolean): Modifier = composed {
    val reduced = LocalReducedMotion.current
    val p = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (p.value < 1f) {
            kotlinx.coroutines.delay(50L * index)
            p.animateTo(1f, tween(380, easing = Motion.EaseOut))
        }
    }
    graphicsLayer {
        alpha = p.value
        translationY = if (reduced) 0f else (1f - p.value) * 14.dp.toPx()
    }
}

// ---------- Estouro em bolha do card (concluir tarefa) ----------
// progresso 0..1: 0–0.55 o card incha como bolha de sabão; 0.55–0.75 estoura; 0.55–1 gotinhas voam.

private fun inflate(p: Float): Float = sin((p / 0.55f).coerceIn(0f, 1f) * PI.toFloat() / 2f)
private fun burst(p: Float): Float = ((p - 0.55f) / 0.2f).coerceIn(0f, 1f)

/** Deformação do card: estica mais na vertical (como bolha), balança e some ao estourar. */
fun androidx.compose.ui.graphics.GraphicsLayerScope.bubblePopTransform(p: Float) {
    if (p <= 0f) return
    val e = inflate(p)
    val b = burst(p)
    val a = (p / 0.55f).coerceIn(0f, 1f)
    val wobble = 0.02f * sin(a * PI.toFloat() * 3f) * (1f - a)
    scaleX = (1f + 0.03f * e - wobble) * (1f + 0.05f * b)
    scaleY = (1f + 0.08f * e + wobble) * (1f + 0.05f * b)
    alpha = 1f - b
}

/** Película iridescente e reflexo de bolha por cima do card enquanto ele incha. */
fun Modifier.bubbleSheen(corner: androidx.compose.ui.unit.Dp, progress: () -> Float): Modifier = drawWithContent {
    drawContent()
    val p = progress()
    if (p <= 0f) return@drawWithContent
    val s = inflate(p) * (1f - burst(p))
    if (s <= 0f) return@drawWithContent
    val r = androidx.compose.ui.geometry.CornerRadius(corner.toPx())
    drawRoundRect(
        Brush.linearGradient(
            0f to Color(0xFF8FE3FF).copy(alpha = 0.30f * s),
            0.5f to Color.White.copy(alpha = 0.05f * s),
            1f to Color(0xFFFFB3E6).copy(alpha = 0.22f * s),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        cornerRadius = r,
    )
    drawRoundRect(Color.White.copy(alpha = 0.85f * s), cornerRadius = r, style = Stroke(width = 2.dp.toPx()))
    val hl = Offset(size.width * 0.22f, size.height * 0.22f)
    drawOval(
        brush = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.7f * s),
            1f to Color.White.copy(alpha = 0f),
            center = hl,
            radius = size.height * 0.45f,
        ),
        topLeft = Offset(hl.x - size.height * 0.6f, hl.y - size.height * 0.22f),
        size = Size(size.height * 1.2f, size.height * 0.44f),
    )
}

/** Gotinhas de bolha que se espalham do contorno do card no instante do estouro. */
fun Modifier.bubblePopDroplets(progress: () -> Float): Modifier = drawWithContent {
    drawContent()
    val p = progress()
    if (p < 0.55f || p >= 1f) return@drawWithContent
    val q = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
    val ease = 1f - (1f - q) * (1f - q) * (1f - q)
    val c = Offset(size.width / 2f, size.height / 2f)
    val n = 18
    for (i in 0 until n) {
        val jitter = sin(i * 12.9898f) * 0.18f
        val ang = (i / n.toFloat()) * 2f * PI.toFloat() + jitter
        val ex = kotlin.math.cos(ang)
        val ey = sin(ang)
        val edge = Offset(c.x + ex * size.width / 2f, c.y + ey * size.height / 2f)
        val dist = (14f + 22f * ((i * 7) % 5) / 4f).dp.toPx() * ease
        val rise = -10.dp.toPx() * q // as gotas sobem um pouco, como bolhas
        val radius = (3f + ((i * 5) % 4)).dp.toPx() * (1f - 0.5f * q)
        aeroBubble(Offset(edge.x + ex * dist, edge.y + ey * dist + rise), radius, CasinhaColors.PrimaryBase, alpha = 1f - q)
    }
}
