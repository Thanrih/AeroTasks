package app.casinha.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.casinha.data.auth.AuthRepository
import app.casinha.data.house.HouseError
import app.casinha.data.house.HouseRepository
import app.casinha.ui.components.Avatar
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.casinha.feature.auth.ClayField
import app.casinha.feature.auth.FieldKind
import app.casinha.feature.auth.GlassCircleButton
import app.casinha.feature.auth.PrimaryButton
import app.casinha.feature.house.AccessoryCarousel
import app.casinha.feature.house.ColorSwatches
import app.casinha.feature.house.HouseSim
import app.casinha.feature.house.HouseViewport
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.LocalReducedMotion
import app.casinha.ui.motion.aeroBubble
import app.casinha.ui.motion.enterOnce
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private val Steps = listOf("Avatar", "Casa", "Pronto!")

/**
 * Primeiro acesso: personagem (com os mesmos controles do editor), depois a casa.
 * "Entrar na casa" marca o passo Pronto!, espera um instante e abre o app.
 */
@Composable
fun OnboardingScreen(auth: AuthRepository, houses: HouseRepository, sim: HouseSim) {
    // já está numa casa (voltou ao app no meio do primeiro acesso): vai direto ao Pronto!
    var step by rememberSaveable { mutableIntStateOf(if (houses.house != null) 2 else 0) }
    var name by rememberSaveable { mutableStateOf(auth.session?.name.orEmpty()) }
    var nameError by rememberSaveable { mutableStateOf<String?>(null) }
    var houseMode by rememberSaveable { mutableStateOf(HouseMode.Create) }
    var houseName by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var houseError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var invite by rememberSaveable { mutableStateOf<String?>(null) }
    var created by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler(enabled = step == 1 && !busy) { step = 0 }

    fun submitHouse() {
        if (busy) return
        houseError = null
        busy = true
        scope.launch {
            try {
                houses.setMyName(name)
                if (houseMode == HouseMode.Create) {
                    houses.create(houseName.ifBlank { "Casa de ${name.trim()}" })
                    created = true
                    invite = runCatching { houses.invite() }.getOrNull()
                } else {
                    houses.join(code)
                    created = false
                }
                step = 2
            } catch (e: HouseError) {
                houseError = e.message
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        SeaBackdrop(Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Wordmark(Modifier.padding(start = 10.dp, top = 6.dp, bottom = 14.dp).enterOnce(0, true))
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .enterOnce(1, true)
                    .clay(ClayStyle.Card, RoundedCornerShape(36.dp), Color.White.copy(alpha = 0.78f))
                    .border(1.5.dp, Color.White.copy(alpha = 0.95f), RoundedCornerShape(36.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Stepper(step)
                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(320)) { it / 4 * dir } + fadeIn(tween(220, delayMillis = 60)))
                            .togetherWith(slideOutHorizontally(tween(260)) { -it / 4 * dir } + fadeOut(tween(160)))
                    },
                    label = "step",
                    modifier = Modifier.weight(1f).padding(top = 14.dp),
                ) { s ->
                    when (s) {
                        0 -> AvatarStep(sim, name, nameError, onName = { name = it; nameError = null }, onNext = {
                            if (name.isBlank()) nameError = "Diga como quer ser chamado(a)." else step = 1
                        })
                        1 -> HouseStep(
                            sim, houseMode, { houseMode = it; houseError = null },
                            houseName.ifEmpty { "Casa de ${name.trim()}" }, { houseName = it; houseError = null },
                            code, { code = it; houseError = null },
                            houseError, busy, onBack = { step = 0 }, onSubmit = ::submitHouse,
                        )
                        else -> ReadyStep(houses, created, invite, onEnter = { auth.finishOnboarding(name) })
                    }
                }
            }
        }
    }
}

private enum class HouseMode { Create, Join }

