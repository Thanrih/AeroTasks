package app.casinha

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import app.casinha.data.notify.News
import app.casinha.data.notify.NoticeKind
import app.casinha.data.notify.Notifier
import app.casinha.data.remote.HouseRow
import app.casinha.data.remote.ShoppingGroupRow
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.feature.tasks.TaskRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewsTest {
    private val casa = HouseRow("h", "Casa")
    private val names = mapOf("ana" to "Ana")
    private fun at(min: Int) = "2026-12-24T10:%02d:00.5+00:00".format(min)
    private fun item(id: String, name: String, group: String? = null, min: Int = 1) =
        ShoppingItemRow(id, "h", name, addedBy = "ana", groupId = group, createdAt = at(min))
    private fun task(id: String, title: String, to: String? = null, min: Int = 1) =
        TaskRow(id, "h", title, assignedTo = to, createdBy = "ana", createdAt = at(min))

    @Test fun newGroupTellsItsItemsInOneLine() {
        val bolo = ShoppingGroupRow("g", "h", "Bolo", "ana", at(1))
        val news = News(items = listOf(item("2", "Ovos", "g", 3), item("1", "Leite", "g", 2)),
            groups = listOf(bolo), allGroups = listOf(bolo), houses = listOf(casa), names = names)
        val n = news.notices("eu").single()
        assertEquals("Novo grupo de compras", n.title)
        assertEquals(listOf("Ana criou o grupo “Bolo”: Leite, Ovos"), n.lines)
        assertNull("com uma casa só, o nome dela é ruído", n.houseName)
        assertEquals(Instant.parse("2026-12-24T10:03:00.5Z"), news.newest)
    }

    @Test fun itemInAnOldGroupSaysWhichGroup() {
        val bolo = ShoppingGroupRow("g", "h", "Bolo", "eu", at(0))
        val n = News(items = listOf(item("1", "Leite", "g"), item("2", "Pão", min = 2)),
            allGroups = listOf(bolo), houses = listOf(casa), names = names).notices("eu").single()
        assertEquals("2 novos itens na lista de compras", n.title)
        assertEquals(listOf("Ana adicionou “Leite” em “Bolo”", "Ana adicionou “Pão”"), n.lines)
    }

    @Test fun tasksAndShoppingAreSeparateAndNameTheHouseWhenThereAreTwo() {
        val news = News(tasks = listOf(task("t", "Lavar louça", to = "eu")), items = listOf(item("1", "Leite")),
            houses = listOf(casa, HouseRow("p", "Praia")), names = names).notices("eu")
        assertEquals(listOf(NoticeKind.Tasks, NoticeKind.Shopping), news.map { it.kind })
        assertEquals("Ana passou “Lavar louça” para você", news[0].lines.single())
        assertEquals("Casa", news[1].houseName)
    }

    @Test fun showsOnlyWithPermissionAndKeepsEarlierNotices() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
        fun news(id: String) = News(tasks = listOf(task(id, "Lavar louça")), houses = listOf(casa), names = names).notices("eu")
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notifier.show(app, news("a"))
        assertEquals(0, shown.size())
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notifier.show(app, news("a"))
        Notifier.show(app, news("b"))
        assertEquals(2, shown.size())
        assertEquals("Ana adicionou “Lavar louça”", shadowOf(shown.allNotifications.first()).contentText)
    }
}
