package app.casinha.feature.shopping

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.feature.auth.ErrorInk
import app.casinha.feature.auth.PrimaryButton
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.feature.tasks.DeleteButton
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Lista de compras da casa, ao vivo: o que alguém adiciona aparece para todos.
 * Ordena por data de inserção ou por nome; tocar no círculo põe no carrinho.
 * Um grupo (uma receita, um churrasco) é uma linha da lista com o marcador de quantos itens
 * já foram pegos; tocar nele abre só os itens dele, e o que for adicionado ali entra no grupo.
 */
@Composable
fun ShoppingScreen(store: ShoppingStore, contentPadding: PaddingValues) {
    var priceFor by remember { mutableStateOf<ShoppingItemRow?>(null) }
    var newGroup by remember { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }

    LaunchedEffect(store.notice) {
        if (store.notice != null) { delay(4_000); store.notice = null }
    }

    when (val phase = store.phase) {
        is ShopPhase.Failed -> Status(contentPadding, phase.message, retry = store::retry)
        ShopPhase.Ready -> Unit
        else -> Status(contentPadding, null, retry = null)
    }
    if (store.phase != ShopPhase.Ready) return

    if (store.history.isOpen) {
        HistoryScreen(store, contentPadding)
        return
    }

    val group = store.openGroup
    if (group != null) {
        BackHandler { store.closeGroup() }
        GroupItems(store, store.entry(group), contentPadding, onPrice = { priceFor = it })
    } else {
        FullList(store, contentPadding, onNewGroup = { newGroup = true }, onPrice = { priceFor = it }, onFinish = { confirmFinish = true })
    }

    priceFor?.let { row ->
        PriceDialog(row, store.lastPrice(row.name), onDismiss = { priceFor = null }) { cents ->
            store.pick(row, cents); priceFor = null
        }
    }
    if (newGroup) {
        GroupDialog(store.loosePending, store.selected.map { it.id }, onDismiss = { newGroup = false }) { name, ids ->
            store.createGroup(name, ids); newGroup = false
        }
    }
    if (confirmFinish) {
        val count = store.inCart.size
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            containerColor = CasinhaColors.SurfaceCard,
            shape = RoundedCornerShape(28.dp),
            title = { Txt("Finalizar a compra?", CasinhaType.Title, CasinhaColors.TextStrong) },
            text = {
                Txt("$count ${if (count == 1) "item sai" else "itens saem"} da lista, total de ${formatBrl(store.totalCents)}. Os valores viram o último preço de cada item.",
                    CasinhaType.BodyRegular, CasinhaColors.TextMuted)
            },
            confirmButton = {
                TextButton({
                    confirmFinish = false
                    store.finalizePurchase { p -> store.notice = null; store.done = "Compra registrada: ${formatBrl(p.totalCents)}" }
                }) { Txt("Finalizar", CasinhaType.Body, CasinhaColors.PrimaryDeep) }
            },
            dismissButton = { TextButton({ confirmFinish = false }) { Txt("Agora não", CasinhaType.Body, CasinhaColors.TextMuted) } },
        )
    }
}