@Composable
private fun AvatarStep(sim: HouseSim, name: String, nameError: String?, onName: (String) -> Unit, onNext: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Txt("Bem-vindo", CasinhaType.Display, CasinhaColors.TextStrong, Modifier.semantics { heading() })
        Txt("Vamos começar pelo seu personagem.", CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.padding(top = 4.dp))

        // como o editor do jogo: personagem à esquerda, opções à direita
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp)) {
            val panelWidth = (maxWidth * 0.5f).coerceIn(148.dp, 220.dp)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.fillMaxWidth().weight(1f)
                            .clay(ClayStyle.Soft, RoundedCornerShape(26.dp), Color(0xFFDDF3FF))
                            .padding(3.dp).clip(RoundedCornerShape(23.dp))
                            .border(1.5.dp, Color.White, RoundedCornerShape(23.dp)),
                    ) {
                        HouseViewport(sim, compact = false, paused = false, orbit = true, modifier = Modifier.fillMaxSize(), portrait = true)
                    }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Glyph(CasinhaIcons.Repeat, CasinhaColors.PrimaryBase, 14.dp)
                        Txt("Arraste para girar", CasinhaType.Label, CasinhaColors.TextMuted)
                    }
                }
                Column(
                    Modifier.width(panelWidth).fillMaxHeight()
                        .clay(ClayStyle.Soft, RoundedCornerShape(26.dp), Color.White.copy(alpha = 0.9f))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                ) {
                    Txt("Na cabeça", CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(start = 4.dp, bottom = 8.dp))
                    AccessoryCarousel(sim)
                    Txt("Cor da geleia", CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp))
                    ColorSwatches(sim, perRow = 3)
                }
            }
        }

        Txt("Como quer ser chamado(a)?", CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(top = 16.dp, bottom = 8.dp))
        ClayField(name, onName, "Seu nome", CasinhaIcons.User, FieldKind.Name, error = nameError,
            imeAction = ImeAction.Done, onIme = onNext)
        PrimaryButton("Continuar", onNext, Modifier.padding(top = 14.dp), trailingIcon = CasinhaIcons.ArrowRight)
    }
}

@Composable
private fun HouseStep(
    sim: HouseSim,
    mode: HouseMode, onMode: (HouseMode) -> Unit,
    houseName: String, onHouseName: (String) -> Unit,
    code: String, onCode: (String) -> Unit,
    error: String?, busy: Boolean,
    onBack: () -> Unit, onSubmit: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Txt("Sua casa 🏠", CasinhaType.Display, CasinhaColors.TextStrong, Modifier.semantics { heading() })
            Txt("Crie a sua e chame a turma, ou entre na de alguém com o código.",
                CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.padding(top = 4.dp))

            ModeSwitch(mode, onMode, Modifier.padding(top = 16.dp))

            if (mode == HouseMode.Create) {
                HouseOption(Modifier.padding(top = 14.dp))
                Preview(sim, portrait = false, height = 160)
                Txt("Nome da casa", CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(top = 16.dp, bottom = 8.dp))
                ClayField(houseName, onHouseName, "Ex.: Apê Centro", CasinhaIcons.House, FieldKind.Text,
                    error = error, imeAction = ImeAction.Done, onIme = onSubmit)
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(top = 14.dp)
                        .clay(ClayStyle.Soft, RoundedCornerShape(24.dp), Color.White.copy(alpha = 0.9f))
                        .padding(16.dp),
                ) {
                    Txt("Peça o código para quem já está na casa", CasinhaType.Heading, CasinhaColors.TextStrong)
                    Txt("Fica no Perfil dela, em Convidar para a casa. Parece com CASA-AB12-CD34.",
                        CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 2.dp))
                }
                Txt("Código da casa", CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(top = 16.dp, bottom = 8.dp))
                ClayField(code, onCode, "CASA-XXXX-XXXX", CasinhaIcons.Key, FieldKind.Code,
                    error = error, imeAction = ImeAction.Go, onIme = onSubmit)
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassCircleButton(CasinhaIcons.ArrowLeft, "Voltar para o personagem", onBack)
            PrimaryButton(
                if (mode == HouseMode.Create) "Criar casa" else "Entrar na casa", onSubmit, Modifier.weight(1f),
                trailingIcon = CasinhaIcons.ArrowRight, loading = busy,
            )
        }
    }
}

/** Criar ou entrar: duas pílulas, a escolhida em azul. */
@Composable
private fun ModeSwitch(mode: HouseMode, onMode: (HouseMode) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clay(ClayStyle.Pressed, RoundedCornerShape(percent = 50), CasinhaColors.SurfaceSunken).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(HouseMode.Create to "Criar uma casa", HouseMode.Join to "Tenho um código").forEach { (m, label) ->
            val on = m == mode
            val fill by animateColorAsState(if (on) Color.White else Color.Transparent, tween(180), label = "seg")
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(percent = 50)).background(fill)
                    .semantics { role = Role.Tab; selected = on }
                    .clickable { onMode(m) },
                contentAlignment = Alignment.Center,
            ) { Txt(label, CasinhaType.Body, if (on) CasinhaColors.PrimaryDeep else CasinhaColors.TextMuted) }
        }
    }
}

