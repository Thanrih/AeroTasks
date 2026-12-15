package app.casinha

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.test.core.app.ApplicationProvider
import app.casinha.data.auth.AuthRepository
import app.casinha.feature.auth.AuthScreen
import app.casinha.feature.house.HouseSim
import app.casinha.feature.onboarding.OnboardingScreen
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
class AuthFlowTest {
    @get:Rule val compose = createComposeRule()
    private fun repo() = AuthRepository(ApplicationProvider.getApplicationContext())

    @Test fun signInSwitchesToSignUpWithNameField() {
        compose.setContent { AuthScreen(repo()) }
        compose.onNodeWithText("Bem-vindo").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/auth-signin.png")
        compose.onNodeWithText("Criar conta").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Crie sua conta").assertExists()
        compose.onNodeWithText("Como quer ser chamado(a)?").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/auth-signup.png")
    }

    @Test fun onboardingGoesAvatarThenHouse() {
        compose.setContent { OnboardingScreen(repo(), app.casinha.data.house.HouseRepository(ApplicationProvider.getApplicationContext()), HouseSim()) }
        compose.onNodeWithText("Bem-vindo").assertExists()
        compose.onNodeWithText("Cor da geleia").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/onboarding-avatar.png")
        // sem nome não avança
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNodeWithText("Continuar").performClick()
        compose.onNodeWithText("Diga como quer ser chamado(a).").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("Jo")
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sua casa 🏠").assertExists()
        compose.onNodeWithText("Criar casa").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/onboarding-house.png")
        compose.onNodeWithText("Tenho um código").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Código da casa").assertExists()
        compose.onNodeWithText("Entrar na casa").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/onboarding-join.png")
    }
}
