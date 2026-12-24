package app.casinha.data.notify

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.casinha.data.remote.Supa
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Confere se alguém da casa adicionou algo e avisa. Roda a cada 15 minutos (o mínimo do
 * Android) mesmo com o app fechado, e logo em seguida quando o app aberto recebe a novidade ao vivo.
 */
class NewsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (Supa.configured) running.withLock { check() }
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // sem internet ou servidor fora: a próxima conferida parte do mesmo ponto
        Log.w("CasinhaNews", "conferida falhou", e)
        Result.success()
    }

    private suspend fun check() {
        val me = signedInUser() ?: return
        val prefs = applicationContext.getSharedPreferences("news", Context.MODE_PRIVATE)
        val since = prefs.getString("since:$me", null)?.let(Instant::parse)
        if (since == null) { // primeira vez neste aparelho: só marca de onde começar
            prefs.edit().putString("since:$me", Instant.now().toString()).commit()
            return
        }
        val news = News.fetch(me, since)
        val newest = news.newest ?: return
        // saiu da conta enquanto buscava: não mostra nada
        if (Supa.client.auth.currentUserOrNull()?.id != me) return
        Notifier.show(applicationContext, news.notices(me))
        prefs.edit().putString("since:$me", newest.toString()).commit()
    }

    /**
     * Com o app fechado, o supabase-kt para de renovar a sessão e volta para Initializing até
     * o app abrir de novo; nesse caso ela é recarregada do aparelho aqui.
     */
    private suspend fun signedInUser(): String? {
        val auth = Supa.client.auth
        suspend fun settled(ms: Long) = withTimeoutOrNull(ms) {
            auth.sessionStatus.first { it is SessionStatus.Authenticated || it is SessionStatus.NotAuthenticated }
        }
        if (settled(5_000) == null) { auth.loadFromStorage(); settled(20_000) }
        return auth.currentUserOrNull()?.id
    }

    companion object {
        private const val PERIODIC = "news"
        private const val SOON = "news-soon"
        private val running = Mutex()
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun start(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<NewsWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
            )
        }

        /** Espera uns segundos para juntar num aviso só o que chega em sequência. */
        fun checkSoon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                SOON, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<NewsWorker>().setInitialDelay(4, TimeUnit.SECONDS).setConstraints(online).build(),
            )
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).run { cancelUniqueWork(PERIODIC); cancelUniqueWork(SOON) }
            Notifier.clear(context)
        }
    }
}
