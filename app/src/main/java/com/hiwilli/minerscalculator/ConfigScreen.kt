package com.hiwilli.minerscalculator

import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfigScreen(state: AppState) {
    val ship = state.ship
    val ores = state.ores
    var info by remember { mutableStateOf<Item?>(null) }
    var pickOres by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Int?>(null) }
    val auto = remember(state.shipId, state.selectedOres, state.crew, state.allowCraft, state.priority) { Mining.optimize(ship, ores, state.crew, state.allowCraft, state.priority) }
    val plans = auto.map { p ->
        val ov = state.overrides[state.key(p.index)]
        if (ov == null) p else p.copy(setup = ov.setup, gadget = ov.gadgetId?.let { Catalog.gadget(it) })
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item { ShipCrewHeader(state) }
        item {
            SectionCard("Руды и минералы") {
                FlowRow {
                    ores.forEach { o ->
                        GearChip("${o.name} ✕", Gear.ROCK, rarityColor(o.rarity), seed = o.id.hashCode()) { state.selectedOres = state.selectedOres - o.id }
                    }
                    Tag("＋ добавить", Accent.copy(alpha = 0.7f)) { pickOres = true }
                }
                if (ores.isEmpty()) Small("Выберите одну или несколько руд.")
            }
        }
        if (ship.gemsOnly) {
            item { GemsCard(state, ship) }
        } else {
            items(plans) { p -> TurretCard(state, ship, p, plans, onInfo = { info = it }, onEdit = { edit = p.index }) }
            item { LimitsCard(state, ship, plans) }
            if (ores.isNotEmpty()) item { OreFitCard(state, ship, plans) }
        }
        item { PodCard(state, ship) { info = it } }
        if (ores.isNotEmpty()) item {
            SectionCard("Сигнатуры выбранных руд") { MiniSignatures(ores) }
        }
        if (ores.isNotEmpty()) item { LocationsCard(state, ores) }
        if (!ship.gemsOnly) item { PriorityCard(state) }
        item { ScreenCard(state) }
        item { Spacer(Modifier.height(24.dp)) }
    }

    info?.let { ItemInfoDialog(it) { info = null } }
    if (pickOres) OrePickerDialog(state, ship) { pickOres = false }
    edit?.let { idx ->
        val p = plans[idx]
        TurretEditor(ship, p, onClose = { edit = null }, onSave = { ov -> state.overrides[state.key(idx)] = ov; edit = null },
            onReset = { state.overrides.remove(state.key(idx)); edit = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TurretCard(state: AppState, ship: Ship, p: Mining.TurretPlan, all: List<Mining.TurretPlan>, onInfo: (Item) -> Unit, onEdit: () -> Unit) {
    val s = p.setup
    val manual = state.overrides.containsKey(state.key(p.index))
    val title = buildString {
        append(if (ship.turrets > 1) "Турель ${p.index + 1}" else "Лазер")
        p.goal?.let { append(" · ${it.profile.title}") }
    }
    SectionCard(title, trailing = {
        if (manual) Tag("вручную", Warn.copy(alpha = 0.6f))
        if (ship.turrets > 1 && state.crew > 1) Tag(if (p.active) "активна" else "резерв", (if (p.active) Good else Nyx.Muted).copy(alpha = 0.45f))
        TextButton(onClick = onEdit) { Text("Изменить", fontSize = 13.sp) }
    }) {
        FlowRow(verticalArrangement = Arrangement.Center) {
            GearChip("${s.laser.name}" + (s.quality?.let { " (крафт q$it)" } ?: ""), Gear.LASER) { onInfo(Item.L(s.laser)) }
            s.modules.forEach { m -> GearChip(m.name + if (m.active) " ⚡" else "", m.gear()) { onInfo(Item.M(m)) } }
            repeat(s.laser.slots - s.modules.size) { GearChip("пустой слот", Gear.EMPTY) }
            p.gadget?.let { g -> GearChip(g.name, Gear.GADGET) { onInfo(Item.G(g)) } }
        }
        p.goal?.let { g ->
            p.note?.let { Small(it, Nyx.Peach) }
            Small("Задача: ${p.variant.aim}", MaterialTheme.colorScheme.secondary)
            Small("Для: " + g.ores.joinToString { it.name })
            Small("Гаджет: " + Mining.gadgetAdvice(g))
        }
        val pw = Mining.power(s)
        Small("Мощность ${pw.roundToInt()} (без активных ${Mining.power(s, false).roundToInt()}), сопротивление ×${"%.2f".format(Mining.resistMult(s, null))}, " +
            "окно ×${"%.2f".format(Mining.windowMult(s, null))}, нестабильность ×${"%.2f".format(Mining.instabMult(s, null))}, извлечение ${Mining.extraction(s).roundToInt()}")
        Small("Мин. масса камня без перегрева ≈ ${Mining.fmt1(Mining.minMassTons(s))} т; дальность ${s.laser.optRange}/${s.laser.maxRange} м")
        val stock = ship.defaultLasers.getOrNull(p.index)
        val price = Mining.setupPrice(s, stock)
        val craftOnly = (listOf(s.laser.source) + s.modules.map { it.source }).filter { !it.buyable && it.craftable }
        Small("Стоимость сборки: ${Mining.money(price)} aUEC" + (if (s.laserId == stock) " (лазер стоковый)" else "") +
            (if (craftOnly.isNotEmpty()) " + крафт: ${craftOnly.size} шт." else "") + (p.gadget?.source?.price?.let { " + гаджет ${Mining.money(it)}" } ?: ""))
    }
}

/** Границы параметров камней, которые раскалывает текущая конфигурация. */
@Composable
fun LimitsCard(state: AppState, ship: Ship, plans: List<Mining.TurretPlan>) {
    val k = ship.activeLasers(state.crew)
    val options = buildList {
        if (k > 1) add("Все активные ($k)" to plans.filter { it.active }.map { it.setup })
        plans.forEach { add((if (ship.turrets > 1) "Турель ${it.index + 1}" else "Лазер") to listOf(it.setup)) }
    }
    var sel by remember(state.shipId, state.crew) { mutableIntStateOf(0) }
    val (label, setups) = options[sel.coerceIn(0, options.lastIndex)]
    val gadgets = listOf<Gadget?>(null) + listOf("boremax", "sabir", "optimax").map { Catalog.gadget(it) }
    val minR = (state.ores.filter { it.method == MineMethod.SHIP }.minOfOrNull { it.rockResist } ?: 0.0)
    val rows = (0..9).map { it / 10.0 }
    var info by remember { mutableStateOf<Item?>(null) }
    SectionCard("Границы камней: до какой массы колется", trailing = {
        if (options.size > 1) Picker("", options.indices.toList(), sel, { options[it].first }) { sel = it }
    }) {
        Small("$label; масса в тоннах" + if (state.safety) ", с запасом 10%" else "")
        Row(Modifier.fillMaxWidth()) {
            Cell("Сопрот.", true, 1.2f)
            gadgets.forEach { g -> Cell(g?.name ?: "без гаджета", true, align = TextAlign.Center, onClick = g?.let { { info = Item.G(it) } }) }
        }
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth()) {
                Cell("${(r * 100).roundToInt()}%", true, 1.2f)
                gadgets.forEach { g -> Cell(Mining.fmt1(Mining.maxMassTons(setups, r, g, safety = state.safety)), align = TextAlign.Center) }
            }
        }
        if (minR < 0) Small("Отрицательное сопротивление (мягкие руды) — предел как в строке 0%.", MaterialTheme.colorScheme.secondary)
        Small("Расчёт: m = P·(a − b·R·M), коэффициенты калькулятора GrimHEX. Это оценка, не данные CIG. Нажмите на гаджет в шапке — где купить.")
    }
    info?.let { ItemInfoDialog(it) { info = null } }
}

@Composable
fun RowScope.Cell(text: String, header: Boolean = false, weight: Float = 1f, align: TextAlign = TextAlign.Start, onClick: (() -> Unit)? = null) {
    Text(text, Modifier.weight(weight).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 1.dp), fontSize = 12.sp, fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
        color = if (onClick != null) Nyx.Mint else if (header) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface, maxLines = 1, textAlign = align, style = numStyle,
        textDecoration = if (onClick != null) androidx.compose.ui.text.style.TextDecoration.Underline else null)
}

