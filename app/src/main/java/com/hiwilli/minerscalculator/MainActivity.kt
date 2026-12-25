package com.hiwilli.minerscalculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NyxTheme { NyxBackground { App() } }
        }
    }
}

private val tabs = listOf("Подбор", "Сигнатуры", "Камень", "Локации", "Справочник")

@Composable
fun App() {
    val ctx = LocalContext.current
    val state = remember { AppState(ctx) }
    // сохраняем при любом изменении
    LaunchedEffect(state.priority, state.shipId, state.crew, state.selectedOres, state.systems, state.allowCraft, state.safety, state.tab, state.podCrafted,
        state.revMass, state.revResist, state.revInstab, state.revOre, state.overrides.toMap(), state.keepScreenOn) { state.save() }
    // Экран не гаснет, пока приложение на переднем плане (настройка в подвале «Подбора»).
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(state.keepScreenOn) {
        view.keepScreenOn = state.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        val hideKb = rememberHideKeyboard()
        // Три быстрых нажатия на «Справочник» — окно с номером версии.
        var taps by remember { mutableStateOf(listOf<Long>()) }
        var showVersion by remember { mutableStateOf(false) }
        // Вкладки: светлее фона, подсветка выбранной и яркий индикатор — сразу видно, что это вкладки.
        ScrollableTabRow(selectedTabIndex = state.tab, edgePadding = 0.dp, containerColor = Nyx.Panel2, contentColor = Nyx.Atmos,
            indicator = { pos -> TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(pos[state.tab]), width = 64.dp, height = 3.dp, color = Nyx.AtmosGlow) },
            divider = { HorizontalDivider(color = Nyx.Atmos.copy(alpha = 0.35f)) }) {
            tabs.forEachIndexed { i, t ->
                val sel = state.tab == i
                Tab(selected = sel, onClick = {
                    hideKb(); state.tab = i
                    if (t == "Справочник") {
                        val now = System.currentTimeMillis()
                        taps = (taps + now).filter { now - it < 1500 }
                        if (taps.size >= 3) { taps = emptyList(); showVersion = true }
                    } else taps = emptyList()
                }, selectedContentColor = Color.White, unselectedContentColor = Nyx.Muted,
                    modifier = Modifier.background(if (sel) Nyx.Atmos.copy(alpha = 0.18f) else Color.Transparent),
                    text = { Text(t.uppercase(), fontSize = 13.sp, letterSpacing = 1.2.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold) })
            }
        }
        if (showVersion) VersionDialog { showVersion = false }
        Box(Modifier.weight(1f)) {
            when (state.tab) {
                0 -> ConfigScreen(state)
                1 -> SignatureTableScreen(state)
                2 -> ReverseScreen(state)
                3 -> LocationsScreen(state)
                else -> CatalogScreen(state)
            }
        }
    }
}

@Composable
fun ShipCrewHeader(state: AppState) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Picker("", Catalog.ships, state.ship, { it.name }) { state.shipId = it.id }
        Spacer(Modifier.width(6.dp))
        CrewSelector(state)
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Настройки") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text((if (state.allowCraft) "☑ " else "☐ ") + "Учитывать крафтовые предметы") }, onClick = { state.allowCraft = !state.allowCraft })
                DropdownMenuItem(text = { Text((if (state.safety) "☑ " else "☐ ") + "Запас 10% в пределах массы") }, onClick = { state.safety = !state.safety })
                DropdownMenuItem(text = { Text("Сбросить ручные замены") }, onClick = { state.overrides.clear(); menu = false })
            }
        }
    }
    val ship = state.ship
    val note = when {
        ship.turrets > 1 && state.crew == 1 -> "Соло: по камню работает 1 лазер — каждая турель должна справляться сама."
        ship.turrets > 1 -> "Экипаж ${state.crew}: по камню одновременно работают ${ship.activeLasers(state.crew)} лазера."
        state.crew > ship.maxCrew -> "Экипаж ${state.crew}: в «Подборе» считается один корабль; в «Камне» — группа из ${state.crew} кораблей."
        else -> null
    }
    note?.let { Small(it, Warn); Spacer(Modifier.height(2.dp)) }
}

/** Переключатель экипажа 1–4 (в «Подборе» и в «Камне»). */
@Composable
fun CrewSelector(state: AppState) {
    Text("Экипаж:", fontSize = 13.sp)
    Spacer(Modifier.width(4.dp))
    SingleChoiceSegmentedButtonRow(Modifier.width(168.dp).height(36.dp)) {
        (1..4).forEach { n ->
            SegmentedButton(selected = state.crew == n, onClick = { state.crew = n },
                shape = SegmentedButtonDefaults.itemShape(n - 1, 4), icon = {},
                colors = SegmentedButtonDefaults.colors(activeContainerColor = Nyx.Atmos.copy(alpha = 0.45f), activeContentColor = Color.White,
                    inactiveContainerColor = Nyx.Panel2, inactiveContentColor = Nyx.Text, activeBorderColor = Nyx.Atmos, inactiveBorderColor = Nyx.Line)) { Text("$n", fontSize = 13.sp) }
        }
    }
}

@Composable
private fun VersionDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val info = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull() }
    val code = info?.let { if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
        title = { Text("SC Miners Calculator") },
        text = {
            Column {
                Text("Версия ${info?.versionName ?: "?"}" + (code?.let { " (сборка $it)" } ?: ""), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Nyx.AtmosGlow)
                Spacer(Modifier.height(6.dp))
                Small("Данные: Star Citizen Alpha 5.0")
                Small("github.com/HiWilli/MinersCalculator")
            }
        })
}
