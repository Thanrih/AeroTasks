package app.casinha.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.casinha.data.remote.Supa
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.user.UserInfo
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Quem está usando o app. [name] é como a pessoa quer ser chamada. */
data class Session(val userId: String, val email: String, val name: String)

/** Erro mostrado embaixo do campo certo ([field]) ou no formulário todo (null). */
class AuthError(val field: AuthField?, message: String, cause: Throwable? = null) : Exception(message, cause)

enum class AuthField { Name, Email, Password }

/**
 * Login feito uma vez: a sessão fica no aparelho e o app abre direto na casa depois.
 *
 * Com o Supabase configurado (local.properties), usa o Supabase Auth, que já guarda e
 * renova a sessão sozinho. Sem ele, cria uma conta só neste aparelho, com a senha guardada
 * como hash PBKDF2 (nunca em texto), para o fluxo funcionar no desenvolvimento.
 *
 * O primeiro acesso (personagem e casa) é marcado por usuário: outra conta no mesmo
 * aparelho passa por ele de novo.
 */
@Stable
class AuthRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("auth", Context.MODE_PRIVATE)

    /** null enquanto restaura a sessão salva. */
    var ready by mutableStateOf(false)
        private set
    var session by mutableStateOf<Session?>(null)
        private set
    var onboarded by mutableStateOf(false)
        private set

    val remote: Boolean get() = Supa.configured

    suspend fun restore() {
        session = if (remote) {
            runCatching {
                val auth = Supa.client.auth
                auth.awaitInitialization()
                auth.currentUserOrNull()?.toSession()
            }.getOrNull()
        } else {
            prefs.getString(KEY_CURRENT, null)?.let { email ->
                Session(localId(email), email, prefs.getString("name:$email", null).orEmpty())
            }
        }
        onboarded = session?.let { prefs.getBoolean("onboarded:${it.userId}", false) } ?: false
        ready = true
    }

    suspend fun signIn(email: String, password: String) {
        val mail = checkEmail(email)
        if (password.isEmpty()) throw AuthError(AuthField.Password, "Digite sua senha.")
        val s = if (remote) {
            try {
                Supa.client.auth.signInWith(Email) { this.email = mail; this.password = password }
            } catch (e: Exception) {
                throw remoteError(e)
            }
            Supa.client.auth.currentUserOrNull()?.toSession() ?: throw AuthError(null, "Não deu para entrar. Tente de novo.")
        } else {
            val stored = prefs.getString("hash:$mail", null)
                ?: throw AuthError(AuthField.Email, "Não achamos conta com esse e-mail.")
            if (!matches(password, stored)) throw AuthError(AuthField.Password, "Senha incorreta.")
            Session(localId(mail), mail, prefs.getString("name:$mail", null).orEmpty())
        }
        open(s)
    }

    /** Devolve false quando o Supabase pede para confirmar o e-mail antes de entrar. */
    suspend fun signUp(name: String, email: String, password: String): Boolean {
        val nick = name.trim()
        if (nick.isEmpty()) throw AuthError(AuthField.Name, "Diga como quer ser chamado(a).")
        val mail = checkEmail(email)
        if (password.length < 6) throw AuthError(AuthField.Password, "Use pelo menos 6 caracteres.")
        if (remote) {
            try {
                Supa.client.auth.signUpWith(Email) {
                    this.email = mail
                    this.password = password
                    data = buildJsonObject { put("name", nick.take(40)); put("display_name", nick.take(40)) }
                }
            } catch (e: Exception) {
                throw remoteError(e)
            }
            val user = Supa.client.auth.currentUserOrNull() ?: return false
            open(user.toSession().copy(name = nick))
        } else {
            if (prefs.contains("hash:$mail")) throw AuthError(AuthField.Email, "Esse e-mail já tem conta. Entre com ele.")
            prefs.edit().putString("hash:$mail", hash(password)).putString("name:$mail", nick.take(40)).apply()
            open(Session(localId(mail), mail, nick.take(40)))
        }
        return true
    }

    /** Só existe com o Supabase: sem servidor não há como mandar o e-mail. */
    suspend fun resetPassword(email: String) {
        val mail = checkEmail(email)
        try {
            Supa.client.auth.resetPasswordForEmail(mail)
        } catch (e: Exception) {
            throw remoteError(e)
        }
    }

    /** Fim do primeiro acesso: guarda o nome escolhido e não pergunta mais. */
    fun finishOnboarding(name: String) {
        val s = session ?: return
        val nick = name.trim().take(40).ifEmpty { s.name }
        prefs.edit()
            .putBoolean("onboarded:${s.userId}", true)
            .putString("name:${s.email}", nick)
            .apply()
        session = s.copy(name = nick)
        onboarded = true
    }

    /** A pessoa está sem casa (saiu ou é a primeira vez com casas): refaz o primeiro acesso. */
    fun requireOnboarding() {
        val s = session ?: return
        prefs.edit().putBoolean("onboarded:${s.userId}", false).apply()
        onboarded = false
    }

    /** Sai da conta neste aparelho. O personagem e o primeiro acesso ficam guardados. */
    suspend fun signOut() {
        if (remote) runCatching { Supa.client.auth.signOut() }
        prefs.edit().remove(KEY_CURRENT).apply()
        session = null
        onboarded = false
    }

    /** Troca como a pessoa é chamada (no aparelho e, se der, no Supabase). */
    suspend fun rename(name: String) {
        val s = session ?: return
        val nick = name.trim().take(40)
        if (nick.isEmpty()) throw AuthError(AuthField.Name, "Diga como quer ser chamado(a).")
        prefs.edit().putString("name:${s.email}", nick).apply()
        session = s.copy(name = nick)
        if (remote) runCatching {
            Supa.client.auth.updateUser { data = buildJsonObject { put("display_name", nick) } }
        }
    }

    private fun open(s: Session) {
        val name = s.name.ifEmpty { prefs.getString("name:${s.email}", null).orEmpty() }
        prefs.edit().putString(KEY_CURRENT, s.email).putString("name:${s.email}", name).apply()
        session = s.copy(name = name)
        onboarded = prefs.getBoolean("onboarded:${s.userId}", false)
    }

    private fun UserInfo.toSession(): Session {
        val mail = email.orEmpty()
        val meta = userMetadata?.get("display_name")?.jsonPrimitive?.content
        return Session(id, mail, meta ?: prefs.getString("name:$mail", null).orEmpty())
    }

    private fun checkEmail(email: String): String {
        val mail = email.trim().lowercase()
        if (mail.isEmpty()) throw AuthError(AuthField.Email, "Digite seu e-mail.")
        if (!EMAIL.matches(mail)) throw AuthError(AuthField.Email, "Confira o e-mail: falta algo nele.")
        return mail
    }

    /**
     * Traduz a resposta do Supabase pelo código de erro dele (ex.: over_email_send_rate_limit).
     * "Sem conexão" só quando a requisição nem chegou ao servidor.
     */
    private fun remoteError(e: Exception): AuthError {
        Log.w("CasinhaAuth", "auth falhou", e)
        if (e is HttpRequestException || e is HttpRequestTimeoutException || e is IOException) {
            return AuthError(null, "Sem conexão com o servidor. Confira a internet e tente de novo.", e)
        }
        val rest = e as? RestException
        val code = (rest?.error ?: "").lowercase()
        val text = (code + " " + (rest?.description ?: "") + " " + (e.message ?: "")).lowercase()
        return when {
            "rate_limit" in text || "rate limit" in text || rest?.statusCode == 429 ->
                AuthError(null, "Muitas tentativas agora há pouco. Espere alguns minutos e tente de novo.", e)
            "invalid_credentials" in text || "invalid login" in text ->
                AuthError(AuthField.Password, "E-mail ou senha incorretos.", e)
            "email_not_confirmed" in text || "not confirmed" in text ->
                AuthError(null, "Confirme seu e-mail pelo link que enviamos e entre de novo.", e)
            "user_already_exists" in text || "already registered" in text || "email_exists" in text ->
                AuthError(AuthField.Email, "Esse e-mail já tem conta. Entre com ele.", e)
            "weak_password" in text || ("password" in text && "at least" in text) ->
                AuthError(AuthField.Password, "Senha fraca: use letras e números, 6 ou mais.", e)
            "email_address_invalid" in text || "invalid format" in text ->
                AuthError(AuthField.Email, "Esse e-mail não foi aceito. Confira se está certo.", e)
            "signup_disabled" in text ->
                AuthError(null, "Criar conta está desligado no servidor agora.", e)
            else -> AuthError(null, rest?.description?.takeIf { it.isNotBlank() }?.let { "O servidor recusou: $it" }
                ?: "Algo deu errado no servidor. Tente de novo.", e)
        }
    }

    private fun localId(email: String) = "local:$email"

    private fun hash(password: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return b64(salt) + ":" + b64(derive(password, salt))
    }

    private fun matches(password: String, stored: String): Boolean {
        val (salt, expected) = stored.split(":").takeIf { it.size == 2 } ?: return false
        val got = derive(password, Base64.decode(salt, Base64.NO_WRAP))
        return java.security.MessageDigest.isEqual(got, Base64.decode(expected, Base64.NO_WRAP))
    }

    private fun derive(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, 60_000, 256)).encoded

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private companion object {
        const val KEY_CURRENT = "current"
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$")
    }
}
