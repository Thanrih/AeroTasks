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
import app.casinha.data.remote.ShoppingGroupRow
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

/** Uma linha de "Para comprar": um item solto ou um grupo de itens. */
sealed interface ShopEntry {
    val name: String
    val createdAt: String

    data class Item(val row: ShoppingItemRow) : ShopEntry {
        override val name get() = row.name
        override val createdAt get() = row.createdAt
    }

    data class Group(val row: ShoppingGroupRow, val items: List<ShoppingItemRow>) : ShopEntry {
        override val name get() = row.name
        override val createdAt get() = row.createdAt
        val total: Int get() = items.size
        val picked: Int get() = items.count { it.inCart }
        val complete: Boolean get() = total > 0 && picked == total
        /** Soma do que já tem valor; nulo enquanto nenhum item do grupo tiver. */
        val cents: Int? get() = items.pricedTotal()
    }
}

/** Soma dos itens com valor; nulo se nenhum tem (diferente de "custou R$ 0,00"). */
fun List<ShoppingItemRow>.pricedTotal(): Int? = mapNotNull { it.priceCents }.takeIf { it.isNotEmpty() }?.sum()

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
    fun canDelete(group: ShoppingGroupRow): Boolean = isAdmin || (group.createdBy != null && group.createdBy == myId)
    /** Aviso bom (compra registrada). */
    var done by mutableStateOf<String?>(null)

    /** Outra pessoa adicionou um item ou grupo (chegou ao vivo). */
    var onOthersAdded: () -> Unit = {}

    val items = mutableStateListOf<ShoppingItemRow>()
    val groups = mutableStateListOf<ShoppingGroupRow>()

    /** Itens soltos marcados na lista para virar grupo. */
    private val selectedIds = mutableStateListOf<String>()
    /** Só o que ainda dá para agrupar: some daqui o que foi pego, apagado ou agrupado por alguém. */
    val selected: List<ShoppingItemRow> get() = loosePending.filter { it.id in selectedIds }
    val loosePending: List<ShoppingItemRow> get() = pending.filter { it.groupId == null }
    fun toggleSelected(item: ShoppingItemRow) { if (!selectedIds.remove(item.id)) selectedIds.add(item.id) }
    fun clearSelection() = selectedIds.clear()

    private var openGroupId by mutableStateOf<String?>(null)
    /** Grupo aberto na tela: o que for adicionado entra nele. Some sozinho se alguém o desfizer. */
    val openGroup: ShoppingGroupRow? get() = openGroupId?.let { id -> groups.firstOrNull { it.id == id } }
    fun open(group: ShoppingGroupRow) { openGroupId = group.id }
    fun closeGroup() { openGroupId = null }
    /** Compras já finalizadas, por dia, mês e ano. */
    val history = PurchaseHistory(scope) { house?.id }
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

    fun sorted(list: List<ShoppingItemRow>): List<ShoppingItemRow> = sorted(list, { it.name }, { it.createdAt })

    private fun <T> sorted(list: List<T>, name: (T) -> String, createdAt: (T) -> String): List<T> {
        val byDate = compareBy(createdAt)
        val cmp: Comparator<T> = when (sort) {
            ShopSort.Date -> byDate
            ShopSort.Name -> Comparator<T> { x, y -> collator.compare(name(x), name(y)) }.then(byDate)
        }
        return list.sortedWith(if (ascending) cmp else cmp.reversed())
    }

    val pending: List<ShoppingItemRow> get() = sorted(items.filter { !it.inCart })
    val inCart: List<ShoppingItemRow> get() = sorted(items.filter { it.inCart })

    fun entry(group: ShoppingGroupRow) = ShopEntry.Group(group, sorted(items.filter { it.groupId == group.id }))

    /** "Para comprar" da lista principal: itens soltos e grupos misturados, na mesma ordenação. */
    val entries: List<ShopEntry> get() {
        val known = groups.mapTo(HashSet()) { it.id }
        // item de um grupo que ainda não chegou aparece solto, para nunca sumir da lista
        val loose = items.filter { !it.inCart && it.groupId !in known }.map { ShopEntry.Item(it) }
        return sorted<ShopEntry>(loose + groups.map(::entry), { it.name }, { it.createdAt })
    }

    /** Quanto cada grupo soma no carrinho, e por último os itens soltos (nome nulo). Vazio sem grupos. */
    val cartByGroup: List<Pair<String?, Int?>> get() {
        val cart = inCart
        val parts = groups.sortedBy { it.createdAt }.mapNotNull { g ->
            cart.filter { it.groupId == g.id }.takeIf { it.isNotEmpty() }?.let { g.name to it.pricedTotal() }
        }
        if (parts.isEmpty()) return emptyList()
        val known = groups.mapTo(HashSet()) { it.id }
        val loose = cart.filter { it.groupId !in known }
        return if (loose.isEmpty()) parts else parts + (null to loose.pricedTotal())
    }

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
        channel = null; live = false; house = null; items.clear(); groups.clear(); clearSelection(); closeGroup(); history.reset()
        phase = ShopPhase.Starting
    }

    private suspend fun open(h: HouseRow) {
        house = h
        clearSelection()
        closeGroup()
        history.reset()
        loadMembers(h.id)
        loadGroups(h.id)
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

    private suspend fun loadGroups(houseId: String) {
        val rows = Supa.client.from("shopping_groups").select { filter { eq("house_id", houseId) } }.decodeList<ShoppingGroupRow>()
        groups.clear()
        groups.addAll(rows)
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
        val groupChanges = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "shopping_groups"
            filter("house_id", FilterOperator.EQ, houseId)
        }
        val groupDeletes = ch.postgresChangeFlow<PostgresAction.Delete>(schema = "public") {
            table = "shopping_groups"
        }
        listen = scope.launch {
            launch {
                groupChanges.collect { action ->
                    val row = action.decodeRecord<ShoppingGroupRow>()
                    upsert(row)
                    if (row.createdBy != myId) onOthersAdded()
                }
            }
            launch {
                groupDeletes.collect { action ->
                    val id = action.oldRecord["id"]?.jsonPrimitive?.content ?: return@collect
                    forgetGroup(id)
                }
            }
            launch {
                changes.collect { action ->
                    when (action) {
                        is PostgresAction.Insert -> {
                            val row = action.decodeRecord<ShoppingItemRow>()
                            upsert(row)
                            if (row.addedBy != myId) onOthersAdded()
                        }
                        is PostgresAction.Update -> {
                            val row = action.decodeRecord<ShoppingItemRow>()
                            if (row.purchaseId != null) {
                                // item finalizado: sai da lista atual e o "último preço" muda
                                items.removeAll { it.id == row.id }
                                row.priceCents?.let { lastPrices[nameKey(row.name)] = it }
                                history.onFinalized(row.purchaseId)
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

    private fun upsert(row: ShoppingGroupRow) {
        val i = groups.indexOfFirst { it.id == row.id }
        if (i >= 0) groups[i] = row else groups.add(row)
    }

    /** Tira o grupo da tela; os itens que sobraram ficam soltos na lista, como no banco. */
    private fun forgetGroup(id: String) {
        groups.removeAll { it.id == id }
        items.indices.forEach { i -> if (items[i].groupId == id) items[i] = items[i].copy(groupId = null) }
    }

    // ---------- ações ----------

    /** Cria o grupo, leva para ele os itens soltos escolhidos e já abre. */
    fun createGroup(raw: String, itemIds: Set<String> = emptySet()) {
        val h = house ?: return
        val name = cleanGroupName(raw) ?: return
        scope.launch {
            runCatching {
                Supa.client.from("shopping_groups").insert(
                    buildJsonObject { put("house_id", h.id); put("name", name) },
                ) { select() }.decodeSingle<ShoppingGroupRow>()
            }.onSuccess { group ->
                upsert(group)
                open(group)
                clearSelection()
                if (itemIds.isNotEmpty()) moveInto(group, itemIds)
            }.onFailure { notice = friendly(it) }
        }
    }

    private suspend fun moveInto(group: ShoppingGroupRow, ids: Set<String>) {
        runCatching {
            Supa.client.from("shopping_items").update(buildJsonObject { put("group_id", group.id) }) {
                select()
                filter { isIn("id", ids.toList()) }
            }.decodeList<ShoppingItemRow>()
        }.onSuccess { rows -> rows.forEach { upsert(it) } }.onFailure { notice = friendly(it) }
    }

    /** Desfaz o grupo: os itens continuam na lista, soltos. */
    fun ungroup(group: ShoppingGroupRow) {
        scope.launch {
            runCatching {
                val gone = Supa.client.from("shopping_groups").delete {
                    select()
                    filter { eq("id", group.id) }
                }.decodeList<ShoppingGroupRow>()
                if (gone.isEmpty()) throw IllegalStateException("forbidden")
            }.onSuccess { forgetGroup(group.id) }.onFailure {
                notice = if (it.message == "forbidden") "Só quem criou ou um admin pode desfazer esse grupo." else friendly(it)
            }
        }
    }

    fun add(raw: String) {
        val h = house ?: return
        val (qty, name) = parseQuantity(raw) ?: return
        val into = openGroup?.id
        scope.launch {
            runCatching {
                val row = Supa.client.from("shopping_items").insert(
                    buildJsonObject {
                        put("house_id", h.id)
                        put("name", name)
                        if (qty != null) put("quantity_label", qty)
                        if (into != null) put("group_id", into)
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
                runCatching { loadGroups(h.id) } // os grupos comprados por inteiro somem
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
        const val GROUP_NAME_MAX = 40

        fun cleanGroupName(raw: String): String? =
            raw.trim().replace(Regex("\\s+"), " ").take(GROUP_NAME_MAX).trim().ifEmpty { null }?.replaceFirstChar { it.uppercase() }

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