/** Pronto!: quem criou vê o convite para mandar; quem entrou vê quem já mora lá. */
@Composable
private fun ReadyStep(houses: HouseRepository, created: Boolean, invite: String?, onEnter: () -> Unit) {
    val house = houses.house
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Txt(if (created) "Sua casa está pronta" else "Você entrou!", CasinhaType.Display, CasinhaColors.TextStrong,
                Modifier.semantics { heading() })
            Txt(
                if (created) "Mande o código para quem mora com você entrar em ${house?.name.orEmpty()}."
                else "Bem-vindo a ${house?.name.orEmpty()}. Quem já mora aqui:",
                CasinhaType.BodyRegular, CasinhaColors.TextMuted, Modifier.padding(top = 4.dp),
            )
            if (created) {
                if (invite != null) InviteCard(invite, house?.name.orEmpty(), Modifier.padding(top = 18.dp))
                else Txt("Não deu para gerar o convite agora. Ele fica no Perfil, em Convidar para a casa.",
                    CasinhaType.Caption, CasinhaColors.TextMuted, Modifier.padding(top = 18.dp))
            } else {
                Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    houses.members.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().clay(ClayStyle.Soft, RoundedCornerShape(20.dp), Color.White).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Avatar(m)
                            Txt(if (m.id == houses.myId) "${m.name} (você)" else m.name, CasinhaType.Body, CasinhaColors.TextStrong)
                        }
                    }
                }
            }
        }
        PrimaryButton("Entrar na casa", onEnter, Modifier.padding(top = 14.dp), trailingIcon = CasinhaIcons.ArrowRight)
    }
}

/** O único modelo por enquanto: já vem escolhido. */
@Composable
private fun HouseOption(modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .semantics { role = Role.RadioButton; selected = true; contentDescription = "Casa Moderna, escolhida" }
            .clay(ClayStyle.Soft, RoundedCornerShape(22.dp), CasinhaColors.SurfaceCard)
            .border(2.dp, CasinhaColors.PrimaryBase, RoundedCornerShape(22.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF9EDCFF), Color(0xFF4FC3E8)))),
            contentAlignment = Alignment.Center,
        ) { Glyph(CasinhaIcons.House, Color.White, 26.dp) }
        Column(Modifier.weight(1f)) {
            Txt("Moderna", CasinhaType.Heading, CasinhaColors.PrimaryDeep)
            Txt("Mais modelos em breve", CasinhaType.Caption, CasinhaColors.TextMuted)
        }
        Box(Modifier.size(28.dp).clip(CircleShape).background(CasinhaColors.PrimaryBase), contentAlignment = Alignment.Center) {
            Glyph(CasinhaIcons.Check, Color.White, 16.dp)
        }
    }
}

/** A cena 3D de verdade, girável, numa moldura de vidro, com a dica embaixo. */
@Composable
private fun Preview(sim: HouseSim, portrait: Boolean, height: Int) {
    val shape = RoundedCornerShape(28.dp)
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(height.dp)
                .clay(ClayStyle.Soft, shape, Color(0xFFDDF3FF))
                .padding(3.dp).clip(RoundedCornerShape(25.dp))
                .border(1.5.dp, Color.White, RoundedCornerShape(25.dp)),
        ) {
            HouseViewport(sim, compact = false, paused = false, orbit = true, modifier = Modifier.fillMaxSize(), portrait = portrait)
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Glyph(CasinhaIcons.Repeat, CasinhaColors.PrimaryBase, 14.dp)
            Txt("Arraste para girar", CasinhaType.Label, CasinhaColors.TextMuted)
        }
    }
}

@Composable
private fun Label(text: String) {
    Txt(text, CasinhaType.Heading, CasinhaColors.TextStrong, Modifier.padding(top = 18.dp, bottom = 10.dp))
}

