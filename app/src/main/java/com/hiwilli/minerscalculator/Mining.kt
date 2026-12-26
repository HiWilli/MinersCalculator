package com.hiwilli.minerscalculator

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Лазер с модулями в одной турели. quality = null — покупной лазер, иначе качество крафта 0..1000. */
data class LaserSetup(val laserId: String, val moduleIds: List<String>, val quality: Int? = null) {
    val laser get() = Catalog.laser(laserId)
    val modules get() = moduleIds.map { Catalog.module(it) }
}

/** Профиль руды: что важнее — мощность, контроль окна или скорость извлечения. */
enum class Profile(val title: String, val role: String, val aim: String) {
    HARD("Твёрдые / легендарные", "взломщик", "максимум мощности на твёрдых камнях"),
    MEDIUM("Средние, капризные", "точный", "широкое зелёное окно при достаточной мощности"),
    SOFT("Мягкие массовые", "производительный", "максимальная масса камня, затем скорость извлечения"),
}

/** Приоритетная задача подбора (настройка внизу экрана «Подбор»). */
enum class Priority(val title: String, val aim: String) {
    MASS("Максимум массивных камней", "самые тяжёлые камни выбранных руд при приемлемой сложности раскола"),
    SPEED("Максимальная скорость", "быстрое извлечение и заряд; тяжёлые камни — по возможности"),
    COMFORT("Комфорт раскола", "широкое зелёное окно и низкая нестабильность; масса — по возможности"),
}

data class Goal(val profile: Profile, val resist: Double, val instab: Int, val ores: List<Ore>)

object Mining {
    // m_max = P · (a − b·R·M), кг. Коэффициенты по калькулятору GrimHEX (CIG формулу не публиковала).
    const val A_ACTIVE = 5.41
    const val B_ACTIVE = 5.21
    const val A_PASSIVE = 5.18
    const val B_PASSIVE = 4.98
    /** Отношение минимальной массы камня к минимальной мощности (оценка: Impact II ≈ 7 т). */
    const val MIN_MASS_PER_POWER = 5.7
    const val SAFETY = 0.9

    fun qualityMult(q: Int?): Double = when {
        q == null -> 1.0
        q >= 500 -> 1.0 + 0.44 * (q - 500) / 500.0
        else -> 1.0 - 0.36 * (500 - q) / 500.0
    }

    fun powerMult(s: LaserSetup, withActive: Boolean = true): Double =
        s.modules.filter { withActive || !it.active }.fold(1.0) { acc, m -> acc * (1 + m.power) } * qualityMult(s.quality)

    fun power(s: LaserSetup, withActive: Boolean = true) = s.laser.maxPower * powerMult(s, withActive)
    fun minPower(s: LaserSetup) = s.laser.minPower * powerMult(s, false)

    fun resistMult(s: LaserSetup, g: Gadget?, withActive: Boolean = true): Double =
        (1 + s.laser.resist) * s.modules.filter { withActive || !it.active }.fold(1.0) { a, m -> a * (1 + m.resist) } * (1 + (g?.resist ?: 0.0))

    fun windowMult(s: LaserSetup, g: Gadget?): Double =
        (1 + s.laser.window) * s.modules.fold(1.0) { a, m -> a * (1 + m.window) } * (1 + (g?.window ?: 0.0))

    fun instabMult(s: LaserSetup, g: Gadget?): Double =
        (1 + s.laser.instab) * s.modules.fold(1.0) { a, m -> a * (1 + m.instab) } * (1 + (g?.instab ?: 0.0))

    fun extraction(s: LaserSetup): Double = s.laser.extract * s.modules.fold(1.0) { a, m -> a * (1 + m.extract) }

    fun hasActive(s: LaserSetup) = s.modules.any { it.active }

