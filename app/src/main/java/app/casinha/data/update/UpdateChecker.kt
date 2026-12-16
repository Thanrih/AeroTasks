package app.casinha.data.update

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.casinha.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

@Serializable
internal data class GhAsset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0)

@Serializable
internal data class GhRelease(
    @SerialName("tag_name") val tag: String,
    val name: String? = null,
    @SerialName("html_url") val page: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GhAsset> = emptyList(),
)

/** Uma versão nova publicada nas releases do GitHub. */
data class AppUpdate(val version: String, val build: Int, val page: String, val apkUrl: String?, val apkBytes: Long)

/**
 * Confere as releases públicas do repositório (o build automático publica `v0.2.0-build.N`)
 * e avisa quando há uma com número de build maior que o instalado. Sem login e sem enviar
 * nada do usuário: é só um GET na API pública do GitHub.
 */
@Stable
class UpdateChecker(context: Context) {
    private val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)

    var available by mutableStateOf<AppUpdate?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    /** Resultado da última busca feita pela pessoa (no Perfil). */
    var lastResult by mutableStateOf<String?>(null)
        private set

    val currentVersion: String = BuildConfig.VERSION_NAME
    val currentBuild: Int = buildOf(BuildConfig.VERSION_NAME) ?: 0

    /** Aviso fechado para esta versão: não insiste até sair outra. */
    val dismissed: Boolean get() = available?.let { prefs.getInt("dismissed", -1) >= it.build } ?: true

    fun dismiss() {
        available?.let { prefs.edit().putInt("dismissed", it.build).apply() }
    }

    /** [manual]: a pessoa pediu no Perfil (mostra o resultado mesmo sem novidade). */
    suspend fun check(manual: Boolean = false) {
        if (checking) return
        checking = true
        try {
            val latest = withContext(Dispatchers.IO) { fetchLatest() }
            available = latest?.takeIf { it.build > currentBuild }
            lastResult = when {
                available != null -> "Versão ${available!!.version} disponível"
                latest == null -> "Nenhuma versão publicada ainda"
                else -> "Você está na versão mais nova"
            }
            if (manual && available != null) prefs.edit().remove("dismissed").apply()
        } catch (e: Exception) {
            Log.w("CasinhaUpdate", "busca falhou", e)
            lastResult = "Não deu para conferir agora. Veja a internet."
        } finally {
            checking = false
        }
    }

    private fun fetchLatest(): AppUpdate? {
        val conn = (URL(RELEASES).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "FrutigerTasks-Android")
        }
        try {
            if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return pickLatest(json.decodeFromString<List<GhRelease>>(body))
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val RELEASES = "https://api.github.com/repos/Thanrih/AeroTasks/releases?per_page=10"
        private val json = Json { ignoreUnknownKeys = true }

        /** "0.2.0-build.8" ou "v0.2.0-build.8" → 8. */
        internal fun buildOf(version: String): Int? =
            Regex("""build\.(\d+)""").find(version)?.groupValues?.get(1)?.toIntOrNull()

        /** A release publicada com o maior número de build (o CI marca todas como não-"latest"). */
        internal fun pickLatest(list: List<GhRelease>): AppUpdate? = list
            .filter { !it.draft }
            .mapNotNull { r -> buildOf(r.tag)?.let { r to it } }
            .maxByOrNull { it.second }
            ?.let { (r, b) ->
                val apk = r.assets.firstOrNull { it.name.endsWith(".apk") }
                AppUpdate(r.tag.removePrefix("v"), b, r.page, apk?.url, apk?.size ?: 0)
            }
    }
}