@Composable
internal fun FullList(
    store: ShoppingStore, contentPadding: PaddingValues,
    onNewGroup: () -> Unit, onPrice: (ShoppingItemRow) -> Unit, onFinish: () -> Unit,
) {
    val entries = store.entries
    val pending = store.pending.size
    val cart = store.inCart
    val selected = store.selected.mapTo(HashSet()) { it.id }
    BackHandler(enabled = selected.isNotEmpty()) { store.clearSelection() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "header") { Header(store, pending, onNewGroup) }
        cart.pricedTotal()?.let { cents ->
            item(key = "top-total") { TotalBar("Total da compra", cents, cart, Modifier.padding(top = 6.dp).animateItem()) }
        }
        item(key = "sort") { SortBar(store, Modifier.padding(top = 6.dp, bottom = 6.dp)) }
        store.notice?.let { msg -> item(key = "notice") { Notice(msg) } }
        if (entries.isEmpty() && cart.isEmpty()) {
            item(key = "empty") { Empty() }
        }
        if (entries.isNotEmpty()) {
            item(key = "h-pending") { Section("Para comprar", pending) }
            items(entries, key = { if (it is ShopEntry.Group) "g-${it.row.id}" else (it as ShopEntry.Item).row.id }) { e ->
                when (e) {
                    // segurar marca o item para agrupar; com algo marcado, um toque basta
                    is ShopEntry.Item -> ItemCard(store, e.row, onToggle = { store.pick(e.row, store.lastPrice(e.row.name)) }, onPrice = null,
                        modifier = Modifier.animateItem(), selected = e.row.id in selected, selecting = selected.isNotEmpty(),
                        onSelect = if (e.row.groupId == null) ({ store.toggleSelected(e.row) }) else null)
                    is ShopEntry.Group -> GroupCard(e, onClick = { store.open(e.row) }, Modifier.animateItem())
                }
            }
        }
        if (cart.isNotEmpty()) {
            item(key = "h-cart") { Section("No carrinho", cart.size, Modifier.padding(top = 10.dp)) }
            items(cart, key = { it.id }) { row ->
                ItemCard(store, row, onToggle = { store.unpick(row) }, onPrice = { onPrice(row) },
                    modifier = Modifier.animateItem(), groupName = store.groups.firstOrNull { it.id == row.groupId }?.name)
            }
            item(key = "total") {
                Column(
                    Modifier.fillMaxWidth().padding(top = 6.dp).animateItem()
                        .clay(ClayStyle.Card, RoundedCornerShape(26.dp), CasinhaColors.SurfaceCard).padding(16.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Txt("Total no carrinho", CasinhaType.Body, CasinhaColors.TextMuted, Modifier.weight(1f))
                        Txt(formatBrl(store.totalCents), CasinhaType.Title, CasinhaColors.TextStrong)
                    }
                    unpriced(cart)?.let { Txt(it, CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp)) }
                    store.cartByGroup.forEach { (name, cents) ->
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Txt(name ?: "Itens soltos", CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.weight(1f), maxLines = 1)
                            Txt(cents?.let(::formatBrl) ?: "sem valor", CasinhaType.Body, if (cents == null) CasinhaColors.TextMuted else CasinhaColors.TextStrong)
                        }
                    }
                    PrimaryButton("Finalizar compra", onFinish, Modifier.padding(top = 12.dp), icon = CasinhaIcons.Check)
                }
            }
        }
    }
}

