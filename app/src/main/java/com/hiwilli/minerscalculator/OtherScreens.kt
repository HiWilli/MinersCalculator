package com.hiwilli.minerscalculator

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// ---------------- Сигнатуры ----------------

private val CardBg = Nyx.Panel
private val TileBg = Nyx.Panel2
private val Cyan = Nyx.Atmos

private data class SigRow(val name: String, val base: Int, val color: Color, val selected: Boolean, val note: String?)

/**
 * Сигнатуры (scminer.rocks, патч 5.0).
 * Сверху — поле «число со скана» с ответом прямо на экране. Ниже — руды, выбранные в «Подборе»,
 * все сразу компактными блоками (сигнатура для 1–10 камней). «Все руды» — общая таблица.
 */
@Composable
fun SignatureTableScreen(state: AppState) {
    var showAll by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val value = input.filter { it.isDigit() }.toIntOrNull()
    val mine = state.ores.filter { it.signature != null }
    val all = showAll || mine.isEmpty()
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
        val wide = maxWidth > 600.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ScanField(input, Modifier.weight(1f)) { input = it }
                Spacer(Modifier.width(6.dp))
                Toggle("Все руды", all) { showAll = !showAll }
            }
            if (value != null) {
                Column(Modifier.fillMaxWidth().background(CardBg.copy(alpha = 0.92f)).hudFrame(Nyx.Lavender).padding(10.dp)) {
                    Text("СКАН $value", fontSize = 11.sp, letterSpacing = 1.4.sp, color = Nyx.Lavender, fontWeight = FontWeight.SemiBold)
                    SignatureMatches(state, value)
                }
                Spacer(Modifier.height(6.dp))
            }
            if (all) {
                if (mine.isEmpty()) Small("Руды для добычи не выбраны в «Подборе» — показаны все.", Warn)
                SigMatrix(state, Catalog.ores.filter { it.signature != null }, wide)
            } else {
                // Выбранные руды: в альбомной ориентации по два блока в ряд.
                mine.chunked(if (wide) 2 else 1).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { o -> OreSigBlock(o, Modifier.weight(1f)) }
                        if (row.size == 1 && wide) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Small("Руды берутся из вкладки «Подбор». Сигнатура месторождения = сигнатура камня × число камней (scminer.rocks, патч 5.0).", Nyx.Muted)
            }
        }
    }
}

/** Компактное поле ввода сигнатуры: тонкая HUD-рамка, только цифры, крестик для очистки. */
@Composable
private fun ScanField(value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Row(modifier.height(40.dp).background(Nyx.Panel.copy(alpha = 0.92f)).hudFrame(corner = 8f).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text("Сигнатура", fontSize = 15.sp, color = Nyx.Muted)
            BasicTextField(value, { v -> onChange(v.filter { it.isDigit() }.take(7)) }, singleLine = true,
                textStyle = TextStyle(fontSize = 17.sp, color = Nyx.Text, fontFamily = Exo2, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp),
                cursorBrush = SolidColor(Nyx.Atmos), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        }
        if (value.isNotEmpty()) Text("✕", Modifier.clickable { onChange("") }.padding(horizontal = 12.dp, vertical = 8.dp), color = Nyx.Muted)
    }
}

@Composable
private fun Toggle(text: String, on: Boolean, onClick: () -> Unit) {
    Text(text, Modifier.padding(end = 4.dp).background(if (on) Cyan.copy(alpha = 0.35f) else Color.Transparent, RoundedCornerShape(14.dp))
        .border(1.dp, if (on) Cyan else Color(0xFF3A4048), RoundedCornerShape(14.dp)).clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 12.sp, maxLines = 1, softWrap = false, color = Color.White)
}

