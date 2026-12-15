package app.casinha

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.graphics.Color
import app.casinha.feature.house.HouseFullscreen
import app.casinha.feature.house.HouseSim
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renderiza a tela de Tarefas no tamanho do Figma (390×844) sem emulador e
 * percorre os fluxos animados. Saída: app/build/outputs/roborazzi/.
 *
 * O relógio é manual: as bolhas do fundo animam para sempre, então o teste nunca ficaria ocioso.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

    private fun advance(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
    }

    @Test
    fun fluxos() {
        compose.mainClock.autoAdvance = false
        compose.setContent { CasinhaApp() }
        advance(60)
        shot("00-entrada-60ms")
        advance(1_000)
        shot("01-tarefas")

        // concluir "Tirar o lixo": quadro no meio das bolhas, depois o estado assentado
        compose.onNodeWithContentDescription("Concluir Tirar o lixo").performClick()
        advance(200)
        shot("02-concluir-200ms")
        advance(1_500)
        shot("03-concluida")

        // pegar "Comprar gás": aviso entra e o avatar substitui o botão
        compose.onAllNodesWithText("Pegar").onFirst().performClick()
        advance(120)
        shot("04-pegar-120ms")
        advance(1_000)
        shot("05-pegou")

        // filtro "Livres": pílula deslizando
        compose.onNodeWithText("Livres", substring = true).performClick()
        advance(110)
        shot("06-filtro-110ms")
        advance(1_000)
        shot("07-filtro-livres")

        // aviso fecha sozinho depois de 4 s
        advance(4_500)
        shot("08-aviso-fechou")
    }

    @Test
    fun casinha() {
        compose.mainClock.autoAdvance = false
        compose.setContent { CasinhaApp() }
        advance(1_200)
        shot("10-card-casinha")
        compose.onNodeWithContentDescription("Abrir a casinha em tela cheia").performClick()
        advance(90)
        shot("11-abrindo-90ms")
        advance(800)
        shot("12-tela-cheia")
    }

    @Test
    fun personagem() {
        val sim = HouseSim()
        compose.mainClock.autoAdvance = false
        compose.setContent { HouseFullscreen(sim, 8, 12) {} }
        advance(400)
        compose.runOnIdle { sim.tapSofa() }
        advance(700)
        shot("13-andando")
        advance(4_000)
        shot("14-sentado")
        compose.runOnIdle { sim.tapCharacter(); sim.color = Color(0xFFFF8FB8) }
        advance(250)
        shot("15-alegre-rosa")
        compose.runOnIdle { sim.tapFloor(4.5f, 4.5f) }
        advance(1_500)
        shot("16-indo-pro-chao")
    }
}
