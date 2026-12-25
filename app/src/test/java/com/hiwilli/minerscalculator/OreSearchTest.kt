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
