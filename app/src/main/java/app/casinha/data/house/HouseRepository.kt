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

    val canInvite: Boolean get() = myRole == "owner" || myRole == "admin"

    /** Procura a casa da pessoa logada (a primeira, se tiver mais de uma). */
    suspend fun load(userId: String) {
        ready = false
        myId = userId
        try {
            if (!remote) {
                house = prefs.getString("house:$userId", null)?.let { HouseRow(it, prefs.getString("name:$it", "Minha casa")!!) }
                myRole = "owner"
                members = listOfNotNull(house?.let { Member(userId, prefs.getString("me:$userId", "Eu")!!, AvatarTone.Blue) })
            } else {
                val mine = Supa.client.from("house_members")
                    .select { filter { eq("user_id", userId) }; limit(1) }
                    .decodeList<MemberRow>().firstOrNull()
                if (mine == null) {
                    house = null; members = emptyList()
                } else {
                    myRole = mine.role
                    open(mine.houseId)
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
        myRole = "member"
        open(id)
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
        house = known ?: Supa.client.from("houses").select { filter { eq("id", houseId) } }.decodeSingle<HouseRow>()
        members = loadMembers(houseId)
    }

    private suspend fun loadMembers(houseId: String): List<Member> {
        val rows = Supa.client.from("house_members").select { filter { eq("house_id", houseId) } }.decodeList<MemberRow>()
        if (rows.isEmpty()) return emptyList()
        val profiles = Supa.client.from("profiles").select { filter { isIn("id", rows.map { it.userId }) } }
            .decodeList<ProfileRow>().associateBy { it.id }
        // eu primeiro; depois por ordem de chegada
        return rows.sortedBy { if (it.userId == myId) 0 else 1 }.mapIndexed { i, r ->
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
                "forbidden" in m || "42501" in m -> "Só quem criou a casa pode gerar convites."
                "not_authenticated" in m || "jwt" in m -> "Sua sessão expirou. Saia e entre de novo."
                "check constraint" in m -> "Esse nome não serve: use de 1 a 40 letras."
                else -> "Algo deu errado no servidor. Tente de novo."
            }
        }
    }
}
