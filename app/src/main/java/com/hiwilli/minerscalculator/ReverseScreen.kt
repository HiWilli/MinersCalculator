package com.hiwilli.minerscalculator

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun num(s: String): Double? = s.replace(',', '.').trim().toDoubleOrNull()

/** Обратный режим: найден камень — какой корабль и сборка его расколют. */
@Composable
fun ReverseScreen(state: AppState) {
    var info by remember { mutableStateOf<Item?>(null) }
    val mass = num(state.revMass)
    val resist = num(state.revResist)?.div(100)
    val instab = num(state.revInstab)?.roundToInt()
    val results by produceState<List<Mining.ReverseResult>?>(null, mass, resist, instab, state.crew, state.allowCraft, state.safety) {
        value = null
        value = if (mass == null || resist == null || mass <= 0) emptyList()
        else withContext(Dispatchers.Default) { Mining.reverse(mass, resist, instab, state.crew, state.allowCraft, state.safety) }
    }
    val hideKb = rememberHideKeyboard()
    LazyColumn(Modifier.fillMaxSize().hideKeyboardOnScroll().padding(horizontal = 8.dp)) {
        item {
            SectionCard("Параметры камня со скана") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumField("Масса, т", state.revMass, Modifier.weight(1f)) { state.revMass = it }
                    Spacer(Modifier.width(6.dp))
                    NumField("Сопротивление, %", state.revResist, Modifier.weight(1f)) { state.revResist = it }
                    Spacer(Modifier.width(6.dp))
                    NumField("Нестабильность", state.revInstab, Modifier.weight(1f), last = true) { state.revInstab = it }
                }
                val shipOres = Catalog.ores.filter { it.method == MineMethod.SHIP }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Picker("Руда: ", listOf<Ore?>(null) + shipOres, shipOres.firstOrNull { it.id == state.revOre }, { it?.name ?: "не важно" }) { o ->
                        hideKb()
                        state.revOre = o?.id ?: ""
                        if (o != null) { state.revResist = (o.rockResist * 100).roundToInt().toString(); state.revInstab = o.rockInstab.toString() }
                    }
                    Spacer(Modifier.width(6.dp))
                    Small("выбор руды подставит значения по умолчанию")
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { CrewSelector(state) }
                Small("Для MOLE по камню работают ${Catalog.ship("mole").activeLasers(state.crew)} лазера; " +
                    "для Prospector, Golem и Hyūn при экипаже больше 1 считается группа кораблей.")
            }
        }
        item { CurrentConfigCheck(state, mass, resist, instab) }
        val r = results
        if (r == null) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        else items(r) { res -> ReverseCard(res, mass ?: 0.0) { info = it } }
        item { Spacer(Modifier.height(24.dp)) }
    }
    info?.let { ItemInfoDialog(it) { info = null } }
}

@Composable
fun NumField(label: String, value: String, modifier: Modifier = Modifier, last: Boolean = false, onChange: (String) -> Unit) {
    // «Далее» переводит к следующему полю, на последнем «Готово» убирает клавиатуру.
    OutlinedTextField(value, onChange, modifier, label = { Text(label, fontSize = 11.sp) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = if (last) ImeAction.Done else ImeAction.Next),
        keyboardActions = hideKeyboardActions(), textStyle = LocalTextStyle.current.copy(fontSize = 15.sp))
}

@Composable
fun CurrentConfigCheck(state: AppState, mass: Double?, resist: Double?, instab: Int?) {
    val ship = state.ship
    if (ship.gemsOnly || mass == null || resist == null) return
    val plans = remember(state.shipId, state.selectedOres, state.crew, state.allowCraft, state.overrides.toMap()) { state.plans() }
    val k = ship.activeLasers(state.crew)
    SectionCard("Текущая конфигурация: ${ship.name}") {
        val gadgets = listOf<Gadget?>(null) + listOf("boremax", "sabir", "optimax").map { Catalog.gadget(it) }
        val groups = if (k > 1) listOf("Активные турели ($k)" to plans.filter { it.active }.map { it.setup })
        else plans.map { (if (ship.turrets > 1) "Турель ${it.index + 1} (${it.setup.laser.name})" else it.setup.laser.name) to listOf(it.setup) }
        groups.forEach { (name, setups) ->
            val idx = gadgets.indexOfFirst { Mining.maxMassTons(setups, resist, it, safety = state.safety) >= mass }
            val g = gadgets.getOrNull(idx)
            val lim0 = Mining.maxMassTons(setups, resist, null, safety = state.safety)
            val instEff = instab?.let { i -> i * Mining.instabMult(setups.first(), g) }
            val text = when {
                idx < 0 -> "✗ не расколет (предел ${Mining.fmt1(lim0)} т, с Sabir ${Mining.fmt1(Mining.maxMassTons(setups, resist, Catalog.gadget("sabir"), safety = state.safety))} т)"
                g == null -> "✓ расколет без гаджета (предел ${Mining.fmt1(lim0)} т)"
                else -> "✓ расколет с гаджетом ${g.name} (предел ${Mining.fmt1(Mining.maxMassTons(setups, resist, g, safety = state.safety))} т)"
            } + (if (instEff != null && instEff > 700) " ⚠ высокая нестабильность ≈ ${instEff.roundToInt()}" else "")
            Small("$name: $text", if (idx < 0) Bad else MaterialTheme.colorScheme.onSurface)
        }
        val minM = plans.filter { it.active }.minOfOrNull { Mining.minMassTons(it.setup) } ?: 0.0
        if (mass < minM) Small("⚠ Камень легче ≈ ${Mining.fmt1(minM)} т: риск перегрева даже на минимальной мощности.", Warn)
    }
}

@Composable
fun ReverseCard(r: Mining.ReverseResult, mass: Double, onInfo: (Item) -> Unit) {
    val ok = r.cheapest != null
    SectionCard("${if (ok) "✓" else "✗"} ${r.ship.name} — ${r.party}") {
        r.reason?.let { Small(it, Bad) }
        r.cheapest?.let { o ->
            Text("Самая дешёвая подходящая сборка", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Good)
            OptionLine(o, onInfo)
        }
        r.best?.let { o ->
            Text("Максимальный предел", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
            OptionLine(o, onInfo)
            if (mass > 0) Small("Запас по массе: ${((o.limitTons / mass - 1) * 100).roundToInt()}%")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionLine(o: Mining.Option, onInfo: (Item) -> Unit) {
    FlowRow {
        GearChip((if (o.lasers > 1) "${o.lasers} × " else "") + o.setup.laser.name, Gear.LASER) { onInfo(Item.L(o.setup.laser)) }
        o.setup.modules.forEach { m -> GearChip(m.name + if (m.active) " ⚡" else "", m.gear()) { onInfo(Item.M(m)) } }
        o.gadget?.let { g -> GearChip(g.name, Gear.GADGET) { onInfo(Item.G(g)) } }
    }
    Small("Предел ${Mining.fmt1(o.limitTons)} т · стоимость ${Mining.money(o.price)} aUEC" +
        (o.instabEff?.let { " · нестабильность ≈ ${it.roundToInt()}" } ?: "") + " · мин. масса ≈ ${Mining.fmt1(o.minMassTons)} т")
}
