package app.casinha

import app.casinha.data.remote.ShoppingItemRow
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

    @Test fun sortsByNameIgnoringAccentsAndCase() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        s.sort = ShopSort.Name
        assertEquals(listOf("açúcar", "Arroz", "Banana", "Pão"), s.sorted(rows).map { it.name })
        s.ascending = false
        assertEquals(listOf("Pão", "Banana", "Arroz", "açúcar"), s.sorted(rows).map { it.name })
    }
}
