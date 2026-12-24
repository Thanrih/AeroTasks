package app.casinha.feature.shopping

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.casinha.data.remote.PurchaseRow
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.data.remote.Supa
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Tamanho de cada fatia do histórico. */
enum class HistoryBy(val label: String) {
    Day("Dias"), Month("Meses"), Year("Anos");

    fun startOf(d: LocalDate): LocalDate = when (this) {
        Day -> d
        Month -> d.withDayOfMonth(1)
        Year -> d.withDayOfYear(1)
    }
}

/** Um dia, mês ou ano com compras. [start] é o primeiro dia dele. */
data class HistoryPeriod(val by: HistoryBy, val start: LocalDate, val purchases: List<PurchaseRow>) {
    val cents: Int get() = purchases.sumOf { it.totalCents }
}

private val ptBr: Locale = Locale.forLanguageTag("pt-BR")
private val hourFmt = DateTimeFormatter.ofPattern("HH:mm")

private fun PurchaseRow.at(zone: ZoneId) = OffsetDateTime.parse(finalizedAt).atZoneSameInstant(zone)

/** Dia da compra no fuso do aparelho: às 22h de terça é terça, mesmo que no banco (UTC) já seja quarta. */
fun PurchaseRow.day(zone: ZoneId = ZoneId.systemDefault()): LocalDate = at(zone).toLocalDate()
fun PurchaseRow.hour(zone: ZoneId = ZoneId.systemDefault()): String = at(zone).format(hourFmt)

/** Compras agrupadas por dia, mês ou ano, do mais novo ao mais antigo; [inside] limita a um mês ou ano. */
fun historyPeriods(
    purchases: List<PurchaseRow>, by: HistoryBy, inside: HistoryPeriodKey? = null, zone: ZoneId = ZoneId.systemDefault(),
): List<HistoryPeriod> = purchases
    .filter { inside == null || inside.by.startOf(it.day(zone)) == inside.start }
    .sortedByDescending { OffsetDateTime.parse(it.finalizedAt).toInstant() }
    .groupBy { by.startOf(it.day(zone)) }
    .map { (start, list) -> HistoryPeriod(by, start, list) }

/** Qual mês ou ano está aberto. */
data class HistoryPeriodKey(val by: HistoryBy, val start: LocalDate)

/** "Hoje, 24 de dezembro", "Terça, 3 de novembro de 2025", "Dezembro de 2026" ou "2026". */
fun historyTitle(by: HistoryBy, start: LocalDate, today: LocalDate = LocalDate.now()): String {
    val month = start.month.getDisplayName(TextStyle.FULL, ptBr)
    return when (by) {
        HistoryBy.Year -> "${start.year}"
        HistoryBy.Month -> "${month.replaceFirstChar { it.uppercase() }} de ${start.year}"
        HistoryBy.Day -> {
            val name = when (start) {
                today -> "Hoje"
                today.minusDays(1) -> "Ontem"
                else -> start.dayOfWeek.getDisplayName(TextStyle.FULL, ptBr).removeSuffix("-feira").replaceFirstChar { it.uppercase() }
            }
            "$name, ${start.dayOfMonth} de $month" + if (start.year == today.year) "" else " de ${start.year}"
        }
    }
}

/**
 * Compras já finalizadas da casa (`purchases`). Os itens de cada uma (`shopping_items` com
 * purchase_id) só são buscados quando a pessoa abre a compra.
 */
@Stable
class PurchaseHistory(private val scope: CoroutineScope, private val houseId: () -> String?) {
    var isOpen by mutableStateOf(false)
        private set
    var by by mutableStateOf(HistoryBy.Day)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    val purchases = mutableStateListOf<PurchaseRow>()
    /** Itens por compra; ausente = ainda não carregou. */
    val items = mutableStateMapOf<String, List<ShoppingItemRow>>()
    val expanded = mutableStateListOf<String>()

    /** Caminho aberto: ano → mês. */
    private val path = mutableStateListOf<HistoryPeriodKey>()
    val inside: HistoryPeriodKey? get() = path.lastOrNull()
    val periods: List<HistoryPeriod> get() = historyPeriods(purchases, by, inside)

    private var job: Job? = null

    fun open() { isOpen = true; load() }

    fun show(next: HistoryBy) { path.clear(); by = next }

    /** Abre um ano (mostra os meses) ou um mês (mostra os dias). */
    fun enter(period: HistoryPeriod) {
        if (period.by == HistoryBy.Day) return
        path += HistoryPeriodKey(period.by, period.start)
        by = HistoryBy.entries[period.by.ordinal - 1]
    }

    /** Volta um nível; no primeiro, volta para a lista de compras. */
    fun back() {
        val last = path.removeLastOrNull()
        if (last != null) by = last.by else isOpen = false
    }

    /** Outra casa ou saiu da conta: nada do histórico anterior pode sobrar. */
    fun reset() {
        job?.cancel()
        isOpen = false; loading = false; error = null; by = HistoryBy.Day
        path.clear(); purchases.clear(); items.clear(); expanded.clear()
    }

    /** Alguém finalizou uma compra com o histórico na tela. */
    fun onFinalized(purchaseId: String) {
        if (isOpen && !loading && purchases.none { it.id == purchaseId }) load()
    }

    fun load() {
        val house = houseId() ?: return
        job?.cancel()
        loading = true
        error = null
        job = scope.launch {
            try {
                val all = ArrayList<PurchaseRow>()
                // a API devolve no máximo 1000 linhas por vez
                do {
                    val page = Supa.client.from("purchases").select {
                        filter { eq("house_id", house) }
                        order("finalized_at", Order.DESCENDING)
                        order("id", Order.ASCENDING)
                        range(all.size.toLong(), all.size + PAGE - 1L)
                    }.decodeList<PurchaseRow>()
                    all += page
                } while (page.size == PAGE)
                purchases.clear()
                purchases.addAll(all)
                loading = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = ShoppingStore.friendly(e)
                loading = false
            }
        }
    }

    fun toggle(p: PurchaseRow) {
        if (expanded.remove(p.id)) return
        expanded += p.id
        if (p.id in items) return
        scope.launch {
            try {
                val rows = Supa.client.from("shopping_items").select {
                    filter { eq("purchase_id", p.id) }
                    order("name", Order.ASCENDING)
                }.decodeList<ShoppingItemRow>()
                if (purchases.any { it.id == p.id }) items[p.id] = rows
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                expanded.remove(p.id)
                error = ShoppingStore.friendly(e)
            }
        }
    }

    private companion object { const val PAGE = 1000 }
}
