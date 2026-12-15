package app.casinha

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.casinha.data.auth.AuthRepository
import app.casinha.feature.house.HouseSim
import app.casinha.feature.profile.ProfileScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ProfileTest {
    @get:Rule val compose = createComposeRule()

    @Test fun profileShowsOptionsAndAsksBeforeLogout() {
        var editor = false
        val auth = AuthRepository(ApplicationProvider.getApplicationContext())
        val houses = app.casinha.data.house.HouseRepository(ApplicationProvider.getApplicationContext())
        compose.setContent { ProfileScreen(auth, houses, HouseSim(), PaddingValues(24.dp), onEditCharacter = { editor = true }) }
        compose.onNodeWithText("Editar personagem").performClick()
        compose.runOnIdle { assert(editor) }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/profile.png")
        compose.onNodeWithText("Sair da conta").performClick()
        compose.onNodeWithText("Sair da conta?").assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Sair da conta?").assertDoesNotExist()
    }
}