/** Что может текущая конфигурация по каждой выбранной руде. */
@Composable
fun OreFitCard(state: AppState, ship: Ship, plans: List<Mining.TurretPlan>) {
    SectionCard("Выбранные руды и текущая конфигурация") {
        state.ores.forEach { o -> OreVerdict(state, ship, plans, o) }
    }
}

@Composable
fun OreVerdict(state: AppState, ship: Ship, plans: List<Mining.TurretPlan>, o: Ore) {
    if (o.method != MineMethod.SHIP) {
        Small("• ${o.name}: ${o.method.title} — " + if (o.method == MineMethod.HAND) "мультитул Pyro RYT с насадкой OreBit" else "Greycat ROC / ROC-DS", Warn)
        return
    }
    if (ship.gemsOnly) { Small("• ${o.name}: нужен корабль, а не ROC", Bad); return }
    val k = ship.activeLasers(state.crew)
    val prof = Mining.profileOf(o)
    val sabir = Catalog.gadget("sabir")
    val line = if (k > 1) {
        val act = plans.filter { it.active }.map { it.setup }
        val lim = Mining.maxMassTons(act, o.rockResist, null, safety = state.safety)
        val limS = Mining.maxMassTons(act, o.rockResist, sabir, safety = state.safety)
        "экипажем ($k лазера) до ${Mining.fmt1(lim)} т, с Sabir до ${Mining.fmt1(limS)} т"
    } else {
        val best = plans.maxBy { Mining.maxMassTons(listOf(it.setup), o.rockResist, null) }
        val own = plans.firstOrNull { it.goal?.profile == prof } ?: best
        val lim = Mining.maxMassTons(listOf(own.setup), o.rockResist, null, safety = state.safety)
        val limS = Mining.maxMassTons(listOf(own.setup), o.rockResist, sabir, safety = state.safety)
        (if (ship.turrets > 1) "турель ${own.index + 1}: " else "") + "до ${Mining.fmt1(lim)} т, с Sabir до ${Mining.fmt1(limS)} т"
    }
    val opt = plans.any { it.goal?.profile == prof } || ship.turrets == 1
    Small("• ${o.name} (${o.rarity.title}): $line" + if (opt) "" else " (не оптимальная турель)",
        if (opt) MaterialTheme.colorScheme.onSurface else Warn)
}

