package com.hiwilli.minerscalculator

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// ---------------- Таблица сигнатур ----------------

private data class SigRow(val name: String, val base: Int, val color: Color, val selected: Boolean, val note: String?)

/**
 * Таблица сигнатур. В горизонтальной ориентации — две половины рядом, чтобы всё поместилось на один экран.
 */
@Composable
fun SignatureTableScreen(state: AppState) {
    var onlySelected by remember { mutableStateOf(false) }
    val sel = state.selectedOres.toSet()
    val rows = buildList {
        Mining.signatureBases().forEach { (base, ores) ->
            val shown = if (onlySelected) ores.filter { it.id in sel } else ores
            if (shown.isEmpty()) return@forEach
            add(SigRow(shown.joinToString("/") { it.name }, base, rarityColor(shown.maxBy { it.rarity.rank }.rarity), shown.any { it.id in sel },
                shown.firstNotNullOfOrNull { it.signatureNote }))
        }
        if (!onlySelected) Catalog.otherSignatures.forEach { (n, b) -> add(SigRow(n, b, Color(0xFF9AA5B1), false, null)) }
    }.sortedBy { it.base }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
        val wide = maxWidth > 600.dp
        val mult = if (wide) 8 else 6
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = onlySelected, onClick = { onlySelected = !onlySelected }, label = { Text("Только выбранные", fontSize = 12.sp) })
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { state.showSignature = true }) { Text("Ввести сигнатуру…", fontSize = 12.sp) }
                if (!wide) Small("Поверните телефон — таблица поместится на экран")
            }
            if (wide) {
                val half = (rows.size + 1) / 2
                Row(Modifier.fillMaxSize()) {
                    SigTable(rows.take(half), mult, Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    SigTable(rows.drop(half), mult, Modifier.weight(1f))
                }
            } else {
                SigTable(rows, mult, Modifier.fillMaxSize().verticalScroll(rememberScrollState()))
            }
        }
    }
}

@Composable
private fun SigTable(rows: List<SigRow>, mult: Int, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            Cell("Руда", true, 2.1f)
            (1..mult).forEach { Cell("×$it", true) }
        }
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().background(if (r.selected) Accent.copy(alpha = 0.18f) else Color.Transparent)) {
                Text(r.name + if (r.note != null && r.base == 4900) " ?" else "", Modifier.weight(2.1f), fontSize = 10.5.sp, color = r.color, maxLines = 1, lineHeight = 12.sp)
                (1..mult).forEach { n -> Text("${r.base * n}", Modifier.weight(1f), fontSize = 10.5.sp, maxLines = 1, lineHeight = 12.sp) }
            }
        }
        Small("Сигнатура месторождения = сигнатура камня × число камней. «?» — 4900 по SCUplift 5.0, не подтверждено. Самоцветы ROC — 4000, ручные — 3000.", MaterialTheme.colorScheme.outline)
    }
}

// ---------------- Окно ввода сигнатуры ----------------

@Composable
fun SignatureDialog(state: AppState, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val v = text.filter { it.isDigit() }.toIntOrNull()
    val matches = remember(v) { v?.let { Mining.matchSignature(it) } ?: emptyList() }
    val ship = state.ship
    val plans = remember(state.shipId, state.selectedOres, state.crew, state.allowCraft, state.overrides.toMap()) { state.plans() }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
        title = { Text("Что за сигнатура?") },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, label = { Text("Сигнатура со скана") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (v != null && matches.isEmpty()) Small("Совпадений нет. Проверьте число: сигнатура = база × число камней.", Warn)
                    matches.forEach { m ->
                        Text("${m.names.joinToString(" / ")} × ${m.count} " + rocksWord(m.count) + " (база ${m.base})", fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            color = m.ores.firstOrNull()?.let { rarityColor(it.rarity) } ?: MaterialTheme.colorScheme.onSurface)
                        m.ores.forEach { o ->
                            Small("${o.name}: ${o.rarity.title}, ${o.method.title}, типичный камень ${(o.rockResist * 100).roundToInt()}% / ${o.rockInstab}" +
                                (o.price?.let { ", ${Mining.money(it)} aUEC/SCU" } ?: ""))
                            OreVerdict(state, ship, plans, o)
                        }
                        if (m.ores.size > 1) Small("Несколько руд с одной базой — уточните составом при сканировании камня.", MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(6.dp))
                    }
                    if (matches.size > 1) Small("Несколько вариантов: число совпадает с разными рудами при разном числе камней.", Warn)
                }
            }
        })
}

