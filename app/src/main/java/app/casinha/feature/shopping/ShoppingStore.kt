package app.casinha.feature.shopping

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.casinha.data.AvatarTone
import app.casinha.data.Member
import app.casinha.data.remote.HouseRow
import app.casinha.data.remote.MemberRow
import app.casinha.data.remote.PriceRow
import app.casinha.data.remote.ProfileRow
import app.casinha.data.remote.PurchaseRow
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.data.remote.Supa
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.text.Normalizer

enum class ShopSort { Date, Name }

sealed interface ShopPhase {
    data object Starting : ShopPhase
    data object NeedsSetup : ShopPhase
    data object Working : ShopPhase
    data object Ready : ShopPhase
    data class Failed(val message: String) : ShopPhase
}

/**
 * Estado da lista de compras ligado ao Supabase.
 *
 * - Carrega os itens abertos (purchase_id nulo) da casa e assina o realtime de
 *   `shopping_items` filtrado pela casa: o que outro membro faz aparece aqui na hora.
 * - Ações são otimistas: a tela muda antes da resposta e o eco do realtime confirma.
 * - Tudo passa pela RLS com o token de quem está logado.
 */
@Stable
class ShoppingStore(private val scope: CoroutineScope) {
    var phase by mutableStateOf<ShopPhase>(ShopPhase.Starting)
        private set
    var house by mutableStateOf<HouseRow?>(null)
        private set
    var myId by mutableStateOf<String?>(null)
        private set
    var live by mutableStateOf(false)
        private set
    var notice by mutableStateOf<String?>(null)
    /** Admin pode apagar qualquer item; os outros, só os que incluíram. */
    var isAdmin by mutableStateOf(false)

    fun canDelete(item: ShoppingItemRow): Boolean = isAdmin || (item.addedBy != null && item.addedBy == myId)
    /** Aviso bom (compra registrada). */
    var done by mutableStateOf<String?>(null)

    val items = mutableStateListOf<ShoppingItemRow>()
    val members = mutableStateListOf<Member>()
    private val lastPrices = mutableStateMapOf<String, Int>()

    private var channel: RealtimeChannel? = null
    private var listen: Job? = null

    /** Ordem da lista: por data de inserção ou por nome; [ascending] inverte. */
    var sort by mutableStateOf(ShopSort.Date)
    var ascending by mutableStateOf(true)

