package com.hiwilli.minerscalculator

/*
 * Справочные данные Star Citizen 5.0 для добычи.
 * Источники (см. README): GrimHEX (лазеры, модули, формула), SC DataHub 4.10.3 и SCUplift 5.0.0 LIVE (руды),
 * Star Citizen Wiki / API 4.10.3 (сигнатуры, магазины, рецепты), scminer.rocks и The Impound (чертежи 5.0),
 * Mining Material Finder (доли камней), документ «Соло-добыча на Argo MOLE в Star Citizen 5.0».
 */

enum class StarSystem(val title: String) { STANTON("Stanton"), PYRO("Pyro"), NYX("Nyx") }

enum class Rarity(val title: String, val rank: Int) {
    COMMON("Common", 0), UNCOMMON("Uncommon", 1), RARE("Rare", 2), EPIC("Epic", 3), LEGENDARY("Legendary", 4), GEM("Самоцвет", 5);

    /** Наибольшее число камней в скоплении по редкости — когда у руды нет своих данных (cryon.rocks, 5.0). */
    val maxRocks: Int get() = when (this) { COMMON -> 6; UNCOMMON -> 5; RARE -> 4; EPIC -> 3; LEGENDARY -> 2; GEM -> 25 }
}

/** Способ добычи: корабельным лазером, лазером наземной техники ROC или ручным мультитулом. */
enum class MineMethod(val title: String) { SHIP("Корабль"), ROC("ROC"), HAND("Вручную"), ROC_HAND("ROC / вручную") }

enum class Deposit(val title: String) { ASTEROID("астероиды"), SURFACE("поверхность"), BOTH("астероиды и поверхность"), CAVE("пещеры / поверхность") }

data class Location(val system: StarSystem, val place: String, val share: String? = null)

data class Ore(
    val id: String,
    val name: String,
    val rarity: Rarity,
    val method: MineMethod,
    val deposit: Deposit,
    /** Сопротивление чистой руды, доли (0.95 = 95%). */
    val oreResist: Double,
    val oreInstab: Int,
    /** Типичный камень: сопротивление и нестабильность на скане (оценка по середине состава). */
    val rockResist: Double,
    val rockInstab: Int,
    val rockEstimated: Boolean,
    val price: Int?,
    val recipes: Int?,
    /** Сигнатура одного камня (RS); сигнатура месторождения = сигнатура × число камней. */
    val signature: Int?,
    val signatureNote: String? = null,
    val cluster: String? = null,
    val locations: List<Location>,
    /** true — цена за единицу самоцвета (1000 ед. = 1 SCU), иначе за SCU. */
    val unitPrice: Boolean = false,
) {
    val priceText: String?
        get() = price?.let { Mining.money(it) + if (unitPrice) " aUEC/ед." else " aUEC/SCU" }

    /**
     * Больше камней в скоплении не бывает (верх диапазона cluster, cryon.rocks 5.0); меньше — бывает:
     * часть камней уже выкопана или не попала в скан. Сигнатуры вида «база × n» с n > maxRocks — не эта руда.
     */
    val maxRocks: Int
        get() = cluster?.substringAfterLast('–')?.trim()?.toIntOrNull() ?: rarity.maxRocks
}

data class Recipe(val materials: List<String>, val note: String? = null)

/** Как получить предмет: где купить, можно ли скрафтить и откуда чертёж. */
data class Source(
    val price: Int?,
    val shops: List<String>,
    val recipe: Recipe? = null,
    val blueprint: String? = null,
    val note: String? = null,
    /** Можно получить наградой за миссию (например, Alliance-корабли Recco Battaglia). */
    val reward: String? = null,
) {
    val buyable get() = price != null && shops.isNotEmpty()
    val craftable get() = recipe != null
    val availability: String
        get() = when {
            buyable && reward != null -> "покупка; вариант Alliance — награда за миссию"
            reward != null -> "награда за миссию"
            buyable && craftable -> "покупка и крафт"
            buyable -> "только покупка"
            craftable -> "только крафт"
            else -> "нет в продаже (стоковое / добыча)"
        }
}

data class Laser(
    val id: String,
    val name: String,
    val size: Int,
    val maker: String,
    val minPower: Double,
    val maxPower: Double,
    val slots: Int,
    val resist: Double,
    val instab: Double,
    val window: Double,
    val chargeRate: Double,
    val inert: Double,
    val extract: Double,
    val optRange: Int,
    val maxRange: Int,
    val source: Source,
    val note: String? = null,
)

data class Module(
    val id: String,
    val name: String,
    val active: Boolean,
    val power: Double = 0.0,
    val extract: Double = 0.0,
    val resist: Double = 0.0,
    val instab: Double = 0.0,
    val window: Double = 0.0,
    val chargeRate: Double = 0.0,
    val inert: Double = 0.0,
    val overcharge: Double = 0.0,
    val shatter: Double = 0.0,
    val uses: Int = 0,
    val duration: Int = 0,
    val source: Source,
)

data class Gadget(
    val id: String,
    val name: String,
    val resist: Double = 0.0,
    val instab: Double = 0.0,
    val window: Double = 0.0,
    val chargeRate: Double = 0.0,
    val cluster: Double = 0.0,
    val source: Source,
    val advice: String,
)

data class GemLaser(val name: String, val vehicle: String, val stats: List<String>, val source: Source)

data class OrePod(val name: String, val capacityTotal: Int, val podsText: String, val source: Source)

data class Ship(
    val id: String,
    val name: String,
    val maker: String,
    val maxCrew: Int,
    val turrets: Int,
    val laserSize: Int,
    val defaultLasers: List<String>,
    val swappable: Boolean,
    val gemsOnly: Boolean,
    val stockPod: OrePod,
    val craftedPod: OrePod?,
    val source: Source,
    val notes: List<String>,
) {
    /** Сколько лазеров одновременно работают по камню при данном экипаже. */
    fun activeLasers(crew: Int): Int = minOf(turrets, maxOf(1, crew))
}

