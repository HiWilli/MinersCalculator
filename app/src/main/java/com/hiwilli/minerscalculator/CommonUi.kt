package com.hiwilli.minerscalculator

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Accent = Nyx.Atmos
val Good = Nyx.Mint
val Warn = Nyx.Peach
val Bad = Nyx.Rose

fun rarityColor(r: Rarity) = when (r) {
    Rarity.COMMON -> Color(0xFFB7C3D4)
    Rarity.UNCOMMON -> Color(0xFF7FD9A8)
    Rarity.RARE -> Color(0xFF6FB6FF)
    Rarity.EPIC -> Nyx.Lavender
    Rarity.LEGENDARY -> Color(0xFFF5C27A)
    Rarity.GEM -> Color(0xFF7FE3E8)
}

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxWidth().padding(vertical = 5.dp).background(Nyx.Panel.copy(alpha = 0.92f)).hudFrame()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (leading != null) leading() else Box(Modifier.size(width = 3.dp, height = 14.dp).background(Nyx.Atmos))
                Spacer(Modifier.width(8.dp))
                Text(title.uppercase(), fontWeight = FontWeight.SemiBold, color = Nyx.AtmosGlow, fontSize = 13.sp, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f))
                trailing?.invoke()
            }
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

@Composable
fun Tag(text: String, color: Color = MaterialTheme.colorScheme.secondaryContainer, onClick: (() -> Unit)? = null) {
    Box(
        Modifier.padding(end = 4.dp, bottom = 4.dp).background(color, RoundedCornerShape(3.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) { Text(text, fontSize = 12.sp, color = Color.White) }
}

@Composable
fun Small(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    // Названия гаджетов, модулей и лазеров в тексте нажимаются — открывается карточка «где купить / крафт», как в справочнике.
    var info by remember { mutableStateOf<Item?>(null) }
    val ann = remember(text) {
        buildAnnotatedString {
            var last = 0
            for (m in itemRegex.findAll(text)) {
                val item = itemByName.getValue(m.value)
                append(text.substring(last, m.range.first))
                withLink(LinkAnnotation.Clickable(m.value, TextLinkStyles(SpanStyle(color = item.gear()?.tint() ?: Nyx.Atmos, textDecoration = TextDecoration.Underline))) { info = item }) {
                    append(m.value)
                }
                last = m.range.last + 1
            }
            append(text.substring(last))
        }
    }
    Text(ann, fontSize = 12.sp, color = color, lineHeight = 15.sp)
    info?.let { ItemInfoDialog(it) { info = null } }
}

private val itemByName: Map<String, Item> by lazy {
    (Catalog.gadgets.map { it.name to Item.G(it) } + Catalog.modules.map { it.name to Item.M(it) } +
        (Catalog.lasersOfSize(1) + Catalog.lasersOfSize(2)).map { it.name to Item.L(it) }).toMap()
}
// Самые длинные названия первыми (Helix II раньше Helix I); границы — не буква и не цифра.
private val itemRegex: Regex by lazy {
    Regex("(?<![\\p{L}\\d])(" + itemByName.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\d])")
}

/** Простой выпадающий список. */
@Composable
fun <T> Picker(label: String, items: List<T>, selected: T, title: (T) -> String, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Text("$label${title(selected)} ▾", fontSize = 13.sp, maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item ->
                DropdownMenuItem(text = { Text(title(item), fontSize = 14.sp) }, onClick = { open = false; onPick(item) })
            }
        }
    }
}

/** Карточка предмета: характеристики, где купить, крафт и чертёж. */
sealed class Item {
    data class L(val laser: Laser) : Item()
    data class M(val module: Module) : Item()
    data class G(val gadget: Gadget) : Item()
    data class S(val ship: Ship) : Item()
    data class P(val pod: OrePod) : Item()
    data class GL(val laser: GemLaser) : Item()
}

@Composable
fun ItemInfoDialog(item: Item, onClose: () -> Unit) {
    val (title, stats, source) = when (item) {
        is Item.L -> Triple(item.laser.name + " (S${item.laser.size}, ${item.laser.maker})", laserStats(item.laser), item.laser.source)
        is Item.M -> Triple(item.module.name + if (item.module.active) " (активный)" else " (пассивный)", moduleStats(item.module), item.module.source)
        is Item.G -> Triple(item.gadget.name + " (гаджет на камень)", gadgetStats(item.gadget), item.gadget.source)
        is Item.S -> Triple(item.ship.name, shipStats(item.ship), item.ship.source)
        is Item.P -> Triple(item.pod.name, listOf("Ёмкость: ${item.pod.capacityTotal} SCU (${item.pod.podsText})"), item.pod.source)
        is Item.GL -> Triple(item.laser.name + " (S0)", listOf("Техника: ${item.laser.vehicle}") + item.laser.stats, item.laser.source)
    }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
        title = {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                item.gear()?.let { GearGlyph(it); Spacer(Modifier.width(8.dp)) }
                Text(title, fontSize = 18.sp)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                stats.forEach { Small(it, MaterialTheme.colorScheme.onSurface) }
                Spacer(Modifier.height(8.dp))
                SourceBlock(source)
            }
        })
}

