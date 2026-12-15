package app.casinha

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import app.casinha.feature.house.CharacterColors
import app.casinha.feature.house.CharacterEditor
import app.casinha.feature.house.HeadAccessory
import app.casinha.feature.house.HouseFullscreen
import app.casinha.feature.house.HouseSim
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CharacterEditorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editorOpensFromTopToolbarAndDoneReturnsToGame() {
        val sim = HouseSim()
        compose.setContent { HouseFullscreen(sim, 0, 0, onClose = {}) }
        compose.onNodeWithText("Cor da geleia").assertDoesNotExist()
        compose.onNodeWithContentDescription("Editar personagem").performClick()
        compose.onNodeWithText("Seu personagem").assertExists()
        compose.onNodeWithText("Na cabeça").assertExists()
        compose.onNodeWithText("Cor da geleia").assertExists()
        compose.onNodeWithText("Pronto").performClick()
        compose.onNodeWithText("Seu personagem").assertDoesNotExist()
        compose.onNodeWithContentDescription("Editar personagem").assertExists()
    }

    @Test fun carouselAndColorsUpdateTheActualCharacter() {
        val sim = HouseSim()
        compose.setContent { CharacterEditor(sim, onClose = {}) }
        compose.onNodeWithTag("head-accessories").performScrollToIndex(HeadAccessory.Cap.ordinal)
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(HeadAccessory.Cap, sim.headAccessory) }
        compose.onNodeWithTag("head-accessories").performScrollToIndex(HeadAccessory.Headphones.ordinal)
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(HeadAccessory.Headphones, sim.headAccessory) }
        compose.onNodeWithContentDescription("Cor Rosa").performClick()
        compose.runOnIdle { assertEquals(CharacterColors.first { it.label == "Rosa" }.color, sim.color) }
        val preview = compose.onNodeWithTag("character-preview").fetchSemanticsNode().boundsInRoot
        val accessories = compose.onNodeWithTag("head-accessories").fetchSemanticsNode().boundsInRoot
        val colors = compose.onNodeWithText("Cor da geleia").fetchSemanticsNode().boundsInRoot
        assertTrue(accessories.left >= preview.right)
        assertTrue(colors.top >= accessories.bottom)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/character-editor.png")
    }

    @Test fun unknownSavedAccessoriesFallBackSafely() {
        assertEquals(HeadAccessory.None, HeadAccessory.fromSaved("not-available"))
        assertEquals(HeadAccessory.Headphones, HeadAccessory.fromSaved("Headphones"))
    }
}