    /** Сколько руды можно расколоть одним лазером, кг (без запаса). */
    fun maxMassSingle(s: LaserSetup, rockResist: Double, g: Gadget?, withActive: Boolean = true): Double {
        val active = withActive && hasActive(s)
        val a = if (active) A_ACTIVE else A_PASSIVE
        val b = if (active) B_ACTIVE else B_PASSIVE
        val r = max(0.0, rockResist) // при нулевом и отрицательном сопротивлении предел не растёт
        return max(0.0, power(s, withActive) * (a - b * r * resistMult(s, g, withActive)))
    }

    /** Предел для нескольких лазеров по одному камню (мощности складываются), т, с запасом. */
    fun maxMassTons(setups: List<LaserSetup>, rockResist: Double, g: Gadget?, withActive: Boolean = true, safety: Boolean = true): Double =
        setups.sumOf { maxMassSingle(it, rockResist, g, withActive) } / 1000.0 * (if (safety) SAFETY else 1.0)

    fun minMassTons(s: LaserSetup) = minPower(s) * MIN_MASS_PER_POWER / 1000.0

    // ---------------- Профили руд ----------------
    fun profileOf(o: Ore): Profile = when {
        o.rockResist >= 0.5 || o.rarity == Rarity.LEGENDARY -> Profile.HARD
        o.rockResist >= 0.15 && o.rockInstab >= 200 -> Profile.MEDIUM
        else -> Profile.SOFT
    }

    fun goalsFor(ores: List<Ore>): List<Goal> {
        val ship = ores.filter { it.method == MineMethod.SHIP }
        return Profile.entries.mapNotNull { p ->
            val g = ship.filter { profileOf(it) == p }
            if (g.isEmpty()) null else Goal(p, g.maxOf { it.rockResist }, g.maxOf { it.rockInstab }, g)
        }
    }

    /** Цель для одного лазера на все выбранные руды: профиль самой твёрдой группы, сопротивление — максимальное. */
    fun mergedGoal(ores: List<Ore>): Goal? {
        val goals = goalsFor(ores)
        if (goals.isEmpty()) return null
        return goals.first().copy(resist = goals.maxOf { it.resist }, instab = goals.maxOf { it.instab }, ores = goals.flatMap { it.ores })
    }

    // ---------------- Перебор модулей ----------------
    private fun moduleCandidates(allowCraft: Boolean) = Catalog.modules.filter { allowCraft || it.source.buyable }

    /** Все наборы модулей (с повторами) до заданного числа слотов, не больше одного активного. */
    fun moduleCombos(slots: Int, allowCraft: Boolean, maxActive: Int = 1): List<List<String>> {
        val c = moduleCandidates(allowCraft)
        val out = ArrayList<List<String>>()
        fun rec(start: Int, cur: List<Module>) {
            out += cur.map { it.id }
            if (cur.size == slots) return
            for (i in start until c.size) {
                val m = c[i]
                if (m.active && cur.count { it.active } >= maxActive) continue
                rec(i, cur + m)
            }
        }
        rec(0, emptyList())
        return out
    }

    fun setupPrice(s: LaserSetup, stockLaserId: String?): Int =
        (if (s.laserId == stockLaserId) 0 else (s.laser.source.price ?: 0)) + s.modules.sumOf { it.source.price ?: 0 }

    private fun activePenalty(s: LaserSetup) = s.modules.filter { it.active }.sumOf { 0.05 + 0.25 * (1 - min(it.duration, 60) / 60.0) }

    fun chargeMult(s: LaserSetup): Double = (1 + s.laser.chargeRate) * s.modules.fold(1.0) { a, m -> a * (1 + m.chargeRate) }

