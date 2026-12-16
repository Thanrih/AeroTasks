package app.casinha

import app.casinha.ui.components.SpokenItems
import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenItemsTest {
    @Test
    fun compras_separa_virgula_e_e() {
        assertEquals(listOf("Leite", "Pão", "Ovos"), SpokenItems.split("leite, pão e ovos", splitOnAnd = true))
        assertEquals(listOf("2 kg de arroz", "Feijão"), SpokenItems.split("2 kg de arroz e feijão.", splitOnAnd = true))
    }

    @Test
    fun tarefas_so_separam_por_virgula_e_depois() {
        assertEquals(listOf("Lavar e secar a louça"), SpokenItems.split("lavar e secar a louça", splitOnAnd = false))
        assertEquals(listOf("Tirar o lixo", "Varrer a sala"), SpokenItems.split("tirar o lixo e depois varrer a sala", splitOnAnd = false))
        assertEquals(listOf("Regar as plantas", "Pagar a luz"), SpokenItems.split("regar as plantas, pagar a luz", splitOnAnd = false))
    }

    @Test
    fun ignora_vazio() {
        assertEquals(emptyList<String>(), SpokenItems.split(" , . ", splitOnAnd = true))
    }
}
