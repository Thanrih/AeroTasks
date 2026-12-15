package app.casinha.feature.tasks

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Txt
import app.casinha.ui.motion.LocalReducedMotion
import app.casinha.ui.motion.Motion
import app.casinha.ui.motion.shineSweep
import kotlin.math.roundToInt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

/**
 * Card azul "Semana da casa". A barra amarela assenta com mola quando o número muda e,
 * quando cresce, um reflexo de vidro atravessa a parte cheia uma vez.
 */
@Composable
fun WeekHeroCard(done: Int, total: Int, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val fraction by animateFloatAsState(
        targetValue = if (total == 0) 0f else (done / total.toFloat()).coerceIn(0f, 1f),
        animationSpec = Motion.settle(),
        label = "week",
    )
    val shine = remember { Animatable(1f) }
    var lastDone by remember { mutableIntStateOf(done) }
    LaunchedEffect(done) {
        val grew = done > lastDone
        lastDone = done
        if (grew && !reduced) {
            shine.snapTo(0f)
            shine.animateTo(1f, tween(700, delayMillis = 150, easing = Motion.EaseOut))
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clay(ClayStyle.Primary, RoundedCornerShape(28.dp), brush = CasinhaColors.HeroGradient)
            .padding(horizontal = 22.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Txt("Semana da casa", CasinhaType.Caption, CasinhaColors.OnPrimary.copy(alpha = 0.85f))
            Txt("$done de $total feitas", CasinhaType.Title, CasinhaColors.OnPrimary)
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .fillMaxWidth(0.82f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f), CircleShape),
            ) {
                Box(
                    Modifier
                        // a largura lê o valor animado só na fase de layout: nada recompõe por quadro
                        .layout { m, c ->
                            val w = (c.maxWidth * fraction).roundToInt().coerceAtLeast(0)
                            val placeable = m.measure(Constraints.fixed(w, c.maxHeight))
                            layout(w, c.maxHeight) { placeable.place(0, 0) }
                        }
                        .clip(CircleShape)
                        .clay(ClayStyle.Yellow, CircleShape, CasinhaColors.AccentYellow)
                        .shineSweep { shine.value },
                )
            }
        }
        Box(
            Modifier
                .size(60.dp)
                .clay(ClayStyle.Yellow, CircleShape, CasinhaColors.AccentYellow),
            contentAlignment = Alignment.Center,
        ) {
            Txt("🧹", CasinhaType.Title.copy(fontSize = 28.sp, lineHeight = 32.sp), CasinhaColors.TextStrong)
        }
    }
}

/**
 * Filtro segmentado Todas / Minhas / Livres. Um único indicador branco desliza
 * entre as opções (mesma mola da navbar) em vez de reaparecer em outro lugar.
 */
@Composable
fun SegmentedFilter(selected: TaskFilter, freeCount: Int, onSelect: (TaskFilter) -> Unit, modifier: Modifier = Modifier) {
    val gap = 4.dp
    val index by animateFloatAsState(selected.ordinal.toFloat(), Motion.snappy(), label = "filter")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clay(ClayStyle.Pressed, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceSunken)
            .padding(5.dp),
    ) {
        Box(
            Modifier
                .layout { m, c ->
                    val gapPx = gap.roundToPx()
                    val w = (c.maxWidth - gapPx * 2) / 3
                    val h = 44.dp.roundToPx()
                    val placeable = m.measure(Constraints.fixed(w, h))
                    layout(c.maxWidth, h) { placeable.place(((w + gapPx) * index).roundToInt(), 0) }
                }
                .clay(ClayStyle.Soft, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceCard),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            TaskFilter.entries.forEach { f ->
                val label = when (f) {
                    TaskFilter.All -> "Todas"
                    TaskFilter.Mine -> "Minhas"
                    TaskFilter.Free -> if (freeCount > 0) "Livres · $freeCount" else "Livres"
                }
                val on = f == selected
                val tint by animateColorAsState(
                    if (on) CasinhaColors.PrimaryDeep else CasinhaColors.TextMuted,
                    tween(150, easing = Motion.EaseOut),
                    label = "filterTint",
                )
                val source = remember { MutableInteractionSource() }
                val press = rememberPress(source)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clayClick(source, press, label = label) { onSelect(f) },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt(label, CasinhaType.Body.copy(fontSize = 14.sp), tint, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt(text, CasinhaType.Heading, CasinhaColors.TextStrong)
        Box(
            Modifier
                .background(CasinhaColors.PrimaryTint, RoundedCornerShape(percent = 50))
                .padding(horizontal = 10.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Txt("$count", CasinhaType.Label.copy(fontSize = 12.sp), CasinhaColors.PrimaryDeep)
        }
    }
}