    fun score(s: LaserSetup, goal: Goal, priority: Priority = Priority.MASS): Double {
        val massA = max(1.0, maxMassSingle(s, goal.resist, null, true))
        val massP = max(1.0, maxMassSingle(s, goal.resist, null, false))
        val win = windowMult(s, null)
        val inst = instabMult(s, null)
        val ext = extraction(s)
        val iw = goal.instab / 1000.0
        val penalty = activePenalty(s)
        return when (priority) {
            // По умолчанию: максимальная масса камня. «Приемлемая сложность» — штраф только за слишком узкое окно
            // (уже ×0,6) и за рост нестабильности на капризных рудах; активные модули — с поправкой на ограниченные заряды.
            Priority.MASS -> 0.7 * ln(massA) + 0.6 * ln(massP) + 0.4 * ln(min(win, 0.6)) + 0.1 * ln(min(win, 1.5)) -
                1.0 * iw * ln(inst) + 0.1 * ln(ext) - penalty
            // Скорость: извлечение и заряд; масса нужна до ~25 т, дальше почти не важна.
            Priority.SPEED -> 1.0 * ln(ext) + 0.3 * ln(chargeMult(s)) + 0.6 * ln(min(massP, 25_000.0)) + 0.05 * ln(massP) +
                0.1 * ln(win) - 0.3 * iw * ln(inst) - 0.5 * penalty
            // Комфорт: широкое окно и стабильность; масса до ~20 т.
            Priority.COMFORT -> 1.0 * ln(win) - 1.5 * max(iw, 0.2) * ln(inst) + 0.7 * ln(min(massA, 20_000.0)) + 0.4 * ln(min(massP, 20_000.0)) +
                0.05 * ln(massP) + 0.1 * ln(ext) - penalty
        } - 0.01 * ln(1.0 + setupPrice(s, null))
    }

    /** Лучшая сборка лазера заданного размера под цель. */
    fun bestSetup(size: Int, goal: Goal, allowCraft: Boolean, onlyLaser: String? = null, priority: Priority = Priority.MASS): LaserSetup {
        var best: LaserSetup? = null
        var bestScore = Double.NEGATIVE_INFINITY
        val lasers = Catalog.lasersOfSize(size).filter { onlyLaser == null || it.id == onlyLaser }
            .filter { allowCraft || it.source.buyable || it.id == onlyLaser }
        val combosBySlots = HashMap<Int, List<List<String>>>()
        for (l in lasers) {
            for (mods in combosBySlots.getOrPut(l.slots) { moduleCombos(l.slots, allowCraft) }) {
                val s = LaserSetup(l.id, mods)
                val sc = score(s, goal, priority)
                if (sc > bestScore) { bestScore = sc; best = s }
            }
        }
        return best ?: LaserSetup(lasers.first().id, emptyList())
    }

    /** Рекомендованный гаджет для цели. */
    fun gadgetAdvice(goal: Goal): String = when (goal.profile) {
        Profile.HARD -> if (goal.instab >= 500) "BoreMax, если масса проходит; для тяжёлых камней — Sabir" else "Sabir для тяжёлых камней"
        Profile.MEDIUM -> "Обычно не нужен; Sabir — для тяжёлых камней, Waveshift — если окно слишком узкое"
        Profile.SOFT -> "Не нужен"
    }

    fun recommendedGadget(goal: Goal): Gadget? = when (goal.profile) {
        Profile.HARD -> Catalog.gadget(if (goal.instab >= 500) "boremax" else "sabir")
        Profile.MEDIUM -> null
        Profile.SOFT -> null
    }

    /**
     * Турель плана. variant — под какую задачу собрана; note — пояснение для альтернативной сборки на свободной турели.
     */
    data class TurretPlan(
        val index: Int, val goal: Goal?, val setup: LaserSetup, val gadget: Gadget?, val active: Boolean,
        val variant: Priority = Priority.MASS, val note: String? = null,
    )

    fun altNote(p: Priority): String = when (p) {
        Priority.SPEED -> "Свободная турель: производительная сборка — максимальная скорость извлечения и заряда"
        Priority.COMFORT -> "Свободная турель: комфортная сборка — широкое окно, низкая нестабильность"
        Priority.MASS -> "Свободная турель: силовая сборка — максимум массы камня"
    }

    private fun Goal.mergeWith(o: Goal) = Goal(if (profile.ordinal <= o.profile.ordinal) profile else o.profile,
        max(resist, o.resist), max(instab, o.instab), ores + o.ores)

