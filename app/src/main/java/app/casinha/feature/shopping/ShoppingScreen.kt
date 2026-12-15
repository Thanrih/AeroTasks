package app.casinha.feature.shopping

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.feature.auth.ErrorInk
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
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Lista de compras da casa, ao vivo: o que alguém adiciona aparece para todos.
 * Ordena por data de inserção ou por nome; tocar no círculo põe no carrinho.
 */
@Composable
fun ShoppingScreen(store: ShoppingStore, contentPadding: PaddingValues) {
    var priceFor by remember { mutableStateOf<ShoppingItemRow?>(null) }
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

    val pending = store.pending
    val cart = store.inCart
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "header") { Header(store, pending.size) }
        item(key = "sort") { SortBar(store, Modifier.padding(top = 6.dp, bottom = 6.dp)) }
        store.notice?.let { msg ->
            item(key = "notice") {
                Txt(msg, CasinhaType.Caption, ErrorInk, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                    .clay(ClayStyle.Soft, RoundedCornerShape(16.dp), Color(0xFFFFEEF1)).padding(12.dp))
            }
        }
        if (pending.isEmpty() && cart.isEmpty()) {
            item(key = "empty") { Empty() }
        }
        if (pending.isNotEmpty()) {
            item(key = "h-pending") { Section("Para comprar", pending.size) }
            items(pending, key = { it.id }) { row ->
                ItemCard(store, row, onToggle = { store.pick(row, store.lastPrice(row.name)) }, onPrice = null,
                    modifier = Modifier.animateItem())
            }
        }
        if (cart.isNotEmpty()) {
            item(key = "h-cart") { Section("No carrinho", cart.size, Modifier.padding(top = 10.dp)) }
            items(cart, key = { it.id }) { row ->
                ItemCard(store, row, onToggle = { store.unpick(row) }, onPrice = { priceFor = row },
                    modifier = Modifier.animateItem())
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
                    val semValor = cart.count { it.priceCents == null }
                    if (semValor > 0) {
                        Txt(if (semValor == 1) "1 item sem valor" else "$semValor itens sem valor",
                            CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp))
                    }
                    PrimaryButton("Finalizar compra", { confirmFinish = true }, Modifier.padding(top = 12.dp), icon = CasinhaIcons.Check)
                }
            }
        }
    }

    priceFor?.let { row ->
        PriceDialog(row, store.lastPrice(row.name), onDismiss = { priceFor = null }) { cents ->
            store.pick(row, cents); priceFor = null
        }
    }
    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            containerColor = CasinhaColors.SurfaceCard,
            shape = RoundedCornerShape(28.dp),
            title = { Txt("Finalizar a compra?", CasinhaType.Title, CasinhaColors.TextStrong) },
            text = {
                Txt("${cart.size} ${if (cart.size == 1) "item sai" else "itens saem"} da lista, total de ${formatBrl(store.totalCents)}. Os valores viram o último preço de cada item.",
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
private fun Header(store: ShoppingStore, count: Int) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
        }
        val sub = buildString {
            append(store.house?.name.orEmpty())
            append(" · ")
            append(if (count == 0) "nada pendente" else if (count == 1) "1 para comprar" else "$count para comprar")
        }
        Txt(sub, CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp))
        store.done?.let {
            LaunchedEffect(it) { delay(3_500); store.done = null }
            Txt(it, CasinhaType.Caption, CasinhaColors.MintInk, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

/** Ordenar: Data | Nome, e um botão que inverte a ordem dizendo qual é. */
@Composable
private fun SortBar(store: ShoppingStore, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.weight(1f).clay(ClayStyle.Pressed, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceSunken).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(ShopSort.Date to "Data", ShopSort.Name to "Nome").forEach { (s, label) ->
                val on = store.sort == s
                val fill by animateColorAsState(if (on) Color.White else Color.Transparent, tween(160), label = "sort")
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(percent = 50)).background(fill)
                        .semantics { role = Role.Tab; selected = on }
                        .clickable(onClickLabel = "Ordenar por $label") {
                            if (store.sort != s) { store.sort = s; store.ascending = true }
                        },
                    contentAlignment = Alignment.Center,
                ) { Txt(label, CasinhaType.Body, if (on) CasinhaColors.PrimaryDeep else CasinhaColors.TextMuted) }
            }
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
private fun ItemCard(store: ShoppingStore, row: ShoppingItemRow, onToggle: () -> Unit, onPrice: (() -> Unit)?, modifier: Modifier = Modifier) {
    val checked = row.inCart
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clay(if (checked) ClayStyle.Pressed else ClayStyle.Card, RoundedCornerShape(24.dp),
                if (checked) CasinhaColors.SurfaceSunken else CasinhaColors.SurfaceCard)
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
            Txt("$who · ${whenAdded(row.createdAt)}", CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp), maxLines = 1)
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
        } else {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Apagar ${row.name}") { store.remove(row) },
                contentAlignment = Alignment.Center,
            ) { Glyph(CasinhaIcons.Trash, CasinhaColors.TextMuted, 20.dp, description = "Apagar ${row.name}") }
        }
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
private fun Empty() {
    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp).clay(ClayStyle.Card, RoundedCornerShape(28.dp), CasinhaColors.SurfaceCard).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).clay(ClayStyle.Soft, RoundedCornerShape(22.dp), CasinhaColors.PrimaryTint), contentAlignment = Alignment.Center) {
            Glyph(CasinhaIcons.Cart, CasinhaColors.PrimaryDeep, 30.dp)
        }
        Txt("Lista vazia", CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(top = 12.dp))
        Txt("Escreva aqui embaixo o que falta, como \"2 kg arroz\". Todo mundo da casa vê na hora.",
            CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.padding(top = 4.dp))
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