@Composable
fun PodCard(state: AppState, ship: Ship, onInfo: (Item) -> Unit) {
    SectionCard("Ёмкости для руды") {
        Column {
            GearChip("${ship.stockPod.name}: ${ship.stockPod.capacityTotal} SCU", Gear.POD, if (!state.podCrafted) Good else Nyx.Muted) { state.podCrafted = false; onInfo(Item.P(ship.stockPod)) }
            ship.craftedPod?.let { cp ->
                GearChip("${cp.name}: ${cp.capacityTotal} SCU (крафт)", Gear.POD, if (state.podCrafted) Good else Nyx.Muted) { state.podCrafted = true; onInfo(Item.P(cp)) }
            }
        }
        ship.craftedPod?.let { Small("Крафтовые поды: ${it.podsText}. Нажмите, чтобы увидеть рецепт и чертёж.") }
    }
}

@Composable
fun GemsCard(state: AppState, ship: Ship) {
    var info by remember { mutableStateOf<Item?>(null) }
    val laserName = when (ship.id) { "roc_ds" -> "S00 Hofstede"; "atls_geo" -> "Lawson"; else -> "Лазер ROC Mining Arm" }
    val laser = Catalog.gemLasers.first { it.name == laserName }
    SectionCard("${ship.name}: самоцветы") {
        ship.notes.forEach { Small(it) }
        Spacer(Modifier.height(4.dp))
        GearChip(laser.name, Gear.LASER) { info = Item.GL(laser) }
        laser.stats.forEach { Small(it) }
        if (ship.id == "roc_ds") Small(if (state.crew >= 2) "Экипаж ${state.crew}: водитель держит машину, оператор работает турелью — добыча без пересадок." else "Соло: машину нужно поставить и пересесть в турель.", Warn)
        Spacer(Modifier.height(4.dp))
        state.ores.forEach { o ->
            val can = o.method == MineMethod.ROC || o.method == MineMethod.ROC_HAND
            Small("• ${o.name}: " + (if (can) "добывается ${if (ship.id == "atls_geo") "лазером Lawson (по данным Wiki)" else "этой машиной"}" else "только вручную (мультитул Pyro RYT + OreBit)") +
                (o.signature?.let { " · сигнатура $it × камни" } ?: "") + (o.priceText?.let { " · $it" } ?: ""),
                if (can) MaterialTheme.colorScheme.onSurface else Warn)
        }
        Small("Пределы массы для S0 не считаются: открытых данных и формулы для наземных лазеров нет.", Nyx.Muted)
    }
    info?.let { ItemInfoDialog(it) { info = null } }
}

