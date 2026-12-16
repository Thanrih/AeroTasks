package app.casinha.feature.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.casinha.feature.house.CharacterColors
import app.casinha.feature.house.HeadAccessory
import app.casinha.feature.house.HouseRenderer
import app.casinha.feature.house.HouseSim
import app.casinha.feature.house.gl.GLView
import app.casinha.ui.components.Txt
import app.casinha.ui.motion.LocalReducedMotion
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Linha do tempo da abertura (ms). Três pulos da direita até o centro, cada vez mais baixos,
// pouso com amasso, o nome treme com o impacto, ele vira para a pessoa e acena.
private const val START = 250f
private const val AIR = 520f
private const val GROUND = 120f
private const val HOPS = 3
private const val LAND = START + (HOPS - 1) * (AIR + GROUND) + AIR // 2050
private const val WAVE = LAND + 260f
private const val END = 3700f
private val HOP_HEIGHTS = floatArrayOf(150f, 110f, 70f)          // dp
private val HOP_STOPS = floatArrayOf(1f, 0.45f, 0.15f, 0f)        // fração do recuo inicial

/** Onde o personagem está num instante: deslocamento e amasso. */
internal data class Pose(val x: Float, val lift: Float, val sx: Float, val sy: Float)

/** A coreografia como função pura do tempo (testável sem tela). */
internal fun pose(ms: Float, startX: Float): Pose {
    if (ms < START) return Pose(startX, 0f, 1f, 1f)
    val local = ms - START
    val cycle = AIR + GROUND
    val i = (local / cycle).toInt()
    if (i < HOPS) {
        val inCycle = local - i * cycle
        if (inCycle < AIR) {
            val p = inCycle / AIR
            val x = startX * (HOP_STOPS[i] + (HOP_STOPS[i + 1] - HOP_STOPS[i]) * p)
            val lift = HOP_HEIGHTS[i] * 4f * p * (1f - p)
            // estica quando está rápido (decolagem e queda), redondo no alto
            val sy = 1f + 0.14f * (1f - 2f * p).let { it * it }
            return Pose(x, lift, 1f / sqrt(sy), sy)
        }
        if (i < HOPS - 1) {
            val q = (inCycle - AIR) / GROUND
            val k = sin(PI.toFloat() * q)
            return Pose(startX * HOP_STOPS[i + 1], 0f, 1f + 0.18f * k, 1f - 0.22f * k)
        }
    }
    // pouso final: amasso forte que balança e assenta
    val v = ms - LAND
    val wob = 0.26f * exp(-v / 170f) * cos(v / 62f)
    return Pose(0f, 0f, 1f + wob * 0.8f, 1f - wob)
}

/**
 * Abertura: fundo branco, um personagem de geleia entra pulando, pousa sobre o nome do app
 * e dá boas-vindas. Toque pula. Com movimento reduzido, aparece parado e sai logo.
 */
@Composable
fun IntroSplash(onDone: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val done by rememberUpdatedState(onDone)
    val renderer = remember {
        val sim = HouseSim(seed = Random.nextInt(), canUseSofa = false, stayPut = true).apply {
            color = CharacterColors.random().color
            headAccessory = HeadAccessory.entries.random()
        }
        HouseRenderer(sim, HouseRenderer.pixelFor(density.density), compact = false, greeter = true).apply {
            whiteBackdrop = true
            holdWave()
        }
    }
    val clock = remember { Animatable(if (reduced) END else 0f) }
    val fade = remember { Animatable(1f) }
    val bubble = remember { Animatable(if (reduced) 1f else 0f) }
    var leaving by remember { mutableStateOf(false) }

    suspend fun leave() {
        if (leaving) return
        leaving = true
        fade.animateTo(0f, tween(320))
        done()
    }

    LaunchedEffect(Unit) {
        renderer.reducedMotion = reduced
        if (reduced) {
            delay(1100); leave(); return@LaunchedEffect
        }
        launch {
            // olha para onde pula; no pouso vira para a pessoa e acena
            renderer.lookX = -1f
            delay(LAND.toLong())
            renderer.lookX = 0f
            delay((WAVE - LAND).toLong())
            renderer.wave()
            bubble.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow))
        }
        clock.animateTo(END, tween(END.toInt(), easing = LinearEasing))
        leave()
    }

    val skip = remember { mutableStateOf(false) }
    LaunchedEffect(skip.value) { if (skip.value) leave() }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(Color.White)
            .pointerInput(Unit) { detectTapGestures { skip.value = true } }
            .semantics { contentDescription = "Abertura do Frutiger Tasks. Toque para pular." },
        contentAlignment = Alignment.Center,
    ) {
        val startX = with(density) { (maxWidth * 0.8f).toPx() }
        val charSize = 220.dp
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(charSize + 40.dp, charSize + 30.dp), contentAlignment = Alignment.BottomCenter) {
                // sombra no chão: menor e mais clara quando ele está no alto
                Canvas(Modifier.width(150.dp).height(22.dp).offset(y = 4.dp).graphicsLayer {
                    val p = pose(clock.value, startX)
                    translationX = p.x
                    val far = (p.lift / 150f).coerceIn(0f, 1f)
                    scaleX = (1f - far * 0.55f) * p.sx
                    scaleY = 1f - far * 0.4f
                    alpha = if (clock.value < START - 80f) 0f else 1f - far * 0.6f
                }) {
                    drawOval(
                        Brush.radialGradient(listOf(Color(0x33244A7A), Color.Transparent), center = Offset(size.width / 2, size.height / 2), radius = size.width / 2),
                        topLeft = Offset.Zero, size = Size(size.width, size.height),
                    )
                }
                AndroidView(
                    factory = { GLView(it, renderer) },
                    modifier = Modifier.size(charSize).graphicsLayer {
                        val p = pose(clock.value, startX)
                        translationX = p.x
                        translationY = -p.lift * density.density
                        scaleX = p.sx
                        scaleY = p.sy
                        transformOrigin = TransformOrigin(0.5f, 0.86f)
                    },
                )
                // balão de boas-vindas
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = 4.dp).graphicsLayer {
                        scaleX = bubble.value; scaleY = bubble.value; alpha = bubble.value.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.1f, 1f)
                    }
                        .shadow(10.dp, RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp), ambientColor = Color(0x33244A7A), spotColor = Color(0x33244A7A))
                        .background(CasinhaColors.PrimaryBase, RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) { Txt("Bem-vindo!", CasinhaType.Heading, Color.White) }
            }
            Wordmark(clock.value, Modifier.padding(top = 18.dp))
        }
    }
}

/** "Frutiger Tasks" letra a letra: aparece suave e cada letra treme com o pouso, do centro para fora. */
@Composable
private fun Wordmark(ms: Float, modifier: Modifier = Modifier) {
    val text = "Frutiger Tasks"
    val mid = (text.length - 1) / 2f
    Row(modifier, horizontalArrangement = Arrangement.Center) {
        text.forEachIndexed { j, c ->
            Txt(
                c.toString(),
                CasinhaType.Display.copy(fontSize = 38.sp, letterSpacing = 0.sp),
                if (j < 8) CasinhaColors.PrimaryDeep else CasinhaColors.TextStrong,
                Modifier.graphicsLayer {
                    alpha = ((ms - 150f) / 400f).coerceIn(0f, 1f)
                    val v = ms - LAND - abs(j - mid) * 28f
                    translationY = if (v > 0f) -14f * density * exp(-v / 160f) * sin(v / 48f).coerceAtLeast(-0.3f) else 0f
                },
            )
        }
    }
}
