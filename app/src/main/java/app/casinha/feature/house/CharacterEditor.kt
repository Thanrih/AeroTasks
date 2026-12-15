package app.casinha.feature.house

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.components.Glyph
import app.casinha.ui.components.Txt
import app.casinha.ui.components.clayClick
import app.casinha.ui.components.rememberPress
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.LocalReducedMotion
import app.casinha.ui.theme.CasinhaColors
import app.casinha.ui.theme.CasinhaType
import kotlinx.coroutines.launch

@Composable
fun CharacterEditor(sim: HouseSim, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(Color(0xFFEAF4FF))
        .statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Txt("Seu personagem", CasinhaType.Title, CasinhaColors.TextStrong)
                Txt("Do seu jeitinho", CasinhaType.Caption, CasinhaColors.TextMuted)
            }
            EditorButton("Pronto", onClose)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val panelWidth = (maxWidth * 0.46f).coerceIn(144.dp, 200.dp)
            val headLevel = maxHeight * 0.24f
            val hintBottom = maxHeight * 0.18f
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    HouseViewport(sim, compact = false, paused = false, orbit = true,
                        modifier = Modifier.fillMaxSize().testTag("character-preview"), portrait = true)
                    Txt("Arraste para girar", CasinhaType.Label, CasinhaColors.TextMuted,
                        Modifier.align(Alignment.BottomCenter).padding(bottom = hintBottom))
                }
                Column(Modifier.width(panelWidth).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(top = headLevel, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Txt("Na cabeça", CasinhaType.Heading, CasinhaColors.TextStrong)
                    AccessoryCarousel(sim)
                    Spacer(Modifier.height(8.dp))
                    Txt("Cor da geleia", CasinhaType.Heading, CasinhaColors.TextStrong)
                    ColorSwatches(sim, perRow = 3)
                    Txt(CharacterColors.firstOrNull { it.color == sim.color }?.label ?: "Sua cor",
                        CasinhaType.Caption, CasinhaColors.TextMuted)
                }
            }
        }
    }
}

