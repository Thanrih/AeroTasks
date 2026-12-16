package app.casinha.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.casinha.data.Member
import app.casinha.data.house.HouseError
import app.casinha.data.house.HouseRepository
import app.casinha.data.house.roleLabel
import app.casinha.feature.auth.ErrorInk
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Avatar
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.launch

/** O que pede confirmação antes de ir ao banco. */
private sealed interface Ask {
    data class Remove(val m: Member) : Ask
    data class Transfer(val m: Member) : Ask
    data object Leave : Ask
}

/**
 * Configurações da casa: quem mora nela e, para admin, as ações sobre cada pessoa.
 * O banco confere tudo de novo (remove_member, set_member_role, transfer_ownership, leave_house).
 */
@Composable
fun HouseMembersCard(houses: HouseRepository, onInvite: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun run(success: String?, block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; done = null
        scope.launch {
            try { block(); done = success } catch (e: HouseError) { error = e.message } finally { busy = false; ask = null }
        }
    }

    Column(
        modifier.fillMaxWidth()
            .clay(ClayStyle.Card, RoundedCornerShape(28.dp), CasinhaColors.SurfaceCard)
            .padding(8.dp),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Txt("${houses.house?.emoji.orEmpty()} ${houses.house?.name.orEmpty()}", CasinhaType.Heading, CasinhaColors.TextStrong,
                Modifier.semantics { heading() })
            val n = houses.members.size
            Txt(
                (if (n == 1) "Só você por enquanto" else "$n moradores") + " · você é ${roleLabel(houses.myRole).lowercase()}",
                CasinhaType.Caption, CasinhaColors.TextMuted,
            )
        }
        houses.members.forEach { m ->
            MemberRow(houses, m, busy,
                onRemove = { ask = Ask.Remove(m) },
                onTransfer = { ask = Ask.Transfer(m) },
                onRole = { role ->
                    run(if (role == "admin") "${m.name} agora é admin." else "${m.name} voltou a ser morador(a).") {
                        houses.setRole(m.id, role)
                    }
                },
            )
        }
        error?.let { Txt(it, CasinhaType.Caption, ErrorInk, Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
        done?.let { Txt(it, CasinhaType.Caption, CasinhaColors.MintInk, Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
        if (houses.canInvite) {
            Line()
            Action(CasinhaIcons.UserPlus, "Convidar para a casa", "Gera um código para mandar", onClick = onInvite)
        }
        Line()
        Action(CasinhaIcons.DoorOpen, "Sair da casa", null, danger = true) { ask = Ask.Leave }
    }

    ask?.let { a ->
        val house = houses.house?.name.orEmpty()
        val alone = houses.members.size <= 1
        val (title, text, cta) = when (a) {
            is Ask.Remove -> Triple("Tirar ${a.m.name} da casa?", "${a.m.name} deixa de ver as tarefas e a lista de compras de $house. Para voltar, precisa de um código novo.", "Tirar da casa")
            is Ask.Transfer -> Triple("Passar $house para ${a.m.name}?", "${a.m.name} vira o dono(a) e você fica como admin. Só o novo dono(a) pode desfazer isso.", "Passar a casa")
            Ask.Leave -> when {
                houses.isOwner && alone -> Triple("Apagar $house?", "Você é a única pessoa na casa. Ao sair, a casa é apagada com as tarefas e a lista de compras. Isso não pode ser desfeito.", "Sair e apagar")
                houses.isOwner -> Triple("Passe a casa antes", "Você é o dono(a) de $house. Antes de sair, passe a casa para outra pessoa no menu ao lado do nome dela.", "")
                else -> Triple("Sair de $house?", "Você deixa de ver as tarefas e as compras dessa casa. Para voltar, precisa de um código novo.", "Sair da casa")
            }
        }
        AlertDialog(
            onDismissRequest = { if (!busy) ask = null },
            containerColor = CasinhaColors.SurfaceCard,
            shape = RoundedCornerShape(28.dp),
            title = { Txt(title, CasinhaType.Title, CasinhaColors.TextStrong) },
            text = { Txt(text, CasinhaType.BodyRegular, CasinhaColors.TextMuted) },
            confirmButton = {
                if (cta.isNotEmpty()) TextButton(enabled = !busy, onClick = {
                    when (a) {
                        is Ask.Remove -> run("${a.m.name} saiu da casa.") { houses.removeMember(a.m.id) }
                        is Ask.Transfer -> run("$house agora é de ${a.m.name}.") { houses.transferOwnership(a.m.id) }
                        Ask.Leave -> run(null) { houses.leave() }
                    }
                }) { Txt(cta, CasinhaType.Body, if (a is Ask.Transfer) CasinhaColors.PrimaryDeep else ErrorInk) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { ask = null }) {
                    Txt(if (cta.isEmpty()) "Entendi" else "Cancelar", CasinhaType.Body, CasinhaColors.PrimaryDeep)
                }
            },
        )
    }
}

@Composable
private fun MemberRow(houses: HouseRepository, m: Member, busy: Boolean, onRemove: () -> Unit, onTransfer: () -> Unit, onRole: (String) -> Unit) {
    val role = houses.roleOf(m.id)
    val me = m.id == houses.myId
    val canRole = houses.isOwner && !me && role != "owner"
    val canRemove = houses.canRemove(m.id)
    val canTransfer = houses.isOwner && !me
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(m)
        Column(Modifier.weight(1f)) {
            Txt(if (me) "${m.name} (você)" else m.name, CasinhaType.Body, CasinhaColors.TextStrong, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (role != "member") Glyph(if (role == "owner") CasinhaIcons.Crown else CasinhaIcons.Shield, CasinhaColors.PrimaryDeep, 13.dp)
                Txt(roleLabel(role), CasinhaType.Caption, if (role == "member") CasinhaColors.TextMuted else CasinhaColors.PrimaryDeep)
            }
        }
        if (canRole || canRemove || canTransfer) {
            Box {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(enabled = !busy, onClickLabel = "Opções de ${m.name}") { menu = true },
                    contentAlignment = Alignment.Center,
                ) { Glyph(CasinhaIcons.More, CasinhaColors.TextMuted, 20.dp, description = "Opções de ${m.name}") }
                DropdownMenu(menu, { menu = false }, containerColor = CasinhaColors.SurfaceCard, shape = RoundedCornerShape(18.dp)) {
                    if (canRole) {
                        if (role == "admin") MenuItem(CasinhaIcons.User, "Voltar a morador(a)") { menu = false; onRole("member") }
                        else MenuItem(CasinhaIcons.Shield, "Tornar admin") { menu = false; onRole("admin") }
                    }
                    if (canTransfer) MenuItem(CasinhaIcons.Crown, "Passar a casa para ${m.name}") { menu = false; onTransfer() }
                    if (canRemove) MenuItem(CasinhaIcons.UserMinus, "Tirar da casa", danger = true) { menu = false; onRemove() }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val ink = if (danger) ErrorInk else CasinhaColors.TextStrong
    DropdownMenuItem(
        text = { Txt(label, CasinhaType.Body, ink) },
        leadingIcon = { Glyph(icon, ink, 18.dp) },
        onClick = onClick,
    )
}

@Composable
private fun Action(icon: ImageVector, title: String, sub: String?, danger: Boolean = false, onClick: () -> Unit) {
    val ink = if (danger) ErrorInk else CasinhaColors.TextStrong
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp))
            .clickable(onClickLabel = title, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(if (danger) Color(0xFFFFE4E8) else CasinhaColors.PrimaryTint),
            contentAlignment = Alignment.Center,
        ) { Glyph(icon, if (danger) ErrorInk else CasinhaColors.PrimaryDeep, 21.dp) }
        Column(Modifier.weight(1f)) {
            Txt(title, CasinhaType.Body, ink)
            if (sub != null) Txt(sub, CasinhaType.Caption, CasinhaColors.TextMuted)
        }
    }
}

@Composable
private fun Line() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(CasinhaColors.LineSubtle))
}
