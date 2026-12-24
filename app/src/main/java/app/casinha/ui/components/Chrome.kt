package app.casinha.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.Motion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

private val Pill = RoundedCornerShape(percent = 50)

/** Botão da topbar que troca de casa (sala). */
@Composable
fun HousePill(name: String, emoji: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Row(
        modifier = modifier
            .clayClick(source, press, label = "Trocar de casa", onClick = onClick)
            .clay(ClayStyle.Soft, Pill, CasinhaColors.SurfaceCard, press = { press.value })
            .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clay(ClayStyle.Pressed, CircleShape, CasinhaColors.PrimaryTint),
            contentAlignment = Alignment.Center,
        ) {
            Txt(emoji, CasinhaType.Body.copy(fontSize = CasinhaType.Heading.fontSize), CasinhaColors.TextStrong)
        }
        Txt(name, CasinhaType.Heading, CasinhaColors.TextStrong, maxLines = 1)
        Glyph(CasinhaIcons.ChevronDown, CasinhaColors.TextMuted, 18.dp)
    }
}

/**
 * Campo fixo acima da navbar: digitar + Enter (ou +) cria o item.
 * Com [onVoice], aparece o microfone: segure, fale e solte para incluir.
 */
@Composable
fun QuickAdd(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    onVoice: ((String) -> Unit)? = null,
) {
    // null = sem ouvir; "" = ouvindo, nada reconhecido ainda
    var heard by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hint) { if (hint != null) { kotlinx.coroutines.delay(2800); hint = null } }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    AnimatedVisibility(visible = hint != null, enter = fadeIn(), exit = fadeOut()) {
        var last by remember { mutableStateOf("") }
        hint?.let { last = it }
        Txt(
            last,
            CasinhaType.Caption,
            CasinhaColors.TextStrong,
            modifier = Modifier
                .clay(ClayStyle.Soft, Pill, CasinhaColors.SurfaceCard)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clay(ClayStyle.Card, Pill, CasinhaColors.SurfaceCard)
            .padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicTextField(
            value = heard ?: value,
            onValueChange = { if (heard == null) onValueChange(it.take(120)) },
            readOnly = heard != null,
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = CasinhaType.BodyRegular.copy(color = CasinhaColors.TextStrong),
            cursorBrush = SolidColor(CasinhaColors.PrimaryBase),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            decorationBox = { inner ->
                Box {
                    when {
                        heard == "" -> Txt("Ouvindo… pause para o próximo", CasinhaType.BodyRegular, CasinhaColors.PrimaryDeep)
                        heard == null && value.isEmpty() -> Txt(placeholder, CasinhaType.BodyRegular, CasinhaColors.TextMuted, maxLines = 1)
                    }
                    inner()
                }
            },
        )
        if (onVoice != null) {
            VoiceHoldButton(
                onPartial = { heard = it },
                onHeard = {
                    onVoice(it)
                    hint = "Incluído: ${it.replaceFirstChar { c -> c.uppercase() }}"
                },
                onHint = { hint = it },
            )
        }
        val source = remember { MutableInteractionSource() }
        val press = rememberPress(source)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clayClick(source, press, label = "Adicionar", scaleDepth = 0.08f, onClick = onSubmit)
                .clay(ClayStyle.Primary, CircleShape, CasinhaColors.PrimaryBase, press = { press.value }),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(CasinhaIcons.Plus, CasinhaColors.OnPrimary, 22.dp, description = "Adicionar")
        }
    }
    }
}

enum class AppTab(val label: String, val icon: ImageVector) {
    Tarefas("Tarefas", CasinhaIcons.ListChecks),
    Compras("Compras", CasinhaIcons.Cart),
    Perfil("Perfil", CasinhaIcons.User),
}

/**
 * Navbar flutuante.
 *
 * Cada aba tem uma fração de abertura (0 = só ícone, 1 = pílula com texto) animada pela
 * mesma mola. Larguras, posições e a pílula saem dessas frações num layout próprio, então
 * tudo anda em sincronia e só as fases de layout/desenho trabalham a cada quadro
 * (nenhuma recomposição, nenhuma mola reiniciada no meio do caminho).
 */
