package app.casinha.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.casinha.feature.house.HouseCard
import app.casinha.feature.house.HouseSim
import app.casinha.ui.motion.Motion
import app.casinha.ui.motion.enterOnce
import app.casinha.ui.components.HousePill
import app.casinha.ui.components.MemberStack
import app.casinha.ui.components.Txt
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

/**
 * Tela 01 · Tarefas. O conteúdo rola por baixo da barra inferior fixa;
 * [contentPadding] reserva o espaço dela (campo rápido + navbar).
 */
@Composable
fun TasksScreen(
    state: TasksState,
    contentPadding: PaddingValues,
    onSwitchHouse: () -> Unit,
    house: HouseSim,
    onOpenHouse: () -> Unit,
    housePaused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val pending = state.visiblePending
    val done = state.done
    val pendingCount = state.pending.size

    val play = !state.entered
    LaunchedEffect(Unit) { state.entered = true }
    // itens entram/saem com fade curto e escorregam para o novo lugar com mola
    val fadeSpec = tween<Float>(180, easing = Motion.EaseOut)
    val fadeOutSpec = tween<Float>(120)
    val placeSpec = Motion.item(IntOffset.VisibilityThreshold)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "topbar", contentType = "topbar") {
            Row(
                Modifier.fillMaxWidth().enterOnce(0, play),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HousePill(state.houseName, state.houseEmoji, onSwitchHouse)
                MemberStack(state.members)
            }
        }
        item(key = "greeting", contentType = "greeting") {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).enterOnce(1, play), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Txt("Oi, ${state.me.name} 👋", CasinhaType.Display, CasinhaColors.TextStrong)
                Txt(
                    "${plural(pendingCount, "tarefa", "tarefas")} pra hoje · ${plural(state.freeCount, "livre", "livres")}",
                    CasinhaType.BodyRegular,
                    CasinhaColors.TextMuted,
                )
            }
        }
        item(key = "hero", contentType = "hero") {
            HouseCard(house, state.weekDone, state.weekTotal, housePaused, onOpenHouse, Modifier.padding(top = 8.dp).enterOnce(2, play))
        }
        item(key = "filter", contentType = "filter") {
            SegmentedFilter(
                state.filter,
                state.freeCount,
                onSelect = { state.filter = it },
                modifier = Modifier.padding(top = 8.dp).enterOnce(3, play),
            )
        }
        item(key = "label-pending", contentType = "label") {
            SectionLabel("Pendentes", pending.size, Modifier.animateItem(fadeInSpec = fadeSpec, placementSpec = placeSpec, fadeOutSpec = fadeOutSpec).enterOnce(4, play))
        }
        itemsIndexed(pending, key = { _, t -> t.id }, contentType = { _, _ -> "task" }) { i, task ->
            TaskCard(
                task = task,
                detail = state.detail(task),
                owner = state.member(task.assignedTo),
                onToggle = { state.complete(task.id) },
                onClaim = { state.claim(task.id) },
                onDelete = if (task.canDelete) ({ state.delete(task.id) }) else null,
                modifier = Modifier
                    .animateItem(fadeInSpec = fadeSpec, placementSpec = placeSpec, fadeOutSpec = fadeOutSpec)
                    .enterOnce(5 + i.coerceAtMost(3), play),
            )
        }
        state.error?.let { msg ->
            item(key = "error", contentType = "notice") {
                Row(
                    Modifier.fillMaxWidth().animateItem()
                        .clay(ClayStyle.Soft, RoundedCornerShape(18.dp), Color(0xFFFFEEF1))
                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(msg, CasinhaType.Caption, Color(0xFFD6455D), Modifier.weight(1f))
                    TextButton(onClick = state::retry) { Txt("Tentar de novo", CasinhaType.Body, CasinhaColors.PrimaryDeep) }
                }
            }
        }
        if (pending.isEmpty() && !state.loading) {
            item(key = "empty", contentType = "notice") {
                Column(
                    Modifier.fillMaxWidth().animateItem()
                        .clay(ClayStyle.Card, RoundedCornerShape(24.dp), CasinhaColors.SurfaceCard)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Txt(
                        when (state.filter) {
                            TaskFilter.Mine -> "Nada com você agora"
                            TaskFilter.Free -> "Nenhuma tarefa livre"
                            TaskFilter.All -> "Nenhuma tarefa pendente"
                        },
                        CasinhaType.Heading, CasinhaColors.TextStrong,
                    )
                    Txt("Escreva uma tarefa aqui embaixo, como \"Tirar o lixo\". Todo mundo da casa vê na hora.",
                        CasinhaType.BodyRegular, CasinhaColors.TextMuted)
                }
            }
        }
        if (done.isNotEmpty()) {
            item(key = "label-done", contentType = "label") {
                SectionLabel("Feitas hoje", done.size, Modifier.animateItem(fadeInSpec = fadeSpec, placementSpec = placeSpec, fadeOutSpec = fadeOutSpec))
            }
            // chave própria para as feitas: a pendente estoura e some; a feita entra nova, com fade
            items(done, key = { "d${it.id}" }, contentType = { "task" }) { task ->
                TaskCard(
                    task = task,
                    detail = state.detail(task),
                    owner = state.member(task.completedBy ?: task.assignedTo),
                    onToggle = { state.reopen(task.id) },
                    onClaim = {},
                    onDelete = if (task.canDelete) ({ state.delete(task.id) }) else null,
                    modifier = Modifier.animateItem(fadeInSpec = fadeSpec, placementSpec = placeSpec, fadeOutSpec = fadeOutSpec),
                )
            }
        }
    }
}

private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