object Catalog {
    // ---------------- Рецепты и чертежи ----------------
    private val recipeS0 = Recipe(listOf("Iron 0,20 SCU — рама (прочность)", "Sadaryx ×4 — эмиттер (мощность)", "Copper 0,06 SCU — шины (мощность)"))
    private val recipeS1 = Recipe(listOf("Iron 0,36 SCU — рама (прочность)", "Sadaryx ×7 — эмиттер (мощность)", "Copper 0,11 SCU — шины (мощность)"),
        "Качество Sadaryx и Copper меняет мощность лазера примерно от −36% до +44% (нейтрально ≈ 500). Iron влияет только на прочность.")
    private val recipeS2 = Recipe(listOf("Iron 0,64 SCU — рама (прочность)", "Sadaryx ×13 — эмиттер (мощность)", "Copper 0,19 SCU — шины (мощность)"),
        "Качество Sadaryx и Copper меняет мощность лазера примерно от −36% до +44% (нейтрально ≈ 500). Iron влияет только на прочность.")
    private val recipeModule = Recipe(listOf("Iron 0,20 SCU — корпус", "Copper 0,10 SCU — проводка"), "Качество от 800; более высокое качество характеристики модуля не меняет.")

    const val BP_S1 = "Recco Battaglia (Levski, Nyx): повторяемые контракты Tier 2, ранг Trusted Associate (6000 реп.). Shubin Interstellar: лазеры S1 на рангах Contractor (750) – Sr. Contractor (1650)."
    const val BP_S1_PITMAN = "Recco Battaglia (Levski): повторяемые контракты Tier 1, ранг Associate (2400 реп.). Также в списке чертежей S1 Shubin Interstellar."
    const val BP_S1_LANCET = "Shubin Interstellar, контракты ранга Contractor – Sr. Contractor (по scminer.rocks). В списках Recco Battaglia не найден."
    const val BP_S2 = "Shubin Interstellar: лазеры S2 на ранге Veteran Contractor (4800) по scminer.rocks; по CitadelSC — случайная награда четырёх контрактов уже на ранге Sr. Contractor (1650), в т.ч. заказ Gold 13 SCU в Nyx."
    const val BP_S0 = "Recco Battaglia: контракты Tier 0, ранг Prospective Associate (0 реп.). Shubin Interstellar: ранги Applicant / Jr. Contractor."

    private fun s1(price: Int?, shops: List<String>, bp: String = BP_S1) = Source(price, shops, recipeS1, bp)
    private fun s2(price: Int?, shops: List<String>) = Source(price, shops, recipeS2, BP_S2)

    private val refineriesWide = listOf("Refinery Pyro Gateway (Stanton)", "Refinery Nyx Gateway", "Refinery Ruin Station (Pyro)", "Shubin Interstellar, New Babbage",
        "Dumper's Depot, Area18", "Refinery Terra Gateway", "Refinery Pyro Gateway (Nyx)", "Refinery CRU-L1", "Refinery MIC-L1", "Refinery HUR-L2", "Refinery MIC-L2", "Refinery ARC-L2", "Dumper's Depot, GrimHEX")

    // ---------------- Лазеры ----------------
    val lasers: List<Laser> = listOf(
        Laser("arbor_mh1", "Arbor MH1", 1, "Greycat", 117.0, 2340.0, 1, 0.25, -0.35, 0.40, 0.0, -0.30, 1850.0, 60, 180,
            s1(10_795, listOf("10 795 — Tammany and Sons, Lorville", "11 363 — Refinery CRU-L1, Refinery MIC-L1, Dumper's Depot Area18, Shubin New Babbage, Dumper's Depot GrimHEX")),
            "Стоковый лазер Prospector"),
        Laser("helix_1", "Helix I", 1, "Thermyte", 780.0, 3900.0, 2, -0.30, 0.0, -0.40, 0.0, -0.30, 1850.0, 15, 45,
            s1(55_100, listOf("55 100 — Tammany and Sons (Lorville), Refinery Pyro Gateway (Stanton)", "58 000 — " + refineriesWide.drop(1).joinToString())),
            "Стоковый у Prospector Alliance. Оптимум всего 15 м."),
        Laser("hofstede_s1", "Hofstede-S1", 1, "Shubin", 130.0, 2600.0, 1, -0.30, 0.10, 0.60, 0.20, -0.30, 1295.0, 45, 135,
            s1(12_113, listOf("12 113 — Tammany and Sons, Lorville", "12 750 — Refinery CRU-L1, MIC-L5, HUR-L1, Dumper's Depot Area18, Shubin New Babbage, Refinery Levski (Nyx), Refinery Stanton Gateway (Nyx), Refinery Checkmate (Pyro)"))),
        Laser("impact_1", "Impact I", 1, "Thermyte", 520.0, 2600.0, 2, 0.10, -0.10, 0.20, -0.40, -0.30, 2775.0, 45, 135,
            s1(54_863, listOf("54 863 — Tammany and Sons, Lorville", "57 750 — Refinery Ruin Station, MIC-L5, Dumper's Depot Area18, Shubin New Babbage, ARC-L1, Dumper's Depot GrimHEX"))),
        Laser("klein_s1", "Klein-S1", 1, "Shubin", 468.0, 3120.0, 0, -0.45, 0.35, 0.20, 0.0, -0.30, 2220.0, 45, 135,
            s1(10_150, listOf("10 150 — Refinery Levski (Nyx), Shubin Interstellar New Babbage")),
            "Слотов модулей: 0 по Wiki и scminer (на Fandom — 2)."),
        Laser("lancet_mh1", "Lancet MH1", 1, "Greycat", 624.0, 3120.0, 1, 0.0, -0.10, -0.60, 0.40, -0.30, 1850.0, 30, 90,
            s1(22_325, listOf("22 325 — Tammany and Sons (Lorville), Refinery Pyro Gateway (Stanton)", "23 500 — ещё 15 refinery-магазинов (Stanton, Pyro, Nyx)"), BP_S1_LANCET),
            "Лазер поддержки для групповой добычи"),
        Laser("pitman", "Pitman", 1, "Drake", 780.0, 3900.0, 2, 0.25, 0.35, 0.40, -0.40, -0.40, 1295.0, 40, 45,
            Source(null, emptyList(), recipeS1, BP_S1_PITMAN, "В магазинах не продаётся — стоковый на Golem."),
            "Стоковый лазер Golem"),
        Laser("arbor_mh2", "Arbor MH2", 2, "Greycat", 145.0, 2900.0, 2, 0.25, -0.35, 0.40, 0.0, -0.40, 2590.0, 90, 270,
            s2(20_378, listOf("20 378 — Tammany and Sons, Lorville", "21 450 — Refinery MIC-L5, Shubin New Babbage, ARC-L4, Dumper's Depot GrimHEX")),
            "Стоковый лазер MOLE"),
        Laser("helix_2", "Helix II", 2, "Thermyte", 1479.0, 4930.0, 3, -0.30, 0.0, -0.40, 0.0, -0.40, 2590.0, 30, 90,
            s2(102_600, listOf("102 600 — Tammany and Sons, Lorville", "108 000 — ещё 12 магазинов в Stanton, Pyro и Nyx"))),
        Laser("hofstede_s2", "Hofstede-S2", 2, "Shubin", 406.0, 4060.0, 2, -0.30, 0.10, 0.60, 0.20, -0.40, 1295.0, 60, 180,
            s2(21_613, listOf("21 613 — Tammany and Sons (Lorville), Refinery Pyro Gateway (Stanton)", "22 750 — Refinery Nyx Gateway, Ruin Station, New Babbage, Terra Gateway, Pyro Gateway (Nyx), MIC-L1, HUR-L2, MIC-L2, ARC-L1, ARC-L2, ARC-L4, GrimHEX"))),
        Laser("impact_2", "Impact II", 2, "Thermyte", 1218.0, 4060.0, 3, 0.10, -0.10, 0.20, -0.40, -0.40, 3145.0, 60, 180,
            s2(54_863, listOf("54 863 — Refinery Pyro Gateway (Stanton), Tammany and Sons (Lorville)", "57 750 — ещё 13 магазинов"))),
        Laser("klein_s2", "Klein-S2", 2, "Shubin", 870.0, 4350.0, 1, -0.45, 0.35, 0.20, 0.0, -0.40, 2775.0, 60, 180,
            s2(20_150, listOf("20 150 — Refinery Levski (Nyx), Shubin Interstellar New Babbage"))),
        Laser("lancet_mh2", "Lancet MH2", 2, "Greycat", 1305.0, 4350.0, 2, 0.0, -0.10, -0.60, 0.40, -0.40, 2590.0, 45, 135,
            s2(89_300, listOf("89 300 — Tammany and Sons, Lorville", "94 000 — ещё 11 магазинов, в т.ч. Refinery Orbituary (Pyro), Dumper's Depot GrimHEX"))),
    )

