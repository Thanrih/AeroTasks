package app.casinha.feature.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

private val Pill = RoundedCornerShape(percent = 50)
val ErrorInk = Color(0xFFD6455D)

/** Text: texto livre (nome da casa). Code: código de convite, só maiúsculas. */
enum class FieldKind { Name, Email, NewPassword, Password, Text, Code }

/**
 * Campo de argila: ícone à esquerda, rótulo dentro (some ao digitar), erro embaixo dele.
 * O foco acende a borda azul; o erro deixa a borda e o ícone vermelhos.
 */
@Composable
fun ClayField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    kind: FieldKind,
    modifier: Modifier = Modifier,
    error: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    onIme: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit = {},
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocusChange(focused) }
    var reveal by remember { mutableStateOf(false) }
    val secret = kind == FieldKind.Password || kind == FieldKind.NewPassword
    val ring by animateColorAsState(
        when {
            error != null -> ErrorInk
            focused -> CasinhaColors.PrimaryBase
            else -> Color.White.copy(alpha = 0f)
        },
        tween(160), label = "ring",
    )
    val iconTint = if (error != null) ErrorInk else if (focused) CasinhaColors.PrimaryDeep else CasinhaColors.TextMuted
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clay(ClayStyle.Card, Pill, CasinhaColors.SurfaceCard)
                .border(1.5.dp, ring, Pill)
                .padding(start = 20.dp, end = if (secret) 6.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Glyph(icon, iconTint, 22.dp)
            BasicTextField(
                value = value,
                onValueChange = { v ->
                    onValueChange(when (kind) {
                        FieldKind.Name, FieldKind.Text -> v.take(40)
                        FieldKind.Code -> v.uppercase().take(16)
                        else -> v.take(120)
                    })
                },
                modifier = Modifier
                    .weight(1f)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .semantics {
                        when (kind) {
                            FieldKind.Name -> contentType = ContentType.PersonFirstName
                            FieldKind.Email -> contentType = ContentType.EmailAddress
                            FieldKind.NewPassword -> contentType = ContentType.NewPassword
                            FieldKind.Password -> contentType = ContentType.Password
                            FieldKind.Text, FieldKind.Code -> Unit
                        }
                        if (error != null) error(error)
                    },
                interactionSource = source,
                singleLine = true,
                textStyle = CasinhaType.BodyRegular.copy(color = CasinhaColors.TextStrong),
                cursorBrush = SolidColor(CasinhaColors.PrimaryBase),
                visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    capitalization = when (kind) {
                        FieldKind.Name -> KeyboardCapitalization.Words
                        FieldKind.Text -> KeyboardCapitalization.Sentences
                        FieldKind.Code -> KeyboardCapitalization.Characters
                        else -> KeyboardCapitalization.None
                    },
                    autoCorrectEnabled = kind == FieldKind.Name || kind == FieldKind.Text,
                    keyboardType = when (kind) {
                        FieldKind.Email -> KeyboardType.Email
                        FieldKind.Name, FieldKind.Text -> KeyboardType.Text
                        FieldKind.Code -> KeyboardType.Ascii
                        else -> KeyboardType.Password
                    },
                    imeAction = imeAction,
                ),
                keyboardActions = KeyboardActions(onNext = { onIme() }, onDone = { onIme() }, onGo = { onIme() }),
                decorationBox = { inner ->
                    Box(Modifier.padding(vertical = 16.dp)) {
                        if (value.isEmpty()) Txt(label, CasinhaType.BodyRegular, CasinhaColors.TextMuted)
                        inner()
                    }
                },
            )
            if (secret) {
                val text = if (reveal) "Esconder a senha" else "Mostrar a senha"
                Box(
                    Modifier.size(46.dp).clip(CircleShape).clickable(onClickLabel = text) { reveal = !reveal },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(if (reveal) CasinhaIcons.EyeOff else CasinhaIcons.Eye, CasinhaColors.TextMuted, 22.dp, description = text)
                }
            }
        }
        AnimatedVisibility(
            visible = error != null,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(100)),
        ) {
            Txt(error.orEmpty(), CasinhaType.Caption, ErrorInk, Modifier.padding(start = 22.dp, top = 6.dp))
        }
    }
}

/** Botão principal de argila azul: afunda ao apertar; carregando, troca o texto por um anel. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    loading: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .clayClick(source, press, enabled = !loading, label = text, scaleDepth = 0.035f, onClick = onClick)
            .clay(ClayStyle.Primary, Pill, brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Color(0xFF55B8FF), CasinhaColors.PrimaryDeep),
            ), press = { press.value }),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 3.dp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (icon != null) Glyph(icon, Color.White, 22.dp)
                Txt(text, CasinhaType.Heading, Color.White)
                if (trailingIcon != null) Glyph(trailingIcon, Color.White, 22.dp)
            }
        }
    }
}

/** Botão secundário de vidro (voltar, alternar). */
@Composable
fun GlassCircleButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(
        modifier
            .size(58.dp)
            .clayClick(source, press, label = label, scaleDepth = 0.08f, onClick = onClick)
            .clay(ClayStyle.Card, CircleShape, CasinhaColors.SurfaceCard, press = { press.value }),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, CasinhaColors.TextStrong, 22.dp, description = label)
    }
}

/** Link de texto azul com área de toque de 48 dp. */
@Composable
fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = CasinhaColors.PrimaryDeep) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clayClick(source, press, label = text, scaleDepth = 0.06f, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(text, CasinhaType.Body, color)
    }
}
