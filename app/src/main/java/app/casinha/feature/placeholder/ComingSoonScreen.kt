package app.casinha.feature.placeholder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.AppTab
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType

/** Lugar reservado para Compras e Perfil, que entram nas próximas etapas. */
@Composable
fun ComingSoonScreen(tab: AppTab, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(84.dp).clay(ClayStyle.Card, RoundedCornerShape(28.dp), CasinhaColors.SurfaceCard),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(tab.icon, CasinhaColors.PrimaryBase, 36.dp)
            }
            Txt(tab.label, CasinhaType.Title, CasinhaColors.TextStrong)
            Txt(
                "Essa tela chega na próxima etapa.",
                CasinhaType.BodyRegular.copy(textAlign = TextAlign.Center),
                CasinhaColors.TextMuted,
            )
        }
    }
}