    /**
     * Лазеры наземной техники (S0). Мощность у них в другой шкале (0,16–0,8), с корабельными лазерами не сравнивается,
     * пределы массы для самоцветов не считаются. Данные: Star Citizen Wiki 4.10.3, API.
     */
    val gemLasers: List<GemLaser> = listOf(
        GemLaser("S00 Hofstede", "ROC-DS (турель, замена заблокирована)",
            listOf("Мощность 0,16–0,8; сопротивление −40%, нестабильность +30%, окно +40%, скорость заряда +20%",
                "Извлечение 4 cSCU/с; дальность 8 / 18 м", "Слоты модулей заблокированы (ATLS-модификатор)"),
            Source(5_463, listOf("5 463–5 750 — 24 магазина (UEX, декабрь 2026)"), recipeS0, BP_S0)),
        GemLaser("Lawson", "ATLS GEO (Argo)",
            listOf("Мощность 0,16–0,8; сопротивление −40%, нестабильность +30%, окно +40%",
                "Извлечение 4 cSCU/с; дальность 5 / 15 м (в API на других языках 25 / 25 м)", "Производитель: Wiki — Shubin, API — Argo"),
            Source(4_950, listOf("4 950 — Refinery Levski (Nyx), Shubin Interstellar New Babbage"), Recipe(recipeS0.materials, "Время крафта 4 мин"), BP_S0)),
        GemLaser("Лазер ROC Mining Arm", "ROC (подвес S0 на руке, замена заблокирована)",
            listOf("Название и характеристики лазера в открытых базах не опубликованы"),
            Source(null, emptyList(), note = "Стоковый, в магазинах не найден")),
    )

    // ---------------- Модули ----------------
    private fun shop(price: Int, vararg where: String) = Source(price, where.toList())
    private val levskiOnly = "Refinery Levski (Nyx) — единственный магазин"
    private val focusShops = "10 refinery-магазинов Stanton и Refinery Levski (Nyx)"
    private val vauxShops = "9 магазинов, в основном Stanton, и Refinery Levski (Nyx)"
    private val bpClearcut = "Recco Battaglia (Levski): миссия «Welcome to the System», ранг Prospective Associate (0 реп.), гарантированно."
    private val bpDeluge = "Recco Battaglia (Levski): миссия «Emergency: Blinding Hope in Trouble», ранг Associate (2400 реп.), гарантированно."

