package app.casinha.feature.onboarding

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.delay

/** O código de convite em destaque, com copiar e compartilhar. */
@Composable
fun InviteCard(code: String, houseName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    Column(
        modifier
            .fillMaxWidth()
            .clay(ClayStyle.Soft, RoundedCornerShape(26.dp), Color.White)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt("Código para entrar na casa", CasinhaType.Label, CasinhaColors.TextMuted)
        Box(
            Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFE9F6FF), Color(0xFFD5ECFF))))
                .border(1.5.dp, Color.White, RoundedCornerShape(18.dp))
                .padding(vertical = 16.dp)
                .semantics { contentDescription = "Código ${code.toList().joinToString(" ")}" },
            contentAlignment = Alignment.Center,
        ) {
            Txt(code, CasinhaType.Title.copy(fontFamily = FontFamily.Monospace, fontSize = 24.sp, letterSpacing = 1.5.sp), CasinhaColors.PrimaryDeep)
        }
        Txt("Vale por 48 horas e para até 5 pessoas.", CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallAction(if (copied) CasinhaIcons.Check else CasinhaIcons.Copy, if (copied) "Copiado" else "Copiar", Modifier.weight(1f)) {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("Código da casa", code))
                copied = true
            }
            SmallAction(CasinhaIcons.Share, "Compartilhar", Modifier.weight(1f), primary = true) {
                val text = "Entra na minha casa \"$houseName\" no Frutiger Tasks! Código: $code"
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, "Convidar para a casa"))
            }
        }
        if (copied) {
            Txt("Código copiado.", CasinhaType.Caption, CasinhaColors.MintInk,
                Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Row(
        modifier.height(48.dp)
            .clayClick(source, press, label = label, scaleDepth = 0.05f, onClick = onClick)
            .clay(if (primary) ClayStyle.Primary else ClayStyle.Soft, RoundedCornerShape(percent = 50),
                if (primary) CasinhaColors.PrimaryBase else CasinhaColors.PrimaryTint, press = { press.value }),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, if (primary) Color.White else CasinhaColors.PrimaryDeep, 18.dp)
        Txt(label, CasinhaType.Body, if (primary) Color.White else CasinhaColors.PrimaryDeep, Modifier.padding(start = 8.dp))
    }
}