    /** Оптимальная конфигурация корабля под выбранные руды и экипаж. */
    fun optimize(ship: Ship, ores: List<Ore>, crew: Int, allowCraft: Boolean, priority: Priority = Priority.MASS): List<TurretPlan> {
        if (ship.gemsOnly) return emptyList()
        val goals = goalsFor(ores)
        val k = ship.activeLasers(crew)
        if (goals.isEmpty()) return List(ship.turrets) { TurretPlan(it, null, LaserSetup(ship.defaultLasers[it], emptyList()), null, it < k) }
        if (ship.turrets == 1) {
            val g = mergedGoal(ores)!!
            val s = bestSetup(ship.laserSize, g, allowCraft, priority = priority)
            return listOf(TurretPlan(0, g, s, recommendedGadget(g), true, priority))
        }
        val plans = ArrayList<TurretPlan>()
        if (crew <= 1) {
            // Соло: основная сборка под каждую группу руд; одинаковые сборки объединяются в одну турель.
            val mains = LinkedHashMap<LaserSetup, Goal>()
            for (g in goals) {
                val s = bestSetup(ship.laserSize, g, allowCraft, priority = priority)
                mains[s] = mains[s]?.mergeWith(g) ?: g
            }
            mains.entries.take(ship.turrets).forEach { (s, g) -> plans += TurretPlan(plans.size, g, s, recommendedGadget(g), plans.isEmpty(), priority) }
        } else {
            // Экипаж: k активных турелей бьют один камень — одинаковая сборка под самую твёрдую группу.
            val g = goals.first()
            val s = bestSetup(ship.laserSize, g, allowCraft, priority = priority)
            repeat(k) { plans += TurretPlan(plans.size, g, s, recommendedGadget(g), true, priority) }
        }
        // Свободные турели — без повторов: сначала другие группы руд, затем альтернативные задачи (скорость, комфорт).
        val all = mergedGoal(ores)!!
        val used = plans.map { it.setup }.toMutableSet()
        if (crew > 1) for (g in goals.drop(1)) {
            if (plans.size >= ship.turrets) break
            val s = bestSetup(ship.laserSize, g, allowCraft, priority = priority)
            if (used.add(s)) plans += TurretPlan(plans.size, g, s, recommendedGadget(g), plans.size < k, priority)
        }
        val alternatives = Priority.entries.filter { it != priority }.sortedBy { if (it == Priority.SPEED) 0 else if (it == Priority.COMFORT) 1 else 2 }
        for (alt in alternatives) {
            if (plans.size >= ship.turrets) break
            val s = bestSetup(ship.laserSize, all, allowCraft, priority = alt)
            if (used.add(s)) plans += TurretPlan(plans.size, all, s, recommendedGadget(all), plans.size < k, alt, altNote(alt))
        }
        // Если альтернативы совпали с уже стоящими сборками — повторяем основную (такое бывает при одной группе руд).
        while (plans.size < ship.turrets) {
            val base = plans.first()
            plans += base.copy(index = plans.size, active = plans.size < k, note = "Повтор основной сборки: альтернативы совпали с уже стоящими")
        }
        return plans
    }

    // ---------------- Обратный режим ----------------
    data class Option(
        val ship: Ship,
        val ships: Int,
        val lasers: Int,
        val setup: LaserSetup,
        val gadget: Gadget?,
        val limitTons: Double,
        val price: Int,
        val minMassTons: Double,
        val instabEff: Double?,
    )

    data class ReverseResult(val ship: Ship, val party: String, val best: Option?, val cheapest: Option?, val reason: String?)