    val modules: List<Module> = listOf(
        Module("rieger", "Rieger", false, power = 0.15, window = -0.10, source = shop(5_700, levskiOnly)),
        Module("rieger_c2", "Rieger-C2", false, power = 0.20, window = -0.03, source = shop(17_100, levskiOnly)),
        Module("rieger_c3", "Rieger-C3", false, power = 0.25, window = -0.01, source = shop(57_000, levskiOnly)),
        Module("deluge", "Deluge", false, power = 0.15, extract = -0.15, resist = -0.15, source = Source(null, emptyList(), recipeModule, bpDeluge, "Только крафт. Дешёвая замена Rieger-C3.")),
        Module("overrun", "Overrun", false, power = 0.02, extract = -0.15, resist = -0.25, source = Source(null, emptyList(), recipeModule, bpDeluge, "Только крафт. Знак сопротивления спорный: в обзоре PTU 4.10 +25%.")),
        Module("focus", "Focus", false, power = -0.15, window = 0.30, source = shop(3_800, focusShops)),
        Module("focus_2", "Focus II", false, power = -0.10, window = 0.37, source = shop(11_400, focusShops)),
        Module("focus_3", "Focus III", false, power = -0.05, window = 0.40, source = shop(40_000, focusShops)),
        Module("vaux", "Vaux", false, extract = 0.15, chargeRate = -0.20, source = shop(1_900, vauxShops)),
        Module("vaux_c2", "Vaux-C2", false, extract = 0.20, chargeRate = -0.15, source = shop(5_700, vauxShops)),
        Module("vaux_c3", "Vaux-C3", false, extract = 0.25, chargeRate = -0.05, source = shop(20_000, vauxShops)),
        Module("xtr", "XTR", false, extract = -0.15, window = 0.15, inert = -0.05, source = shop(1_900, "refinery-магазины Stanton/Nyx")),
        Module("xtr_l", "XTR-L", false, extract = -0.10, window = 0.22, inert = -0.06, source = shop(5_700, "refinery-магазины Stanton/Nyx")),
        Module("xtr_xl", "XTR-XL", false, extract = -0.05, window = 0.25, inert = -0.06, source = shop(20_000, "refinery-магазины Stanton/Nyx")),
        Module("torrent", "Torrent", false, chargeRate = 0.30, window = -0.10, source = shop(4_000, "refinery-магазины Stanton/Nyx")),
        Module("torrent_2", "Torrent II", false, chargeRate = 0.35, window = -0.03, source = shop(11_400, "refinery-магазины Stanton/Nyx")),
        Module("torrent_3", "Torrent III", false, chargeRate = 0.45, window = -0.01, source = shop(38_000, "refinery-магазины Stanton/Nyx")),
        Module("fltr", "FLTR", false, extract = -0.15, inert = -0.20, source = shop(5_700, "refinery-магазины Stanton/Nyx")),
        Module("fltr_l", "FLTR-L", false, extract = -0.10, inert = -0.23, source = shop(17_100, "refinery-магазины Stanton/Nyx")),
        Module("fltr_xl", "FLTR-XL", false, extract = -0.05, inert = -0.24, source = shop(57_000, "refinery-магазины Stanton/Nyx")),
        // активные
        Module("stampede", "Stampede", true, power = 0.35, extract = -0.15, instab = -0.10, shatter = -0.10, uses = 6, duration = 30,
            source = Source(1_330, listOf("1 330 — Refinery Pyro Gateway (Stanton)", "1 400 — ещё 16 магазинов (Stanton, Nyx, Pyro)"), recipeModule, "Источник чертежа не опубликован")),
        Module("surge", "Surge", true, power = 0.50, resist = -0.15, instab = 0.10, uses = 7, duration = 15, source = shop(1_400, levskiOnly)),
        Module("brandt", "Brandt", true, power = 0.35, resist = 0.16, shatter = -0.30, uses = 5, duration = 60, source = shop(2_138, "refinery-магазины")),
        Module("rime", "Rime", true, power = -0.15, resist = -0.25, shatter = -0.10, uses = 10, duration = 20, source = shop(1_045, "refinery-магазины")),
        Module("lifeline", "Lifeline", true, resist = -0.15, instab = -0.20, overcharge = 0.60, uses = 3, duration = 15, source = shop(760, "refinery-магазины")),
        Module("optimum", "Optimum", true, power = -0.15, instab = -0.10, overcharge = -0.80, uses = 5, duration = 60, source = shop(3_000, "refinery-магазины")),
        Module("forel", "Forel", true, extract = 0.50, resist = 0.16, overcharge = -0.60, uses = 6, duration = 60, source = shop(1_853, "refinery-магазины")),
        Module("torpid", "Torpid", true, chargeRate = 0.60, shatter = 0.40, overcharge = -0.60, uses = 5, duration = 60, source = shop(1_853, "refinery-магазины")),
        Module("clearcut", "Clearcut", true, power = 0.15, window = 0.30, uses = 6, duration = 30, source = Source(null, emptyList(), recipeModule, bpClearcut, "Только крафт")),
    )

    // ---------------- Гаджеты ----------------
    private val gadgetCraftNote = "Чертёж: источник не опубликован."
    val gadgets: List<Gadget> = listOf(
        Gadget("sabir", "Sabir", resist = -0.50, instab = 0.15, window = 0.50,
            source = Source(13_125, listOf("13 125 — Refinery Pyro Gateway (Stanton), Tammany and Sons (Lorville)", "13 815 — ещё 33 магазина"),
                Recipe(listOf("Recycled Material Composite 0,1 SCU", "Copper 0,1 SCU"), "Качество не важно (CitadelSC). Wiki помечает гаджет как некрафтовый — данные расходятся."), gadgetCraftNote),
            advice = "Вдвое снижает сопротивление — для тяжёлых и твёрдых камней"),
        Gadget("boremax", "BoreMax", resist = 0.10, instab = -0.70, cluster = 0.30,
            source = Source(12_750, listOf("12 750 — только Nyx: Refinery Levski, Tools & Supplies Levski и станции PSST, PSSL, PSSA, PSSD")),
            advice = "Успокаивает нестабильный камень, если мощности хватает"),
        Gadget("optimax", "OptiMax", resist = -0.25, window = -0.30, cluster = 0.60,
            source = Source(26_244, listOf("26 244 — Refinery Pyro Gateway (Stanton)", "27 625 — ещё 15 магазинов")),
            advice = "Умеренно снижает сопротивление, лучше группирует руду"),
        Gadget("waveshift", "Waveshift", instab = -0.35, window = 1.0, chargeRate = -0.30,
            source = Source(18_169, listOf("18 169 — refinery-магазины")), advice = "Очень широкое зелёное окно для капризных руд"),
        Gadget("okunis", "Okunis", window = 0.50, chargeRate = 1.0, cluster = -0.20,
            source = Source(22_088, listOf("22 088 — refinery-магазины")), advice = "Быстрый заряд, шире окно"),
        Gadget("stalwart", "Stalwart", instab = -0.35, window = -0.30, chargeRate = 0.50, cluster = 0.30,
            source = Source(20_190, listOf("20 190 — refinery-магазины")), advice = "Стабильность и скорость заряда"),
    )