@Composable
fun MiniSignatures(ores: List<Ore>) {
    val withSig = ores.filter { it.signature != null }
    BoxWithConstraints(Modifier.fillMaxWidth()) { SigTable(withSig, byOreColumns = maxWidth < 600.dp) }
    ores.filter { it.signature == null }.forEach { Small("${it.name}: ${it.signatureNote}") }
}

private val numStyle = TextStyle(fontFeatureSettings = "tnum")

/**
 * Компактная таблица сигнатур «руда × число камней».
 * byOreColumns = true (портрет): руды — столбцы, 1–10 камней — строки; иначе руды — строки, камни — столбцы.
 * Широкие столбцы не нужны: если не помещается, таблица прокручивается вбок.
 */
@Composable
fun SigTable(ores: List<Ore>, byOreColumns: Boolean, maxCounts: Int = 10) {
    if (ores.isEmpty()) return
    // столбцов не больше, чем бывает камней: только Quantainium — только 1× и 2×
    val counts = minOf(maxCounts, ores.maxOf { it.maxRocks })
    fun cell(o: Ore, n: Int) = if (n <= o.maxRocks) "${o.signature!! * n}" else ""
    val zebra = Nyx.Panel2.copy(alpha = 0.55f)
    // Ширина столбца — по самому длинному числу в текущем шрифте: при крупном системном шрифте разряды не обрезаются.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = LocalTextStyle.current
    val widest = (ores.maxOf { it.signature!! } * counts).toString()
    fun fit(size: androidx.compose.ui.unit.TextUnit) = with(density) {
        measurer.measure(widest, base.merge(TextStyle(fontSize = size, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"))).size.width.toDp()
    } + 10.dp
    val rowH = with(density) { maxOf(26.dp, (18.sp).toDp() + 8.dp) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Первый столбец закреплён: при прокрутке вбок двигаются только числа.
        if (byOreColumns) {
            val firstW = maxOf(34.dp, with(density) { measurer.measure("10×", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold))).size.width.toDp() } + 8.dp)
            val colW = maxOf(64.dp, fit(15.sp), (maxWidth - firstW) / ores.size)
            Row {
                Column(Modifier.width(firstW)) {
                    Spacer(Modifier.height(rowH))
                    (1..counts).forEach { n ->
                        Box(Modifier.height(rowH).fillMaxWidth().background(if (n % 2 == 1) zebra else Color.Transparent), contentAlignment = Alignment.CenterStart) {
                            Text("$n×", Modifier.padding(start = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Nyx.Atmos)
                        }
                    }
                }
                Column(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    Row(Modifier.height(rowH), verticalAlignment = Alignment.CenterVertically) {
                        ores.forEach { o -> Text(o.name, Modifier.width(colW), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = rarityColor(o.rarity),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
                    }
                    (1..counts).forEach { n ->
                        Row(Modifier.height(rowH).background(if (n % 2 == 1) zebra else Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
                            ores.forEach { o -> Text(cell(o, n), Modifier.width(colW), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                style = numStyle, textAlign = TextAlign.Center, maxLines = 1) }
                        }
                    }
                }
            }
        } else {
            val nameW = 112.dp
            val colW = maxOf(52.dp, fit(14.sp), (maxWidth - nameW) / counts)
            Row {
                Column(Modifier.width(nameW)) {
                    Spacer(Modifier.height(rowH))
                    ores.forEachIndexed { i, o ->
                        Box(Modifier.height(rowH).fillMaxWidth().background(if (i % 2 == 0) zebra else Color.Transparent), contentAlignment = Alignment.CenterStart) {
                            Text(o.name, Modifier.padding(start = 4.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = rarityColor(o.rarity),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Column(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    Row(Modifier.height(rowH), verticalAlignment = Alignment.CenterVertically) {
                        (1..counts).forEach { n -> Text("$n×", Modifier.width(colW), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Nyx.Atmos, textAlign = TextAlign.Center) }
                    }
                    ores.forEachIndexed { i, o ->
                        Row(Modifier.height(rowH).background(if (i % 2 == 0) zebra else Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
                            (1..counts).forEach { n -> Text(cell(o, n), Modifier.width(colW), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                style = numStyle, textAlign = TextAlign.Center, maxLines = 1) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LocationsCard(state: AppState, ores: List<Ore>) {
    SectionCard("Где добывать") {
        SystemFilter(state)
        ores.forEach { o ->
            val locs = o.locations.filter { it.system in state.effectiveSystems }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GearGlyph(Gear.ROCK, rarityColor(o.rarity), o.id.hashCode()); Spacer(Modifier.width(6.dp))
                Text(o.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = rarityColor(o.rarity))
            }
            if (locs.isEmpty()) Small("  нет в выбранных системах")
            locs.forEach { Small("  ${it.system.title}: ${it.place}" + (it.share?.let { s -> " — $s" } ?: "")) }
        }
        Small("Доля — процент камней с этой рудой в локации (scminer.rocks, патч 5.0). Ни одна система не отмечена — показываются все.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemFilter(state: AppState) {
    FlowRow {
        StarSystem.entries.forEach { s ->
            val on = s in state.systems
            FilterChip(selected = on, onClick = { state.systems = if (on) state.systems - s else state.systems + s }, label = { Text(s.title, fontSize = 12.sp) },
                modifier = Modifier.padding(end = 4.dp))
        }
    }
}

@Composable
fun OrePickerDialog(state: AppState, ship: Ship, onClose: () -> Unit) {
    val hideKb = rememberHideKeyboard()
    var query by remember { mutableStateOf("") }
    val list = Catalog.ores.filter { if (ship.gemsOnly) it.method != MineMethod.SHIP else true }
        .filter { OreSearch.matches(it, query) }
        .sortedWith(compareByDescending<Ore> { it.rarity.rank }.thenBy { it.name })
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text("Готово") } },
        title = { Text("Руды и минералы") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Поиск") }, placeholder = { Text("Iron, Железо, Айрон", color = Nyx.Muted) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = hideKeyboardActions())
                Column(Modifier.heightIn(max = 420.dp).hideKeyboardOnScroll().verticalScroll(rememberScrollState())) {
                    list.forEach { o ->
                        val on = o.id in state.selectedOres
                        // Нажатие по всей строке (галочка, значок, название, подпись) переключает руду.
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                            .toggleable(value = on, role = Role.Checkbox) { hideKb(); state.selectedOres = if (on) state.selectedOres - o.id else state.selectedOres + o.id }) {
                            Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                            GearGlyph(Gear.ROCK, rarityColor(o.rarity), o.id.hashCode()); Spacer(Modifier.width(6.dp))
                            Column {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(o.name, color = rarityColor(o.rarity), fontSize = 14.sp)
                                    OreSearch.ruName(o)?.let { Text("  $it", color = Nyx.Muted, fontSize = 12.sp) }
                                }
                                Small("${o.rarity.title} · ${o.method.title}" +
                                    (o.priceText?.let { " · $it" } ?: ""))
                            }
                        }
                    }
                }
            }
        })
}

/** Ручная замена компонентов турели на совместимые. */
@Composable
fun TurretEditor(ship: Ship, plan: Mining.TurretPlan, onClose: () -> Unit, onSave: (TurretOverride) -> Unit, onReset: () -> Unit) {
    var laserId by remember { mutableStateOf(plan.setup.laserId) }
    val laser = Catalog.laser(laserId)
    var mods by remember { mutableStateOf(plan.setup.moduleIds) }
    var gadget by remember { mutableStateOf(plan.gadget?.id) }
    var crafted by remember { mutableStateOf(plan.setup.quality != null) }
    var quality by remember { mutableFloatStateOf((plan.setup.quality ?: 700).toFloat()) }
    var info by remember { mutableStateOf<Item?>(null) }
    val slots = List(laser.slots) { mods.getOrNull(it) }
    val setup = LaserSetup(laserId, slots.filterNotNull(), if (crafted) quality.roundToInt() else null)

    AlertDialog(onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = { onSave(TurretOverride(setup, gadget)) }) { Text("Сохранить") } },
        dismissButton = { Row { TextButton(onClick = onReset) { Text("Авто") }; TextButton(onClick = onClose) { Text("Отмена") } } },
        title = { Text(if (ship.turrets > 1) "Турель ${plan.index + 1}" else "Лазер", fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                EditorHead(Gear.LASER, "Лазер (S${ship.laserSize})")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Picker("", Catalog.lasersOfSize(ship.laserSize), laser, { it.name + " · " + priceLabel(it.source, it.id in ship.defaultLasers) }) {
                        laserId = it.id; mods = mods.take(it.slots); if (!it.source.craftable) crafted = false
                    }
                    TextButton(onClick = { info = Item.L(laser) }) { Text("ⓘ") }
                }
                if (laser.source.craftable) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(crafted, { crafted = it }); Small("Крафтовый, качество ${quality.roundToInt()} → мощность ×${"%.2f".format(Mining.qualityMult(quality.roundToInt()))}")
                    }
                    if (crafted) Slider(quality, { quality = it }, valueRange = 0f..1000f, steps = 19)
                }
                EditorHead(Gear.MODULE, "Модули (${laser.slots} слота)")
                if (laser.slots == 0) Small("У этого лазера нет слотов модулей.")
                slots.forEachIndexed { i, cur ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Picker("${i + 1}: ", listOf<Module?>(null) + Catalog.modules, cur?.let { Catalog.module(it) },
                            { it?.let { m -> m.name + (if (m.active) " ⚡" else "") + " · " + priceLabel(m.source, false) } ?: "— пусто —" }) { m ->
                            val l = slots.toMutableList(); l[i] = m?.id; mods = l.filterNotNull()
                        }
                        cur?.let { id -> TextButton(onClick = { info = Item.M(Catalog.module(id)) }) { Text("ⓘ") } }
                    }
                }
                EditorHead(Gear.GADGET, "Гаджет на камень")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Picker("", listOf<Gadget?>(null) + Catalog.gadgets, gadget?.let { Catalog.gadget(it) }, { it?.let { g -> g.name + " · " + priceLabel(g.source, false) } ?: "без гаджета" }) { gadget = it?.id }
                    gadget?.let { id -> TextButton(onClick = { info = Item.G(Catalog.gadget(id)) }) { Text("ⓘ") } }
                }
                Spacer(Modifier.height(6.dp))
                val g = gadget?.let { Catalog.gadget(it) }
                Small("Предел при 30% / 60%: ${Mining.fmt1(Mining.maxMassTons(listOf(setup), 0.3, g))} т / ${Mining.fmt1(Mining.maxMassTons(listOf(setup), 0.6, g))} т; " +
                    "окно ×${"%.2f".format(Mining.windowMult(setup, g))}, извлечение ${Mining.extraction(setup).roundToInt()}")
                Small("Стоимость: ${Mining.money(Mining.setupPrice(setup, ship.defaultLasers.getOrNull(plan.index)) + (g?.source?.price ?: 0))} aUEC")
            }
        })
    info?.let { ItemInfoDialog(it) { info = null } }
}

fun priceLabel(s: Source, stock: Boolean): String = when {
    stock -> "стоковый"
    s.price != null && s.reward != null -> "${Mining.money(s.price)} / награда Recco"
    s.price != null && s.craftable -> "${Mining.money(s.price)} / крафт"
    s.price != null -> Mining.money(s.price)
    s.craftable -> "только крафт"
    else -> "нет в продаже"
}

/** Подвал экрана «Подбор»: приоритетная задача подбора. */
@Composable
fun PriorityCard(state: AppState) {
    SectionCard("Приоритет подбора") {
        Priority.entries.forEach { pr ->
            Row(Modifier.fillMaxWidth().clickable { state.priority = pr }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = state.priority == pr, onClick = { state.priority = pr })
                Column {
                    Text(pr.title + if (pr == Priority.MASS) " (по умолчанию)" else "", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Small(pr.aim)
                }
            }
        }
        Small("Ручные замены в турелях не меняются — нажмите «Изменить» → «Авто», чтобы применить приоритет.", Nyx.Muted)
    }
}

@Composable
private fun EditorHead(gear: Gear, text: String) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        GearGlyph(gear); Spacer(Modifier.width(6.dp)); Text(text, color = gear.tint(), fontSize = 13.sp)
    }
}

/** Подвал «Подбора»: не гасить экран во время добычи. */
@Composable
fun ScreenCard(state: AppState) {
    SectionCard("Экран") {
        Row(Modifier.fillMaxWidth().toggleable(value = state.keepScreenOn, role = Role.Switch) { state.keepScreenOn = it },
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Не гасить экран", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Small("Пока приложение открыто, телефон не уходит в сон — удобно держать рядом во время добычи.")
            }
            Switch(checked = state.keepScreenOn, onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Nyx.Atmos, uncheckedThumbColor = Nyx.Muted,
                    uncheckedTrackColor = Nyx.Panel2, uncheckedBorderColor = Nyx.Line))
        }
    }
}
