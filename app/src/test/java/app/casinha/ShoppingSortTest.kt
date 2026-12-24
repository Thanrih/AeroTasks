package app.casinha

import app.casinha.data.remote.ShoppingGroupRow
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.feature.shopping.ShopEntry
import app.casinha.feature.shopping.ShopSort
import app.casinha.feature.shopping.ShoppingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingSortTest {
    private fun row(id: String, name: String, at: String) = ShoppingItemRow(id, "h", name, createdAt = at)
    private val rows = listOf(
        row("1", "Pão", "2026-12-15T10:00:00+00:00"),
        row("2", "açúcar", "2026-12-15T09:00:00+00:00"),
        row("3", "Arroz", "2026-12-15T11:00:00+00:00"),
        row("4", "Banana", "2026-12-14T08:00:00+00:00"),
    )

    @Test fun sortsByInsertionDateBothWays() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        assertEquals(listOf("4", "2", "1", "3"), s.sorted(rows).map { it.id })
        s.ascending = false
        assertEquals(listOf("3", "1", "2", "4"), s.sorted(rows).map { it.id })
    }

    @Test fun groupsJoinTheListAndCountPickedItems() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        val bolo = ShoppingGroupRow("g", "h", "Bolo", createdAt = "2026-12-15T09:30:00+00:00")
        s.groups.add(bolo)
        s.items.addAll(listOf(
            rows[0],
            rows[1].copy(groupId = "g"),
            rows[2],
            rows[3].copy(groupId = "g", status = "in_cart"),
        ))
        assertEquals("os itens do grupo ficam dentro dele", listOf("Bolo", "Pão", "Arroz"), s.entries.map { it.name })
        val g = s.entries.first() as ShopEntry.Group
        assertEquals(1 to 2, g.picked to g.total)
        assertEquals("o carrinho e o total continuam sendo da lista inteira", listOf("4"), s.inCart.map { it.id })

        s.sort = ShopSort.Name
        assertEquals(listOf("Arroz", "Bolo", "Pão"), s.entries.map { it.name })

        s.open(bolo)
        assertEquals(bolo, s.openGroup)
        s.groups.clear() // outra pessoa desfez o grupo
        assertEquals(null, s.openGroup)
        assertEquals("item sem grupo conhecido aparece solto", listOf("Açúcar", "Arroz", "Pão"),
            s.entries.map { it.name.replaceFirstChar { c -> c.uppercase() } })
    }

    @Test fun onlyLoosePendingItemsCanBeSelected() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        s.items.addAll(listOf(rows[0], rows[1], rows[2].copy(groupId = "g"), rows[3].copy(status = "in_cart")))
        assertEquals(listOf("2", "1"), s.loosePending.map { it.id })
        s.toggleSelected(rows[0])
        s.toggleSelected(rows[1])
        s.toggleSelected(rows[1])
        assertEquals(listOf("1"), s.selected.map { it.id })
        s.items[0] = rows[0].copy(status = "in_cart") // alguém pegou antes de agrupar
        assertEquals(emptyList<String>(), s.selected.map { it.id })
    }

    @Test fun totalsPerGroupAddUpToTheWholePurchase() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        val bolo = ShoppingGroupRow("g", "h", "Bolo", createdAt = "1")
        val vazio = ShoppingGroupRow("v", "h", "Vazio", createdAt = "2")
        s.items.add(rows[2].copy(status = "in_cart", priceCents = 500))
        assertEquals("sem grupos não há o que dividir", emptyList<Pair<String?, Int?>>(), s.cartByGroup)
        s.groups.addAll(listOf(bolo, vazio))
        s.items.add(rows[0].copy(groupId = "g", status = "in_cart"))
        assertEquals(null, s.entry(bolo).cents)
        s.items.addAll(listOf(
            rows[1].copy(groupId = "g", status = "in_cart", priceCents = 1290),
            rows[3].copy(groupId = "g", status = "in_cart", priceCents = 10),
        ))
        assertEquals(1300, s.entry(bolo).cents)
        assertEquals(listOf("Bolo" to 1300, null to 500), s.cartByGroup)
        assertEquals(1800, s.totalCents)
    }

    @Test fun cleansGroupNames() {
        assertEquals("Lasanha de domingo", ShoppingStore.cleanGroupName("  lasanha   de domingo "))
        assertEquals(null, ShoppingStore.cleanGroupName("   "))
    }

    @Test fun sortsByNameIgnoringAccentsAndCase() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        s.sort = ShopSort.Name
        assertEquals(listOf("açúcar", "Arroz", "Banana", "Pão"), s.sorted(rows).map { it.name })
        s.ascending = false
        assertEquals(listOf("Pão", "Banana", "Arroz", "açúcar"), s.sorted(rows).map { it.name })
    }
}