@Composable
private fun Chip(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(percent = 50)).background(CasinhaColors.PrimaryTint)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Txt(text, CasinhaType.Label, CasinhaColors.PrimaryDeep) }
}

@Composable
private fun Stepper(step: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Steps.forEachIndexed { i, label ->
            val done = i < step || step == 2
            val current = i == step
            val fill by animateColorAsState(if (done || current) CasinhaColors.PrimaryBase else Color.White, tween(220), label = "dot")
            val scale by animateFloatAsState(if (current && step < 2) 1.12f else 1f, tween(220), label = "scale")
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
                Box(
                    Modifier.size(34.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(fill)
                        .border(2.dp, if (done || current) Color.White else CasinhaColors.LineSubtle, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Glyph(CasinhaIcons.Check, Color.White, 16.dp)
                    else Txt("${i + 1}", CasinhaType.Body, if (current) Color.White else CasinhaColors.TextMuted)
                }
                Txt(label, CasinhaType.Label, if (current || done) CasinhaColors.PrimaryDeep else CasinhaColors.TextMuted,
                    Modifier.padding(top = 4.dp))
            }
            if (i < Steps.lastIndex) {
                val lit by animateFloatAsState(if (i < step) 1f else 0f, tween(300), label = "line")
                Box(Modifier.weight(1f).padding(top = 16.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(CasinhaColors.LineSubtle)) {
                    Box(Modifier.fillMaxWidth(lit).height(3.dp).background(CasinhaColors.PrimaryBase))
                }
            }
        }
    }
}

@Composable
private fun Wordmark(modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(40.dp).clay(ClayStyle.Primary, RoundedCornerShape(14.dp), CasinhaColors.PrimaryBase),
                contentAlignment = Alignment.Center,
            ) { Glyph(CasinhaIcons.House, Color.White, 22.dp) }
            Txt("Frutiger Tasks", CasinhaType.Display, Color.White)
        }
        Txt("Sua casa, seu avatar, seu espaço.", CasinhaType.Body, Color.White.copy(alpha = 0.92f), Modifier.padding(top = 2.dp))
    }
}

/** Céu, mar com reflexos que andam devagar e bolhas: desenhado em código, sem imagens. */
@Composable
private fun SeaBackdrop(modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val t by rememberInfiniteTransition(label = "sea").animateFloat(
        0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val horizon = h * 0.30f
        drawRect(Brush.verticalGradient(0f to Color(0xFF3FA9F5), 1f to Color(0xFFBDE7FF), startY = 0f, endY = horizon), size = size.copy(height = horizon))
        drawRect(
            Brush.verticalGradient(0f to Color(0xFF7FDDF2), 0.35f to Color(0xFF2CC0E6), 1f to Color(0xFF1597D6), startY = horizon, endY = h),
            topLeft = Offset(0f, horizon), size = size.copy(height = h - horizon),
        )
        // sol e nuvem macia
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0f)), Offset(w * 0.82f, h * 0.06f), w * 0.4f), w * 0.4f, Offset(w * 0.82f, h * 0.06f))
        // reflexos na água
        val phase = if (reduced) 0f else t * 2f * PI.toFloat()
        for (i in 0 until 16) {
            val y = horizon + 18f + i * (h - horizon) / 16f
            val len = w * (0.06f + 0.05f * ((i * 37) % 5))
            val x = ((i * 0.37f + 0.13f * sin(phase + i)) % 1f) * w
            drawLine(
                Color.White.copy(alpha = 0.18f + 0.1f * sin(phase * 2 + i).coerceAtLeast(0f)),
                Offset(x, y), Offset(x + len, y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
            )
        }
        drawLine(Color.White.copy(alpha = 0.55f), Offset(0f, horizon), Offset(w, horizon), 1.5.dp.toPx())
        val bob = if (reduced) 0f else sin(phase) * 8.dp.toPx()
        aeroBubble(Offset(w * 0.1f, h * 0.86f + bob), 46.dp.toPx(), tint = Color.White, alpha = 0.8f)
        aeroBubble(Offset(w * 0.93f, h * 0.36f - bob), 26.dp.toPx(), tint = Color.White, alpha = 0.8f)
        drawCircle(Color.White.copy(alpha = 0.2f), 120.dp.toPx(), Offset(-30.dp.toPx(), horizon * 0.6f), style = Stroke(2.dp.toPx()))
    }
}

