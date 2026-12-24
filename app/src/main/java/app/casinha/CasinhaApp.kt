package app.casinha

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import app.casinha.feature.house.HouseFullscreen
import app.casinha.feature.house.CharacterEditor
import app.casinha.feature.profile.ProfileScreen
import app.casinha.feature.house.HouseSim
import app.casinha.data.auth.AuthRepository
import app.casinha.feature.auth.AuthScreen
import app.casinha.feature.onboarding.OnboardingScreen
import androidx.compose.ui.platform.LocalContext
import app.casinha.feature.house.rememberHouseSim
import app.casinha.data.house.HouseRepository
import app.casinha.feature.shopping.ShoppingScreen
import app.casinha.feature.shopping.ShoppingStore
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import app.casinha.feature.tasks.TasksScreen
import app.casinha.feature.tasks.TasksState
import app.casinha.feature.intro.IntroSplash
import app.casinha.data.update.UpdateChecker
import app.casinha.data.notify.AskNotificationPermission
import app.casinha.data.notify.NewsWorker
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import app.casinha.ui.components.Txt
import app.casinha.ui.components.SpokenItems
import app.casinha.ui.theme.CasinhaType
import app.casinha.feature.house.HouseSwitcherSheet
import kotlinx.coroutines.launch
import app.casinha.ui.components.ActionToast
import app.casinha.ui.components.AppTab
import app.casinha.ui.components.BottomChrome
import app.casinha.ui.components.NavBar
import app.casinha.ui.components.QuickAdd
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.AeroBackdrop
import app.casinha.ui.motion.LocalReducedMotion
import app.casinha.ui.motion.Motion
import app.casinha.ui.motion.rememberSystemReducedMotion
import kotlinx.coroutines.delay
import app.casinha.ui.theme.CasinhaColors

/**
 * Raiz do app: login → primeiro acesso (personagem e casa) → abas. A casa vem do Supabase;
 * sem casa, a pessoa volta ao primeiro acesso para criar uma ou entrar por código.
 */
@Composable
fun CasinhaApp(requestedTab: AppTab? = null, onTabOpened: () -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    val auth = remember(context) { AuthRepository(context) }
    LaunchedEffect(auth) { auth.restore() }
    val houses = remember(context) { HouseRepository(context) }
    val userId = auth.session?.userId
    LaunchedEffect(userId) {
        if (userId == null) { houses.clear(); return@LaunchedEffect }
        houses.load(userId)
        // já tem casa (outro aparelho, reinstalou): não pergunta de novo; sem casa: refaz
        if (houses.house != null && !auth.onboarded) auth.finishOnboarding(auth.session?.name.orEmpty())
        if (houses.house == null && auth.onboarded) auth.requireOnboarding()
    }
    // avisos do que os outros adicionam: só com alguém na conta
    LaunchedEffect(auth.ready, userId) {
        if (auth.ready && auth.remote) { if (userId != null) NewsWorker.start(context) else NewsWorker.stop(context) }
    }
    val house = rememberHouseSim()
    val updates = remember(context) { UpdateChecker(context) }
    LaunchedEffect(updates) { updates.check() }
    // abertura: uma vez por abertura do app (não repete ao girar a tela)
    var introDone by rememberSaveable { mutableStateOf(false) }
    CompositionLocalProvider(LocalReducedMotion provides rememberSystemReducedMotion()) {
    Box(Modifier.fillMaxSize()) {
        val stage = when {
            !auth.ready -> Stage.Loading
            auth.session == null -> Stage.SignedOut
            !houses.ready -> Stage.Loading
            houses.house == null || !auth.onboarded -> Stage.FirstAccess
            else -> Stage.Home
        }
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                (fadeIn(tween(280, easing = Motion.EaseOut)) + scaleIn(tween(320, easing = Motion.EaseOut), initialScale = 0.97f))
                    .togetherWith(fadeOut(tween(160)))
            },
            label = "stage",
        ) { s ->
            when (s) {
                Stage.Loading -> Box(Modifier.fillMaxSize().background(CasinhaColors.BgApp))
                Stage.SignedOut -> AuthScreen(auth)
                Stage.FirstAccess -> OnboardingScreen(auth, houses, house)
                Stage.Home -> MainApp(house, auth, houses, updates, requestedTab, onTabOpened)
            }
        }
        if (!introDone) IntroSplash(onDone = { introDone = true })
        if (introDone && stage == Stage.Home) AskNotificationPermission()
        // nova versão no GitHub: avisa uma vez por versão, depois da abertura
        if (introDone && updates.available != null && !updates.dismissed) {
            UpdateDialog(updates)
        }
    }
    }
}