/** O grupo aberto: só os itens dele, com o progresso no alto. */
@Composable
private fun GroupItems(store: ShoppingStore, group: ShopEntry.Group, contentPadding: PaddingValues, onPrice: (ShoppingItemRow) -> Unit) {
    var confirmUngroup by remember { mutableStateOf(false) }
    val (cart, pending) = group.items.partition { it.inCart }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "group-header") {
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoundButton(CasinhaIcons.ArrowLeft, "Voltar para a lista") { store.closeGroup() }
                    Txt(group.name, CasinhaType.Title, CasinhaColors.TextStrong, Modifier.weight(1f).semantics { heading() }, maxLines = 2)
                    if (store.canDelete(group.row)) {
                        TextButton({ confirmUngroup = true }) { Txt("Desfazer", CasinhaType.Body, CasinhaColors.TextMuted) }
                    }
                }
                Txt(pickedLabel(group), CasinhaType.BodyRegular, if (group.complete) CasinhaColors.MintInk else CasinhaColors.TextMuted, Modifier.padding(top = 12.dp, bottom = 6.dp))
                GroupProgress(group)
                group.cents?.let { TotalBar("Total do grupo", it, cart, Modifier.padding(top = 14.dp)) }
            }
        }
        store.notice?.let { msg -> item(key = "notice") { Notice(msg) } }
        if (group.total == 0) {
            item(key = "empty") {
                EmptyCard(CasinhaIcons.Basket, "Grupo vazio", "Escreva aqui embaixo o que entra em ${group.name}, um item por vez.")
            }
        }
        if (pending.isNotEmpty()) {
            item(key = "h-pending") { Section("Para comprar", pending.size) }
            items(pending, key = { it.id }) { row ->
                ItemCard(store, row, onToggle = { store.pick(row, store.lastPrice(row.name)) }, onPrice = null, modifier = Modifier.animateItem())
            }
        }
        if (cart.isNotEmpty()) {
            item(key = "h-cart") { Section("No carrinho", cart.size, Modifier.padding(top = 10.dp)) }
            items(cart, key = { it.id }) { row ->
                ItemCard(store, row, onToggle = { store.unpick(row) }, onPrice = { onPrice(row) }, modifier = Modifier.animateItem())
            }
        }
    }
    if (confirmUngroup) {
        AlertDialog(
            onDismissRequest = { confirmUngroup = false },
            containerColor = CasinhaColors.SurfaceCard,
            shape = RoundedCornerShape(28.dp),
            title = { Txt("Desfazer ${group.name}?", CasinhaType.Title, CasinhaColors.TextStrong) },
            text = {
                Txt(if (group.total == 0) "O grupo sai da lista." else "O grupo sai, e os itens dele continuam soltos na lista.",
                    CasinhaType.BodyRegular, CasinhaColors.TextMuted)
            },
            confirmButton = {
                TextButton({ confirmUngroup = false; store.ungroup(group.row) }) { Txt("Desfazer grupo", CasinhaType.Body, CasinhaColors.PrimaryDeep) }
            },
            dismissButton = { TextButton({ confirmUngroup = false }) { Txt("Cancelar", CasinhaType.Body, CasinhaColors.TextMuted) } },
        )
    }
}

@Composable
private fun NewGroupButton(label: String, highlight: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Row(
        Modifier.height(48.dp)
            .clayClick(source, press, scaleDepth = 0.05f, onClick = onClick)
            .clay(if (highlight) ClayStyle.Primary else ClayStyle.Soft, RoundedCornerShape(percent = 50),
                if (highlight) CasinhaColors.PrimaryBase else CasinhaColors.SurfaceCard, press = { press.value })
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val ink = if (highlight) CasinhaColors.OnPrimary else CasinhaColors.PrimaryDeep
        Glyph(CasinhaIcons.Basket, ink, 18.dp)
        Txt(label, CasinhaType.Body, ink)
    }
}

private fun pickedLabel(g: ShopEntry.Group): String = when {
    g.total == 0 -> "Sem itens ainda"
    g.complete -> "Tudo no carrinho"
    else -> "${g.picked} de ${g.total} ${if (g.picked == 1) "pego" else "pegos"}"
}

/** "2 itens sem valor", ou nulo se todos têm. */
private fun unpriced(cart: List<ShoppingItemRow>): String? = when (val n = cart.count { it.priceCents == null }) {
    0 -> null
    1 -> "1 item sem valor"
    else -> "$n itens sem valor"
}

/** Total no alto da tela, sempre à vista enquanto os valores entram. */
@Composable
private fun TotalBar(label: String, cents: Int, cart: List<ShoppingItemRow>, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clay(ClayStyle.Soft, RoundedCornerShape(20.dp), CasinhaColors.SurfaceCard).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Txt(label, CasinhaType.Body, CasinhaColors.TextMuted)
            unpriced(cart)?.let { Txt(it, CasinhaType.Caption, CasinhaColors.TextMuted) }
        }
        Txt(formatBrl(cents), CasinhaType.Title, CasinhaColors.TextStrong)
    }
}

@Composable
private fun GroupProgress(g: ShopEntry.Group) {
    val done by animateFloatAsState(if (g.total == 0) 0f else g.picked / g.total.toFloat(), tween(260), label = "group")
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(CasinhaColors.PrimaryTint)) {
        Box(Modifier.fillMaxWidth(done).height(6.dp).clip(CircleShape).background(if (g.complete) CasinhaColors.MintInk else CasinhaColors.PrimaryBase))
    }
}

