package app.casinha.data.notify

import app.casinha.data.remote.HouseRow
import app.casinha.data.remote.ProfileRow
import app.casinha.data.remote.ShoppingGroupRow
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.data.remote.Supa
import app.casinha.feature.tasks.TaskRow
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

enum class NoticeKind { Tasks, Shopping }

/** Um aviso pronto para mostrar. [key] muda a cada novidade, para um aviso não apagar o anterior. */
data class Notice(val kind: NoticeKind, val key: String, val title: String, val lines: List<String>, val houseName: String?)

@Serializable
data class JoinedRow(
    @SerialName("house_id") val houseId: String,
    @SerialName("joined_at") val joinedAt: String,
)

/** O que os outros moradores adicionaram nas casas da pessoa desde a última conferida. */
data class News(
    val tasks: List<TaskRow> = emptyList(),
    val items: List<ShoppingItemRow> = emptyList(),
    val groups: List<ShoppingGroupRow> = emptyList(),
    /** Todos os grupos visíveis, para dizer em qual deles um item entrou. */
    val allGroups: List<ShoppingGroupRow> = emptyList(),
    val houses: List<HouseRow> = emptyList(),
    val names: Map<String, String> = emptyMap(),
) {
    val isEmpty: Boolean get() = tasks.isEmpty() && items.isEmpty() && groups.isEmpty()

    /** Horário (do servidor) da novidade mais recente: a próxima conferida parte daqui. */
    val newest: Instant? get() =
        (tasks.map { it.createdAt } + items.map { it.createdAt } + groups.map { it.createdAt }).mapNotNull(::instantOf).maxOrNull()

    fun notices(me: String): List<Notice> = houses.flatMap { h ->
        val houseName = h.name.takeIf { houses.size > 1 }
        listOfNotNull(taskNotice(h.id, houseName, me), shoppingNotice(h.id, houseName))
    }

    private fun who(id: String?) = names[id] ?: "Alguém"

    private fun taskNotice(houseId: String, houseName: String?, me: String): Notice? {
        val mine = tasks.filter { it.houseId == houseId }.sortedBy { instantOf(it.createdAt) }
        if (mine.isEmpty()) return null
        val lines = mine.map {
            if (it.assignedTo == me) "${who(it.createdBy)} passou “${it.title}” para você"
            else "${who(it.createdBy)} adicionou “${it.title}”"
        }
        return Notice(NoticeKind.Tasks, "tasks:${mine.last().id}", if (lines.size == 1) "Nova tarefa" else "${lines.size} novas tarefas", lines, houseName)
    }

    private fun shoppingNotice(houseId: String, houseName: String?): Notice? {
        val newItems = items.filter { it.houseId == houseId }.sortedBy { instantOf(it.createdAt) }
        val newGroups = groups.filter { it.houseId == houseId }.sortedBy { instantOf(it.createdAt) }
        if (newItems.isEmpty() && newGroups.isEmpty()) return null
        val newGroupIds = newGroups.mapTo(HashSet()) { it.id }
        // os itens de um grupo novo vão na linha dele, em vez de um aviso para cada ingrediente
        val groupLines = newGroups.map { g ->
            val inside = newItems.filter { it.groupId == g.id }.joinToString(", ") { it.name }
            "${who(g.createdBy)} criou o grupo “${g.name}”" + if (inside.isEmpty()) "" else ": $inside"
        }
        val loose = newItems.filter { it.groupId !in newGroupIds }
        val itemLines = loose.map { i ->
            val into = allGroups.firstOrNull { it.id == i.groupId }?.let { " em “${it.name}”" }.orEmpty()
            "${who(i.addedBy)} adicionou “${i.name}”$into"
        }
        val title = when {
            newGroups.isEmpty() -> if (loose.size == 1) "Novo item na lista de compras" else "${loose.size} novos itens na lista de compras"
            loose.isEmpty() -> if (newGroups.size == 1) "Novo grupo de compras" else "${newGroups.size} novos grupos de compras"
            else -> "Novidades na lista de compras"
        }
        val last = newItems.lastOrNull()?.id ?: newGroups.last().id
        return Notice(NoticeKind.Shopping, "shopping:$last", title, groupLines + itemLines, houseName)
    }

    companion object {
        private const val MAX = 50L

        internal fun instantOf(iso: String): Instant? = runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull()

        /** A RLS já limita tudo às casas da pessoa; aqui só tiramos o que é dela e o que é antigo. */
        suspend fun fetch(me: String, since: Instant): News {
            val db = Supa.client
            val from = since.toString()
            val joined = db.from("house_members").select { filter { eq("user_id", me) } }
                .decodeList<JoinedRow>().associate { it.houseId to instantOf(it.joinedAt) }
            // o que já existia quando a pessoa entrou na casa não é novidade
            fun fresh(house: String, createdAt: String): Boolean {
                if (house !in joined) return false
                val at = instantOf(createdAt) ?: return false
                return at > since && joined[house]?.let { at > it } != false
            }
            val tasks = db.from("tasks").select {
                filter { gt("created_at", from); neq("created_by", me); eq("status", "pending") }
                order("created_at", Order.DESCENDING); limit(MAX)
            }.decodeList<TaskRow>().filter { fresh(it.houseId, it.createdAt) }
            val items = db.from("shopping_items").select {
                filter { gt("created_at", from); neq("added_by", me); exact("purchase_id", null) }
                order("created_at", Order.DESCENDING); limit(MAX)
            }.decodeList<ShoppingItemRow>().filter { fresh(it.houseId, it.createdAt) }
            val allGroups = db.from("shopping_groups").select().decodeList<ShoppingGroupRow>()
            val groups = allGroups.filter { it.createdBy != null && it.createdBy != me && fresh(it.houseId, it.createdAt) }

            val found = News(tasks, items, groups, allGroups)
            if (found.isEmpty) return found
            val people = (tasks.map { it.createdBy } + items.map { it.addedBy } + groups.map { it.createdBy }).filterNotNull().distinct()
            return found.copy(
                houses = db.from("houses").select().decodeList<HouseRow>(),
                names = db.from("profiles").select { filter { isIn("id", people) } }
                    .decodeList<ProfileRow>().associate { it.id to it.displayName },
            )
        }
    }
}
