package app.casinha

import androidx.test.core.app.ApplicationProvider
import app.casinha.data.auth.AuthError
import app.casinha.data.auth.AuthField
import app.casinha.data.auth.AuthRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Fala com o Supabase de verdade: login inválido (não cria nada, não manda e-mail). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuthErrorLiveTest {
    @Test fun wrongPasswordIsNotReportedAsNoConnection() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        // no aparelho o androidx.startup faz isso; no Robolectric, não
        Class.forName("com.russhwolf.settings.SettingsInitializer").getDeclaredConstructor().newInstance().let {
            it.javaClass.getMethod("create", android.content.Context::class.java).invoke(it, ctx)
        }
        val auth = AuthRepository(ctx)
        assumeTrue(auth.remote)
        val e = runCatching { auth.signIn("nao-existe-teste@example.com", "senha-errada-123") }.exceptionOrNull()
        val err = e as AuthError
        println("mensagem: ${err.message}")
        println("causa: ${err.cause?.javaClass?.name} :: ${err.cause?.message}")
        assertEquals(AuthField.Password, err.field)
        assertEquals("E-mail ou senha incorretos.", err.message)
    }
}