/** Grupo na lista: nome, o que ainda falta e quantos já foram pegos. Tocar abre. */
@Composable
private fun GroupCard(g: ShopEntry.Group, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    val ink = if (g.complete) CasinhaColors.MintInk else CasinhaColors.PrimaryDeep
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clayClick(source, press, label = "Abrir ${g.name}", onClick = onClick)
            .clay(ClayStyle.Card, RoundedCornerShape(24.dp), CasinhaColors.SurfaceCard, press = { press.value })
            .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(if (g.complete) CasinhaColors.Mint else CasinhaColors.PrimaryTint), contentAlignment = Alignment.Center) {
            Glyph(if (g.complete) CasinhaIcons.Check else CasinhaIcons.Basket, ink, 20.dp)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt(g.name, CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.weight(1f), maxLines = 1)
                Txt(pickedLabel(g), CasinhaType.Caption, if (g.total == 0) CasinhaColors.TextMuted else ink, maxLines = 1)
            }
            val missing = g.items.filter { !it.inCart }
            val cents = g.cents
            if (missing.isNotEmpty() || cents != null) {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(if (missing.isEmpty()) "Total do grupo" else "Falta ${missing.joinToString(", ") { it.name }}",
                        CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.weight(1f), maxLines = 1)
                    if (cents != null) Txt(formatBrl(cents), CasinhaType.Body, CasinhaColors.TextStrong, maxLines = 1)
                }
            }
            Box(Modifier.padding(top = 8.dp)) { GroupProgress(g) }
        }
    }
}

