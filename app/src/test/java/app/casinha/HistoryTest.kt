package app.casinha

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.casinha.data.AvatarTone
import app.casinha.data.Member
import app.casinha.data.remote.PurchaseRow
import app.casinha.data.remote.ShoppingItemRow
import app.casinha.feature.shopping.HistoryBy
import app.casinha.feature.shopping.HistoryPeriodKey
import app.casinha.feature.shopping.HistoryScreen
import app.casinha.feature.shopping.ShoppingStore
import app.casinha.feature.shopping.historyPeriods
import app.casinha.feature.shopping.historyTitle
import app.casinha.ui.theme.CasinhaColors
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class HistoryTest {
    @get:Rule val compose = createComposeRule()
    private val zone = ZoneId.of("America/Araguaina")
    private val rows = listOf(
        PurchaseRow("a", 18075, 24, "eu", "2026-12-24T15:55:21.996557+00:00"),
        PurchaseRow("b", 4000, 3, "ana", "2026-12-24T12:00:00+00:00"),
        PurchaseRow("c", 0, 1, "eu", "2026-12-01T01:30:00+00:00"), // 30/11 às 22:30 no Tocantins
        PurchaseRow("d", 9990, 5, "ana", "2025-11-03T15:00:00+00:00"),
    )

    @Test fun splitsByDayMonthAndYearInLocalTime() {
        val days = historyPeriods(rows.shuffled(), HistoryBy.Day, zone = zone)
        assertEquals(listOf("2026-12-24", "2026-11-30", "2025-11-03"), days.map { it.start.toString() })
        assertEquals(22075, days.first().cents)
        assertEquals(listOf("a", "b"), days.first().purchases.map { it.id })
        assertEquals(listOf("2026-12-01", "2026-11-01", "2025-11-01"), historyPeriods(rows, HistoryBy.Month, zone = zone).map { it.start.toString() })
        assertEquals(listOf(22075, 9990), historyPeriods(rows, HistoryBy.Year, zone = zone).map { it.cents })
        val y2026 = HistoryPeriodKey(HistoryBy.Year, LocalDate.of(2026, 1, 1))
        assertEquals(2, historyPeriods(rows, HistoryBy.Month, y2026, zone).size)
    }

    @Test fun titlesInPortuguese() {
        val today = LocalDate.of(2026, 12, 24)
        assertEquals("Hoje, 24 de dezembro", historyTitle(HistoryBy.Day, today, today))
        assertEquals("Ontem, 23 de dezembro", historyTitle(HistoryBy.Day, today.minusDays(1), today))
        assertEquals("Segunda, 3 de novembro de 2025", historyTitle(HistoryBy.Day, LocalDate.of(2025, 11, 3), today))
        assertEquals("Dezembro de 2026", historyTitle(HistoryBy.Month, LocalDate.of(2026, 12, 1), today))
        assertEquals("2026", historyTitle(HistoryBy.Year, LocalDate.of(2026, 1, 1), today))
    }

    @Test fun opensAYearThenAMonthThenAPurchaseAndGoesBack() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        s.members += Member("ana", "Ana", AvatarTone.Mint)
        val h = s.history
        h.open() // sem casa aberta, não busca nada
        h.purchases.addAll(rows)
        h.items["a"] = listOf(
            ShoppingItemRow("1", "h", "Arroz", "2 kg", "in_cart", 1290),
            ShoppingItemRow("2", "h", "Café", null, "in_cart"),
        )
        compose.setContent { Box(Modifier.fillMaxSize().background(CasinhaColors.BgApp)) { HistoryScreen(s, PaddingValues(24.dp)) } }
        fun shot(n: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/history-$n.png")
        compose.onNodeWithText("24 itens").performClick()
        compose.onNodeWithText("Arroz").assertIsDisplayed()
        shot("dias")
        compose.onNodeWithText("Anos").performClick()
        shot("anos")
        compose.onNodeWithText("2026").performClick()
        shot("meses")
        compose.onNodeWithText("Dezembro de 2026").performClick()
        compose.onNodeWithText("24 itens").assertIsDisplayed()
        shot("mes-aberto")
        compose.onNodeWithContentDescription("Voltar").performClick()
        assertEquals(HistoryBy.Month, h.by)
        compose.onNodeWithContentDescription("Voltar").performClick()
        assertEquals(HistoryBy.Year to null, h.by to h.inside)
        compose.runOnIdle { h.back() }
        assertEquals(false, h.isOpen)
    }

    @Test fun listHasTheHistoryButton() {
        val s = ShoppingStore(CoroutineScope(Dispatchers.Unconfined))
        compose.setContent { Box(Modifier.fillMaxSize().background(CasinhaColors.BgApp)) { app.casinha.feature.shopping.FullList(s, PaddingValues(24.dp), {}, {}, {}) } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/history-botao.png")
        compose.onNodeWithContentDescription("Histórico de compras").performClick()
        assertEquals(true, s.history.isOpen)
    }
}
