package app.casinha.feature.tasks

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.util.Log
import app.casinha.data.Member
import app.casinha.data.PickMode
import app.casinha.data.Recurrence
import app.casinha.data.Task
import app.casinha.data.remote.HouseRow
import app.casinha.data.remote.Supa
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Count
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class TaskFilter { All, Mine, Free }

data class ClaimToast(val taskId: String, val title: String)

/** Uma linha de `public.tasks`. */
@Serializable
data class TaskRow(
    val id: String,
    @SerialName("house_id") val houseId: String,
    val title: String,
    @SerialName("pick_mode") val pickMode: String = "open",
    @SerialName("assigned_to") val assignedTo: String? = null,
    @SerialName("due_on") val dueOn: String? = null,
    val recurrence: String = "none",
    val status: String = "pending",
    @SerialName("completed_by") val completedBy: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

/**
 * Tarefas da casa, direto do Supabase e ao vivo: cada ação é a RPC do banco
 * (`claim_task`, `release_task`, `complete_task`, `reopen_task`) ou um insert em `tasks`.
 * A tela muda na hora e volta atrás se o servidor recusar.
 */
@Stable
class TasksState(private val scope: CoroutineScope) {
    var houseName by mutableStateOf("")
    var houseEmoji by mutableStateOf("🏠")
    var meId by mutableStateOf("")
        private set
    private var myName by mutableStateOf("")

    /** Os moradores reais (vêm do HouseRepository). */
    var members by mutableStateOf<List<Member>>(emptyList())

    /** Outra pessoa criou uma tarefa (chegou ao vivo). */
    var onOthersAdded: () -> Unit = {}

    private val rows = mutableStateListOf<TaskRow>()
    /** Pegou agora (mostra "Você pegou · agora" até sair da tela). */
    private val claimedNow = mutableStateListOf<String>()

    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
    var filter by mutableStateOf(TaskFilter.All)
    /** Conclusões da semana (seg–dom) na casa; o total soma o que ainda falta. */
    var weekDone by mutableIntStateOf(0)
        private set
    val weekTotal: Int get() = weekDone + pending.size
    var toast by mutableStateOf<ClaimToast?>(null)
        private set
    /** Tarefa excluída há pouco: some na hora e só é apagada no banco depois do "Desfazer". */
    var deleted by mutableStateOf<ClaimToast?>(null)
        private set
    /** Admin da casa pode excluir qualquer tarefa; os outros, só as que criaram. */
    var isAdmin by mutableStateOf(false)
    private val pendingDeletes = mutableMapOf<String, Pair<TaskRow, Job>>()

    /** A entrada do cabeçalho já tocou nesta sessão do app (não repete ao voltar para a aba). */
    var entered = false

    private var houseId: String? = null
    private var channel: RealtimeChannel? = null
    private var listen: Job? = null

    val tasks: List<Task> get() = rows.map(::toTask)

    val me: Member get() = member(meId) ?: Member(meId, myName.ifBlank { "Você" }, app.casinha.data.AvatarTone.Blue)
    fun member(id: String?): Member? = members.firstOrNull { it.id == id }

    val pending: List<Task> get() = tasks.filter { !it.done }
    /** Feitas: só as de hoje, para a lista não crescer para sempre. */
    val done: List<Task>
        get() = rows.filter { it.status == "done" && isToday(it.completedAt) }
            .sortedByDescending { it.completedAt }.map(::toTask)
    val freeCount: Int get() = pending.count { it.isFree }

    val visiblePending: List<Task>
        get() = when (filter) {
            TaskFilter.All -> pending
            TaskFilter.Mine -> pending.filter { it.assignedTo == meId }
            TaskFilter.Free -> pending.filter { it.isFree }
        }

    fun setMe(id: String, name: String) {
        meId = id
        myName = name
    }

    /** Abre as tarefas da casa e passa a ouvir as mudanças. */
    fun start(h: HouseRow) {
        houseName = h.name
        houseEmoji = h.emoji
        if (houseId == h.id) return
        houseId = h.id
        if (!Supa.configured) {
            loading = false
            error = "Supabase não configurado (local.properties)."
            return
        }
        loading = true
        scope.launch {
            guard {
                reload()
                listenSafely(h.id)
            }
            loading = false
        }
    }

    fun retry() {
        val id = houseId ?: return
        loading = true
        error = null
        scope.launch { guard { reload(); listenSafely(id) }; loading = false }
    }

    fun stop() {
        channel?.let { ch -> scope.launch { runCatching { Supa.client.realtime.removeChannel(ch) } } }
        listen?.cancel()
        channel = null
        houseId = null
        rows.clear()
    }

    private suspend fun reload() {
        val id = houseId ?: return
        val list = Supa.client.from("tasks").select {
            filter {
                eq("house_id", id)
                or {
                    eq("status", "pending")
                    gte("completed_at", startOfToday())
                }
            }
        }.decodeList<TaskRow>()
        rows.clear()
        rows.addAll(list.filter { it.id !in pendingDeletes })
        error = null
        countWeek()
    }

    private suspend fun countWeek() {
        val id = houseId ?: return
        val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(ZoneId.systemDefault()).toOffsetDateTime().toString()
        weekDone = Supa.client.from("task_completions").select {
            count(Count.EXACT)
            head = true
            filter {
                eq("house_id", id)
                gte("completed_at", monday)
            }
        }.countOrNull()?.toInt() ?: 0
    }

    /** Sem tempo real a lista ainda funciona; só registra a falha. */
    private suspend fun listenSafely(id: String) {
        runCatching { subscribe(id) }.onFailure { Log.w("CasinhaTasks", "realtime", it) }
    }

    private suspend fun subscribe(id: String) {
        channel?.let { runCatching { Supa.client.realtime.removeChannel(it) } }
        listen?.cancel()
        // Nome novo a cada assinatura: channel(nome) devolve o canal antigo se ele ainda
        // estiver registrado (já conectado), e aí postgresChangeFlow falha.
        val ch = Supa.client.channel("tasks-$id-${System.nanoTime()}")
        val changes = ch.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "tasks"
            filter("house_id", FilterOperator.EQ, id)
        }
        val deletes = ch.postgresChangeFlow<PostgresAction.Delete>(schema = "public") { table = "tasks" }
        listen = scope.launch {
            launch {
                changes.collect { action ->
                    when (action) {
                        is PostgresAction.Insert -> {
                            val row = action.decodeRecord<TaskRow>()
                            upsert(row)
                            if (row.createdBy != meId) onOthersAdded()
                        }
                        is PostgresAction.Update -> {
                            upsert(action.decodeRecord())
                            runCatching { countWeek() }
                        }
                        else -> Unit
                    }
                }
            }
            launch {
                deletes.collect { action ->
                    val gone = action.oldRecord["id"]?.jsonPrimitive?.content ?: return@collect
                    rows.removeAll { it.id == gone }
                }
            }
        }
        ch.subscribe()
        channel = ch
    }

    private fun upsert(row: TaskRow) {
        if (row.id in pendingDeletes) return
        val i = rows.indexOfFirst { it.id == row.id }
        if (i >= 0) rows[i] = row else rows.add(row)
    }

    private fun row(id: String): TaskRow? = rows.firstOrNull { it.id == id }

    /** Muda na hora; se o servidor recusar, volta como estava e mostra o motivo. */
    private fun optimistic(id: String, change: (TaskRow) -> TaskRow, call: suspend () -> TaskRow?, onFail: () -> Unit = {}) {
        val before = row(id) ?: return
        upsert(change(before))
        scope.launch {
            try {
                call()?.let(::upsert)
                runCatching { countWeek() }
            } catch (e: Exception) {
                upsert(before)
                onFail()
                error = friendly(e)
            }
        }
    }

    private suspend fun rpc(name: String, id: String): TaskRow =
        Supa.client.postgrest.rpc(name, buildJsonObject { put("p_task", id) }).decodeAs<TaskRow>()

    /** Excluir: tira da lista na hora; apaga no banco em 4 s, a menos que desfaça. */
    fun delete(id: String) {
        val r = row(id) ?: return
        deleted?.let { flushDelete(it.taskId) }
        rows.removeAll { it.id == id }
        val job = scope.launch {
            delay(DELETE_GRACE_MS)
            flushDelete(id)
        }
        pendingDeletes[id] = r to job
        deleted = ClaimToast(id, r.title)
    }

    fun undoDelete() {
        val d = deleted ?: return
        deleted = null
        val (r, job) = pendingDeletes.remove(d.taskId) ?: return
        job.cancel()
        upsert(r)
    }

    private fun flushDelete(id: String) {
        val (r, job) = pendingDeletes.remove(id) ?: return
        job.cancel()
        if (deleted?.taskId == id) deleted = null
        scope.launch {
            try {
                // com RLS, apagar sem permissão não dá erro: só não apaga nada
                val gone = Supa.client.from("tasks").delete {
                    select()
                    filter { eq("id", id) }
                }.decodeList<TaskRow>()
                if (gone.isEmpty()) throw IllegalStateException("forbidden")
                runCatching { countWeek() }
            } catch (e: Exception) {
                upsert(r)
                error = if (e.message == "forbidden") "Só quem criou ou um admin pode excluir essa tarefa." else friendly(e)
            }
        }
    }

    /** "Pegar": só funciona se ainda estiver livre (a RPC confere no banco). */
    fun claim(id: String) {
        val t = row(id) ?: return
        if (t.assignedTo != null || t.status != "pending") return
        claimedNow += id
        toast = ClaimToast(id, t.title)
        optimistic(id, { it.copy(assignedTo = meId) }, { rpc("claim_task", id) }) {
            claimedNow.remove(id); toast = null
        }
    }

    /** "Desfazer": devolve a tarefa. */
    fun undoClaim() {
        val current = toast ?: return
        toast = null
        claimedNow.remove(current.taskId)
        optimistic(current.taskId, { it.copy(assignedTo = null, pickMode = "open") }, { rpc("release_task", current.taskId) })
    }

    fun dismissToast() {
        toast = null
    }

    /** Pode concluir: quem é o responsável, ou qualquer um se estiver livre. */
    fun canComplete(task: Task): Boolean = !task.done && (task.assignedTo == null || task.assignedTo == meId)

    fun complete(id: String) {
        val t = row(id) ?: return
        if (!canComplete(toTask(t))) return
        if (toast?.taskId == id) toast = null
        claimedNow.remove(id)
        val change: (TaskRow) -> TaskRow = if (t.recurrence == "none") {
            { it.copy(status = "done", completedBy = meId, completedAt = OffsetDateTime.now().toString(), assignedTo = it.assignedTo ?: meId) }
        } else {
            { it } // repetição: o banco empurra a data; a tela atualiza quando a resposta chega
        }
        weekDone += 1
        optimistic(id, change, { rpc("complete_task", id) }) { weekDone -= 1 }
    }

    /** Desmarcar uma tarefa feita (toque no círculo verde). */
    fun reopen(id: String) {
        val t = row(id) ?: return
        if (t.status != "done" || t.completedBy != meId) return
        weekDone = (weekDone - 1).coerceAtLeast(0)
        optimistic(id, { it.copy(status = "pending", completedBy = null, completedAt = null) }, { rpc("reopen_task", id) }) {
            weekDone += 1
        }
    }

    /** Campo rápido: título + Enter cria uma tarefa livre para hoje. */
    fun add(title: String) {
        val clean = title.trim().take(120)
        val house = houseId ?: return
        if (clean.isEmpty() || meId.isEmpty()) return
        scope.launch {
            try {
                val created = Supa.client.from("tasks").insert(buildJsonObject {
                    put("house_id", house)
                    put("title", clean)
                    put("pick_mode", "open")
                    put("due_on", LocalDate.now().toString())
                }) { select() }.decodeSingle<TaskRow>()
                upsert(created)
            } catch (e: Exception) {
                error = friendly(e)
            }
        }
    }

    /** Linha de detalhe do card. */
    fun detail(task: Task): String = when {
        task.done -> task.doneNote ?: "Feita"
        task.claimedNow -> "Você pegou · agora"
        task.isFree -> "${task.schedule} · quem pegar"
        task.assignedTo == meId -> "${task.schedule} · Você"
        else -> "${task.schedule} · ${member(task.assignedTo)?.name ?: "alguém"}"
    }

    private fun toTask(r: TaskRow): Task {
        val done = r.status == "done"
        return Task(
            id = r.id,
            title = r.title,
            pickMode = if (r.pickMode == "assigned") PickMode.Assigned else PickMode.Open,
            assignedTo = r.assignedTo,
            recurrence = when (r.recurrence) { "daily" -> Recurrence.Daily; "weekly" -> Recurrence.Weekly; else -> Recurrence.None },
            schedule = schedule(r),
            done = done,
            completedBy = r.completedBy,
            doneNote = if (done) doneNote(r) else null,
            claimedNow = r.id in claimedNow && r.assignedTo == meId,
            canDelete = isAdmin || (r.createdBy != null && r.createdBy == meId),
        )
    }

    private fun doneNote(r: TaskRow): String {
        val time = r.completedAt?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).format(hhmm) }.getOrNull() }
        val who = if (r.completedBy == meId) "Você" else member(r.completedBy)?.name ?: "Alguém"
        return if (time != null) "$who fez às $time" else "$who fez"
    }

    private suspend fun guard(block: suspend () -> Unit) {
        try { block() } catch (e: Exception) { error = friendly(e) }
    }

    companion object {
        const val DELETE_GRACE_MS = 4_000L

        private val hhmm = DateTimeFormatter.ofPattern("HH:mm")
        private val ddmm = DateTimeFormatter.ofPattern("dd/MM")
        private val ptBr = Locale.forLanguageTag("pt-BR")

        private fun startOfToday(): String =
            LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toOffsetDateTime().toString()

        private fun isToday(iso: String?): Boolean = iso != null && runCatching {
            OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
        }.getOrDefault(false)

        /** "Toda terça", "Todo dia", "Hoje", "Amanhã", "Ontem", "12/12", "Sem data". */
        internal fun schedule(r: TaskRow, today: LocalDate = LocalDate.now()): String {
            val due = r.dueOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            return when (r.recurrence) {
                "daily" -> "Todo dia"
                "weekly" -> due?.let {
                    val day = it.dayOfWeek.getDisplayName(TextStyle.FULL, ptBr).substringBefore("-")
                    if (it.dayOfWeek == DayOfWeek.SATURDAY || it.dayOfWeek == DayOfWeek.SUNDAY) "Todo $day" else "Toda $day"
                } ?: "Toda semana"
                else -> when (due) {
                    null -> "Sem data"
                    today -> "Hoje"
                    today.plusDays(1) -> "Amanhã"
                    today.minusDays(1) -> "Ontem"
                    else -> due.format(ddmm)
                }
            }
        }

        internal fun friendly(e: Throwable): String {
            Log.w("CasinhaTasks", "falha", e)
            val text = ((e as? RestException)?.let { it.error + " " + it.description } ?: e.message).orEmpty()
            return when {
                e is HttpRequestException || e.cause is java.io.IOException -> "Sem conexão. Confira a internet e tente de novo."
                "task_unavailable" in text -> "Alguém pegou essa tarefa antes."
                "not_assignee" in text -> "Essa tarefa é de outra pessoa."
                "task_not_pending" in text -> "Essa tarefa já foi feita."
                "task_not_found" in text -> "Essa tarefa não existe mais."
                "forbidden" in text -> "Você não pode mudar essa tarefa."
                "not_authenticated" in text || "JWT" in text -> "Sua sessão venceu. Entre de novo."
                else -> "Não deu para salvar. Tente de novo."
            }
        }
    }
}
