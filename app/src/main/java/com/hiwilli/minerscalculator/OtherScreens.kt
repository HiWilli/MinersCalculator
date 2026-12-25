package com.hiwilli.minerscalculator

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// ---------------- Сигнатуры ----------------

private val CardBg = Color(0xFF15181C)
private val TileBg = Color(0xFF1B1F24)
private val Cyan = Color(0xFF2BB6D6)
private val Money = Color(0xFF22C55E)

private data class SigRow(val name: String, val base: Int, val color: Color, val selected: Boolean, val note: String?)

/**
 * Сигнатуры (scminer.rocks, патч 5.0). Режим «Карточки» — карточка руды с сигнатурами для 1–10 камней,
 * в горизонтальной ориентации список руд слева и карточка справа на одном экране. Режим «Таблица» — все руды сразу.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SignatureTableScreen(state: AppState) {
    var onlySelected by remember { mutableStateOf(false) }
    var tableMode by remember { mutableStateOf(false) }
    val sel = state.selectedOres.toSet()
    val ores = Catalog.ores.filter { it.signature != null }.filter { !onlySelected || it.id in sel }.sortedBy { it.signature }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
        val wide = maxWidth > 600.dp
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = !tableMode, onClick = { tableMode = false }, label = { Text("Карточки", fontSize = 12.sp) })
                Spacer(Modifier.width(4.dp))
                FilterChip(selected = tableMode, onClick = { tableMode = true }, label = { Text("Таблица", fontSize = 12.sp) })
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = onlySelected, onClick = { onlySelected = !onlySelected }, label = { Text("Только выбранные", fontSize = 12.sp) })
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = { state.showSignature = true }) { Text("Ввести число…", fontSize = 12.sp) }
            }
            if (ores.isEmpty()) { Small("Нет выбранных руд с известной сигнатурой."); return@Column }
            if (tableMode) SigMatrix(state, ores, wide) else SigCards(state, ores, wide)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SigCards(state: AppState, ores: List<Ore>, wide: Boolean) {
    val pager = rememberPagerState { ores.size }
    val scope = rememberCoroutineScope()
    val list: @Composable (Modifier) -> Unit = { mod ->
        if (wide) {
            Column(mod.verticalScroll(rememberScrollState())) {
                ores.forEachIndexed { i, o -> OreListItem(o, i == pager.currentPage, o.id in state.selectedOres) { scope.launch { pager.animateScrollToPage(i) } } }
            }
        } else {
            Row(mod.horizontalScroll(rememberScrollState())) {
                ores.forEachIndexed { i, o -> OreListItem(o, i == pager.currentPage, o.id in state.selectedOres) { scope.launch { pager.animateScrollToPage(i) } } }
            }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            list(Modifier.width(150.dp).fillMaxHeight())
            Spacer(Modifier.width(6.dp))
            HorizontalPager(pager, Modifier.weight(1f).fillMaxHeight()) { page -> ReferenceCard(ores[page], wide = true) }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            list(Modifier.fillMaxWidth())
            HorizontalPager(pager, Modifier.fillMaxSize()) { page -> ReferenceCard(ores[page], wide = false) }
        }
    }
}

@Composable
private fun OreListItem(o: Ore, current: Boolean, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.padding(1.dp).background(if (current) Cyan.copy(alpha = 0.25f) else Color.Transparent, RoundedCornerShape(6.dp)).clickable(onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text((if (selected) "● " else "") + o.name, fontSize = 12.sp, color = rarityColor(o.rarity), maxLines = 1, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(4.dp))
        Text("${o.signature}", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
    }
}

/** Карточка руды в стиле справочной карточки scminer: цена и сигнатуры для 1–10 камней. */
@Composable
fun ReferenceCard(o: Ore, wide: Boolean) {
    val base = o.signature ?: return
    Column(Modifier.fillMaxSize().padding(2.dp).background(CardBg, RoundedCornerShape(10.dp))
        .border(1.dp, Cyan.copy(alpha = 0.8f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = if (wide) 8.dp else 12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("■ ${o.rarity.title.uppercase()} · ${o.method.title.uppercase()}", fontSize = 10.sp, color = Cyan, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                Text(o.name.uppercase(), fontSize = if (wide) 26.sp else 30.sp, fontWeight = FontWeight.Black, color = Color(0xFFF3F4F6), maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (o.unitPrice) "ЦЕНА ЗА ЕДИНИЦУ" else "ЦЕНА ЗА SCU", fontSize = 10.sp, color = Color(0xFF9CA3AF), fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                Text(o.price?.let { Mining.money(it) } ?: "—", fontSize = if (wide) 22.sp else 24.sp, fontWeight = FontWeight.Bold, color = Money, fontFamily = FontFamily.Monospace)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = if (wide) 6.dp else 10.dp), color = Color(0xFF2A2F36))
        val cols = if (wide) 5 else 2
        val rows = 10 / cols
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in 0 until rows) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0 until cols) {
                        val n = r * cols + c + 1
                        SigTile(n, base * n, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("ⓘ СИГНАТУРА = ${base} × ЧИСЛО КАМНЕЙ В СКОПЛЕНИИ" + (o.cluster?.let { " · ОБЫЧНО $it" } ?: "") +
            " · КАМЕНЬ ${(o.rockResist * 100).roundToInt()}% / ${o.rockInstab}" + (o.signatureNote?.let { " · ${it.uppercase()}" } ?: ""),
            fontSize = 9.sp, color = Color(0xFF6B7280), fontFamily = FontFamily.Monospace, maxLines = 2, lineHeight = 11.sp)
    }
}

@Composable
private fun SigTile(n: Int, value: Int, modifier: Modifier) {
    Box(modifier.background(TileBg, RoundedCornerShape(6.dp)).border(1.dp, Color(0xFF2A2F36), RoundedCornerShape(6.dp))) {
        Text("${n}X", Modifier.align(Alignment.TopEnd).background(Color(0xFF22323A), RoundedCornerShape(bottomStart = 4.dp, topEnd = 6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
            fontSize = 9.sp, color = Color(0xFF9CA3AF), fontFamily = FontFamily.Monospace)
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("СИГНАТУРА", fontSize = 9.sp, color = Color(0xFF9CA3AF), fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
            Text(String.format("%,d", value), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false)
        }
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
        Catalog.otherSignatures.forEach { (n, b) -> add(SigRow(n, b, Color(0xFF9AA5B1), false, null)) }
    }.sortedBy { it.base }
    if (!wide) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            rows.forEach { r ->
                Text(r.name + " — база ${r.base}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = r.color,
                    modifier = Modifier.background(if (r.selected) Accent.copy(alpha = 0.18f) else Color.Transparent).padding(top = 4.dp))
                SigGrid(r.base)
            }
            Small("Сигнатуры — scminer.rocks (патч 5.0). Обломки для сальважа — Star Citizen Wiki.", MaterialTheme.colorScheme.outline)
        }
        return
    }
    val mult = 10
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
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
        Small("Сигнатуры — scminer.rocks (патч 5.0). Обломки для сальважа — Star Citizen Wiki.", MaterialTheme.colorScheme.outline)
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
                                (o.priceText?.let { ", $it" } ?: ""))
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