    private val collator = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("pt-BR")).apply {
        strength = java.text.Collator.PRIMARY // ignora acento e maiúscula: "açúcar" junto de "acucar"
    }

    fun sorted(list: List<ShoppingItemRow>): List<ShoppingItemRow> {
        val byDate = compareBy<ShoppingItemRow> { it.createdAt }
        val cmp: Comparator<ShoppingItemRow> = when (sort) {
            ShopSort.Date -> byDate
            ShopSort.Name -> Comparator<ShoppingItemRow> { x, y -> collator.compare(x.name, y.name) }.then(byDate)
        }
        return list.sortedWith(if (ascending) cmp else cmp.reversed())
    }

    val pending: List<ShoppingItemRow> get() = sorted(items.filter { !it.inCart })
    val inCart: List<ShoppingItemRow> get() = sorted(items.filter { it.inCart })
    val totalCents: Int get() = inCart.sumOf { it.priceCents ?: 0 }

    fun member(id: String?): Member? = members.firstOrNull { it.id == id }
    fun lastPrice(name: String): Int? = lastPrices[nameKey(name)]

    /** Abre a lista da casa (já escolhida no primeiro acesso). */
    fun start(h: HouseRow) {
        if (house?.id == h.id && phase == ShopPhase.Ready) return
        if (!Supa.configured) {
            phase = ShopPhase.Failed("Supabase não configurado (local.properties).")
            return
        }
        phase = ShopPhase.Starting
        scope.launch {
            runCatching {
                myId = Supa.client.auth.currentUserOrNull()?.id
                open(h)
            }.onFailure { phase = ShopPhase.Failed(friendly(it)) }
        }
    }

    fun retry() {
        val h = house ?: return
        phase = ShopPhase.Starting
        house = null
        start(h)
    }

    fun stop() {
        channel?.let { ch -> scope.launch { runCatching { Supa.client.realtime.removeChannel(ch) } } }
        listen?.cancel()
        channel = null; live = false; house = null; items.clear()
        phase = ShopPhase.Starting
    }

    private suspend fun open(h: HouseRow) {
        house = h
        loadMembers(h.id)
        loadItems(h.id)
        loadPrices(h.id)
        phase = ShopPhase.Ready
        // Sem tempo real a lista ainda funciona; só registra a falha.
        runCatching { subscribe(h.id) }.onFailure { android.util.Log.w("CasinhaShop", "realtime", it) }
    }

    private suspend fun loadMembers(houseId: String) {
        val rows = Supa.client.from("house_members").select { filter { eq("house_id", houseId) } }.decodeList<MemberRow>()
        val profiles = if (rows.isEmpty()) emptyList() else Supa.client.from("profiles")
            .select { filter { isIn("id", rows.map { it.userId }) } }
            .decodeList<ProfileRow>()
        members.clear()
        // eu primeiro, como na topbar do Figma
        profiles.sortedBy { if (it.id == myId) 0 else 1 }.forEachIndexed { i, p ->
            members += Member(p.id, p.displayName, AvatarTone.entries[i % AvatarTone.entries.size])
        }
    }

    private suspend fun loadItems(houseId: String) {
        val rows = Supa.client.from("shopping_items").select {
            filter {
                eq("house_id", houseId)
                exact("purchase_id", null)
            }
            order("created_at", Order.ASCENDING)
        }.decodeList<ShoppingItemRow>()
        items.clear()
        items.addAll(rows)
    }

    private suspend fun loadPrices(houseId: String) {
        val rows = Supa.client.from("price_history").select { filter { eq("house_id", houseId) } }.decodeList<PriceRow>()
        lastPrices.clear()
        rows.forEach { lastPrices[it.nameKey] = it.lastPriceCents }
    }

    /**
     * Realtime: inserts/updates filtrados pela casa. Deletes não aceitam filtro no Supabase
     * (chegam só com o id), então assinamos à parte e removemos se o id estiver na lista.
     */
    private suspend fun subscribe(houseId: String) {
        channel?.let { runCatching { Supa.client.realtime.removeChannel(it) } }
        listen?.cancel()
        // Nome novo a cada assinatura: channel(nome) devolve o canal antigo se ele ainda
        // estiver registrado (já conectado), e aí postgresChangeFlow falha.
        val ch = Supa.client.channel("shopping-$houseId-${System.nanoTime()}")
        val changes = ch.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "shopping_items"
            filter("house_id", FilterOperator.EQ, houseId)
        }
        val deletes = ch.postgresChangeFlow<PostgresAction.Delete>(schema = "public") {
            table = "shopping_items"
        }
        listen = scope.launch {
            launch {
                changes.collect { action ->
                    when (action) {
                        is PostgresAction.Insert -> upsert(action.decodeRecord())
                        is PostgresAction.Update -> {
                            val row = action.decodeRecord<ShoppingItemRow>()
                            if (row.purchaseId != null) {
                                // item finalizado: sai da lista atual e o "último preço" muda
                                items.removeAll { it.id == row.id }
                                row.priceCents?.let { lastPrices[nameKey(row.name)] = it }
                            } else {
                                upsert(row)
                            }
                        }
                        else -> Unit
                    }
                }
            }
            launch {
                deletes.collect { action ->
                    val id = action.oldRecord["id"]?.jsonPrimitive?.content ?: return@collect
                    items.removeAll { it.id == id }
                }
            }
        }
        ch.subscribe()
        channel = ch
        live = true
    }

    private fun upsert(row: ShoppingItemRow) {
        if (row.purchaseId != null) return
        val i = items.indexOfFirst { it.id == row.id }
        if (i >= 0) items[i] = row else items.add(row)
    }

    // ---------- ações ----------

    fun add(raw: String) {
        val h = house ?: return
        val (qty, name) = parseQuantity(raw) ?: return
        scope.launch {
            runCatching {
                val row = Supa.client.from("shopping_items").insert(
                    buildJsonObject {
                        put("house_id", h.id)
                        put("name", name)
                        if (qty != null) put("quantity_label", qty)
                    },
                ) { select() }.decodeSingle<ShoppingItemRow>()
                upsert(row)
            }.onFailure { notice = friendly(it) }
        }
    }

    /** Põe no carrinho com (ou sem) valor. */
    fun pick(item: ShoppingItemRow, priceCents: Int?) {
        replaceLocal(item.copy(status = "in_cart", priceCents = priceCents, pickedBy = myId))
        update(item.id) {
            put("status", "in_cart")
            if (priceCents == null) put("price_cents", JsonNull) else put("price_cents", priceCents)
        }
    }

    /** Tira do carrinho (o banco zera o valor). */
    fun unpick(item: ShoppingItemRow) {
        replaceLocal(item.copy(status = "pending", priceCents = null, pickedBy = null))
        update(item.id) { put("status", "pending") }
    }

    fun remove(item: ShoppingItemRow) {
        val backup = items.toList()
        items.removeAll { it.id == item.id }
        scope.launch {
            runCatching {
                // com RLS, apagar sem permissão não dá erro: só não apaga nada
                val gone = Supa.client.from("shopping_items").delete {
                    select()
                    filter { eq("id", item.id) }
                }.decodeList<ShoppingItemRow>()
                if (gone.isEmpty()) throw IllegalStateException("forbidden")
            }.onFailure {
                items.clear(); items.addAll(backup)
                notice = if (it.message == "forbidden") "Só quem incluiu ou um admin pode apagar esse item." else friendly(it)
            }
        }
    }

    fun finalizePurchase(onDone: (PurchaseRow) -> Unit) {
        val h = house ?: return
        scope.launch {
            runCatching {
                Supa.client.postgrest.rpc("finalize_purchase", buildJsonObject { put("p_house", h.id) }).decodeAs<PurchaseRow>()
            }.onSuccess { p ->
                items.removeAll { it.inCart }
                runCatching { loadPrices(h.id) }
                onDone(p)
            }.onFailure { notice = friendly(it) }
        }
    }

    /** Gera um código de convite (só admin/dono). Aparece uma vez: o banco guarda só o hash. */
    fun invite(onCode: (String) -> Unit) {
        val h = house ?: return
        scope.launch {
            runCatching {
                Supa.client.postgrest.rpc("create_invite", buildJsonObject { put("p_house", h.id) }).data.trim().trim('"')
            }.onSuccess(onCode).onFailure { notice = friendly(it) }
        }
    }

    private fun replaceLocal(row: ShoppingItemRow) {
        val i = items.indexOfFirst { it.id == row.id }
        if (i >= 0) items[i] = row
    }

    private fun update(id: String, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
        val before = items.toList()
        scope.launch {
            runCatching {
                Supa.client.from("shopping_items").update(buildJsonObject(body)) { filter { eq("id", id) } }
            }.onFailure {
                items.clear(); items.addAll(before)
                notice = friendly(it)
            }
        }
    }

    companion object {
        fun nameKey(name: String): String = name.trim().lowercase()

        private val qtyRegex = Regex("""^(\d+(?:[.,]\d+)?)\s*(un|kg|g|l|ml|pct|pcts|rolos?|cx|dz)?\s+(.+)$""", RegexOption.IGNORE_CASE)

        /** "6 pão francês" → ("6 un", "Pão francês"); "2kg arroz" → ("2 kg", "Arroz"). */
        fun parseQuantity(raw: String): Pair<String?, String>? {
            val text = raw.trim().replace(Regex("\\s+"), " ")
            if (text.isEmpty()) return null
            val m = qtyRegex.matchEntire(text)
            val (qty, name) = if (m != null) {
                val unit = m.groupValues[2].ifBlank { "un" }.lowercase()
                "${m.groupValues[1]} $unit" to m.groupValues[3]
            } else null to text
            val clean = name.take(80).replaceFirstChar { it.uppercase() }
            return qty?.take(20) to clean
        }

        fun friendly(t: Throwable): String {
            val msg = (t.message ?: "").lowercase()
            return when {
                "anonymous" in msg && "disabled" in msg ->
                    "Ative o login anônimo no Supabase (Authentication › Sign In / Providers › Allow anonymous sign-ins)."
                "code_invalid" in msg || "invalid_code" in msg -> "Código inválido ou expirado."
                "too_many_attempts" in msg -> "Muitas tentativas. Espere alguns minutos."
                "empty_cart" in msg -> "Nada no carrinho ainda."
                "forbidden" in msg || "42501" in msg -> "Sem permissão para isso nesta casa."
                "unable to resolve host" in msg || "failed to connect" in msg || "timeout" in msg -> "Sem conexão. Tente de novo."
                else -> "Algo deu errado: ${t.message?.take(120) ?: t::class.simpleName}"
            }
        }
    }
}

/** Centavos → "R$ 87,40". */
fun formatBrl(cents: Int): String {
    val reais = cents / 100
    val c = cents % 100
    val grouped = reais.toString().reversed().chunked(3).joinToString(".").reversed()
    return "R$ $grouped,${c.toString().padStart(2, '0')}"
}

@Suppress("unused")
private fun stripAccents(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
