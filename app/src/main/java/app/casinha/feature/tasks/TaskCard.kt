package app.casinha.feature.tasks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.casinha.data.Member
import app.casinha.data.Recurrence
import app.casinha.data.Task
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Avatar
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.DrawnCheck
import app.casinha.ui.motion.LocalReducedMotion
import app.casinha.ui.motion.Motion
import app.casinha.ui.motion.bubblePopDroplets
import app.casinha.ui.motion.bubblePopTransform
import app.casinha.ui.motion.bubbleSheen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

private val CardShape = RoundedCornerShape(22.dp)

/** Marca o estado "livre" no slot da direita (o botão Pegar). */
private object ClaimSlot

/** Card de tarefa nos três estados do Figma: Atribuída, Livre e Concluída. */
@Composable
fun TaskCard(
    task: Task,
    detail: String,
    owner: Member?,
    onToggle: () -> Unit,
    onClaim: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
) {
    val done = task.done
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    // concluir: marca na hora, o card incha como bolha de sabão e estoura em gotinhas;
    // só então a tarefa muda de seção (o card de "Feitas hoje" entra com fade)
    var celebrating by remember { mutableStateOf(false) }
    val pop = remember { Animatable(0f) }
    val onCheck: () -> Unit = {
        when {
            done || reduced -> onToggle()
            !celebrating -> {
                celebrating = true
                scope.launch {
                    // mesmo se o card sair da tela no meio, a conclusão não se perde
                    try {
                        delay(240)
                        pop.animateTo(1f, tween(560, easing = LinearEasing))
                    } finally {
                        onToggle()
                    }
                }
            }
        }
    }
    Box(modifier.fillMaxWidth().bubblePopDroplets { pop.value }) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { bubblePopTransform(pop.value) }
            .then(
                if (done) Modifier.clay(ClayStyle.Pressed, CardShape, CasinhaColors.SurfaceSunken)
                else Modifier.clay(ClayStyle.Card, CardShape, CasinhaColors.SurfaceCard),
            )
            .bubbleSheen(22.dp) { pop.value }
            .padding(start = 7.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        CheckBubble(done = done || celebrating, title = task.title, enabled = !celebrating, onClick = onCheck)

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Txt(
                text = task.title,
                style = if (done) CasinhaType.Body.copy(textDecoration = TextDecoration.LineThrough) else CasinhaType.Body,
                color = if (done) CasinhaColors.TextMuted else CasinhaColors.TextStrong,
                maxLines = 2,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val icon = when {
                    done -> CasinhaIcons.Check
                    task.isFree -> CasinhaIcons.Hand
                    task.recurrence != Recurrence.None -> CasinhaIcons.Repeat
                    else -> null
                }
                if (icon != null) Glyph(icon, CasinhaColors.TextMuted, 13.dp)
                Txt(detail, CasinhaType.Caption, CasinhaColors.TextMuted, maxLines = 1)
            }
        }

        // "Pegar" vira o avatar de quem pegou: a pílula recua e o avatar estoura como bolha
        AnimatedContent(
            targetState = if (task.isFree && !done) ClaimSlot else owner,
            contentKey = { (it as? Member)?.id ?: it?.toString() },
            transitionSpec = {
                val enter = if (reduced) fadeIn(tween(160)) else fadeIn(tween(160)) + scaleIn(Motion.pop(), initialScale = 0.6f)
                val exit = fadeOut(tween(120)) + if (reduced) fadeOut(tween(0)) else scaleOut(tween(120), targetScale = 0.9f)
                (enter togetherWith exit).using(SizeTransform(clip = false))
            },
            contentAlignment = Alignment.CenterEnd,
            label = "claim",
        ) { who ->
            when (who) {
                ClaimSlot -> ClaimButton(onClaim)
                is Member -> Avatar(who, dimmed = done)
            }
        }
        if (onDelete != null) DeleteButton(task.title, onDelete)
    }
    }
}

/**
 * Círculo de conclusão (alvo de toque de 48dp em volta do círculo de 30dp).
 * Quando [done] liga, o verde enche a partir do centro com mola e o ✓ se desenha.
 */
@Composable
fun CheckBubble(done: Boolean, title: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    val fill by animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = if (done) Motion.pop() else tween(150, easing = Motion.EaseOut),
        label = "fill",
    )
    val stroke by animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = if (done) tween(220, delayMillis = 60, easing = Motion.EaseOut) else tween(0),
        label = "stroke",
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .semantics { contentDescription = if (done) "Desmarcar $title" else "Concluir $title" }
            .clayClick(source, press, label = if (done) "Desmarcar" else "Concluir", scaleDepth = 0.12f, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(30.dp).clay(ClayStyle.Pressed, CircleShape, CasinhaColors.SurfaceSunken))
        Box(
            Modifier
                .size(30.dp)
                .graphicsLayer {
                    val s = 0.6f + 0.4f * fill
                    scaleX = s
                    scaleY = s
                    alpha = fill.coerceIn(0f, 1f)
                }
                .clay(ClayStyle.Soft, CircleShape, CasinhaColors.MintInk),
            contentAlignment = Alignment.Center,
        ) {
            DrawnCheck(progress = { stroke }, color = CasinhaColors.OnPrimary, modifier = Modifier.size(17.dp))
        }
    }
}

/** Lixeira discreta: só o traço, sem fundo; 44 dp de toque. */
@Composable
fun DeleteButton(title: String, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(
        modifier = modifier
            .size(44.dp)
            .semantics { contentDescription = "Excluir $title" }
            .clayClick(source, press, label = "Excluir", scaleDepth = 0.12f, onClick = onDelete),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(CasinhaIcons.Trash, CasinhaColors.TextMuted.copy(alpha = 0.75f), 18.dp)
    }
}

@Composable
private fun ClaimButton(onClaim: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Row(
        modifier = Modifier
            .height(48.dp)
            .clayClick(source, press, label = "Pegar tarefa", scaleDepth = 0.07f, onClick = onClaim),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clay(ClayStyle.Soft, RoundedCornerShape(percent = 50), CasinhaColors.PrimaryTint, press = { press.value })
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Glyph(CasinhaIcons.Hand, CasinhaColors.PrimaryDeep, 15.dp)
            Txt("Pegar", CasinhaType.Body.copy(fontSize = CasinhaType.Caption.fontSize), CasinhaColors.PrimaryDeep)
        }
    }
}
