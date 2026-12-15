package app.casinha.feature.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.casinha.data.auth.AuthError
import app.casinha.data.auth.AuthField
import app.casinha.data.auth.AuthRepository
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.AeroBackdrop
import app.casinha.ui.motion.enterOnce
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.launch

private enum class Mode { SignIn, SignUp }

/**
 * Entrar e criar conta numa tela só: a casinha 3D viva no alto (dá para tocar nela),
 * o formulário embaixo. Trocar de modo só mostra ou esconde o campo de nome.
 */
@Composable
fun AuthScreen(auth: AuthRepository) {
    val greeter = rememberGreeter()
    var focusedField by remember { mutableStateOf<AuthField?>(null) }
    var mode by rememberSaveable { mutableStateOf(Mode.SignIn) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorField by remember { mutableStateOf<AuthField?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun clear() { error = null; errorField = null; info = null }
    fun fail(e: Throwable) {
        val a = e as? AuthError ?: AuthError(null, "Algo deu errado. Tente de novo.")
        errorField = a.field; error = a.message
        greeter.shake()
    }
    fun submit() {
        if (busy) return
        clear(); keyboard?.hide(); busy = true
        scope.launch {
            try {
                if (mode == Mode.SignIn) auth.signIn(email, password)
                else if (!auth.signUp(name, email, password)) {
                    info = "Conta criada. Abra o link que mandamos para $email e entre aqui."
                    mode = Mode.SignIn
                }
            } catch (e: Throwable) {
                fail(e)
            } finally {
                busy = false
            }
        }
    }
    fun forgot() {
        if (busy) return
        clear(); busy = true
        scope.launch {
            try {
                auth.resetPassword(email)
                info = "Mandamos um link para trocar a senha em ${email.trim()}."
            } catch (e: Throwable) {
                fail(e)
            } finally {
                busy = false
            }
        }
    }
    fun fieldError(f: AuthField) = if (errorField == f) error else null

    LaunchedEffect(focusedField) {
        greeter.typing(focusedField != null)
        greeter.shy(focusedField == AuthField.Password)
    }
    fun focusOf(f: AuthField): (Boolean) -> Unit = { on ->
        if (on) focusedField = f else if (focusedField == f) focusedField = null
    }

    Box(Modifier.fillMaxSize().background(CasinhaColors.BgApp).followedBy(greeter)) {
        AeroBackdrop(Modifier.fillMaxSize())
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Brand(Modifier.padding(top = 16.dp).enterOnce(0, true))
            GreeterBubble(greeter, Modifier.padding(top = 20.dp).enterOnce(1, true))

            AnimatedContent(
                targetState = mode,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "title",
                modifier = Modifier.padding(top = 24.dp).enterOnce(2, true),
            ) { m ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt(
                        if (m == Mode.SignIn) "Bem-vindo" else "Crie sua conta",
                        CasinhaType.Display, CasinhaColors.TextStrong, Modifier.semantics { heading() },
                    )
                    Txt(
                        if (m == Mode.SignIn) "Entre para organizar a casa com sua turma"
                        else "Leva um minuto. Depois você monta seu personagem.",
                        CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.padding(top = 6.dp),
                    )
                }
            }

            Column(
                Modifier.fillMaxWidth().padding(top = 24.dp).enterOnce(3, true),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AnimatedVisibility(
                    visible = mode == Mode.SignUp,
                    enter = expandVertically(tween(220)) + fadeIn(tween(200, delayMillis = 60)),
                    exit = shrinkVertically(tween(200)) + fadeOut(tween(120)),
                ) {
                    ClayField(
                        name, { name = it; if (errorField == AuthField.Name) clear() },
                        "Como quer ser chamado(a)?", CasinhaIcons.User, FieldKind.Name,
                        error = fieldError(AuthField.Name), onIme = { focus.moveFocus(FocusDirection.Down) },
                        onFocusChange = focusOf(AuthField.Name),
                    )
                }
                ClayField(
                    email, { email = it; if (errorField == AuthField.Email) clear() },
                    "E-mail", CasinhaIcons.Mail, FieldKind.Email,
                    error = fieldError(AuthField.Email), onIme = { focus.moveFocus(FocusDirection.Down) },
                    onFocusChange = focusOf(AuthField.Email),
                )
                ClayField(
                    password, { password = it; if (errorField == AuthField.Password) clear() },
                    if (mode == Mode.SignIn) "Senha" else "Crie uma senha (6 ou mais)", CasinhaIcons.Lock,
                    if (mode == Mode.SignIn) FieldKind.Password else FieldKind.NewPassword,
                    error = fieldError(AuthField.Password), imeAction = ImeAction.Go, onIme = ::submit,
                    onFocusChange = focusOf(AuthField.Password),
                )

                val banner = if (errorField == null) error else null
                AnimatedVisibility(banner != null || info != null) {
                    Txt(
                        banner ?: info.orEmpty(), CasinhaType.Caption,
                        if (banner != null) ErrorInk else CasinhaColors.MintInk,
                        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 8.dp),
                    )
                }

                PrimaryButton(
                    if (mode == Mode.SignIn) "Entrar" else "Criar conta",
                    ::submit,
                    Modifier.padding(top = 4.dp),
                    icon = if (mode == Mode.SignIn) CasinhaIcons.LogIn else null,
                    trailingIcon = if (mode == Mode.SignUp) CasinhaIcons.ArrowRight else null,
                    loading = busy,
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 24.dp).enterOnce(4, true),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (mode == Mode.SignIn && auth.remote) {
                    TextLink("Esqueci a senha", ::forgot, Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(24.dp).background(CasinhaColors.LineSubtle))
                }
                TextLink(
                    if (mode == Mode.SignIn) "Criar conta" else "Já tenho conta",
                    {
                        clear()
                        mode = if (mode == Mode.SignIn) Mode.SignUp else Mode.SignIn
                        greeter.wave()
                    },
                    if (mode == Mode.SignIn && auth.remote) Modifier.weight(1f) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun Brand(modifier: Modifier = Modifier) {
    Row(
        modifier
            .clay(ClayStyle.Soft, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceCard)
            .padding(start = 8.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(34.dp).clay(ClayStyle.Primary, RoundedCornerShape(percent = 50), CasinhaColors.PrimaryBase),
            contentAlignment = Alignment.Center,
        ) { Glyph(CasinhaIcons.House, Color.White, 18.dp) }
        Txt("Frutiger Tasks", CasinhaType.Heading, CasinhaColors.TextStrong)
    }
}
