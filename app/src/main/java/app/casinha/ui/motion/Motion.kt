package app.casinha.ui.motion

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/** Tokens de movimento. Tudo o que anima no app sai daqui. */
object Motion {
    /** Ease-out forte para entradas e saídas temporizadas. */
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

    /** Indicadores que deslizam (pílula da navbar e do filtro). */
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = 500f)

    /** "Pop" de bolha: check ao concluir, avatar ao pegar. */
    fun <T> pop(): SpringSpec<T> = spring(dampingRatio = 0.55f, stiffness = 600f)

    /** Assentamento lento e sem quique (barra de progresso). */
    fun <T> settle(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 120f)

    /** Reposicionamento de itens da lista. */
    fun <T> item(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = visibilityThreshold)
}

/** true quando o sistema desligou as animações (Opções do desenvolvedor ou Acessibilidade). */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