@Composable
private fun UpdateDialog(updates: UpdateChecker) {
    val context = LocalContext.current
    val u = updates.available ?: return
    var open by remember(u.build) { mutableStateOf(true) }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        containerColor = CasinhaColors.SurfaceCard,
        shape = RoundedCornerShape(28.dp),
        title = { Txt("Nova versão disponível", CasinhaType.Title, CasinhaColors.TextStrong) },
        text = {
            val mb = if (u.apkBytes > 0) " (%.1f MB)".format(u.apkBytes / 1_048_576.0) else ""
            Txt("A versão ${u.version} do Frutiger Tasks saiu no GitHub. Você está na ${updates.currentVersion}. Baixe o APK$mb e instale por cima.",
                CasinhaType.BodyRegular, CasinhaColors.TextMuted)
        },
        confirmButton = {
            TextButton({
                open = false
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.apkUrl ?: u.page))) }
            }) { Txt("Baixar", CasinhaType.Body, CasinhaColors.PrimaryDeep) }
        },
        dismissButton = {
            TextButton({ updates.dismiss(); open = false }) { Txt("Depois", CasinhaType.Body, CasinhaColors.TextMuted) }
        },
    )
}

private enum class Stage { Loading, SignedOut, FirstAccess, Home }

/** O app depois do login e do primeiro acesso. */
@Composable
private fun MainApp(house: HouseSim, auth: AuthRepository, houses: HouseRepository, updates: UpdateChecker, requestedTab: AppTab?, onTabOpened: () -> Unit) {
    val myName = auth.session?.name.orEmpty()
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(AppTab.Tarefas) }
    LaunchedEffect(requestedTab) { if (requestedTab != null) { tab = requestedTab; onTabOpened() } }
    var draft by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val tasks = remember { TasksState(scope) }
    val shopping = remember { ShoppingStore(scope) }
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(tasks, shopping) {
        tasks.onOthersAdded = { NewsWorker.checkSoon(appContext) }
        shopping.onOthersAdded = { NewsWorker.checkSoon(appContext) }
    }
    // tudo vem do banco: a casa, quem mora nela, as tarefas e a lista de compras
    LaunchedEffect(houses.myId, myName) { houses.myId?.let { tasks.setMe(it, myName) } }
    LaunchedEffect(houses.house, houses.members) {
        tasks.members = houses.members
        val me = houses.myId
        if (me != null && houses.members.isNotEmpty()) house.setMembers(houses.members, me)
    }
    SideEffect { tasks.isAdmin = houses.isAdmin; shopping.isAdmin = houses.isAdmin }
    LaunchedEffect(houses.house) {
        houses.house?.let { tasks.start(it); shopping.start(it) }
    }
    LaunchedEffect(Unit) { houses.refreshMembers() }
    DisposableEffect(Unit) { onDispose { tasks.stop(); shopping.stop() } }
    var houseOpen by rememberSaveable { mutableStateOf(false) }
    var switcherOpen by rememberSaveable { mutableStateOf(false) }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val content = PaddingValues(start = 24.dp, end = 24.dp, top = maxOf(56.dp, top + 16.dp), bottom = 200.dp)

    // aviso: guarda o último para que ele continue visível enquanto sai
    val toast = tasks.toast
    var lastToast by remember { mutableStateOf(toast) }
    SideEffect { if (toast != null) lastToast = toast }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(4_000)
            tasks.dismissToast()
        }
    }

    CompositionLocalProvider(LocalReducedMotion provides rememberSystemReducedMotion()) {
    Box(Modifier.fillMaxSize().background(CasinhaColors.BgApp)) {
        AeroBackdrop(Modifier.fillMaxSize())

        // navegação principal (dezenas de vezes por dia): só um crossfade curto, sem escala
        AnimatedContent(
            targetState = tab,
            transitionSpec = { fadeIn(tween(160, easing = Motion.EaseOut)) togetherWith fadeOut(tween(100)) },
            label = "tab",
        ) { current ->
            when (current) {
                AppTab.Tarefas -> TasksScreen(tasks, content, onSwitchHouse = { switcherOpen = true; scope.launch { houses.refreshHouses() } }, house = house, onOpenHouse = { houseOpen = true }, housePaused = houseOpen)
                AppTab.Compras -> ShoppingScreen(shopping, content)
                AppTab.Perfil -> ProfileScreen(auth, houses, house, content, onEditCharacter = { editorOpen = true }, updates = updates)
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(0f to CasinhaColors.BgApp.copy(alpha = 0f), 0.3f to CasinhaColors.BgApp))
                .navigationBarsPadding()
                .imePadding(),
        ) {
            BottomChrome {
                val reduced = LocalReducedMotion.current
                AnimatedVisibility(
                    visible = toast != null && tab == AppTab.Tarefas,
                    enter = expandVertically(Motion.item(), expandFrom = Alignment.Top) +
                        (if (reduced) fadeIn(tween(160)) else slideInVertically(tween(320, easing = Motion.EaseOut)) { it } + fadeIn(tween(220))),
                    exit = shrinkVertically(tween(220, easing = Motion.EaseOut)) +
                        (if (reduced) fadeOut(tween(120)) else slideOutVertically(tween(200)) { it } + fadeOut(tween(160))),
                ) {
                    val t = toast ?: lastToast
                    if (t != null) {
                        ActionToast(CasinhaIcons.Hand, "Você pegou “${t.title}”", "Desfazer", onAction = tasks::undoClaim)
                    }
                }
                val removed = tasks.deleted
                var lastRemoved by remember { mutableStateOf(removed) }
                SideEffect { if (removed != null) lastRemoved = removed }
                AnimatedVisibility(
                    visible = removed != null && tab == AppTab.Tarefas,
                    enter = expandVertically(Motion.item(), expandFrom = Alignment.Top) + fadeIn(tween(200)),
                    exit = shrinkVertically(tween(220, easing = Motion.EaseOut)) + fadeOut(tween(160)),
                ) {
                    val t = removed ?: lastRemoved
                    if (t != null) ActionToast(CasinhaIcons.Trash, "“${t.title}” excluída", "Desfazer", onAction = tasks::undoDelete)
                }
                if (tab == AppTab.Tarefas || (tab == AppTab.Compras && !shopping.history.isOpen)) {
                    QuickAdd(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = if (tab == AppTab.Tarefas) "Adicionar tarefa…" else shopping.openGroup?.let { "Adicionar em ${it.name}…" } ?: "Adicionar item…",
                        onSubmit = {
                            if (tab == AppTab.Tarefas) tasks.add(draft) else shopping.add(draft)
                            draft = ""
                        },
                        onVoice = { spoken ->
                            // compras: "leite, pão e ovos" vira três itens; tarefas só separam por vírgula
                            SpokenItems.split(spoken, splitOnAnd = tab == AppTab.Compras).forEach {
                                if (tab == AppTab.Tarefas) tasks.add(it) else shopping.add(it)
                            }
                        },
                    )
                }
                NavBar(selected = tab, onSelect = { tab = it })
            }
        }

        // casinha em tela cheia: cresce a partir do card (que fica no alto) com mola suave
        AnimatedVisibility(
            visible = houseOpen,
            enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 380f), initialScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 0.3f)),
            exit = fadeOut(tween(160)) + scaleOut(tween(200, easing = Motion.EaseOut), targetScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0.3f)),
        ) {
            HouseFullscreen(house, tasks.weekDone, tasks.weekTotal, onClose = { houseOpen = false })
        }

        if (switcherOpen) {
            HouseSwitcherSheet(houses, myName, onDismiss = { switcherOpen = false })
        }

        // editor do personagem aberto pelo Perfil
        AnimatedVisibility(
            visible = editorOpen,
            enter = fadeIn(tween(180)) + slideInVertically(tween(320, easing = Motion.EaseOut)) { it / 6 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(220)) { it / 8 },
        ) {
            CharacterEditor(house, onClose = { editorOpen = false })
        }
    }
}
}