@Composable
private fun GroupDialog(loose: List<ShoppingItemRow>, preselected: List<String>, onDismiss: () -> Unit, onCreate: (String, Set<String>) -> Unit) {
    var name by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(preselected.toSet()) }
    // os já marcados vêm primeiro; a ordem não muda enquanto a pessoa escolhe
    val options = loose.sortedByDescending { it.id in preselected }
    fun create() { if (name.isNotBlank()) onCreate(name, options.map { it.id }.filterTo(HashSet()) { it in chosen }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CasinhaColors.SurfaceCard,
        shape = RoundedCornerShape(28.dp),
        title = { Txt("Novo grupo", CasinhaType.Title, CasinhaColors.TextStrong) },
        text = {
            Column {
                Box(
                    Modifier.fillMaxWidth().height(56.dp).clay(ClayStyle.Pressed, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceSunken)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (name.isEmpty()) Txt("Ex.: Lasanha", CasinhaType.BodyRegular, CasinhaColors.TextMuted)
                    BasicTextField(
                        name, { name = it.take(ShoppingStore.GROUP_NAME_MAX) },
                        Modifier.fillMaxWidth(), singleLine = true,
                        textStyle = CasinhaType.Body.copy(color = CasinhaColors.TextStrong),
                        cursorBrush = SolidColor(CasinhaColors.PrimaryBase),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { create() }),
                    )
                }
                Txt("Ele abre em seguida para você adicionar os itens. Some da lista quando tudo for comprado.",
                    CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(start = 12.dp, top = 8.dp))
                if (options.isNotEmpty()) {
                    val n = options.count { it.id in chosen }
                    Txt(if (n == 0) "Trazer da lista" else "Trazer da lista · $n", CasinhaType.Heading, CasinhaColors.TextStrong,
                        Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() })
                    Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                        options.forEach { row ->
                            val on = row.id in chosen
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
                                    .toggleable(on, role = Role.Checkbox) { chosen = if (on) chosen - row.id else chosen + row.id }
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SelectMark(on)
                                Txt(row.name, CasinhaType.Body, CasinhaColors.TextStrong, Modifier.weight(1f), maxLines = 1)
                                row.quantityLabel?.let { Txt(it, CasinhaType.Label, CasinhaColors.PrimaryDeep) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(::create, enabled = name.isNotBlank()) {
                Txt("Criar", CasinhaType.Body, if (name.isNotBlank()) CasinhaColors.PrimaryDeep else CasinhaColors.TextMuted)
            }
        },
        dismissButton = { TextButton(onDismiss) { Txt("Cancelar", CasinhaType.Body, CasinhaColors.TextMuted) } },
    )
}

/** Quadradinho de escolha: diferente do círculo, que põe no carrinho. */
@Composable
private fun SelectMark(on: Boolean) {
    Box(
        Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(if (on) CasinhaColors.PrimaryDeep else Color.White)
            .border(2.dp, if (on) CasinhaColors.PrimaryDeep else CasinhaColors.PrimarySoft, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) { if (on) Glyph(CasinhaIcons.Check, Color.White, 14.dp) }
}

@Composable
internal fun Notice(msg: String) {
    Txt(msg, CasinhaType.Caption, ErrorInk, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
        .clay(ClayStyle.Soft, RoundedCornerShape(16.dp), Color(0xFFFFEEF1)).padding(12.dp))
}

@Composable
private fun Header(store: ShoppingStore, count: Int, onNewGroup: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt("Compras", CasinhaType.Display, CasinhaColors.TextStrong, Modifier.weight(1f).semantics { heading() })
            if (store.live) {
                Row(
                    Modifier.clip(RoundedCornerShape(percent = 50)).background(CasinhaColors.Mint).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(CasinhaColors.MintInk))
                    Txt("Ao vivo", CasinhaType.Label, CasinhaColors.MintInk)
                }
            }
            RoundButton(CasinhaIcons.History, "Histórico de compras") { store.history.open() }
        }
        val sub = buildString {
            append(store.house?.name.orEmpty())
            append(" · ")
            append(if (count == 0) "nada pendente" else if (count == 1) "1 para comprar" else "$count para comprar")
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt(sub, CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.weight(1f))
            val n = store.selected.size
            NewGroupButton(if (n == 0) "Novo grupo" else "Agrupar $n", highlight = n > 0, onNewGroup)
        }
        store.done?.let {
            LaunchedEffect(it) { delay(3_500); store.done = null }
            Txt(it, CasinhaType.Caption, CasinhaColors.MintInk, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

/** Escolha entre poucas opções lado a lado. [verb] completa a ação lida em voz alta: "Ordenar por Nome". */
@Composable
internal fun <T> Segments(options: List<Pair<T, String>>, current: T, verb: String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    Row(
        modifier.clay(ClayStyle.Pressed, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceSunken).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == current
            val fill by animateColorAsState(if (on) Color.White else Color.Transparent, tween(160), label = "segment")
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(percent = 50)).background(fill)
                    .semantics { role = Role.Tab; selected = on }
                    .clickable(onClickLabel = "$verb $label") { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) { Txt(label, CasinhaType.Body, if (on) CasinhaColors.PrimaryDeep else CasinhaColors.TextMuted) }
        }
    }
}

/** Ordenar: Data | Nome, e um botão que inverte a ordem dizendo qual é. */
@Composable
private fun SortBar(store: ShoppingStore, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Segments(listOf(ShopSort.Date to "Data", ShopSort.Name to "Nome"), store.sort, "Ordenar por", Modifier.weight(1f)) { s ->
            if (store.sort != s) { store.sort = s; store.ascending = true }
        }
        val dir = when (store.sort) {
            ShopSort.Date -> if (store.ascending) "Mais antigos" else "Mais novos"
            ShopSort.Name -> if (store.ascending) "A → Z" else "Z → A"
        }
        val source = remember { MutableInteractionSource() }
        val press = rememberPress(source)
        Row(
            Modifier.height(52.dp)
                .clayClick(source, press, label = "Inverter a ordem", scaleDepth = 0.05f) { store.ascending = !store.ascending }
                .semantics { stateDescription = dir }
                .clay(ClayStyle.Soft, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceCard, press = { press.value })
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Glyph(CasinhaIcons.ArrowUpDown, CasinhaColors.PrimaryDeep, 18.dp)
            Txt(dir, CasinhaType.Body, CasinhaColors.PrimaryDeep)
        }
    }
}

@Composable
private fun Section(title: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(title, CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.weight(1f).semantics { heading() })
        Box(Modifier.clip(RoundedCornerShape(percent = 50)).background(CasinhaColors.PrimaryTint).padding(horizontal = 10.dp, vertical = 3.dp)) {
            Txt("$count", CasinhaType.Label, CasinhaColors.PrimaryDeep)
        }
    }
}