private fun rocksWord(n: Int) = when {
    n % 10 == 1 && n % 100 != 11 -> "камень"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "камня"
    else -> "камней"
}

// ---------------- Локации ----------------

@Composable
fun LocationsScreen(state: AppState) {
    var all by remember { mutableStateOf(state.selectedOres.isEmpty()) }
    val ores = if (all) Catalog.ores else state.ores
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SystemFilter(state)
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = all, onClick = { all = !all }, label = { Text("Все руды", fontSize = 12.sp) })
            }
        }
        items(ores) { o ->
            val locs = o.locations.filter { it.system in state.systems }
            if (locs.isEmpty()) return@items
            SectionCard(o.name) {
                Small("${o.rarity.title} · ${o.method.title} · ${o.deposit.title}" + (o.price?.let { " · ${Mining.money(it)} aUEC/SCU" } ?: "") +
                    (o.recipes?.let { " · рецептов: $it" } ?: ""))
                locs.forEach { Small("${it.system.title}: ${it.place}" + (it.share?.let { s -> " — $s" } ?: ""), MaterialTheme.colorScheme.onSurface) }
            }
        }
        item { Small("Доли: Mining Material Finder (Alpha 5.0) и SCUplift 5.0.0 LIVE. Для ручных самоцветов — пещеры и поверхности.") }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---------------- Справочник ----------------

@Composable
fun CatalogScreen(state: AppState) {
    var info by remember { mutableStateOf<Item?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item {
            SectionCard("Корабли и техника") {
                Catalog.ships.forEach { s -> CatalogRow(s.name, "${s.maxCrew} экип. · " + priceLabel(s.source, false) + " · трюм ${s.stockPod.capacityTotal} SCU") { info = Item.S(s) } }
            }
        }
        listOf(1, 2).forEach { size ->
            item {
                SectionCard("Лазеры S$size") {
                    Catalog.lasersOfSize(size).forEach { l ->
                        CatalogRow(l.name, "${l.maxPower.toInt()} · сопр. ${Mining.pct(l.resist)} · окно ${Mining.pct(l.window)} · слотов ${l.slots} · " + priceLabel(l.source, false)) { info = Item.L(l) }
                    }
                }
            }
        }
        item {
            SectionCard("Модули") {
                Catalog.modules.forEach { m -> CatalogRow(m.name + if (m.active) " ⚡" else "", moduleStats(m).first() + " · " + priceLabel(m.source, false)) { info = Item.M(m) } }
            }
        }
        item {
            SectionCard("Гаджеты") {
                Catalog.gadgets.forEach { g -> CatalogRow(g.name, gadgetStats(g).first() + " · " + priceLabel(g.source, false)) { info = Item.G(g) } }
            }
        }
        item {
            SectionCard("Ёмкости для руды (крафт)") {
                Catalog.ships.mapNotNull { it.craftedPod }.distinctBy { it.name }.forEach { p -> CatalogRow(p.name, "${p.podsText} · только крафт") { info = Item.P(p) } }
            }
        }
        item {
            SectionCard("Как читать расчёт") {
                Small("Предел массы: m = P·(a − b·R·M). P — мощность лазера × бонусы модулей, R — сопротивление камня, M — произведение множителей сопротивления лазера, модулей и гаджета. " +
                    "С активным модулем a = 5,41, b = 5,21; без него a = 5,18, b = 4,98 (калькулятор GrimHEX). Несколько лазеров по одному камню складываются.")
                Small("MOLE в 5.0: лазер работает, только пока игрок сидит в турели, поэтому в соло по камню работает один лазер.")
                Small("Крафт лазера: качество Sadaryx и Copper меняет мощность от −36% до +44% (для Helix II по CitadelSC; для остальных лазеров принято так же).")
                Small("Данные: GrimHEX, SC DataHub 4.10.3, SCUplift 5.0.0, Star Citizen Wiki 4.10.3, scminer.rocks, The Impound, Mining Material Finder. Цены игроки присылают в UEX — проверяйте в игре.")
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    info?.let { ItemInfoDialog(it) { info = null } }
}

@Composable
private fun CatalogRow(name: String, sub: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 3.dp)) {
        Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Small(sub)
    }
}
