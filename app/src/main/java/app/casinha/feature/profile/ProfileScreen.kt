package app.casinha.feature.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.casinha.data.auth.AuthError
import app.casinha.data.auth.AuthRepository
import app.casinha.data.update.UpdateChecker
import app.casinha.data.notify.Notifier
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.platform.LocalContext
import app.casinha.data.house.HouseError
import app.casinha.data.house.HouseRepository
import app.casinha.feature.onboarding.InviteCard
import app.casinha.ui.components.MemberStack
import androidx.compose.material3.CircularProgressIndicator
import app.casinha.feature.auth.ClayField
import app.casinha.feature.auth.ErrorInk
import app.casinha.feature.auth.FieldKind
import app.casinha.feature.auth.PrimaryButton
import app.casinha.feature.house.HouseSim
import app.casinha.feature.house.HouseViewport
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.enterOnce
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.launch

/** Perfil: o seu personagem, como você é chamado(a), e sair da conta. */
@Composable
fun ProfileScreen(
    auth: AuthRepository, houses: HouseRepository, house: HouseSim, contentPadding: PaddingValues,
    onEditCharacter: () -> Unit, updates: UpdateChecker? = null,
) {
    val session = auth.session
    var editingName by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(session?.name.orEmpty()) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var askLogout by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var inviteOpen by remember { mutableStateOf(false) }
    var invite by remember { mutableStateOf<String?>(null) }
    var inviteError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun saveName() {
        scope.launch {
            try {
                auth.rename(draft); houses.setMyName(draft); editingName = false; nameError = null
            } catch (e: AuthError) {
                nameError = e.message
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt("Perfil", CasinhaType.Display, CasinhaColors.TextStrong,
            Modifier.fillMaxWidth().semantics { heading() }.enterOnce(0, true))

        // o personagem de verdade, girando devagar
        Box(
            Modifier.padding(top = 20.dp).size(190.dp).enterOnce(1, true)
                .clay(ClayStyle.Card, CircleShape, Color(0xFFE4F4FF))
                .clip(CircleShape).border(2.dp, Color.White, CircleShape),
        ) {
            HouseViewport(house, compact = false, paused = false, orbit = true, modifier = Modifier.fillMaxSize(), portrait = true)
        }
        Txt(session?.name.orEmpty(), CasinhaType.Title, CasinhaColors.TextStrong, Modifier.padding(top = 14.dp))
        Txt(session?.email.orEmpty(), CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp))

        Column(
            Modifier.fillMaxWidth().padding(top = 24.dp).enterOnce(2, true)
                .clay(ClayStyle.Card, RoundedCornerShape(28.dp), CasinhaColors.SurfaceCard)
                .padding(8.dp),
        ) {
            OptionRow(CasinhaIcons.Sparkles, "Editar personagem", "Cor e acessório", onClick = onEditCharacter)
            Divider()
            OptionRow(CasinhaIcons.User, "Como quero ser chamado(a)", session?.name.orEmpty()) {
                draft = session?.name.orEmpty(); nameError = null; editingName = !editingName
            }
            AnimatedVisibility(editingName) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayField(draft, { draft = it; nameError = null }, "Seu nome", CasinhaIcons.User, FieldKind.Name,
                        error = nameError, imeAction = ImeAction.Done, onIme = ::saveName)
                    PrimaryButton("Salvar nome", ::saveName)
                }
            }
        }

        // configurações da casa: moradores, papéis e convite
        Txt("Configurações da casa", CasinhaType.Heading, CasinhaColors.TextStrong,
            Modifier.fillMaxWidth().padding(top = 24.dp, start = 6.dp, bottom = 8.dp).semantics { heading() })
        HouseMembersCard(houses, onInvite = {
            inviteOpen = true; invite = null; inviteError = null
            scope.launch {
                try { invite = houses.invite() } catch (e: HouseError) { inviteError = e.message }
            }
        }, Modifier.enterOnce(3, true))

        Column(
            Modifier.fillMaxWidth().padding(top = 16.dp).enterOnce(4, true)
                .clay(ClayStyle.Card, RoundedCornerShape(28.dp), CasinhaColors.SurfaceCard)
                .padding(8.dp),
        ) {
            val context = LocalContext.current
            var notifying by remember { mutableStateOf(Notifier.enabled(context)) }
            // volta dos ajustes do Android: mostra o estado novo
            LifecycleResumeEffect(Unit) { notifying = Notifier.enabled(context); onPauseOrDispose {} }
            OptionRow(CasinhaIcons.Bell, "Notificações", if (notifying) "Ligadas para tarefas e compras" else "Desligadas · toque para ligar") {
                Notifier.createChannels(context)
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }
            Divider()
            if (updates != null) {
                val sub = when {
                    updates.checking -> "Procurando…"
                    updates.available != null -> "Versão ${updates.available!!.version} disponível · toque para baixar"
                    else -> updates.lastResult ?: "Toque para procurar atualização"
                }
                OptionRow(CasinhaIcons.Sparkles, "Versão ${updates.currentVersion}", sub) {
                    val u = updates.available
                    if (u != null) runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u.apkUrl ?: u.page)))
                    } else scope.launch { updates.check(manual = true) }
                }
                Divider()
            }
            OptionRow(CasinhaIcons.LogOut, "Sair da conta", null, danger = true) { askLogout = true }
        }
    }

    if (inviteOpen) {
        AlertDialog(
            onDismissRequest = { inviteOpen = false },
            containerColor = CasinhaColors.BgApp,
            shape = RoundedCornerShape(28.dp),
            title = { Txt("Convidar para ${houses.house?.name.orEmpty()}", CasinhaType.Title, CasinhaColors.TextStrong) },
            text = {
                when {
                    invite != null -> InviteCard(invite!!, houses.house?.name.orEmpty())
                    inviteError != null -> Txt(inviteError!!, CasinhaType.BodyRegular, ErrorInk)
                    else -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CasinhaColors.PrimaryBase)
                    }
                }
            },
            confirmButton = { TextButton({ inviteOpen = false }) { Txt("Fechar", CasinhaType.Body, CasinhaColors.PrimaryDeep) } },
        )
    }

    if (askLogout) {
        AlertDialog(
            onDismissRequest = { if (!busy) askLogout = false },
            containerColor = CasinhaColors.SurfaceCard,
            shape = RoundedCornerShape(28.dp),
            title = { Txt("Sair da conta?", CasinhaType.Title, CasinhaColors.TextStrong) },
            text = {
                Txt("Para voltar, é só entrar de novo com seu e-mail e senha. Seu personagem continua salvo.",
                    CasinhaType.BodyRegular, CasinhaColors.TextMuted)
            },
            confirmButton = {
                TextButton(onClick = {
                    busy = true
                    scope.launch { auth.signOut() }
                }, enabled = !busy) { Txt("Sair", CasinhaType.Body, ErrorInk) }
            },
            dismissButton = {
                TextButton(onClick = { askLogout = false }, enabled = !busy) {
                    Txt("Cancelar", CasinhaType.Body, CasinhaColors.PrimaryDeep)
                }
            },
        )
    }
}

@Composable
private fun OptionRow(icon: ImageVector, title: String, value: String?, danger: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    val ink = if (danger) ErrorInk else CasinhaColors.TextStrong
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp))
            .clayClick(source, press, label = title, scaleDepth = 0.02f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                .background(if (danger) Color(0xFFFFE4E8) else CasinhaColors.PrimaryTint),
            contentAlignment = Alignment.Center,
        ) { Glyph(icon, if (danger) ErrorInk else CasinhaColors.PrimaryDeep, 21.dp) }
        Column(Modifier.weight(1f)) {
            Txt(title, CasinhaType.Body, ink)
            if (!value.isNullOrEmpty()) Txt(value, CasinhaType.Caption, CasinhaColors.TextMuted, maxLines = 1)
        }
        if (!danger) Glyph(CasinhaIcons.ChevronDown, CasinhaColors.TextMuted, 18.dp, Modifier.rotate(-90f))
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(CasinhaColors.LineSubtle))
}
