package app.casinha.data.notify

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.casinha.MainActivity
import app.casinha.R
import app.casinha.ui.components.AppTab

/** Mostra os avisos. Tarefas e compras são canais separados: dá para desligar um só nos ajustes do Android. */
object Notifier {
    fun createChannels(context: Context) {
        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            NoticeKind.entries.map {
                NotificationChannelCompat.Builder(it.channel, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(if (it == NoticeKind.Tasks) "Novas tarefas" else "Novos itens e grupos de compras")
                    .build()
            },
        )
    }

    fun needsPermission(context: Context): Boolean = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    fun enabled(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun show(context: Context, notices: List<Notice>) {
        if (notices.isEmpty() || needsPermission(context)) return
        createChannels(context)
        val manager = NotificationManagerCompat.from(context)
        notices.forEach { n ->
            val tab = if (n.kind == NoticeKind.Tasks) AppTab.Tarefas else AppTab.Compras
            val open = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_TAB, tab.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val style = NotificationCompat.InboxStyle().also { s -> n.lines.take(MAX_LINES).forEach(s::addLine) }
            if (n.lines.size > MAX_LINES) style.setSummaryText("e mais ${n.lines.size - MAX_LINES}")
            val text = n.lines.joinToString(" · ")
            val built = NotificationCompat.Builder(context, n.kind.channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF1E88D6.toInt())
                .setContentTitle(n.title)
                .setContentText(text)
                .setSubText(n.houseName)
                // uma linha só pode ser longa (um grupo com vários itens): aí ela quebra em vez de cortar
                .setStyle(if (n.lines.size == 1) NotificationCompat.BigTextStyle().bigText(text) else style)
                .setContentIntent(
                    PendingIntent.getActivity(context, tab.ordinal, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
                .setAutoCancel(true)
                .build()
            // a permissão pode ser tirada entre a conferida acima e aqui
            try { manager.notify(n.key, 1, built) } catch (_: SecurityException) { return }
        }
    }

    fun clear(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    private val NoticeKind.channel: String get() = if (this == NoticeKind.Tasks) "new_tasks" else "new_shopping"
    private const val MAX_LINES = 6
}
