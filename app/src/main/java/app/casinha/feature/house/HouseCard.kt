package app.casinha.feature.house

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.casinha.feature.house.gl.GLView
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import app.casinha.ui.motion.LocalReducedMotion
import kotlin.math.abs

private val CardShape = RoundedCornerShape(26.dp)

/**
 * A cena 3D num TextureView. Toques viram raios na cena (personagem, sofá, chão);
 * Pinça aproxima do personagem; com [orbit], arrastar na horizontal gira a câmera.
 * Para de desenhar com o app em
 * segundo plano ou quando [paused].
 */
@Composable
fun HouseViewport(sim: HouseSim, compact: Boolean, paused: Boolean, orbit: Boolean, modifier: Modifier = Modifier, portrait: Boolean = false) {
    val density = LocalDensity.current.density
    val reducedMotion = LocalReducedMotion.current
    val renderer = remember(sim, compact, density, portrait) { HouseRenderer(sim, HouseRenderer.pixelFor(density), compact, portrait) }
    var view by remember { mutableStateOf<GLView?>(null) }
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
    Box(modifier) {
        AndroidView(
            factory = { ctx -> GLView(ctx, renderer).also { view = it } },
            update = {
                it.paused = paused || stopped
                renderer.reducedMotion = reducedMotion
            },
            modifier = Modifier.fillMaxSize(),
        )
        val gestures = Modifier.pointerInput(renderer) {
            detectTapGestures { o -> if (!portrait) view?.queueOnGl { renderer.tap(o.x, o.y) } }
        }.pointerInput(renderer, orbit, density) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var pinching = false
                var dragging = false
                var horizontal = 0f
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.isConsumed }) break
                    if (event.changes.count { it.pressed } >= 2) {
                        pinching = true
                        val zoom = event.calculateZoom()
                        if (!portrait) view?.queueOnGl { renderer.zoomBy(zoom) }
                    } else if (orbit && !pinching) {
                        val dx = event.calculatePan().x
                        horizontal += dx
                        val wasDragging = dragging
                        if (abs(horizontal) > viewConfiguration.touchSlop) dragging = true
                        if (dragging) {
                            val delta = (if (wasDragging) dx else horizontal) / density
                            view?.queueOnGl { renderer.rotateBy(delta) }
                        }
                    }
                    // Once a pinch starts, lifting one finger must not trigger a tap or orbit.
                    if (pinching || dragging) event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
        Box(Modifier.fillMaxSize().then(gestures))
    }
}

/**
 * Card "Minha casa": no lugar da barra de progresso, a casinha 3D viva.
 * O botão do canto abre a mesma cena em tela cheia (o estado é um só).
 */
@Composable
fun HouseCard(sim: HouseSim, done: Int, total: Int, paused: Boolean, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(190.dp)
            .clay(ClayStyle.Soft, CardShape, Color(0xFFDDF3FF))
            .padding(3.dp)
            .clip(RoundedCornerShape(23.dp))
            .border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(23.dp)),
    ) {
        HouseViewport(sim, compact = true, paused = paused, orbit = false, modifier = Modifier.fillMaxSize())
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HouseChip(done, total)
            GlassButton(CasinhaIcons.Expand, "Abrir a casinha em tela cheia", onExpand)
        }
    }
}

/** Editor is reachable from the top toolbar, keeping the game canvas clear. */
@Composable
fun HouseFullscreen(sim: HouseSim, done: Int, total: Int, onClose: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing) {
        CharacterEditor(sim, onClose = { editing = false })
        return
    }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color(0xFF7FD0FF))) {
        HouseViewport(sim, compact = false, paused = false, orbit = true, modifier = Modifier.fillMaxSize())
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HouseChip(done, total)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CharacterEditButton { editing = true }
                GlassButton(CasinhaIcons.Collapse, "Fechar a casinha", onClose)
            }
        }
    }
}

@Composable
private fun HouseChip(done: Int, total: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(Color(0xFF2C8FD6).copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(percent = 50))
                .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Glyph(CasinhaIcons.House, Color.White, 17.dp)
            Txt("Minha casa", CasinhaType.Body, Color.White)
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.White.copy(alpha = 0.78f))
                .padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(CasinhaColors.MintInk))
            Txt("$done de $total na semana", CasinhaType.Label, CasinhaColors.TextStrong)
        }
    }
}

@Composable
private fun GlassButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(
        Modifier
            .size(44.dp)
            .clayClick(source, press, label = label, scaleDepth = 0.08f, onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.35f))
            .border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, Color.White, 20.dp, description = label)
    }
}

@Composable
private fun CharacterEditButton(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Row(
        Modifier.semantics { contentDescription = "Editar personagem" }
            .clayClick(source, press, label = "Editar personagem", onClick = onClick)
            .clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.8f))
            .border(1.dp, Color.White, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Glyph(CasinhaIcons.User, CasinhaColors.PrimaryDeep, 18.dp)
        Txt("Editar", CasinhaType.Caption, CasinhaColors.PrimaryDeep)
    }
}