    fun reverse(massTons: Double, resist: Double, instab: Int?, crew: Int, allowCraft: Boolean, safety: Boolean = true): List<ReverseResult> {
        val gadgets = listOf<Gadget?>(null) + listOf("sabir", "boremax", "optimax").map { Catalog.gadget(it) }
        val results = ArrayList<ReverseResult>()
        for (ship in Catalog.ships.filter { !it.gemsOnly }) {
            val parties = when {
                ship.turrets > 1 -> listOf(1 to ship.activeLasers(crew))
                crew > 1 -> listOf(1 to 1, crew to crew)
                else -> listOf(1 to 1)
            }
            for ((ships, lasers) in parties) {
                var best: Option? = null
                var cheapest: Option? = null
                for (l in Catalog.lasersOfSize(ship.laserSize).filter { allowCraft || it.source.buyable || it.id in ship.defaultLasers }) {
                    for (mods in moduleCombos(l.slots, allowCraft)) {
                        val s = LaserSetup(l.id, mods)
                        val stock = ship.defaultLasers.firstOrNull()
                        val single = setupPrice(s, stock)
                        for (g in gadgets) {
                            val lim = maxMassTons(List(lasers) { s }, resist, g, safety = safety)
                            val inst = instab?.let { it * instabMult(s, g) }
                            val price = single * lasers + (g?.source?.price ?: 0)
                            val opt = Option(ship, ships, lasers, s, g, lim, price, minMassTons(s), inst)
                            if (best == null || lim > best.limitTons) best = opt
                            val ok = lim >= massTons && minMassTons(s) * lasers <= massTons * 1.0 && (inst == null || inst <= 700)
                            if (ok && (cheapest == null || price < cheapest.price || (price == cheapest.price && lim > cheapest.limitTons))) cheapest = opt
                        }
                    }
                }
                val party = when {
                    ship.turrets > 1 && lasers == 1 -> "соло, 1 лазер"
                    ship.turrets > 1 -> "экипаж $crew, лазеров по камню: $lasers"
                    ships == 1 -> "соло"
                    else -> "$ships корабля по 1 игроку, лазеры складываются"
                }
                val reason = when {
                    cheapest != null -> null
                    best != null && best.limitTons < massTons -> "Не хватает мощности: максимум ${fmt1(best.limitTons)} т"
                    else -> "Нет подходящей сборки: нестабильность или слишком лёгкий камень"
                }
                results += ReverseResult(ship, party, best, cheapest, reason)
            }
        }
        // Порядок кораблей как везде в приложении: Prospector, MOLE, Golem, Hyūn (по Catalog.ships); внутри корабля — соло, затем группа.
        return results.sortedBy { Catalog.ships.indexOf(it.ship) }
    }

    // ---------------- Сигнатуры ----------------
    data class SigMatch(val names: List<String>, val base: Int, val count: Int, val ores: List<Ore>)

    fun signatureBases(): List<Pair<Int, List<Ore>>> =
        Catalog.ores.filter { it.signature != null }.groupBy { it.signature!! }.toList().sortedBy { it.first }

    /**
     * Сигнатура = база × число камней. Руда предлагается, только если столько камней в её скоплении бывает
     * (Ore.maxRocks): 9510 — не Quantainium ×3. Сальваж — до maxCount обломков.
     */
    fun matchSignature(value: Int, maxCount: Int = 20): List<SigMatch> {
        if (value <= 0) return emptyList()
        val tol = max(10.0, value * 0.0025)
        val out = ArrayList<SigMatch>()
        for ((base, ores) in signatureBases()) {
            for (n in 1..ores.maxOf { it.maxRocks }) if (abs(value - base * n) <= tol) {
                val ok = ores.filter { it.maxRocks >= n }
                out += SigMatch(ok.map { it.name }, base, n, ok)
            }
        }
        for ((name, base) in Catalog.otherSignatures) {
            for (n in 1..maxCount) if (abs(value - base * n) <= tol) out += SigMatch(listOf(name), base, n, emptyList())
        }
        return out.sortedBy { it.count }
    }

    fun fmt1(v: Double): String = if (v >= 100) v.roundToInt().toString() else String.format("%.1f", v).replace('.', ',')
    fun pct(v: Double): String = (if (v > 0) "+" else "") + (v * 100).roundToInt() + "%"
    fun money(v: Int): String = String.format("%,d", v).replace(',', ' ')
}
