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
import androidx.compose.ui.text.input.ImeAction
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
        Column(Modifier.fillMaxSize().hideKeyboardOnScroll().verticalScroll(rememberScrollState())) {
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
                // Выбранные руды — одна компактная таблица на экран.
                SigTable(mine, byOreColumns = !wide)
                Spacer(Modifier.height(6.dp))
                mine.filter { it.signatureNote != null }.forEach { o -> Small("${o.name}: ${o.signatureNote}", Nyx.Muted) }
                OverlayCode(state)
                Small("Руды берутся из вкладки «Подбор». Сигнатура месторождения = сигнатура камня × число камней (scminer.rocks, патч 5.0). " +
                    "Пусто — столько камней в скоплении этой руды не бывает (cryon.rocks).", Nyx.Muted)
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
                cursorBrush = SolidColor(Nyx.Atmos), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = hideKeyboardActions(), modifier = Modifier.fillMaxWidth())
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

/** Все руды: та же компактная таблица, руды — строки. Сальваж — отдельной строкой ниже. */
@Composable
private fun SigMatrix(state: AppState, ores: List<Ore>, wide: Boolean) {
    val byBase = ores.groupBy { it.signature!! }.toSortedMap()
    // руды с одинаковой базой (самоцветы 3000 / 4000) — одной строкой
    val rows = byBase.map { (_, os) ->
        if (os.size == 1) os[0] else os[0].copy(name = os.joinToString("/") { it.name }, cluster = os.maxBy { it.maxRocks }.cluster)
    }
    SigTable(rows, byOreColumns = false)
    Spacer(Modifier.height(4.dp))
    Small("Сальваж: " + Catalog.otherSignatures.joinToString(" · ") { "${it.first} ${it.second}" }, Nyx.Muted)
    Small("Сигнатуры — scminer.rocks (патч 5.0), размер скоплений — cryon.rocks: пустая клетка — столько камней не бывает. Обломки — Star Citizen Wiki.", Nyx.Muted)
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = hideKeyboardActions(),
                    modifier = Modifier.fillMaxWidth())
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
        val c = m.ores.firstOrNull()?.let { rarityColor(it.rarity) } ?: MaterialTheme.colorScheme.onSurface
        Row(verticalAlignment = Alignment.CenterVertically) {
            GearGlyph(Gear.ROCK, c, m.base); Spacer(Modifier.width(6.dp))
            Text("${m.names.joinToString(" / ")} — ${m.count} " + rocksWord(m.count) + " (база ${m.base})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = c)
        }
        m.ores.forEach { o ->
            Small("${o.rarity.title}, ${o.method.title}" +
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
            SectionCard(o.name, leading = { GearGlyph(Gear.ROCK, rarityColor(o.rarity), o.id.hashCode()) }) {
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
                        CatalogRow(l.name, gear = Gear.LASER, sub = "${l.maxPower.toInt()} · сопр. ${Mining.pct(l.resist)} · окно ${Mining.pct(l.window)} · слотов ${l.slots} · " + priceLabel(l.source, false)) { info = Item.L(l) }
                    }
                }
            }
        }
        item {
            SectionCard("Лазеры S0 (наземная техника)") {
                Catalog.gemLasers.forEach { g -> CatalogRow(g.name, gear = Gear.LASER, sub = g.vehicle + " · " + priceLabel(g.source, false)) { info = Item.GL(g) } }
            }
        }
        item {
            SectionCard("Модули") {
                Catalog.modules.forEach { m -> CatalogRow(m.name + if (m.active) " ⚡" else "", gear = m.gear(), sub = moduleStats(m).first() + " · " + priceLabel(m.source, false)) { info = Item.M(m) } }
            }
        }
        item {
            SectionCard("Гаджеты") {
                Catalog.gadgets.forEach { g -> CatalogRow(g.name, gear = Gear.GADGET, sub = gadgetStats(g).first() + " · " + priceLabel(g.source, false)) { info = Item.G(g) } }
            }
        }
        item {
            SectionCard("Ёмкости для руды (крафт)") {
                Catalog.ships.mapNotNull { it.craftedPod }.distinctBy { it.name }.forEach { p -> CatalogRow(p.name, gear = Gear.POD, sub = "${p.podsText} · только крафт") { info = Item.P(p) } }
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
private fun CatalogRow(name: String, sub: String, gear: Gear? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 3.dp)) {
        if (gear != null) { GearGlyph(gear, modifier = Modifier.padding(top = 2.dp)); Spacer(Modifier.width(8.dp)) }
        Column {
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = gear?.tint() ?: Nyx.Text)
            Small(sub)
        }
    }
}

/** Код набора руд для оверлея на ПК: набирается в настройках оверлея, сигнатуры этих руд появятся поверх игры. */
@Composable
fun OverlayCode(state: AppState) {
    val code = OreCode.encode(state.selectedOres)
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(Nyx.Panel.copy(alpha = 0.92f)).hudFrame(Nyx.Lavender, 8f).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("КОД ДЛЯ ОВЕРЛЕЯ НА ПК", fontSize = 11.sp, letterSpacing = 1.4.sp, color = Nyx.Lavender, fontWeight = FontWeight.SemiBold)
            Text(code, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Nyx.Text)
        }
        Text(if (copied) "Скопировано" else "Копировать", Modifier.clickable { clip.setText(androidx.compose.ui.text.AnnotatedString(code)); copied = true }
            .padding(horizontal = 8.dp, vertical = 6.dp), color = Nyx.Atmos, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
    Small("Введите код в настройках SC Miners Overlay на ПК — сигнатуры этих руд появятся поверх игры.", Nyx.Muted)
}
