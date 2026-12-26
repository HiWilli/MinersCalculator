package com.hiwilli.minerscalculator

/**
 * Поиск руды по английскому названию (Iron), русскому (Железо) и транскрипции (Айрон).
 * Опечатки и разные написания (Quantanium, Квантаниум) ловятся сравнением «скелета» из согласных.
 */
object OreSearch {
    /** Первое значение — русское название, которое показывается в списке; дальше варианты транскрипции. */
    private val aliases: Map<String, List<String>> = mapOf(
        "quantainium" to listOf("Квантаниум", "Квантайниум", "Квонтейниум", "Кванта"),
        "stileron" to listOf("Стилерон", "Стайлерон"),
        "savrilium" to listOf("Саврилиум", "Саврилий"),
        "riccite" to listOf("Риккит", "Рикцит", "Риксайт", "Рикит"),
        "lindinium" to listOf("Линдиниум", "Линдиний"),
        "ouratite" to listOf("Уратит", "Оуратит", "Ауратит"),
        "gold" to listOf("Золото", "Голд"),
        "bexalite" to listOf("Бексалит", "Бексалайт"),
        "taranite" to listOf("Таранит", "Таранайт"),
        "borase" to listOf("Бораз", "Бораза", "Борас", "Борейз"),
        "beryl" to listOf("Берилл", "Берил", "Бэрил"),
        "agricium" to listOf("Агрициум", "Агрикиум", "Агрисиум", "Агрикум"),
        "tungsten" to listOf("Вольфрам", "Тангстен", "Тунгстен"),
        "laranite" to listOf("Ларанит", "Ларанайт"),
        "titanium" to listOf("Титан", "Титаниум", "Тайтаниум"),
        "torite" to listOf("Торит", "Торайт"),
        "aslarite" to listOf("Асларит", "Асларайт"),
        "ice" to listOf("Лёд", "Айс", "Вода"),
        "hephaestanite" to listOf("Гефестанит", "Хефестанит", "Хефестанайт", "Гефестит"),
        "quartz" to listOf("Кварц", "Кворц"),
        "tin" to listOf("Олово", "Тин"),
        "copper" to listOf("Медь", "Коппер", "Копер"),
        "aluminum" to listOf("Алюминий", "Алюминиум", "Элюминум", "Алюминум"),
        "corundum" to listOf("Корунд", "Корундум"),
        "iron" to listOf("Железо", "Айрон", "Айрн"),
        "silicon" to listOf("Кремний", "Силикон"),
        "feynmaline" to listOf("Фейнмалин", "Фейнмалайн", "Файнмалин"),
        "beradom" to listOf("Берадом"),
        "glacosite" to listOf("Глакосит", "Глейкосайт", "Глакозит"),
        "hadanite" to listOf("Хаданит", "Хаданайт", "Гаданит"),
        "aphorite" to listOf("Афорит", "Афорайт"),
        "dolivine" to listOf("Доливин", "Доливайн"),
        "carinite" to listOf("Каринит", "Каринайт"),
        "janalite" to listOf("Джаналит", "Жаналит", "Джаналайт"),
        "sadaryx" to listOf("Садарикс", "Садэрикс", "Садарис"),
        "jaclium" to listOf("Жаклиум", "Джаклиум", "Яклиум"),
        "saldynium" to listOf("Салдиниум", "Салдайниум", "Сальдиниум"),
    )

    /** Все варианты написания руды (для оверлея на ПК). */
    fun aliasesOf(id: String): List<String> = aliases[id].orEmpty()

    /** Русское название для подписи в списке. */
    fun ruName(o: Ore): String? = aliases[o.id]?.firstOrNull()

    fun matches(o: Ore, query: String): Boolean {
        val q = norm(query)
        if (q.isEmpty()) return true
        val names = listOf(o.name, o.id) + aliases[o.id].orEmpty()
        if (names.any { norm(it).contains(q) }) return true
        // Опечатки и иное написание: сравниваем согласные после перевода в латиницу.
        val sq = skeleton(q)
        return q.length >= 4 && sq.length >= 3 && names.any { skeleton(norm(it)).startsWith(sq) }
    }

    private fun norm(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

    private val cyr = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i",
        'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
        'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "i", 'ь' to "", 'э' to "e",
        'ю' to "yu", 'я' to "ya",
    )

    internal fun skeleton(s: String): String {
        val lat = s.map { cyr[it] ?: it.toString() }.joinToString("")
            .replace("qu", "kv").replace("q", "k").replace("ph", "f").replace("x", "ks")
            .replace("c", "k").replace("w", "v").replace("j", "dzh").replace("y", "i")
        val cons = lat.filter { it !in "aeiou" }
        return cons.filterIndexed { i, ch -> i == 0 || ch != cons[i - 1] }
    }
}