/** As cores da geleia em linhas de [perRow]; a escolhida ganha anel e check. */
@Composable
internal fun ColorSwatches(sim: HouseSim, perRow: Int = 3) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CharacterColors.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { swatch ->
                    val chosen = sim.color == swatch.color
                    Box(Modifier.size(44.dp).semantics {
                        contentDescription = "Cor ${swatch.label}"; selected = chosen
                    }.clip(CircleShape).clickable { sim.color = swatch.color }
                        .then(if (chosen) Modifier.border(2.dp, CasinhaColors.PrimaryDeep, CircleShape) else Modifier)
                        .padding(5.dp).clip(CircleShape).background(swatch.color),
                        contentAlignment = Alignment.Center) {
                        if (chosen) Glyph(CasinhaIcons.Check, Color.White, 18.dp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AccessoryCarousel(sim: HouseSim) {
    val pager = rememberPagerState(initialPage = sim.headAccessory.ordinal) { HeadAccessory.entries.size }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { sim.headAccessory = HeadAccessory.entries[it] }
    }
    Column(Modifier.fillMaxWidth().clay(ClayStyle.Soft, RoundedCornerShape(22.dp), Color.White.copy(alpha = 0.85f))
        .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(100.dp)) {
            val sidePadding = ((maxWidth - 96.dp) / 2).coerceAtLeast(0.dp)
            HorizontalPager(pager, Modifier.fillMaxWidth().height(100.dp).testTag("head-accessories"),
                contentPadding = PaddingValues(horizontal = sidePadding), pageSize = PageSize.Fixed(96.dp), pageSpacing = 8.dp) { page ->
                val item = HeadAccessory.entries[page]
                val chosen = sim.headAccessory == item
                Column(Modifier.fillMaxSize().semantics {
                    contentDescription = "Escolher ${item.label}"; selected = chosen
                }.clip(RoundedCornerShape(16.dp))
                    .background(if (chosen) CasinhaColors.PrimaryTint else Color.Transparent)
                    .clickable {
                        scope.launch {
                            if (reducedMotion) pager.scrollToPage(page) else pager.animateScrollToPage(page)
                        }
                    }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    AccessoryIcon(item, Modifier.size(54.dp))
                    Txt(item.label, CasinhaType.Label, CasinhaColors.TextStrong, maxLines = 1)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CarouselArrow("Acessório anterior", false, pager.currentPage > 0) {
                scope.launch { if (reducedMotion) pager.scrollToPage(pager.currentPage - 1) else pager.animateScrollToPage(pager.currentPage - 1) }
            }
            Txt("${pager.currentPage + 1} / ${HeadAccessory.entries.size}", CasinhaType.Label, CasinhaColors.TextMuted)
            CarouselArrow("Próximo acessório", true, pager.currentPage < HeadAccessory.entries.lastIndex) {
                scope.launch { if (reducedMotion) pager.scrollToPage(pager.currentPage + 1) else pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
    }
}

@Composable
private fun CarouselArrow(label: String, forward: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Glyph(CasinhaIcons.ChevronDown, CasinhaColors.PrimaryDeep.copy(alpha = if (enabled) 1f else 0.25f),
            18.dp, modifier = Modifier.rotate(if (forward) -90f else 90f))
    }
}

@Composable
private fun EditorButton(label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source)
    Box(Modifier.clayClick(source, press, label = label, onClick = onClick)
        .clay(ClayStyle.Soft, RoundedCornerShape(16.dp), CasinhaColors.PrimaryBase)
        .padding(horizontal = 18.dp, vertical = 13.dp)) {
        Txt(label, CasinhaType.Body, Color.White)
    }
}

/** Small native vector thumbnails; no downloaded assets or per-frame bitmap generation. */
@Composable
private fun AccessoryIcon(item: HeadAccessory, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        when (item) {
            HeadAccessory.None -> {
                drawCircle(Color(0xFF97B4C8), w * 0.30f, Offset(w * 0.5f, h * 0.5f), style = Stroke(w * 0.05f))
                drawLine(Color(0xFF97B4C8), Offset(w * 0.29f, h * 0.71f), Offset(w * 0.71f, h * 0.29f), w * 0.05f)
            }
            HeadAccessory.Cap -> {
                drawArc(Color(0xFF168DF2), 180f, 180f, true, Offset(w * 0.12f, h * 0.15f), Size(w * 0.69f, h * 0.85f))
                drawRoundRect(Color(0xFF0966C6), Offset(w * 0.12f, h * 0.53f), Size(w * 0.82f, h * 0.13f), CornerRadius(w * 0.06f))
            }
            HeadAccessory.Headphones -> {
                drawArc(Color(0xFF246876), 180f, 180f, false, Offset(w * 0.18f, h * 0.15f), Size(w * 0.64f, h * 0.78f), style = Stroke(w * 0.09f))
                for (x in listOf(0.12f, 0.71f)) {
                    drawRoundRect(Color(0xFF1BD4DD), Offset(w * x, h * 0.43f), Size(w * 0.19f, h * 0.36f), CornerRadius(w * 0.07f))
                }
            }
            HeadAccessory.Beanie -> {
                drawArc(Color(0xFFA270F2), 180f, 180f, true, Offset(w * 0.15f, h * 0.16f), Size(w * 0.70f, h * 0.96f))
                drawRoundRect(Color(0xFF704AD4), Offset(w * 0.12f, h * 0.56f), Size(w * 0.76f, h * 0.19f), CornerRadius(w * 0.05f))
                drawCircle(Color(0xFF704AD4), w * 0.09f, Offset(w * 0.5f, h * 0.16f))
            }
            HeadAccessory.Crown -> {
                val crown = Path().apply {
                    moveTo(w * 0.13f, h * 0.30f); lineTo(w * 0.3f, h * 0.43f); lineTo(w * 0.5f, h * 0.18f)
                    lineTo(w * 0.7f, h * 0.43f); lineTo(w * 0.87f, h * 0.30f)
                    lineTo(w * 0.77f, h * 0.77f); lineTo(w * 0.23f, h * 0.77f); close()
                }
                drawPath(crown, Color(0xFFFFC94F))
                drawRoundRect(Color(0xFFF0A52C), Offset(w * 0.23f, h * 0.67f), Size(w * 0.54f, h * 0.10f), CornerRadius(w * 0.02f))
            }
        }
    }
}
