package app.casinha.feature.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.casinha.feature.house.CharacterColors
import app.casinha.feature.house.HeadAccessory
import app.casinha.feature.house.HouseRenderer
import app.casinha.feature.house.HouseSim
import app.casinha.feature.house.gl.GLView
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.motion.LocalReducedMotion
import kotlin.random.Random

/**
 * O personagem do login: sorteado a cada abertura (cor e acessório), parado no lugar
 * e reagindo à pessoa. A tela diz o que está acontecendo por [GreeterControl].
 */
class GreeterControl internal constructor(internal val renderer: HouseRenderer) {
    /** Centro e meia-largura do personagem na tela, para mirar o olhar. */
    internal var center = Offset.Zero
    internal var half = 1f
    private var restX = 0f
    private var restY = 0f

    /** Algum campo de texto em foco: olha para o formulário (embaixo). */
    fun typing(on: Boolean) { restX = 0f; restY = if (on) 1f else 0f; renderer.lookX = restX; renderer.lookY = restY }
    fun shy(on: Boolean) { renderer.shy = on }
    fun wave() = renderer.wave()
    fun shake() = renderer.shake()

    internal fun lookAt(p: Offset) {
        renderer.lookX = ((p.x - center.x) / (half * 2.2f)).coerceIn(-1f, 1f)
        renderer.lookY = ((p.y - center.y) / (half * 2.2f)).coerceIn(-1f, 1f)
    }
    internal fun release() { renderer.lookX = restX; renderer.lookY = restY }
}

@Composable
fun rememberGreeter(): GreeterControl {
    val density = LocalDensity.current.density
    return remember {
        val sim = HouseSim(seed = Random.nextInt(), canUseSofa = false, stayPut = true).apply {
            color = CharacterColors.random().color
            headAccessory = HeadAccessory.entries.random()
        }
        GreeterControl(HouseRenderer(sim, HouseRenderer.pixelFor(density), compact = false, greeter = true))
    }
}

/** Liga a tela toda ao olhar do personagem: ele segue o dedo onde ele estiver. */
fun Modifier.followedBy(greeter: GreeterControl): Modifier = pointerInput(greeter) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val c = e.changes.firstOrNull() ?: continue
            if (c.pressed) greeter.lookAt(c.position) else greeter.release()
        }
    }
}

/** A bolha de vidro com o personagem. Tocar nele faz ele pular de alegria. */
@Composable
fun GreeterBubble(greeter: GreeterControl, modifier: Modifier = Modifier, size: Dp = 240.dp) {
    val reduced = LocalReducedMotion.current
    var stopped by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) stopped = true
            if (e == Lifecycle.Event.ON_START) stopped = false
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    Box(
        modifier
            .size(size)
            .onGloballyPositioned {
                val b = it.boundsInRoot()
                greeter.center = b.center
                greeter.half = b.width / 2f
            }
            .clay(ClayStyle.Card, CircleShape, Color(0xFFE4F4FF))
            .clip(CircleShape)
            .border(2.dp, Color.White, CircleShape)
            .semantics { contentDescription = "Seu novo amigo de geleia. Toque para ele pular." },
    ) {
        AndroidView(
            factory = { GLView(it, greeter.renderer) },
            update = {
                it.paused = stopped
                greeter.renderer.reducedMotion = reduced
            },
            modifier = Modifier.fillMaxSize(),
        )
        // brilho de bolha por cima do 3D
        Canvas(Modifier.fillMaxSize().pointerInput(greeter) { detectTapGestures { greeter.renderer.cheer() } }) {
            val r = this.size.minDimension / 2f
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)),
                    center = Offset(r * 0.62f, r * 0.5f), radius = r * 0.45f),
                radius = r * 0.45f, center = Offset(r * 0.62f, r * 0.5f),
            )
            drawCircle(
                Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, Color(0xFF7CC8FF).copy(alpha = 0.28f)),
                    center = Offset(r, r), radius = r),
                radius = r,
            )
        }
    }
}
