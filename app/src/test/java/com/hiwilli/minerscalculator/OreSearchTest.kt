package com.hiwilli.minerscalculator

import org.junit.Assert.assertEquals
import org.junit.Test

class OreSearchTest {
    private fun find(q: String) = Catalog.ores.filter { OreSearch.matches(it, q) }.map { it.id }.toSet()

    @Test fun englishRussianAndTranscription() {
        listOf("Iron", "iron", "Железо", "железо", "Айрон").forEach { assertEquals(it, setOf("iron"), find(it)) }
        listOf("Quantainium", "Квантаниум", "Quantanium", "квантайниум", "Кванта").forEach { assertEquals(it, setOf("quantainium"), find(it)) }
        assertEquals(setOf("tungsten"), find("Вольфрам"))
        assertEquals(setOf("tungsten"), find("Тангстен"))
        assertEquals(setOf("ice"), find("лед"))
        assertEquals(setOf("hephaestanite"), find("Хефестанит"))
        assertEquals(setOf("bexalite"), find("Бексалит"))
    }

    @Test fun everyOreHasRussianName() {
        Catalog.ores.forEach { o -> assert(OreSearch.ruName(o) != null) { o.id } }
    }
}

class OreCodeTest {
    @Test fun roundTripAndTypos() {
        val ids = listOf("iron", "quantainium", "gold")
        val code = OreCode.encode(ids)
        assertEquals(11, code.length)
        assertEquals(ids.toSet(), OreCode.decode(code)!!.toSet())
        assertEquals(ids.toSet(), OreCode.decode(code.lowercase().replace("-", " "))!!.toSet())
        // любая ошибка в одном символе ловится контрольным символом
        val raw = code.replace("-", "")
        for (i in raw.indices) for (c in "0123456789ABCDEFGHJKMNPQRSTVWXYZ") if (c != raw[i])
            assertEquals("$i $c", null, OreCode.decode(raw.substring(0, i) + c + raw.substring(i + 1)))
        assertEquals(emptyList<String>(), OreCode.decode(OreCode.encode(emptyList())))
    }

    @Test fun everyOreHasCodePosition() {
        Catalog.ores.forEach { assert(it.id in OreCode.ORDER) { it.id } }
        assert(OreCode.ORDER.size <= 40)
    }
}
