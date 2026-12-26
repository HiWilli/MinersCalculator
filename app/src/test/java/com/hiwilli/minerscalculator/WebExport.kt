package com.hiwilli.minerscalculator

import org.junit.Assume.assumeTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Выгрузка справочника и эталонных расчётов для веб-версии (PWA для iPhone).
 * Запускается только с переменной окружения MINERS_EXPORT_DIR:
 *   MINERS_EXPORT_DIR=/path/to/web/src/data ./gradlew testDebugUnitTest --tests '*WebExport*'
 * catalog.json — данные; vectors.json — результаты Mining.optimize/reverse, по ним веб-тесты сверяют перенос формул.
 */
class WebExport {
    private fun q(s: String) = buildString {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    private fun v(x: Any?): String = when (x) {
        null -> "null"
        is String -> q(x)
        is Boolean, is Int, is Long -> x.toString()
        is Double -> if (x == Math.floor(x) && Math.abs(x) < 1e15) x.toLong().toString() else x.toString()
        is Enum<*> -> q(x.name)
        is List<*> -> x.joinToString(",", "[", "]") { v(it) }
        is Map<*, *> -> x.entries.joinToString(",", "{", "}") { (k, value) -> q(k.toString()) + ":" + v(value) }
        is Recipe -> v(mapOf("materials" to x.materials, "note" to x.note))
        is Source -> v(mapOf("price" to x.price, "shops" to x.shops, "recipe" to x.recipe, "blueprint" to x.blueprint, "note" to x.note, "reward" to x.reward))
        is Location -> v(mapOf("system" to x.system, "place" to x.place, "share" to x.share))
        is OrePod -> v(mapOf("name" to x.name, "capacityTotal" to x.capacityTotal, "podsText" to x.podsText, "source" to x.source))
        is Laser -> v(mapOf("id" to x.id, "name" to x.name, "size" to x.size, "maker" to x.maker, "minPower" to x.minPower, "maxPower" to x.maxPower,
            "slots" to x.slots, "resist" to x.resist, "instab" to x.instab, "window" to x.window, "chargeRate" to x.chargeRate, "inert" to x.inert,
            "extract" to x.extract, "optRange" to x.optRange, "maxRange" to x.maxRange, "source" to x.source, "note" to x.note))
        is Module -> v(mapOf("id" to x.id, "name" to x.name, "active" to x.active, "power" to x.power, "extract" to x.extract, "resist" to x.resist,
            "instab" to x.instab, "window" to x.window, "chargeRate" to x.chargeRate, "inert" to x.inert, "overcharge" to x.overcharge,
            "shatter" to x.shatter, "uses" to x.uses, "duration" to x.duration, "source" to x.source))
        is Gadget -> v(mapOf("id" to x.id, "name" to x.name, "resist" to x.resist, "instab" to x.instab, "window" to x.window,
            "chargeRate" to x.chargeRate, "cluster" to x.cluster, "source" to x.source, "advice" to x.advice))
        is GemLaser -> v(mapOf("name" to x.name, "vehicle" to x.vehicle, "stats" to x.stats, "source" to x.source))
        is Ship -> v(mapOf("id" to x.id, "name" to x.name, "maker" to x.maker, "maxCrew" to x.maxCrew, "turrets" to x.turrets,
            "laserSize" to x.laserSize, "defaultLasers" to x.defaultLasers, "swappable" to x.swappable, "gemsOnly" to x.gemsOnly,
            "stockPod" to x.stockPod, "craftedPod" to x.craftedPod, "source" to x.source, "notes" to x.notes))
        is Ore -> v(mapOf("id" to x.id, "name" to x.name, "rarity" to x.rarity, "method" to x.method, "deposit" to x.deposit,
            "oreResist" to x.oreResist, "oreInstab" to x.oreInstab, "rockResist" to x.rockResist, "rockInstab" to x.rockInstab,
            "rockEstimated" to x.rockEstimated, "price" to x.price, "recipes" to x.recipes, "signature" to x.signature,
            "signatureNote" to x.signatureNote, "cluster" to x.cluster, "maxRocks" to x.maxRocks, "locations" to x.locations, "unitPrice" to x.unitPrice))
        is Pair<*, *> -> v(listOf(x.first, x.second))
        else -> error("Нет сериализации для ${x::class}")
    }

    private fun plan(p: Mining.TurretPlan) = mapOf("index" to p.index, "laser" to p.setup.laserId, "mods" to p.setup.moduleIds,
        "gadget" to p.gadget?.id, "active" to p.active, "variant" to p.variant, "note" to p.note, "profile" to p.goal?.profile)

    private fun opt(o: Mining.Option?) = o?.let {
        mapOf("laser" to it.setup.laserId, "mods" to it.setup.moduleIds, "gadget" to it.gadget?.id, "limit" to it.limitTons, "price" to it.price)
    }

    private fun cs(x: String) = q(x) // строковые литералы C# экранируются так же, как JSON

    /** Данные для оверлея Windows (C#): руды с сигнатурами, варианты написания, сальваж и порядок кода. */
    private fun overlayData(): String = buildString {
        appendLine("// Сгенерировано тестом WebExport из Android-версии. Не править вручную.")
        appendLine("namespace SCMinersOverlay")
        appendLine("{")
        appendLine("    static partial class OreData")
        appendLine("    {")
        appendLine("        public static readonly Ore[] Ores =")
        appendLine("        {")
        for (o in Catalog.ores) {
            val names = OreSearch.aliasesOf(o.id).joinToString(", ") { cs(it) }
            appendLine("            new Ore(${cs(o.id)}, ${cs(o.name)}, ${o.signature ?: 0}, ${cs(o.rarity.name)}, ${cs(o.signatureNote ?: "")}, ${o.maxRocks}, new[] { $names }),")
        }
        appendLine("        };")
        appendLine("        public static readonly Salvage[] Other =")
        appendLine("        {")
        for ((n, b) in Catalog.otherSignatures) appendLine("            new Salvage(${cs(n)}, $b),")
        appendLine("        };")
        appendLine("        public static readonly string[] CodeOrder = { ${OreCode.ORDER.joinToString(", ") { cs(it) }} };")
        appendLine("    }")
        appendLine("}")
    }

    /** Справочник оверлея Windows не должен отставать от Android: после правки данных — перегенерировать (MINERS_OVERLAY_DIR). */
    @Test fun overlayDataUpToDate() {
        val f = File("../windows-overlay/SCMinersOverlay/OreData.g.cs")
        assumeTrue("нет каталога оверлея", f.exists())
        assertEquals("OreData.g.cs устарел — запустите WebExport с MINERS_OVERLAY_DIR", overlayData(), f.readText())
    }

    @Test fun export() {
        val dir = System.getenv("MINERS_EXPORT_DIR")
        assumeTrue("MINERS_EXPORT_DIR не задан", dir != null)
        val out = File(dir!!).apply { mkdirs() }
        val catalog = mapOf(
            "lasers" to Catalog.lasers, "gemLasers" to Catalog.gemLasers, "modules" to Catalog.modules, "gadgets" to Catalog.gadgets,
            "ships" to Catalog.ships, "ores" to Catalog.ores, "otherSignatures" to Catalog.otherSignatures, "oreCodeOrder" to OreCode.ORDER,
        )
        File(out, "catalog.json").writeText(v(catalog) + "\n")

        val oreSets = listOf(listOf("iron"), listOf("quantainium"), listOf("gold", "laranite"), listOf("iron", "quantainium", "taranite", "copper"),
            listOf("savrilium", "stileron", "riccite"), listOf("aluminum", "tin", "quartz", "agricium", "bexalite"), emptyList())
        val opts = ArrayList<Map<String, Any?>>()
        for (ship in Catalog.ships.filter { !it.gemsOnly }) for (ores in oreSets) for (crew in 1..ship.maxCrew)
            for (craft in listOf(false, true)) for (pr in Priority.entries) {
                val plans = Mining.optimize(ship, ores.map { Catalog.ore(it) }, crew, craft, pr)
                opts += mapOf("ship" to ship.id, "ores" to ores, "crew" to crew, "craft" to craft, "priority" to pr, "plans" to plans.map { plan(it) })
            }
        val revs = ArrayList<Map<String, Any?>>()
        for ((mass, resist, instab) in listOf(Triple(25.0, 0.4, null), Triple(8.0, 0.7, 600), Triple(60.0, 0.2, 150), Triple(3.0, 0.1, 900)))
            for (crew in 1..4) for (craft in listOf(false, true)) {
                val r = Mining.reverse(mass, resist, instab, crew, craft, true)
                revs += mapOf("mass" to mass, "resist" to resist, "instab" to instab, "crew" to crew, "craft" to craft,
                    "results" to r.map { mapOf("ship" to it.ship.id, "party" to it.party, "best" to opt(it.best), "cheapest" to opt(it.cheapest), "reason" to it.reason) })
            }
        val sigs = listOf(3000, 17080, 6340, 9510, 12000, 2400, 9555, 4180, 123, 21350, 63000).associate { it.toString() to Mining.matchSignature(it).map { m -> mapOf("names" to m.names, "base" to m.base, "count" to m.count) } }
        val codes = listOf(emptyList(), listOf("iron"), listOf("iron", "quantainium", "gold"), OreCode.ORDER, listOf("saldynium", "quantainium"))
            .map { mapOf("ores" to it, "code" to OreCode.encode(it)) }
        System.getenv("MINERS_OVERLAY_DIR")?.let { File(it, "OreData.g.cs").writeText(overlayData()) }
        File(out, "vectors.json").writeText(v(mapOf("optimize" to opts, "reverse" to revs, "signatures" to sigs, "codes" to codes)) + "\n")
    }
}