@Composable
private fun ItemCard(store: ShoppingStore, row: ShoppingItemRow, onToggle: () -> Unit, onPrice: (() -> Unit)?, modifier: Modifier = Modifier, groupName: String? = null,
    selected: Boolean = false, selecting: Boolean = false, onSelect: (() -> Unit)? = null) {
    val checked = row.inCart
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clay(if (checked) ClayStyle.Pressed else ClayStyle.Card, RoundedCornerShape(24.dp),
                if (checked) CasinhaColors.SurfaceSunken else CasinhaColors.SurfaceCard)
            .border(2.dp, if (selected) CasinhaColors.PrimaryDeep else Color.Transparent, RoundedCornerShape(24.dp))
            .then(if (onSelect == null) Modifier else Modifier.clip(RoundedCornerShape(24.dp)).combinedClickable(
                onLongClickLabel = "Marcar para agrupar", onLongClick = onSelect,
                onClickLabel = if (selecting) "Marcar para agrupar" else null, onClick = { if (selecting) onSelect() },
            ).semantics { this.selected = selected })
            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // círculo de marcar: 48 dp de toque
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .clickable(onClickLabel = if (checked) "Tirar do carrinho" else "Pôr no carrinho", role = Role.Checkbox, onClick = onToggle)
                .semantics { stateDescription = if (checked) "No carrinho" else "Para comprar" },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .background(if (checked) CasinhaColors.PrimaryBase else Color.White)
                    .border(2.dp, if (checked) CasinhaColors.PrimaryBase else CasinhaColors.PrimarySoft, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (checked) Glyph(CasinhaIcons.Check, Color.White, 16.dp) }
        }
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt(row.name, CasinhaType.Body.copy(textDecoration = if (checked) TextDecoration.LineThrough else null),
                    if (checked) CasinhaColors.TextMuted else CasinhaColors.TextStrong, Modifier.weight(1f, fill = false), maxLines = 2)
                row.quantityLabel?.let {
                    Box(Modifier.clip(RoundedCornerShape(percent = 50)).background(CasinhaColors.PrimaryTint).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Txt(it, CasinhaType.Label, CasinhaColors.PrimaryDeep)
                    }
                }
            }
            val who = store.member(row.addedBy)?.let { if (it.id == store.myId) "Você" else it.name } ?: "Alguém"
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                groupName?.let {
                    Row(
                        Modifier.widthIn(max = 160.dp).clip(RoundedCornerShape(percent = 50)).background(CasinhaColors.Peach).padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Glyph(CasinhaIcons.Basket, CasinhaColors.PeachInk, 11.dp, description = "Grupo")
                        Txt(it, CasinhaType.Label, CasinhaColors.PeachInk, maxLines = 1)
                    }
                }
                // no carrinho o espaço é curto: a etiqueta do grupo vale mais que quem incluiu
                if (groupName == null) Txt("$who · ${whenAdded(row.createdAt)}", CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.weight(1f, fill = false), maxLines = 1)
            }
        }
        if (onPrice != null) {
            val source = remember { MutableInteractionSource() }
            val press = rememberPress(source)
            Box(
                Modifier.heightIn(min = 44.dp)
                    .clayClick(source, press, label = "Valor de ${row.name}", scaleDepth = 0.06f, onClick = onPrice)
                    .clay(ClayStyle.Soft, RoundedCornerShape(percent = 50), Color.White, press = { press.value })
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Txt(row.priceCents?.let(::formatBrl) ?: "+ valor", CasinhaType.Body,
                    if (row.priceCents != null) CasinhaColors.TextStrong else CasinhaColors.PrimaryDeep)
            }
        }
        if (store.canDelete(row)) DeleteButton(row.name, onDelete = { store.remove(row) })
    }
}