/** Компактный блок руды: имя, база, плитки 1–10 камней. Цена — мелко, она вторична. */
@Composable
private fun OreSigBlock(o: Ore, modifier: Modifier = Modifier) {
    val base = o.signature ?: return
    Column(modifier.background(CardBg.copy(alpha = 0.92f)).hudFrame(corner = 10f).padding(10.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(o.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = rarityColor(o.rarity), maxLines = 1, softWrap = false)
            Spacer(Modifier.width(8.dp))
            Text("база $base", fontSize = 12.sp, color = Cyan, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false)
            Spacer(Modifier.weight(1f))
            Text(o.rarity.title + (o.cluster?.let { " · обычно $it" } ?: ""), fontSize = 11.sp, color = Nyx.Muted, maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.height(4.dp))
        SigGrid(base)
        Text("камень ${(o.rockResist * 100).roundToInt()}% / ${o.rockInstab}" + (o.priceText?.let { " · $it" } ?: "") + (o.signatureNote?.let { " · $it" } ?: ""),
            fontSize = 11.sp, color = Nyx.Muted, lineHeight = 14.sp, modifier = Modifier.padding(top = 3.dp))
    }
}

/** Компактная матрица: все руды × 1–10 камней. */
@Composable
private fun SigMatrix(state: AppState, ores: List<Ore>, wide: Boolean) {
    val sel = state.selectedOres.toSet()
    val rows = buildList {
        ores.groupBy { it.signature!! }.toSortedMap().forEach { (base, os) ->
            add(SigRow(os.joinToString("/") { it.name }, base, rarityColor(os.maxBy { it.rarity.rank }.rarity), os.any { it.id in sel }, null))
        }
        Catalog.otherSignatures.forEach { (n, b) -> add(SigRow(n, b, Nyx.Text, false, null)) }
    }.sortedBy { it.base }
    if (!wide) {
        Column(Modifier.fillMaxWidth()) {
            rows.forEach { r ->
                Text(r.name + " — база ${r.base}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = r.color,
                    modifier = Modifier.background(if (r.selected) Accent.copy(alpha = 0.18f) else Color.Transparent).padding(top = 4.dp))
                SigGrid(r.base)
            }
            Small("Сигнатуры — scminer.rocks (патч 5.0). Обломки для сальважа — Star Citizen Wiki.", Nyx.Muted)
        }
        return
    }
    val mult = 10
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Cell("Руда", true, 2.4f)
            (1..mult).forEach { Cell("×$it", true) }
        }
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().background(if (r.selected) Accent.copy(alpha = 0.18f) else Color.Transparent)) {
                Text(r.name, Modifier.weight(2.4f), fontSize = 10.5.sp, color = r.color, maxLines = 1, lineHeight = 12.sp)
                (1..mult).forEach { n -> Text("${r.base * n}", Modifier.weight(1f), fontSize = 10.5.sp, maxLines = 1, lineHeight = 12.sp) }
            }
        }
        Small("Сигнатуры — scminer.rocks (патч 5.0). Обломки для сальважа — Star Citizen Wiki.", Nyx.Muted)
    }
}

// ---------------- Окно ввода сигнатуры ----------------

@Composable
fun SignatureDialog(state: AppState, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val v = text.filter { it.isDigit() }.toIntOrNull()
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
        title = { Text("Что за сигнатура?") },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, label = { Text("Сигнатура со скана") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { if (v != null) SignatureMatches(state, v) }
            }
        })
}

/** Что за руда по сигнатуре и может ли текущая конфигурация с текущим экипажем её добыть. */
@Composable
fun SignatureMatches(state: AppState, v: Int) {
    val matches = remember(v) { Mining.matchSignature(v) }
    val ship = state.ship
    val plans = remember(state.shipId, state.selectedOres, state.crew, state.allowCraft, state.overrides.toMap()) { state.plans() }
    if (matches.isEmpty()) Small("Совпадений нет. Проверьте число: сигнатура = база × число камней.", Warn)
    matches.forEach { m ->
        Text("${m.names.joinToString(" / ")} — ${m.count} " + rocksWord(m.count) + " (база ${m.base})", fontWeight = FontWeight.Bold, fontSize = 15.sp,
            color = m.ores.firstOrNull()?.let { rarityColor(it.rarity) } ?: MaterialTheme.colorScheme.onSurface)
        m.ores.forEach { o ->
            Small("${o.rarity.title}, ${o.method.title}, типичный камень ${(o.rockResist * 100).roundToInt()}% / ${o.rockInstab}" +
                (if (o.id in state.selectedOres) " · есть в вашем списке" else ""))
            OreVerdict(state, ship, plans, o)
        }
        if (m.ores.size > 1) Small("Несколько руд с одной базой — уточните составом при сканировании камня.", Nyx.Muted)
        Spacer(Modifier.height(4.dp))
    }
    if (matches.size > 1) Small("Несколько вариантов: число совпадает с разными рудами при разном числе камней.", Warn)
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
            val locs = o.locations.filter { it.system in state.effectiveSystems }
            if (locs.isEmpty()) return@items
            SectionCard(o.name) {
                Small("${o.rarity.title} · ${o.method.title} · ${o.deposit.title}" + (o.priceText?.let { " · $it" } ?: "") +
                    (o.recipes?.let { " · рецептов: $it" } ?: ""))
                locs.forEach { Small("${it.system.title}: ${it.place}" + (it.share?.let { s -> " — $s" } ?: ""), MaterialTheme.colorScheme.onSurface) }
            }
        }
        item { Small("Доли: scminer.rocks (патч 5.0), Mining Material Finder. Ни одна система не отмечена — показываются все.") }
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
            SectionCard("Лазеры S0 (наземная техника)") {
                Catalog.gemLasers.forEach { g -> CatalogRow(g.name, g.vehicle + " · " + priceLabel(g.source, false)) { info = Item.GL(g) } }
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