    // ---------------- Корабли ----------------
    private val enhancedPod = Source(null, emptyList(),
        Recipe(listOf("Iron 0,75 SCU на один под (другие материалы не опубликованы)"), "Время крафта ≈ 1 мин 35 с; требования к качеству есть, но не опубликованы."),
        "Recco Battaglia (Levski): сюжетная миссия 3 «Idea for Isaac», ранг Trusted Associate (6000 реп.).", "В магазинах не продаётся")
    private val mc4Pod = Source(null, emptyList(),
        Recipe(listOf("Iron 0,30 SCU на один под (другие материалы не опубликованы)")),
        "Recco Battaglia (Levski): «Idea for Isaac», Trusted Associate (6000 реп.).", "В магазинах не продаётся")

    private const val ALLIANCE = " Контракт одноразовый (+800 реп.), открывается на ранге; корабль выдаётся после выполнения контракта, а не за сам ранг, " +
        "и доставляется в домашнюю локацию. Привязан ли он к аккаунту (My Hangar) или только к игре, CIG не подтверждала. Данные: scminer.rocks (5.0), ExpCarry."

    val ships: List<Ship> = listOf(
        Ship("prospector", "MISC Prospector", "MISC", 1, 1, 1, listOf("arbor_mh1"), true, false,
            OrePod("Стоковые MISC Ore Pod", 32, "4 пода; Wiki: трюм 32 SCU, в тексте 4 × 12 = 48 SCU", Source(null, emptyList(), note = "Входит в корабль")),
            OrePod("MISC Enhanced Ore Pod", 60, "4 × 15 SCU", enhancedPod),
            Source(2_783_020, listOf("2 783 020 — New Deal, Lorville", "2 929 500 — Buy and Fly: Orbituary, Ruin Station, Checkmate (Pyro)", "Аренда ≈ 73 000 в 28 местах"),
                reward = "MISC Prospector Alliance — Recco Battaglia (Levski, Nyx): престижный контракт «Scan with a Prospector Payout», ранг Prestige 2 «Alliance Vanguard» (30 000 реп.)." + ALLIANCE),
            listOf("Один пилот, один лазер S1 на выдвижной стреле.", "Alliance-версия идёт с Helix I.")),
        Ship("mole", "ARGO MOLE", "ARGO", 4, 3, 2, listOf("arbor_mh2", "arbor_mh2", "arbor_mh2"), true, false,
            OrePod("Стоковые Argo Ore Pod", 96, "8 × 12 SCU", Source(null, emptyList(), note = "Входит в корабль")),
            OrePod("MISC Enhanced Ore Pod", 120, "8 × 15 SCU", enhancedPod),
            Source(8_483_740, listOf("8 483 740 — Lorville, Orbituary, Ruin Station, Checkmate", "9 376 760 — Teach's, Levski", "Аренда ≈ 223 000"),
                reward = "ARGO MOLE Alliance — Recco Battaglia (Levski, Nyx): престижный контракт «Mining and MOLE», ранг Prestige 3 «Apex Champion» (69 600 реп.)." + ALLIANCE),
            listOf("В 5.0 пилот не стреляет из кабины: лазер работает, только пока игрок сидит в турели.",
                "Соло — по камню работает ровно один лазер, каждая турель должна справляться сама.",
                "Экипаж 2–3 (+пилот при 4) — мощности лазеров по одному камню складываются.",
                "Alliance: Helix II + 2 × Hofstede-S2. Teach's: Helix II + 2 × Klein-S2.")),
        Ship("golem", "Drake Golem", "Drake", 1, 1, 1, listOf("pitman"), true, false,
            OrePod("Drake Ore Pod (съёмные)", 32, "2 × 16 SCU", Source(null, emptyList(), note = "Входит в корабль")),
            OrePod("GOLEM MC-4 Ore Pod", 40, "2 × 20 SCU", mc4Pod),
            Source(1_005_480, listOf("1 005 480 — Lorville, Orbituary, Ruin Station, Checkmate", "1 111 320 — Teach's, Levski", "Аренда ≈ 15 900"),
                reward = "Drake Golem Alliance — Recco Battaglia (Levski, Nyx): престижный контракт «Extra Special Job», ранг Prestige 1 «Master Operator» (10 800 реп.)." + ALLIANCE),
            listOf("Стоковый Pitman — «фирменный» лазер Drake; калькулятор GrimHEX разрешает ставить любой S1.")),
        Ship("hyun", "Gatac Hyūn", "Gatac", 1, 1, 1, listOf("arbor_mh1"), true, false,
            OrePod("Gatac Hyūn Ore Pod", 32, "4 × 8 SCU", Source(null, emptyList(), note = "Входит в корабль")), null,
            Source(null, emptyList(), note = "За aUEC не продаётся и не сдаётся в аренду (только магазин RSI, $200–220). Данные: star-citizen.wiki API, 4.10.3."),
            listOf("Один пилот, лазер S1 на подвесе: можно поставить любой S1, стоковый — Arbor MH1.",
                "Гибрид добычи и сальважа: ещё 2 × S2 Baler и отдельный грузовой трюм 32 SCU (ящики по 8 SCU).",
                "В файлах игры есть и собственный лазер Hyun S1 (как Pitman, но мощность 630–3150), на корабль он пока не ставится.")),
        Ship("roc", "Greycat ROC", "Greycat", 1, 1, 0, emptyList(), false, true,
            OrePod("Greycat ROC Ore Pod", 1, "1,2 SCU", Source(null, emptyList(), note = "Входит в машину")), null,
            Source(98_753, listOf("98 753 — Lorville", "103 950 — Teach's, Levski", "Аренда ≈ 2 600")),
            listOf("Наземная машина, 1 человек. Рука ROC Mining Arm с лазером S0, замена заблокирована.",
                "Добывает: Feynmaline, Beradom, Glacosite (только ROC) и Hadanite, Aphorite, Dolivine, Carinite (ROC и вручную).",
                "Самоцветы колются любым ROC: пределы массы не нужны, важны окно и аккуратный нагрев.")),
        Ship("roc_ds", "Greycat ROC-DS", "Greycat", 2, 1, 0, emptyList(), false, true,
            OrePod("Greycat ROC-DS Ore Pod", 3, "3,4 SCU", Source(null, emptyList(), note = "Входит в машину")), null,
            Source(134_663, listOf("134 663 — Lorville", "141 750 — Teach's, Levski")),
            listOf("Двухместный ROC: водитель и оператор турели с лазером S00 Hofstede (замена заблокирована).",
                "Экипаж 2: один ведёт, второй добывает. Соло — пересаживаться между местами.",
                "Те же самоцветы, что у ROC, трюм почти втрое больше (3,4 SCU).")),
        Ship("atls_geo", "Argo ATLS GEO", "Argo", 1, 1, 0, emptyList(), false, true,
            OrePod("Встроенный контейнер", 0, "ёмкость не опубликована", Source(null, emptyList())), null,
            Source(null, emptyList(), note = "Цена и магазины не опубликованы"),
            listOf("Шахтёрский экзоскелет Argo с лазером Lawson (S0).", "Данных мало: проверяйте в игре.")),
    )

