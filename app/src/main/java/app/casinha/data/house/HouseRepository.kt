package app.casinha.data.house

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.casinha.data.AvatarTone
import app.casinha.data.Member
import app.casinha.data.remote.HouseRow
import app.casinha.data.remote.MemberRow
import app.casinha.data.remote.ProfileRow
import app.casinha.data.remote.Supa
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.util.UUID

/** Erro de casa já em português, pronto para a tela. */
class HouseError(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Uma casa da pessoa, com o papel dela lá. */
data class MyHouse(val row: HouseRow, val role: String)

/** Papel no banco: owner (quem criou), admin ou member. */
fun roleLabel(role: String): String = when (role) {
    "owner" -> "Dono(a)"
    "admin" -> "Admin"
    else -> "Morador(a)"
}

/**
 * A casa de quem está logado: carregar, criar, entrar por código e gerar convite.
 *
 * Com o Supabase, tudo passa pelas funções do banco (create_house, join_house,
 * create_invite) com o token do usuário; a RLS decide o que cada um vê.
 * Sem o Supabase, guarda uma casa só neste aparelho (entrar por código fica indisponível).
 */
@Stable
class HouseRepository(context: Context) {
    private val prefs = context.getSharedPreferences("house", Context.MODE_PRIVATE)
    val remote: Boolean get() = Supa.configured

    var ready by mutableStateOf(false)
        private set
    var house by mutableStateOf<HouseRow?>(null)
        private set
    var members by mutableStateOf<List<Member>>(emptyList())
        private set
    var myId by mutableStateOf<String?>(null)
        private set
    var myRole by mutableStateOf("member")
        private set
    /** Todas as casas em que a pessoa mora; [house] é a aberta agora. */
    var myHouses by mutableStateOf<List<MyHouse>>(emptyList())
        private set
    /** Papel de cada morador da casa aberta (user_id → owner/admin/member). */
    var roles by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    val canInvite: Boolean get() = myRole == "owner" || myRole == "admin"
    val isOwner: Boolean get() = myRole == "owner"
    val isAdmin: Boolean get() = canInvite

    fun roleOf(userId: String): String = roles[userId] ?: "member"

    /** Admin remove morador(a); o dono remove também admins. Ninguém remove o dono. */
    fun canRemove(userId: String): Boolean {
        if (userId == myId || !isAdmin) return false
        return when (roleOf(userId)) {
            "owner" -> false
            "admin" -> isOwner
            else -> true
        }
    }

    /** Abre as casas da pessoa logada e volta para a última que ela usou. */
    suspend fun load(userId: String) {
        ready = false
        myId = userId
        try {
            if (!remote) {
                house = prefs.getString("house:$userId", null)?.let { HouseRow(it, prefs.getString("name:$it", "Minha casa")!!) }
                myRole = "owner"
                members = listOfNotNull(house?.let { Member(userId, prefs.getString("me:$userId", "Eu")!!, AvatarTone.Blue) })
            } else {
                loadMyHouses(userId)
                val last = prefs.getString("current:$userId", null)
                val pick = myHouses.firstOrNull { it.row.id == last } ?: myHouses.firstOrNull()
                if (pick == null) {
                    house = null; members = emptyList(); roles = emptyMap()
                } else {
                    myRole = pick.role
                    open(pick.row.id, pick.row)
                }
            }
        } catch (e: Exception) {
            Log.w("CasinhaHouse", "load falhou", e)
            house = null
        } finally {
            ready = true
        }
    }

    fun clear() {
        house = null; members = emptyList(); myId = null; myRole = "member"; ready = false
        myHouses = emptyList(); roles = emptyMap()
    }

    private suspend fun loadMyHouses(userId: String) {
        val mine = Supa.client.from("house_members").select { filter { eq("user_id", userId) } }.decodeList<MemberRow>()
        val rows: Map<String, HouseRow> = if (mine.isEmpty()) emptyMap() else Supa.client.from("houses")
            .select { filter { isIn("id", mine.map { it.houseId }) } }.decodeList<HouseRow>().associateBy { it.id }
        myHouses = mine.mapNotNull { m -> rows[m.houseId]?.let { MyHouse(it, m.role) } }
            .sortedBy { it.row.name.lowercase() }
    }

    /** Troca a casa aberta (tarefas, compras e moradores seguem junto). */
    suspend fun switchTo(houseId: String) = guard {
        if (houseId == house?.id) return@guard
        val target = myHouses.firstOrNull { it.row.id == houseId } ?: throw HouseError("Você não está mais nessa casa.")
        myRole = target.role
        open(target.row.id, target.row)
    }

    /** Recarrega a lista de casas (alguém pode ter tirado você de uma). */
    suspend fun refreshHouses() {
        val uid = myId ?: return
        if (!remote) return
        runCatching { loadMyHouses(uid) }
        val still = myHouses.firstOrNull { it.row.id == house?.id }
        if (still != null) myRole = still.role
        else myHouses.firstOrNull()?.let { runCatching { switchTo(it.row.id) } } ?: run { house = null; members = emptyList() }
    }

    suspend fun removeMember(userId: String) = guard {
        val h = house ?: return@guard
        Supa.client.postgrest.rpc("remove_member", buildJsonObject { put("p_house", h.id); put("p_user", userId) })
        members = loadMembers(h.id)
    }

    /** Só o dono: deixa alguém admin ou volta para morador(a). */
    suspend fun setRole(userId: String, role: String) = guard {
        val h = house ?: return@guard
        Supa.client.postgrest.rpc("set_member_role", buildJsonObject {
            put("p_house", h.id); put("p_user", userId); put("p_role", role)
        })
        members = loadMembers(h.id)
    }

    /** Só o dono: passa a casa para outra pessoa e vira admin. */
    suspend fun transferOwnership(userId: String) = guard {
        val h = house ?: return@guard
        Supa.client.postgrest.rpc("transfer_ownership", buildJsonObject { put("p_house", h.id); put("p_new_owner", userId) })
        myRole = "admin"
        myHouses = myHouses.map { if (it.row.id == h.id) it.copy(role = "admin") else it }
        members = loadMembers(h.id)
    }

    /** Sai da casa aberta. Se for o dono e estiver sozinho, a casa é apagada. Abre a próxima casa, se houver. */
    suspend fun leave() = guard {
        val h = house ?: return@guard
        Supa.client.postgrest.rpc("leave_house", buildJsonObject { put("p_house", h.id) })
        myHouses = myHouses.filter { it.row.id != h.id }
        val next = myHouses.firstOrNull()
        if (next != null) { myRole = next.role; open(next.row.id, next.row) }
        else { house = null; members = emptyList(); roles = emptyMap() }
    }

    /** Guarda o nome no perfil do banco, que é o que os outros moradores veem. */
    suspend fun setMyName(name: String) {
        val uid = myId ?: return
        val nick = name.trim().take(40).ifEmpty { return }
        if (!remote) {
            prefs.edit().putString("me:$uid", nick).apply()
            return
        }
        runCatching {
            Supa.client.from("profiles").update(buildJsonObject { put("display_name", nick) }) {
                filter { eq("id", uid) }
            }
        }.onFailure { Log.w("CasinhaHouse", "nome não salvo", it) }
        members = members.map { if (it.id == uid) it.copy(name = nick) else it }
    }

    suspend fun create(name: String): HouseRow = guard {
        val clean = name.trim().take(40)
        if (clean.isEmpty()) throw HouseError("Dê um nome para a casa.")
        if (!remote) {
            val id = UUID.randomUUID().toString()
            val uid = myId!!
            prefs.edit().putString("house:$uid", id).putString("name:$id", clean).apply()
            house = HouseRow(id, clean)
            myRole = "owner"
            members = listOf(Member(uid, prefs.getString("me:$uid", "Eu")!!, AvatarTone.Blue))
            return@guard house!!
        }
        val row = Supa.client.postgrest.rpc("create_house", buildJsonObject {
            put("p_name", clean); put("p_emoji", "🏠")
        }).decodeAs<HouseRow>()
        myRole = "owner"
        myHouses = (myHouses + MyHouse(row, "owner")).sortedBy { it.row.name.lowercase() }
        open(row.id, row)
        row
    }

    suspend fun join(code: String): HouseRow = guard {
        if (!remote) throw HouseError("Entrar por código precisa do servidor.")
        val raw = code.uppercase().replace(Regex("[^0-9A-Z]"), "").removePrefix("CASA")
        if (raw.length != 8) throw HouseError("O código tem 8 letras e números, como CASA-AB12-CD34.")
        val id = Supa.client.postgrest.rpc("join_house", buildJsonObject { put("p_code", code.trim()) })
            .data.trim().trim('"')
        if (id.isBlank() || id == "null") throw HouseError("Código inválido ou vencido. Peça um novo para quem está na casa.")
        open(id)
        myId?.let { uid -> loadMyHouses(uid) }
        myRole = myHouses.firstOrNull { it.row.id == id }?.role ?: "member"
        house!!
    }

    /** Código de convite novo. O banco só guarda o hash: ele aparece uma vez. */
    suspend fun invite(): String = guard {
        val h = house ?: throw HouseError("Você ainda não está numa casa.")
        if (!remote) throw HouseError("Convites precisam do servidor.")
        Supa.client.postgrest.rpc("create_invite", buildJsonObject { put("p_house", h.id) }).data.trim().trim('"')
    }

    suspend fun refreshMembers() {
        val h = house ?: return
        if (remote) runCatching { members = loadMembers(h.id) }
    }

    private suspend fun open(houseId: String, known: HouseRow? = null) {
        val row = known ?: Supa.client.from("houses").select { filter { eq("id", houseId) } }.decodeSingle<HouseRow>()
        members = loadMembers(houseId)
        house = row
        myId?.let { prefs.edit().putString("current:$it", houseId).apply() }
    }

    private suspend fun loadMembers(houseId: String): List<Member> {
        val rows = Supa.client.from("house_members").select { filter { eq("house_id", houseId) } }.decodeList<MemberRow>()
        roles = rows.associate { it.userId to it.role }
        if (rows.isEmpty()) return emptyList()
        val profiles = Supa.client.from("profiles").select { filter { isIn("id", rows.map { it.userId }) } }
            .decodeList<ProfileRow>().associateBy { it.id }
        // eu primeiro; depois dono, admins e moradores
        val rank = mapOf("owner" to 0, "admin" to 1, "member" to 2)
        return rows.sortedWith(compareBy({ if (it.userId == myId) 0 else 1 }, { rank[it.role] ?: 3 })).mapIndexed { i, r ->
            Member(r.userId, profiles[r.userId]?.displayName ?: "Pessoa", AvatarTone.entries[i % AvatarTone.entries.size])
        }
    }

    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (e: HouseError) {
        throw e
    } catch (e: Exception) {
        Log.w("CasinhaHouse", "falhou", e)
        throw HouseError(friendly(e), e)
    }

    companion object {
        fun friendly(e: Throwable): String {
            if (e is HttpRequestException || e is HttpRequestTimeoutException || e is IOException) {
                return "Sem conexão com o servidor. Confira a internet e tente de novo."
            }
            val m = (e.message ?: "").lowercase()
            return when {
                "too_many_attempts" in m -> "Muitas tentativas de código. Espere 15 minutos e tente de novo."
                "house_limit_reached" in m -> "Você já está em 10 casas, o máximo."
                "too_many_active_invites" in m -> "Já existem 5 convites ativos. Espere um vencer (48 h)."
                "transfer_ownership_first" in m -> "Você é o dono(a): passe a casa para outra pessoa antes de sair."
                "member_not_found" in m -> "Essa pessoa não está mais na casa."
                "invalid_role_change" in m -> "Esse papel não pode ser trocado."
                "use_leave_house" in m -> "Para sair, use Sair da casa."
                "not_member" in m -> "Você não está mais nessa casa."
                "forbidden" in m || "42501" in m -> "Você não tem permissão para isso nesta casa."
                "not_authenticated" in m || "jwt" in m -> "Sua sessão expirou. Saia e entre de novo."
                "check constraint" in m -> "Esse nome não serve: use de 1 a 40 letras."
                else -> "Algo deu errado no servidor. Tente de novo."
            }
        }
    }
}
