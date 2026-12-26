package com.hiwilli.minerscalculator

/**
 * Короткий код набора руд для оверлея на ПК: 9 символов вида «3K7-M00-QF2».
 * Одинаковый в Android, веб-версии (iPhone) и оверлее Windows: набирается вручную на ПК.
 *
 * Битовая маска по списку ORDER (только дописывать в конец — иначе старые коды изменят смысл),
 * base32 Crockford (без I, L, O, U), последний символ — контрольный.
 */
object OreCode {
    val ORDER = listOf(
        "quantainium", "stileron", "savrilium", "riccite", "lindinium", "ouratite", "gold", "bexalite", "taranite", "borase",
        "beryl", "agricium", "tungsten", "laranite", "titanium", "torite", "aslarite", "ice", "hephaestanite", "quartz",
        "tin", "copper", "aluminum", "corundum", "iron", "silicon", "feynmaline", "beradom", "glacosite", "hadanite",
        "aphorite", "dolivine", "carinite", "janalite", "sadaryx", "jaclium", "saldynium",
    )
    private const val ABC = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val DATA = 8 // 8 × 5 = 40 бит, хватает на 40 руд

    // Нечётные веса взаимно просты с 32: любая ошибка в одном символе меняет контрольный.
    private fun check(v: List<Int>) = v.withIndex().sumOf { (i, x) -> (2 * i + 1) * x } % 32

    fun encode(oreIds: Collection<String>): String {
        var mask = 0L
        for (id in oreIds) ORDER.indexOf(id).takeIf { it >= 0 }?.let { mask = mask or (1L shl it) }
        val v = (DATA - 1 downTo 0).map { ((mask shr (5 * it)) and 31).toInt() }
        return (v + check(v)).joinToString("") { ABC[it].toString() }.chunked(3).joinToString("-")
    }

    /** null — код с ошибкой (опечатка или не тот формат). */
    fun decode(code: String): List<String>? {
        val s = code.uppercase().filter { it.isLetterOrDigit() }.replace('O', '0').replace('I', '1').replace('L', '1')
        if (s.length != DATA + 1) return null
        val v = s.map { ABC.indexOf(it) }
        if (v.any { it < 0 } || check(v.dropLast(1)) != v.last()) return null
        val mask = v.dropLast(1).fold(0L) { a, x -> (a shl 5) or x.toLong() }
        return ORDER.filterIndexed { i, _ -> mask and (1L shl i) != 0L }
    }
}