    // ---------------- Руды ----------------
    private val S = StarSystem.STANTON
    private val P = StarSystem.PYRO
    private val N = StarSystem.NYX
    private fun l(s: StarSystem, p: String, sh: String? = null) = Location(s, p, sh)

    // Сигнатуры, цены (серверные базовые, патч 5.0) и топ-локации — scminer.rocks (Mineral Directory, 19.12.2026).
    // Сопротивление/нестабильность в числах — SC DataHub 4.10.3 / SCUplift 5.0; типичный камень — документ по MOLE.
    val ores: List<Ore> = listOf(
        Ore("quantainium", "Quantainium", Rarity.LEGENDARY, MineMethod.SHIP, Deposit.BOTH, 0.95, 1000, 0.64, 646, false, 160_000, 3, 3170,
            "Летучая: через ~15 мин в трюме взрывается", "1–2",
            listOf(l(S, "Aaron Halo", "2%"), l(S, "Aberdeen", "2%"), l(S, "Arial", "2%"), l(S, "Calliope", "2%"), l(S, "Clio", "1,7%"), l(S, "почти все тела Stanton", "2%"))),
        Ore("stileron", "Stileron", Rarity.LEGENDARY, MineMethod.SHIP, Deposit.ASTEROID, 0.60, 870, 0.41, 592, false, 140_000, 134, 3185, null, "1–2",
            listOf(l(P, "Akiro Cluster", "2%"), l(P, "Pyro I", "2%"), l(P, "Pyro II (Monox)", "2%"), l(P, "Pyro III (Bloom)", "2%"))),
        Ore("savrilium", "Savrilium", Rarity.LEGENDARY, MineMethod.SHIP, Deposit.ASTEROID, 0.95, 1000, 0.63, 661, false, 130_000, 99, 3200, null, "1–2",
            listOf(l(N, "Большая жеода станций Breaker", "100%"), l(N, "Glaciem Ring", "2%"), l(N, "Keeger Belt", "2%"), l(N, "Nyx I (грунт)"))),
        Ore("riccite", "Riccite", Rarity.EPIC, MineMethod.SHIP, Deposit.ASTEROID, 0.95, 850, 0.63, 557, false, 66_000, 84, 3385, null, "1–3",
            listOf(l(P, "Akiro Cluster", "10%"), l(P, "Pyro III (Bloom)", "10%"), l(P, "Pyro V-a", "10%"), l(P, "Pyro V-b", "10%"))),
        Ore("lindinium", "Lindinium", Rarity.EPIC, MineMethod.SHIP, Deposit.ASTEROID, 0.95, 1000, 0.56, 620, false, 51_000, 124, 3400, null, "1–3",
            listOf(l(N, "Glaciem Ring", "10%"), l(N, "Keeger Belt", "10%"))),
        Ore("ouratite", "Ouratite", Rarity.EPIC, MineMethod.SHIP, Deposit.ASTEROID, 0.60, 600, 0.43, 422, false, 46_000, 508, 3370, null, "1–3",
            listOf(l(S, "Пояс Yela", "10%"), l(S, "Hurston", "10%"), l(S, "Arial", "10%"), l(S, "Aberdeen", "10%"))),
        Ore("gold", "Gold", Rarity.RARE, MineMethod.SHIP, Deposit.BOTH, 0.50, 550, 0.33, 360, true, 33_000, 64, 3585, null, "2–4",
            listOf(l(P, "Pyro V-a", "18%"), l(P, "Pyro V-b", "18%"), l(P, "Pyro VI", "18%"), l(N, "Glaciem Ring / Keeger Belt", "18%"), l(S, "ARC-L5", "10,2%"), l(N, "Nyx I (грунт)"))),
        Ore("bexalite", "Bexalite", Rarity.RARE, MineMethod.SHIP, Deposit.BOTH, 0.60, 600, 0.40, 393, false, 29_000, 23, 3600, null, "2–4",
            listOf(l(N, "Glaciem Ring", "18%"), l(N, "Keeger Belt", "18%"), l(P, "Pyro V-f", "18%"), l(S, "CRU-L1", "9,5%"))),
        Ore("taranite", "Taranite", Rarity.RARE, MineMethod.SHIP, Deposit.BOTH, 0.50, 700, 0.36, 504, false, 27_500, 149, 3555, null, "2–4",
            listOf(l(S, "Clio", "18%"), l(S, "Cellin", "18%"), l(S, "Euterpe", "18%"), l(S, "Yela", "18%"), l(S, "пояса ARC/HUR-L", "13%"))),
        Ore("borase", "Borase", Rarity.RARE, MineMethod.SHIP, Deposit.BOTH, 0.30, 40, 0.22, 65, false, 27_000, 80, 3570, null, "2–4",
            listOf(l(P, "Pyro IV", "18%"), l(P, "Pyro III (Bloom)", "18%"), l(P, "Pyro V-c (Adir)", "18%"), l(N, "Glaciem Ring / Keeger Belt", "18%"))),
        Ore("beryl", "Beryl", Rarity.RARE, MineMethod.SHIP, Deposit.BOTH, 0.65, 350, 0.47, 252, false, 20_000, 33, 3540, null, "2–4",
            listOf(l(S, "Aaron Halo", "18%"), l(S, "Wala", "18%"), l(S, "ARC-L3", "5,7%"), l(S, "CRU-L5", "5,7%"))),
        Ore("agricium", "Agricium", Rarity.UNCOMMON, MineMethod.SHIP, Deposit.BOTH, 0.50, 350, 0.33, 242, false, 9_767, 197, 3885, null, "3–5",
            listOf(l(S, "Cellin", "28,5%"), l(S, "Daymar", "28,5%"), l(S, "Yela", "28,5%"), l(S, "Aberdeen", "29%"), l(P, "Pyro V-f", "14,2%"))),
        Ore("tungsten", "Tungsten", Rarity.UNCOMMON, MineMethod.SHIP, Deposit.ASTEROID, -0.40, 0, -0.21, 30, false, 9_750, 271, 3870, null, null,
            listOf(l(P, "Pyro V-c (Adir)", "28,5%"), l(P, "Pyro V-d", "28,5%"), l(S, "HUR-L2", "19,8%"), l(S, "ARC-L1", "19,8%"), l(S, "Lyria", "28%"))),
        Ore("laranite", "Laranite", Rarity.UNCOMMON, MineMethod.SHIP, Deposit.BOTH, 0.50, 400, 0.28, 248, false, 8_900, 349, 3825, null, "3–5",
            listOf(l(P, "Pyro IV", "28,5%"), l(S, "Wala", "28,5%"), l(S, "Lyria", "28,5%"), l(S, "HUR-L1", "13,2%"))),
        Ore("titanium", "Titanium", Rarity.UNCOMMON, MineMethod.SHIP, Deposit.ASTEROID, 0.10, 0, 0.07, 0, true, 8_300, 111, 3855, null, "3–5",
            listOf(l(S, "Aberdeen", "28,5%"), l(S, "Пояс Yela", "28,5%"), l(S, "CRU-L1", "15,1%"), l(S, "CRU-L2", "15,1%"))),
        Ore("torite", "Torite", Rarity.UNCOMMON, MineMethod.SHIP, Deposit.ASTEROID, 0.25, 550, 0.18, 396, false, 7_700, 83, 3900, null, "3–5",
            listOf(l(N, "Большая жеода станций Breaker", "100%"), l(P, "Akiro Cluster", "28,5%"), l(N, "Glaciem Ring", "28,5%"), l(N, "Keeger Belt", "28,5%"), l(S, "HUR-L5", "11,2%"))),
        Ore("aslarite", "Aslarite", Rarity.UNCOMMON, MineMethod.SHIP, Deposit.BOTH, 0.50, 700, 0.33, 460, true, 5_100, 876, 3840, null, "3–5",
            listOf(l(N, "Известняк на Nyx I", "≈ вся суша"), l(S, "Ita", "28,5%"), l(P, "Pyro V-e", "28,5%"), l(S, "ARC-L5", "16,1%"), l(S, "CRU-L4", "16,1%"))),
        Ore("ice", "Ice", Rarity.COMMON, MineMethod.SHIP, Deposit.ASTEROID, -0.50, 0, -0.36, 0, false, 5_100, 90, 4300, null, "4–6",
            listOf(l(S, "Clio", "40%"), l(S, "Euterpe", "40%"), l(S, "microTech", "32,7%"), l(S, "Calliope", "32,6%"), l(N, "Glaciem Ring", "21%"))),
        Ore("hephaestanite", "Hephaestanite", Rarity.COMMON, MineMethod.SHIP, Deposit.BOTH, -0.30, 400, -0.20, 260, true, 4_800, 143, 4180, null, "4–6",
            listOf(l(P, "Pyro II (Monox)", "32,7%"), l(S, "microTech", "32,7%"), l(S, "Calliope", "32,6%"), l(P, "Pyro V-f", "26,8%"))),
        Ore("quartz", "Quartz", Rarity.COMMON, MineMethod.SHIP, Deposit.SURFACE, -0.70, 50, -0.45, 47, false, 4_400, 46, 4210, null, "4–6",
            listOf(l(P, "Pyro III (Bloom)", "35%"), l(S, "Daymar", "34,7%"), l(S, "Cellin", "25,7%"), l(S, "Yela", "25,7%"))),
        Ore("tin", "Tin", Rarity.COMMON, MineMethod.SHIP, Deposit.ASTEROID, -0.20, 0, -0.18, 4, false, 4_250, 51, 4195, null, "4–6",
            listOf(l(S, "Hurston", "44%"), l(P, "Pyro V-a", "36%"), l(S, "Ita", "34,8%"), l(P, "Pyro I", "32,6%"))),
        Ore("copper", "Copper", Rarity.COMMON, MineMethod.SHIP, Deposit.ASTEROID, -0.70, 50, -0.45, 31, false, 3_800, 143, 4240, null, "4–6",
            listOf(l(S, "Clio", "40%"), l(S, "Euterpe", "40%"), l(S, "Lyria", "34,8%"), l(P, "Pyro I", "32,6%"))),
        Ore("aluminum", "Aluminum", Rarity.COMMON, MineMethod.SHIP, Deposit.BOTH, -0.40, 0, -0.26, 4, false, 3_750, 39, 4285, null, "4–6",
            listOf(l(S, "Hurston", "44%"), l(S, "Magda", "34,8%"), l(S, "Ita", "34,7%"), l(S, "Aberdeen", "29,8%"))),
        Ore("corundum", "Corundum", Rarity.COMMON, MineMethod.SHIP, Deposit.ASTEROID, 0.10, 50, 0.07, 35, true, 3_700, 96, 4225, null, "4–6",
            listOf(l(S, "Aberdeen", "29,8%"), l(S, "Arial", "22%"), l(S, "HUR-L2", "12,4%"), l(S, "ARC-L1", "12,4%"))),
        Ore("iron", "Iron", Rarity.COMMON, MineMethod.SHIP, Deposit.ASTEROID, -0.40, 50, -0.29, 36, false, 3_400, 253, 4270, null, "4–6",
            listOf(l(P, "Pyro V-c (Adir)", "43,5%"), l(P, "Pyro V-b", "36%"), l(P, "Pyro III (Bloom)", "35%"), l(S, "Magda", "34,8%"), l(N, "Glaciem Ring", "21%"))),
        Ore("silicon", "Silicon", Rarity.COMMON, MineMethod.SHIP, Deposit.ASTEROID, -0.20, 50, -0.13, 45, false, 2_400, 78, 4255, null, "4–6",
            listOf(l(P, "Pyro V-a", "36%"), l(P, "Pyro V-b", "36%"), l(S, "Daymar", "34,8%"), l(P, "Pyro V-d", "26,8%"))),
        // ---- Самоцветы. Цена — aUEC за 1 единицу (1000 единиц = 1 SCU), scminer.rocks 5.0 ----
        Ore("feynmaline", "Feynmaline", Rarity.GEM, MineMethod.ROC, Deposit.SURFACE, 0.0, 200, 0.0, 200, false, 343, null, 4000, null, "10–25",
            listOf(l(P, "Pyro IV", "100% ROC-месторождений"), l(N, "Nyx I"), l(S, "Lyria, Magda")), unitPrice = true),
        Ore("beradom", "Beradom", Rarity.GEM, MineMethod.ROC, Deposit.SURFACE, 0.0, 0, 0.0, 0, false, 145, null, 4000, null, "10–21",
            listOf(l(P, "Pyro I", "100% ROC-месторождений"), l(S, "Lyria, Magda")), unitPrice = true),
        Ore("glacosite", "Glacosite", Rarity.GEM, MineMethod.ROC, Deposit.SURFACE, 0.10, 0, 0.10, 0, false, 99, null, 4000, null, "10–21",
            listOf(l(P, "Pyro II (Monox)", "100% ROC-месторождений"), l(N, "Nyx I"), l(S, "Lyria, Magda")), unitPrice = true),
        Ore("hadanite", "Hadanite", Rarity.GEM, MineMethod.ROC_HAND, Deposit.CAVE, 0.0, 200, 0.0, 200, false, 553, null, 3000, null, "10–25",
            listOf(l(S, "Aberdeen", "6%"), l(P, "Pyro I", "6%"), l(S, "Пещеры Hathor", "3,2%"), l(S, "Magda")), unitPrice = true),
        Ore("aphorite", "Aphorite", Rarity.GEM, MineMethod.ROC_HAND, Deposit.CAVE, 0.0, 0, 0.0, 0, false, 101, null, 3000, null, "10–21",
            listOf(l(N, "Интерьеры станций Breaker", "75%"), l(P, "Pyro III (Bloom)", "61,1%"), l(S, "Пещеры Hathor", "30,2%"), l(N, "Nyx I")), unitPrice = true),
        Ore("dolivine", "Dolivine", Rarity.GEM, MineMethod.ROC_HAND, Deposit.CAVE, 0.10, 0, 0.10, 0, false, 146, null, 3000, null, "10–21",
            listOf(l(S, "Calliope", "36,9%"), l(P, "Pyro III (Bloom)", "36,9%"), l(S, "Пещеры Hathor", "18,3%"), l(N, "Nyx I")), unitPrice = true),
        Ore("carinite", "Carinite", Rarity.GEM, MineMethod.ROC_HAND, Deposit.CAVE, 0.50, 300, 0.50, 300, false, null, null, 3000, "цена: товарный рынок / не опубликована", null,
            listOf(l(S, "Пещеры Hathor", "100%")), unitPrice = true),
        Ore("janalite", "Janalite", Rarity.GEM, MineMethod.HAND, Deposit.CAVE, 0.30, 300, 0.30, 300, false, 1_565, null, 3000, null, "10–25",
            listOf(l(S, "Calliope", "2%"), l(P, "Pyro III (Bloom)", "2%"), l(S, "Lyria — только пещеры")), unitPrice = true),
        Ore("sadaryx", "Sadaryx", Rarity.GEM, MineMethod.HAND, Deposit.CAVE, 0.0, 200, 0.0, 200, false, 500, null, 3000, "нужен для крафта лазеров", null,
            listOf(l(N, "Интерьеры станций Breaker", "25%"), l(N, "Берега Nyx I с водными растениями")), unitPrice = true),
        Ore("jaclium", "Jaclium", Rarity.GEM, MineMethod.HAND, Deposit.CAVE, 0.50, 100, 0.50, 100, false, 22_571, null, 3000, null, null,
            listOf(l(S, "Пещеры Hathor", "19,5%")), unitPrice = true),
        Ore("saldynium", "Saldynium", Rarity.GEM, MineMethod.HAND, Deposit.CAVE, 0.0, 100, 0.0, 100, false, 34_000, null, 3000, null, null,
            listOf(l(S, "Пещеры Hathor", "15,8% — единственное место")), unitPrice = true),
    )

    /** Прочие сигнатуры, которые попадаются при сканировании. */
    val otherSignatures: List<Pair<String, Int>> = listOf(
        "Обломки кораблей (сальваж)" to 2000,
        "Обломки C2" to 2400,
        "Обломки 890 Jump" to 3000,
    )

    fun laser(id: String) = lasers.first { it.id == id }
    fun module(id: String) = modules.first { it.id == id }
    fun gadget(id: String) = gadgets.first { it.id == id }
    fun ore(id: String) = ores.first { it.id == id }
    fun ship(id: String) = ships.first { it.id == id }
    fun lasersOfSize(size: Int) = lasers.filter { it.size == size }
}
