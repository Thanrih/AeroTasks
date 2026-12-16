package app.casinha.feature.house

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.casinha.data.house.HouseError
import app.casinha.data.house.HouseRepository
import app.casinha.data.house.roleLabel
import app.casinha.feature.auth.ClayField
import app.casinha.feature.auth.FieldKind
import app.casinha.feature.auth.PrimaryButton
import app.casinha.feature.onboarding.InviteCard
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.launch

private enum class Pane { List, Create, Join, Created }

/** Painel do topo: suas casas, e criar outra ou entrar com código. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseSwitcherSheet(houses: HouseRepository, myName: String, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var pane by remember { mutableStateOf(Pane.List) }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var invite by remember { mutableStateOf<String?>(null) }

    fun close() = scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { block() } catch (e: HouseError) { error = e.message } finally { busy = false }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = CasinhaColors.BgApp,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding().imePadding(),
        ) {
            AnimatedContent(pane, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pane") { p ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (p) {
                        Pane.List -> {
                            Txt("Suas casas", CasinhaType.Title, CasinhaColors.TextStrong, Modifier.semantics { heading() })
                            houses.myHouses.forEach { h ->
                                val current = h.row.id == houses.house?.id
                                HouseRowItem(h.row.emoji, h.row.name, roleLabel(h.role), current) {
                                    if (current) close() else run { houses.switchTo(h.row.id); close() }
                                }
                            }
                            error?.let { Txt(it, CasinhaType.Caption, Color(0xFFD6455D)) }
                            Txt("Adicionar outra casa", CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(top = 10.dp))
                            ActionItem(CasinhaIcons.House, "Criar nova casa", "Você vira o dono(a) e chama a turma") {
                                name = ""; error = null; pane = Pane.Create
                            }
                            ActionItem(CasinhaIcons.Key, "Entrar com código", "Use o código CASA-XXXX-XXXX que te mandaram") {
                                code = ""; error = null; pane = Pane.Join
                            }
                        }
                        Pane.Create -> {
                            BackTitle("Criar nova casa") { pane = Pane.List }
                            val fallback = "Casa de ${myName.ifBlank { "você" }}"
                            ClayField(name, { name = it; error = null }, fallback, CasinhaIcons.House, FieldKind.Text,
                                error = error, imeAction = ImeAction.Done, onIme = {})
                            PrimaryButton("Criar casa", {
                                run {
                                    houses.create(name.ifBlank { fallback })
                                    invite = runCatching { houses.invite() }.getOrNull()
                                    pane = Pane.Created
                                }
                            }, loading = busy)
                        }
                        Pane.Join -> {
                            BackTitle("Entrar com código") { pane = Pane.List }
                            Txt("Peça o código para quem já está na casa. Fica no Perfil, em Convidar para a casa.",
                                CasinhaType.BodyRegular, CasinhaColors.TextMuted)
                            ClayField(code, { code = it; error = null }, "CASA-XXXX-XXXX", CasinhaIcons.Key, FieldKind.Code,
                                error = error, imeAction = ImeAction.Go, onIme = {
                                    run { houses.join(code); close() }
                                })
                            PrimaryButton("Entrar na casa", { run { houses.join(code); close() } }, loading = busy)
                        }
                        Pane.Created -> {
                            Txt("${houses.house?.name.orEmpty()} está pronta", CasinhaType.Title, CasinhaColors.TextStrong,
                                Modifier.semantics { heading() })
                            Txt("Já abrimos a casa nova. Mande o código para quem vai morar com você.",
                                CasinhaType.BodyRegular, CasinhaColors.TextMuted)
                            invite?.let { InviteCard(it, houses.house?.name.orEmpty()) }
                            PrimaryButton("Pronto", { close() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackTitle(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Voltar", onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Glyph(CasinhaIcons.ArrowLeft, CasinhaColors.TextStrong, 22.dp, description = "Voltar") }
        Txt(title, CasinhaType.Title, CasinhaColors.TextStrong, Modifier.semantics { heading() })
    }
}

@Composable
private fun HouseRowItem(emoji: String, name: String, role: String, current: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp)
            .clay(ClayStyle.Soft, RoundedCornerShape(22.dp), Color.White)
            .border(2.dp, if (current) CasinhaColors.PrimaryBase else Color.Transparent, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .semantics { selected = current }
            .clickable(role = Role.RadioButton, onClickLabel = if (current) "Fechar" else "Abrir $name", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(CasinhaColors.PrimaryTint), contentAlignment = Alignment.Center) {
            Txt(emoji, CasinhaType.Heading, CasinhaColors.TextStrong)
        }
        Column(Modifier.weight(1f)) {
            Txt(name, CasinhaType.Body, CasinhaColors.TextStrong, maxLines = 1)
            Txt(if (current) "$role · aberta agora" else role, CasinhaType.Caption, CasinhaColors.TextMuted)
        }
        if (current) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(CasinhaColors.PrimaryBase), contentAlignment = Alignment.Center) {
                Glyph(CasinhaIcons.Check, Color.White, 15.dp)
            }
        }
    }
}

@Composable
private fun ActionItem(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .clay(ClayStyle.Soft, RoundedCornerShape(22.dp), CasinhaColors.SurfaceCard)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClickLabel = title, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(CasinhaColors.PrimaryTint), contentAlignment = Alignment.Center) {
            Glyph(icon, CasinhaColors.PrimaryDeep, 21.dp)
        }
        Column(Modifier.weight(1f)) {
            Txt(title, CasinhaType.Body, CasinhaColors.TextStrong)
            Txt(sub, CasinhaType.Caption, CasinhaColors.TextMuted)
        }
        Glyph(CasinhaIcons.Plus, CasinhaColors.PrimaryDeep, 20.dp)
    }
}
