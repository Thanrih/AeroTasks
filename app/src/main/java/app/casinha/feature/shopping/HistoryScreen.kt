package app.casinha.feature.shopping

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.casinha.data.remote.PurchaseRow
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.feature.auth.PrimaryButton
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

/**
 * Compras finalizadas, por dia, mês ou ano, com o total de cada período. Tocar num ano mostra
 * os meses dele, num mês mostra os dias, e numa compra mostra os itens e quanto custaram.
 */
@Composable
internal fun HistoryScreen(store: ShoppingStore, contentPadding: PaddingValues) {
    val history = store.history
    BackHandler { history.back() }
    val periods = history.periods
    val inside = history.inside
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoundButton(CasinhaIcons.ArrowLeft, "Voltar", history::back)
                    Column(Modifier.weight(1f)) {
                        Txt(inside?.let { historyTitle(it.by, it.start) } ?: "Histórico", CasinhaType.Title, CasinhaColors.TextStrong,
                            Modifier.semantics { heading() })
                        if (inside != null) Txt("Total: ${moneyOf(periods.sumOf { it.cents })}", CasinhaType.Body, CasinhaColors.TextMuted)
                    }
                }
                Segments(HistoryBy.entries.map { it to it.label }, history.by, "Ver por", Modifier.fillMaxWidth().padding(top = 14.dp), history::show)
            }
        }
        history.error?.let { msg ->
            item(key = "error") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Notice(msg)
                    PrimaryButton("Tentar de novo", history::load)
                }
            }
        }
        if (periods.isEmpty()) {
            if (history.loading) item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CasinhaColors.PrimaryBase) }
            } else if (history.error == null) item(key = "empty") {
                EmptyCard(CasinhaIcons.History, "Nenhuma compra ainda", "Quando alguém tocar em \"Finalizar compra\", ela aparece aqui.")
            }
        }
        if (history.by == HistoryBy.Day) {
            periods.forEach { day ->
                item(key = "d-${day.start}") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(historyTitle(day.by, day.start), CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.weight(1f).semantics { heading() })
                        // com uma compra só, o total do dia repetiria o do card
                        if (day.purchases.size > 1) Txt(moneyOf(day.cents), CasinhaType.Heading, CasinhaColors.TextStrong)
                    }
                }
                items(day.purchases, key = { it.id }) { p ->
                    PurchaseCard(p, store.whoPaid(p), p.id in history.expanded, history.items[p.id]) { history.toggle(p) }
                }
            }
        } else {
            items(periods, key = { "${it.by}-${it.start}" }) { p -> PeriodCard(p) { history.enter(p) } }
        }
    }
}

private fun ShoppingStore.whoPaid(p: PurchaseRow): String =
    member(p.paidBy)?.let { if (it.id == myId) "Você" else it.name } ?: "Alguém"

/** Compra em que ninguém informou valor soma zero no banco. */
private fun moneyOf(cents: Int) = if (cents == 0) "sem valor" else formatBrl(cents)

private fun countOf(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

@Composable
private fun PeriodCard(p: HistoryPeriod, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    val title = historyTitle(p.by, p.start)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clayClick(source, press, label = "Abrir $title", onClick = onClick)
            .clay(ClayStyle.Card, RoundedCornerShape(24.dp), CasinhaColors.SurfaceCard, press = { press.value })
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, CasinhaType.Heading, CasinhaColors.TextStrong)
            Txt(countOf(p.purchases.size, "compra", "compras"), CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp))
        }
        Txt(moneyOf(p.cents), CasinhaType.Heading, if (p.cents == 0) CasinhaColors.TextMuted else CasinhaColors.TextStrong)
        Glyph(CasinhaIcons.ChevronDown, CasinhaColors.TextMuted, 18.dp, Modifier.rotate(-90f))
    }
}

@Composable
private fun PurchaseCard(p: PurchaseRow, who: String, open: Boolean, rows: List<ShoppingItemRow>?, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(200), label = "chevron")
    Column(
        Modifier.fillMaxWidth()
            .clayClick(source, press, label = if (open) "Esconder itens" else "Ver itens", scaleDepth = 0.02f, onClick = onClick)
            .semantics { stateDescription = if (open) "Aberta" else "Fechada" }
            .clay(ClayStyle.Card, RoundedCornerShape(24.dp), CasinhaColors.SurfaceCard, press = { press.value })
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(CasinhaColors.PrimaryTint), contentAlignment = Alignment.Center) {
                Glyph(CasinhaIcons.Cart, CasinhaColors.PrimaryDeep, 20.dp)
            }
            Column(Modifier.weight(1f)) {
                Txt(countOf(p.itemCount, "item", "itens"), CasinhaType.Heading, CasinhaColors.TextStrong)
                Txt("$who · ${p.hour()}", CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp), maxLines = 1)
            }
            Txt(moneyOf(p.totalCents), CasinhaType.Heading, if (p.totalCents == 0) CasinhaColors.TextMuted else CasinhaColors.TextStrong)
            Glyph(CasinhaIcons.ChevronDown, CasinhaColors.TextMuted, 18.dp, Modifier.rotate(turn))
        }
        AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rows == null) Txt("Carregando itens…", CasinhaType.Caption, CasinhaColors.TextMuted)
                rows?.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(row.name, CasinhaType.BodyRegular, CasinhaColors.TextStrong, Modifier.weight(1f))
                        row.quantityLabel?.let { Txt(it, CasinhaType.Label, CasinhaColors.PrimaryDeep) }
                        Txt(row.priceCents?.let(::formatBrl) ?: "sem valor", CasinhaType.Body,
                            if (row.priceCents == null) CasinhaColors.TextMuted else CasinhaColors.TextStrong)
                    }
                }
            }
        }
    }
}

/** Botão redondo de 48 dp com só o ícone. */
@Composable
internal fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(
        Modifier.size(48.dp).clayClick(source, press, label = label, scaleDepth = 0.06f, onClick = onClick)
            .clay(ClayStyle.Soft, CircleShape, CasinhaColors.SurfaceCard, press = { press.value }),
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, CasinhaColors.PrimaryDeep, 20.dp, description = label) }
}