@Composable
fun SourceBlock(source: Source) {
    Text("Доступность: ${source.availability}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
    source.note?.let { Small(it) }
    source.reward?.let {
        Spacer(Modifier.height(4.dp))
        Text("Награда за миссию:", fontSize = 13.sp, color = Accent)
        Small(it)
    }
    if (source.shops.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Где купить (aUEC):", fontSize = 13.sp, color = Accent)
        source.shops.forEach { Small("• $it") }
    }
    source.recipe?.let { r ->
        Spacer(Modifier.height(4.dp))
        Text("Крафт — материалы:", fontSize = 13.sp, color = Accent)
        r.materials.forEach { Small("• $it") }
        r.note?.let { Small(it) }
    }
    source.blueprint?.let {
        Spacer(Modifier.height(4.dp))
        Text("Чертёж:", fontSize = 13.sp, color = Accent)
        Small(it)
    }
}

fun laserStats(l: Laser): List<String> = buildList {
    add("Мощность ${l.minPower.toInt()}–${l.maxPower.toInt()}, слотов модулей: ${l.slots}")
    add("Сопротивление ${Mining.pct(l.resist)}, нестабильность ${Mining.pct(l.instab)}, окно ${Mining.pct(l.window)}")
    add("Скорость заряда ${Mining.pct(l.chargeRate)}, инертные ${Mining.pct(l.inert)}, извлечение ${l.extract.toInt()}")
    add("Дальность: оптимальная ${l.optRange} м, максимальная ${l.maxRange} м")
    l.note?.let { add(it) }
}

fun moduleStats(m: Module): List<String> = buildList {
    val parts = listOfNotNull(
        m.power.takeIf { it != 0.0 }?.let { "мощность ${Mining.pct(it)}" },
        m.resist.takeIf { it != 0.0 }?.let { "сопротивление ${Mining.pct(it)}" },
        m.instab.takeIf { it != 0.0 }?.let { "нестабильность ${Mining.pct(it)}" },
        m.window.takeIf { it != 0.0 }?.let { "окно ${Mining.pct(it)}" },
        m.extract.takeIf { it != 0.0 }?.let { "извлечение ${Mining.pct(it)}" },
        m.chargeRate.takeIf { it != 0.0 }?.let { "скорость заряда ${Mining.pct(it)}" },
        m.inert.takeIf { it != 0.0 }?.let { "инертные ${Mining.pct(it)}" },
        m.overcharge.takeIf { it != 0.0 }?.let { "перезаряд ${Mining.pct(it)}" },
        m.shatter.takeIf { it != 0.0 }?.let { "урон при раскалывании ${Mining.pct(it)}" },
    )
    add(parts.joinToString(", ").replaceFirstChar { it.uppercase() })
    if (m.active) add("Заряды: ${m.uses} × ${m.duration} с")
}

fun gadgetStats(g: Gadget): List<String> = buildList {
    val parts = listOfNotNull(
        g.resist.takeIf { it != 0.0 }?.let { "сопротивление ${Mining.pct(it)}" },
        g.instab.takeIf { it != 0.0 }?.let { "нестабильность ${Mining.pct(it)}" },
        g.window.takeIf { it != 0.0 }?.let { "окно ${Mining.pct(it)}" },
        g.chargeRate.takeIf { it != 0.0 }?.let { "скорость заряда ${Mining.pct(it)}" },
        g.cluster.takeIf { it != 0.0 }?.let { "группировка руды ${Mining.pct(it)}" },
    )
    add(parts.joinToString(", ").replaceFirstChar { it.uppercase() })
    add(g.advice)
    add("Один гаджет на камень: второй приводит к взрыву.")
}

fun shipStats(s: Ship): List<String> = buildList {
    add("Экипаж до ${s.maxCrew}; лазеров: ${s.turrets}" + if (s.laserSize > 0) " × S${s.laserSize}" else " (S0/ROC)")
    if (s.defaultLasers.isNotEmpty()) add("Стоковые лазеры: " + s.defaultLasers.joinToString { Catalog.laser(it).name })
    add("Трюм руды: ${s.stockPod.capacityTotal} SCU (${s.stockPod.podsText})")
    s.craftedPod?.let { add("Крафтовые поды: ${it.name}, ${it.capacityTotal} SCU (${it.podsText})") }
    addAll(s.notes)
}
