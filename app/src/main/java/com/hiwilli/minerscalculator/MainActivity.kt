package com.hiwilli.minerscalculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Radar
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

private val tabs = listOf("Подбор", "Камень", "Сигнатуры", "Локации", "Справочник")

@Composable
fun App() {
    val ctx = LocalContext.current
    val state = remember { AppState(ctx) }
    // сохраняем при любом изменении
    LaunchedEffect(state.priority, state.shipId, state.crew, state.selectedOres, state.systems, state.allowCraft, state.safety, state.tab, state.podCrafted,
        state.revMass, state.revResist, state.revInstab, state.revOre, state.overrides.toMap()) { state.save() }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopControls(state)
        ScrollableTabRow(selectedTabIndex = state.tab, edgePadding = 4.dp, containerColor = Color.Transparent, contentColor = Nyx.Atmos,
            divider = { HorizontalDivider(color = Nyx.Line) }) {
            tabs.forEachIndexed { i, t ->
                Tab(selected = state.tab == i, onClick = { state.tab = i }, selectedContentColor = Nyx.AtmosGlow, unselectedContentColor = Nyx.Muted,
                    text = { Text(t.uppercase(), fontSize = 12.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold) })
            }
        }
        Box(Modifier.weight(1f)) {
            when (state.tab) {
                0 -> ConfigScreen(state)
                1 -> ReverseScreen(state)
                2 -> SignatureTableScreen(state)
                3 -> LocationsScreen(state)
                else -> CatalogScreen(state)
            }
        }
    }
    if (state.showSignature) SignatureDialog(state) { state.showSignature = false }
}

@Composable
fun TopControls(state: AppState) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Picker("", Catalog.ships, state.ship, { it.name }) { state.shipId = it.id }
        Spacer(Modifier.width(6.dp))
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
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { state.showSignature = true }) { Icon(Icons.Filled.Radar, "Сигнатура", tint = Accent) }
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