@Composable
private fun PriceDialog(row: ShoppingItemRow, last: Int?, onDismiss: () -> Unit, onSave: (Int?) -> Unit) {
    var text by remember { mutableStateOf((row.priceCents ?: last)?.let { "%d,%02d".format(it / 100, it % 100) } ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    fun save() {
        if (text.isBlank()) { onSave(null); return }
        val cents = parseBrl(text)
        if (cents == null) error = "Use só números, como 8,90." else onSave(cents)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CasinhaColors.SurfaceCard,
        shape = RoundedCornerShape(28.dp),
        title = { Txt("Quanto custou ${row.name}?", CasinhaType.Title, CasinhaColors.TextStrong) },
        text = {
            Column {
                Row(
                    Modifier.fillMaxWidth().height(56.dp).clay(ClayStyle.Pressed, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceSunken)
                        .border(1.5.dp, if (error != null) ErrorInk else Color.Transparent, RoundedCornerShape(percent = 50))
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt("R$", CasinhaType.Body, CasinhaColors.TextMuted, Modifier.padding(end = 10.dp))
                    BasicTextField(
                        text, { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(10); error = null },
                        Modifier.weight(1f), singleLine = true,
                        textStyle = CasinhaType.Title.copy(color = CasinhaColors.TextStrong),
                        cursorBrush = SolidColor(CasinhaColors.PrimaryBase),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                Txt(error ?: last?.let { "Última vez: ${formatBrl(it)}" } ?: "Deixe em branco se não souber.",
                    CasinhaType.Caption, if (error != null) ErrorInk else CasinhaColors.TextMuted, Modifier.padding(start = 12.dp, top = 8.dp))
            }
        },
        confirmButton = { TextButton(::save) { Txt("Salvar", CasinhaType.Body, CasinhaColors.PrimaryDeep) } },
        dismissButton = { TextButton(onDismiss) { Txt("Cancelar", CasinhaType.Body, CasinhaColors.TextMuted) } },
    )
}

@Composable
private fun Empty() = EmptyCard(CasinhaIcons.Cart, "Lista vazia",
    "Escreva aqui embaixo o que falta, como \"2 kg arroz\". Todo mundo da casa vê na hora.")

@Composable
internal fun EmptyCard(icon: ImageVector, title: String, text: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp).clay(ClayStyle.Card, RoundedCornerShape(28.dp), CasinhaColors.SurfaceCard).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).clay(ClayStyle.Soft, RoundedCornerShape(22.dp), CasinhaColors.PrimaryTint), contentAlignment = Alignment.Center) {
            Glyph(icon, CasinhaColors.PrimaryDeep, 30.dp)
        }
        Txt(title, CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(top = 12.dp))
        Txt(text, CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Status(contentPadding: PaddingValues, error: String?, retry: (() -> Unit)?) {
    Box(Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.Center) {
        if (error == null) {
            CircularProgressIndicator(color = CasinhaColors.PrimaryBase)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt(error, CasinhaType.BodyRegular, CasinhaColors.TextMuted)
                if (retry != null) PrimaryButton("Tentar de novo", retry)
            }
        }
    }
}

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dayFmt = DateTimeFormatter.ofPattern("dd/MM")

/** "hoje 10:32", "ontem 18:05" ou "12/12". */
internal fun whenAdded(iso: String): String = runCatching {
    val t = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
    val today = LocalDate.now()
    when (t.toLocalDate()) {
        today -> "hoje ${t.format(timeFmt)}"
        today.minusDays(1) -> "ontem ${t.format(timeFmt)}"
        else -> t.format(dayFmt)
    }
}.getOrDefault("agora")

/** "8,90" / "8.90" / "8" → centavos. */
internal fun parseBrl(text: String): Int? {
    val t = text.trim().replace(".", ",")
    val parts = t.split(",")
    if (parts.size > 2 || parts[0].isEmpty()) return null
    val reais = parts[0].toIntOrNull() ?: return null
    val cents = if (parts.size == 2) parts[1].padEnd(2, '0').take(2).toIntOrNull() ?: return null else 0
    return (reais * 100 + cents).takeIf { it in 0..10_000_000 }
}