@Composable
fun NavBar(selected: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    val tabs = AppTab.entries
    val open = remember { tabs.map { Animatable(if (it == selected) 1f else 0f) } }
    LaunchedEffect(selected) {
        tabs.forEachIndexed { i, tab ->
            launch { open[i].animateTo(if (tab == selected) 1f else 0f, NavSpring) }
        }
    }

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .clay(ClayStyle.Card, RoundedCornerShape(36.dp), CasinhaColors.SurfaceCard)
            .padding(10.dp),
        content = {
            GlossPill(Modifier)
            tabs.forEachIndexed { i, tab ->
                NavItem(tab, fraction = { open[i].value }, onClick = { onSelect(tab) })
            }
        },
    ) { measurables, constraints ->
        val h = 52.dp.roundToPx()
        val collapsed = 54.dp.roundToPx()
        val items = measurables.drop(1)
        val expanded = items.map { it.maxIntrinsicWidth(h).coerceAtLeast(collapsed) }
        val f = open.map { it.value.coerceIn(0f, 1.2f) }
        val widths = items.indices.map { i -> (collapsed + (expanded[i] - collapsed) * f[i]).roundToInt() }
        val full = constraints.maxWidth
        val gap = ((full - widths.sum()).coerceAtLeast(0)) / (items.size - 1).toFloat()
        val xs = FloatArray(items.size)
        var x = 0f
        widths.forEachIndexed { i, w -> xs[i] = x; x += w + gap }
        // a pílula é a média das abas ponderada pela abertura: acompanha a troca sem saltos
        val total = f.sum().coerceAtLeast(0.0001f)
        val pillX = items.indices.sumOf { (xs[it] * f[it]).toDouble() }.toFloat() / total
        val pillW = items.indices.sumOf { (widths[it] * f[it]).toDouble() }.toFloat() / total
        val pill = measurables[0].measure(Constraints.fixed(pillW.roundToInt().coerceAtLeast(1), h))
        val placeables = items.mapIndexed { i, m -> m.measure(Constraints.fixed(widths[i], h)) }
        layout(full, h) {
            pill.place(pillX.roundToInt(), 0)
            placeables.forEachIndexed { i, p -> p.place(xs[i].roundToInt(), 0) }
        }
    }
}

private val NavSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 380f)

/**
 * Pílula aqua de vidro: degradê, reflexo no topo e sombra por hardware (elevation).
 * Nada aqui depende de desfoque recalculado, então mudar a largura a cada quadro é barato.
 */
@Composable
private fun GlossPill(modifier: Modifier) {
    Box(
        modifier
            .graphicsLayer {
                shape = Pill
                shadowElevation = 10.dp.toPx()
                spotShadowColor = CasinhaColors.PrimaryDeep
                ambientShadowColor = CasinhaColors.PrimaryDeep
                clip = true
            }
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF5BB8FF), CasinhaColors.PrimaryBase, Color(0xFF1F7FEF))))
                val r = size.height / 2f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.55f),
                        1f to Color.White.copy(alpha = 0f),
                        startY = 0f,
                        endY = size.height * 0.5f,
                    ),
                    topLeft = Offset(size.height * 0.28f, size.height * 0.07f),
                    size = Size((size.width - size.height * 0.56f).coerceAtLeast(0f), size.height * 0.42f),
                    cornerRadius = CornerRadius(r * 0.5f),
                )
            },
    )
}

@Composable
private fun NavItem(tab: AppTab, fraction: () -> Float, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(
        Modifier
            .clipToBounds()
            .clayClick(source, press, label = tab.label, scaleDepth = 0.06f, onClick = onClick)
            .semantics { contentDescription = tab.label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .padding(start = 16.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                // dois ícones sobrepostos trocam por opacidade: a cor muda só no desenho
                Glyph(tab.icon, CasinhaColors.TextMuted, 22.dp, Modifier.graphicsLayer { alpha = 1f - fraction().coerceIn(0f, 1f) })
                Glyph(tab.icon, CasinhaColors.OnPrimary, 22.dp, Modifier.graphicsLayer { alpha = fraction().coerceIn(0f, 1f) })
            }
            Spacer(Modifier.width(8.dp))
            Txt(
                tab.label,
                CasinhaType.Body,
                CasinhaColors.OnPrimary,
                Modifier.graphicsLayer {
                    val f = fraction().coerceIn(0f, 1f)
                    alpha = ((f - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    translationX = (1f - f) * -6.dp.toPx()
                },
                maxLines = 1,
            )
        }
    }
}

/** Aviso escuro com ação (ex.: "Você pegou … · Desfazer"). */
@Composable
fun ActionToast(icon: ImageVector, message: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clay(ClayStyle.Soft, RoundedCornerShape(18.dp), CasinhaColors.TextStrong)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph(icon, CasinhaColors.AccentYellow, 18.dp)
        Txt(message, CasinhaType.Body, CasinhaColors.OnPrimary, Modifier.weight(1f), maxLines = 1)
        val source = remember { MutableInteractionSource() }
        val press = rememberPress(source)
        Box(
            Modifier
                .clayClick(source, press, label = action, onClick = onAction)
                .height(48.dp)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Txt(action, CasinhaType.Body, CasinhaColors.AccentYellow)
        }
    }
}

/** Coluna inferior fixa (aviso + campo rápido + navbar) sobre um degradê do fundo. */
@Composable
fun BottomChrome(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 40.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}
