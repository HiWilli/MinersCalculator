package com.hiwilli.minerscalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MiningTest {
    private fun t(s: LaserSetup, r: Double, g: String? = null) =
        Mining.maxMassTons(listOf(s), r, g?.let { Catalog.gadget(it) })

    @Test fun helix2MatchesMoleDocTable() {
        val s = LaserSetup("helix_2", listOf("rieger_c3", "rieger_c3", "stampede"))
        assertEquals(43.0, t(s, 0.20), 1.0)
        assertEquals(40.0, t(s, 0.30), 1.0)
        assertEquals(30.0, t(s, 0.60), 1.0)
        assertEquals(39.0, t(s, 0.30, "boremax"), 1.0)
        assertEquals(45.0, t(s, 0.30, "sabir"), 1.5)
        // без запаса на типичном Quantainium (64%) — 32 т
        assertEquals(32.0, Mining.maxMassTons(listOf(s), 0.64, null, safety = false), 1.0)
    }

    @Test fun hofstedeMatchesDoc() {
        val s = LaserSetup("hofstede_s2", listOf("rieger_c3", "focus_3"))
        assertEquals(19.0, t(s, 0.20), 1.0)
        assertEquals(14.0, t(s, 0.50), 1.0)
    }

    @Test fun crewAddsLasers() {
        val s = LaserSetup("helix_2", listOf("rieger_c3", "rieger_c3", "stampede"))
        val one = Mining.maxMassTons(listOf(s), 0.5, null)
        val three = Mining.maxMassTons(List(3) { s }, 0.5, null)
        assertEquals(one * 3, three, 0.01)
        val mole = Catalog.ship("mole")
        assertEquals(1, mole.activeLasers(1))
        assertEquals(3, mole.activeLasers(4))
    }

    @Test fun optimizerPicksDocRoles() {
        val mole = Catalog.ship("mole")
        val ores = listOf("quantainium", "laranite", "iron").map { Catalog.ore(it) }
        // По умолчанию (масса) — самая мощная сборка на всех турелях
        val plan = Mining.optimize(mole, ores, 1, allowCraft = false)
        println("MASS " + plan.map { it.setup.laserId + " " + it.setup.moduleIds })
        assertEquals("helix_2", plan[0].setup.laserId)
        assertTrue(plan[0].setup.moduleIds.count { it == "rieger_c3" } >= 1)
        // Комфорт — для средних руд Hofstede-S2 с широким окном, как в документе по MOLE
        val comfort = Mining.optimize(mole, ores, 1, allowCraft = false, priority = Priority.COMFORT)
        println("COMFORT " + comfort.map { it.setup.laserId + " " + it.setup.moduleIds })
        assertTrue(comfort.any { it.setup.laserId == "hofstede_s2" })
        val speed = Mining.optimize(mole, ores, 1, allowCraft = false, priority = Priority.SPEED)
        println("SPEED " + speed.map { it.setup.laserId + " " + it.setup.moduleIds })
        assertTrue(speed.isNotEmpty())
        // Соло MOLE: сборки на турелях не повторяются, свободные турели — альтернативы с пояснением
        assertEquals(3, plan.size)
        assertEquals(3, plan.map { it.setup }.toSet().size)
        assertTrue(plan.drop(1).any { it.note != null })
        val ironOnly = Mining.optimize(mole, listOf(Catalog.ore("iron")), 1, allowCraft = false)
        println("IRON SOLO " + ironOnly.map { it.setup.laserId + " " + it.setup.moduleIds + " " + it.variant + " " + it.note })
        assertEquals(3, ironOnly.map { it.setup }.toSet().size)
        val pros = Mining.optimize(Catalog.ship("prospector"), listOf(Catalog.ore("iron")), 1, false)
        println(pros.map { it.setup.laserId + " " + it.setup.moduleIds + " " + Mining.maxMassTons(listOf(it.setup), 0.0, null) })
        // Prospector на железе: самая мощная сборка (Helix I), а не Impact I с пределом ~12 т
        assertEquals("helix_1", pros[0].setup.laserId)
        assertTrue(Mining.maxMassTons(listOf(pros[0].setup), 0.0, null, withActive = false) >= 24.0)
        val prosCraft = Mining.optimize(Catalog.ship("prospector"), listOf(Catalog.ore("iron")), 1, true)
        println(prosCraft.map { it.setup.laserId + " " + it.setup.moduleIds })
        // с крафтом допустим Pitman: та же мощность 3900, при отрицательном сопротивлении его +25% не мешает
        assertTrue(prosCraft[0].setup.laserId in setOf("helix_1", "pitman"))
        assertTrue(Mining.maxMassTons(listOf(prosCraft[0].setup), 0.0, null, withActive = false) >= 24.0)
        val prosQ = Mining.optimize(Catalog.ship("prospector"), listOf(Catalog.ore("quantainium")), 1, false)
        println(prosQ.map { it.setup.laserId + " " + it.setup.moduleIds + " " + Mining.maxMassTons(listOf(it.setup), 0.64, null) })
        assertEquals("helix_1", prosQ[0].setup.laserId)
    }

    @Test fun reverseFindsMoleForHeavyRock() {
        val solo = Mining.reverse(60.0, 0.64, 600, 1, false)
        assertTrue(solo.none { it.ship.id == "prospector" && it.cheapest != null })
        val crew3 = Mining.reverse(60.0, 0.64, 600, 3, false)
        assertTrue(crew3.any { it.ship.id == "mole" && it.cheapest != null })
        crew3.forEach { println("${it.ship.name} ${it.party} best=${it.best?.limitTons} cheap=${it.cheapest?.setup} ${it.cheapest?.gadget?.name} ${it.cheapest?.price}") }
    }

    @Test fun signatureLookup() {
        val m = Mining.matchSignature(17080)
        assertTrue(m.any { it.names.contains("Iron") && it.count == 4 })
        val q = Mining.matchSignature(3170 * 2)
        assertTrue(q.any { it.names.contains("Quantainium") && it.count == 2 })
        val amb = Mining.matchSignature(12000)
        assertTrue(amb.size >= 2) // 4 × 3000 и 3 × 4000
        // размер скоплений: Quantainium бывает только по 1–2 камня, Taranite — до 4
        assertTrue(Mining.matchSignature(3170 * 3).none { "Quantainium" in it.names })
        assertEquals(listOf("Iron"), Mining.matchSignature(21350).flatMap { it.names })
        assertEquals(2, Catalog.ores.first { it.id == "quantainium" }.maxRocks)
        assertEquals(5, Catalog.ores.first { it.id == "tungsten" }.maxRocks) // нет своих данных — по редкости
    }

    @Test fun qualityMultiplier() {
        assertEquals(1.44, Mining.qualityMult(1000), 1e-9)
        assertEquals(0.64, Mining.qualityMult(0), 1e-9)
        assertEquals(1.0, Mining.qualityMult(500), 1e-9)
    }
}
