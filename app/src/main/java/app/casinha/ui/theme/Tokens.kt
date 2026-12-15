package app.casinha.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.casinha.R

/** Cores do Figma (coleção "Casinha", modo Claro). Os nomes seguem as variáveis do Figma. */
object CasinhaColors {
    val BgApp = Color(0xFFF0F6FB)
    val SurfaceCard = Color(0xFFFFFFFF)
    val SurfaceSunken = Color(0xFFE6EFF8)
    val PrimaryBase = Color(0xFF349DF8)
    val PrimaryDeep = Color(0xFF0E67E7)
    val PrimarySoft = Color(0xFF9FD7FB)
    val PrimaryTint = Color(0xFFDDEFFE)
    val TextStrong = Color(0xFF1B2B44)
    val TextMuted = Color(0xFF7C8798)
    val OnPrimary = Color(0xFFFFFFFF)
    val AccentYellow = Color(0xFFFFC93C)
    val Lavender = Color(0xFFE7E1FF)
    val LavenderInk = Color(0xFF7B61FF)
    val Peach = Color(0xFFFFE6DA)
    val PeachInk = Color(0xFFF2753F)
    val Mint = Color(0xFFDAF5E9)
    val MintInk = Color(0xFF22A86B)
    val LineSubtle = Color(0xFFE1EAF3)

    /** Gradiente do card de resumo (Figma: #4FB3FF → #0E67E7, da esquerda para a direita). */
    val HeroGradient = Brush.horizontalGradient(listOf(Color(0xFF4FB3FF), PrimaryDeep))
}

/** Um arquivo estático por peso: fontes variáveis em res/font perdem o peso em vários aparelhos. */
val Nunito = FontFamily(
    Font(R.font.nunito_600, FontWeight.SemiBold),
    Font(R.font.nunito_700, FontWeight.Bold),
    Font(R.font.nunito_800, FontWeight.ExtraBold),
    Font(R.font.nunito_900, FontWeight.Black),
)

/** Estilos de texto do Figma (Nunito). */
object CasinhaType {
    private fun style(weight: Int, size: Int, line: Int, tracking: Float = 0f) = TextStyle(
        fontFamily = Nunito,
        fontWeight = FontWeight(weight),
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = tracking.em,
    )

    val Display = style(900, 30, 36, -0.01f)
    val Title = style(800, 22, 28, -0.01f)
    val Heading = style(800, 17, 22)
    val Body = style(700, 15, 20)
    val BodyRegular = style(600, 15, 20)
    val Caption = style(600, 13, 18)
    val Label = style(800, 11, 14)
}
