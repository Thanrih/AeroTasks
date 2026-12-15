package app.casinha.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.casinha.data.AvatarTone
import app.casinha.data.Member
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

@Composable
fun Txt(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Glyph(icon: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier, description: String? = null) {
    Icon(imageVector = icon, contentDescription = description, tint = tint, modifier = modifier.size(size))
}

/**
 * Progresso de aperto 0..1 com mola: afunda rápido e volta com um leve quique,
 * como argila macia.
 */
@Composable
fun rememberPress(source: MutableInteractionSource): State<Float> {
    val pressed by source.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) spring(dampingRatio = 1f, stiffness = 1400f)
        else spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "press",
    )
}

/** Clicável sem ripple: a resposta visual é o próprio afundar da argila. */
fun Modifier.clayClick(
    source: MutableInteractionSource,
    press: State<Float>,
    enabled: Boolean = true,
    label: String? = null,
    scaleDepth: Float = 0.04f,
    onClick: () -> Unit,
): Modifier = this
    .graphicsLayer {
        val s = 1f - scaleDepth * press.value
        scaleX = s
        scaleY = s
    }
    .clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        onClickLabel = label,
        role = Role.Button,
        onClick = onClick,
    )

val AvatarTone.fill: Color
    get() = when (this) {
        AvatarTone.Blue -> CasinhaColors.PrimaryBase
        AvatarTone.Peach -> CasinhaColors.Peach
        AvatarTone.Mint -> CasinhaColors.Mint
        AvatarTone.Lavender -> CasinhaColors.Lavender
    }

val AvatarTone.ink: Color
    get() = when (this) {
        AvatarTone.Blue -> CasinhaColors.OnPrimary
        AvatarTone.Peach -> CasinhaColors.PeachInk
        AvatarTone.Mint -> CasinhaColors.MintInk
        AvatarTone.Lavender -> CasinhaColors.LavenderInk
    }

@Composable
fun Avatar(member: Member, modifier: Modifier = Modifier, ring: Boolean = false, dimmed: Boolean = false) {
    Box(
        modifier = modifier
            .size(32.dp)
            .alpha(if (dimmed) 0.6f else 1f)
            .clay(ClayStyle.Soft, CircleShape, color = member.tone.fill)
            .then(if (ring) Modifier.border(2.5.dp, Color.White, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Txt(member.initials, CasinhaType.Label, member.tone.ink)
    }
}

/** Avatares sobrepostos da topbar: quem está na casa (o primeiro fica por cima). */
@Composable
fun MemberStack(members: List<Member>, modifier: Modifier = Modifier) {
    val step = 22.dp
    Box(modifier.width(32.dp + step * (members.size - 1))) {
        members.forEachIndexed { i, m ->
            Avatar(
                member = m,
                ring = true,
                modifier = Modifier
                    .offset(x = step * i)
                    .zIndex((members.size - i).toFloat()),
            )
        }
    }
}
