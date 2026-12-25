package com.hiwilli.minerscalculator

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** Ручная замена в турели: лазер с модулями, гаджет и качество крафта. */
data class TurretOverride(val setup: LaserSetup, val gadgetId: String?)

/** Состояние приложения с сохранением в SharedPreferences. */
class AppState(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("miners", Context.MODE_PRIVATE)

    var shipId by mutableStateOf(prefs.getString("ship", "prospector")!!)
    var crew by mutableStateOf(prefs.getInt("crew", 1))
    var selectedOres by mutableStateOf(prefs.getString("ores", "iron")!!.split(',').filter { it.isNotBlank() }.toList())
    var systems by mutableStateOf(prefs.getString("systems", "STANTON,PYRO,NYX")!!.split(',').filter { it.isNotBlank() }.map { StarSystem.valueOf(it) }.toSet())
    /** Пустой фильтр систем означает «все системы». */
    val effectiveSystems: Set<StarSystem> get() = systems.ifEmpty { StarSystem.entries.toSet() }
    var priority by mutableStateOf(runCatching { Priority.valueOf(prefs.getString("priority", "MASS")!!) }.getOrDefault(Priority.MASS))
    var allowCraft by mutableStateOf(prefs.getBoolean("craft", false))
    var safety by mutableStateOf(prefs.getBoolean("safety", true))
    var tab by mutableStateOf(prefs.getInt("tab", 0))
    var showSignature by mutableStateOf(false)
    var podCrafted by mutableStateOf(prefs.getBoolean("pod", false))
    /** Не гасить экран, пока приложение открыто (по умолчанию включено). */
    var keepScreenOn by mutableStateOf(prefs.getBoolean("screenOn", true))

    // обратный режим
    var revMass by mutableStateOf(prefs.getString("revMass", "25")!!)
    var revResist by mutableStateOf(prefs.getString("revResist", "40")!!)
    var revInstab by mutableStateOf(prefs.getString("revInstab", "")!!)
    var revOre by mutableStateOf(prefs.getString("revOre", "")!!)

    /** ключ — "shipId:турель" */
    val overrides = mutableStateMapOf<String, TurretOverride>()

    init {
        prefs.getString("overrides", null)?.let { raw ->
            runCatching {
                val o = JSONObject(raw)
                for (k in o.keys()) {
                    val j = o.getJSONObject(k)
                    val mods = j.getJSONArray("mods").let { a -> List(a.length()) { a.getString(it) } }
                    val q = if (j.has("q")) j.getInt("q") else null
                    val g = if (j.has("g")) j.getString("g") else null
                    val setup = LaserSetup(j.getString("laser"), mods, q)
                    runCatching { setup.laser; setup.modules; g?.let { Catalog.gadget(it) } }.onSuccess { overrides[k] = TurretOverride(setup, g) }
                }
            }
        }
    }

    val ship get() = Catalog.ship(shipId)
    val ores get() = selectedOres.mapNotNull { id -> Catalog.ores.firstOrNull { it.id == id } }

    fun save() {
        val o = JSONObject()
        for ((k, v) in overrides) {
            o.put(k, JSONObject().apply {
                put("laser", v.setup.laserId)
                put("mods", JSONArray(v.setup.moduleIds))
                v.setup.quality?.let { put("q", it) }
                v.gadgetId?.let { put("g", it) }
            })
        }
        prefs.edit()
            .putString("ship", shipId).putInt("crew", crew)
            .putString("ores", selectedOres.joinToString(","))
            .putString("systems", systems.joinToString(",") { it.name })
            .putBoolean("craft", allowCraft).putBoolean("safety", safety).putInt("tab", tab)
            .putBoolean("pod", podCrafted).putString("priority", priority.name).putBoolean("screenOn", keepScreenOn)
            .putString("revMass", revMass).putString("revResist", revResist).putString("revInstab", revInstab).putString("revOre", revOre)
            .putString("overrides", o.toString())
            .apply()
    }

    fun key(turret: Int) = "$shipId:$turret"

    /** Итоговые турели: автоподбор с учётом ручных замен. */
    fun plans(): List<Mining.TurretPlan> {
        val auto = Mining.optimize(ship, ores, crew, allowCraft, priority)
        return auto.map { p ->
            val ov = overrides[key(p.index)]
            if (ov == null) p else p.copy(setup = ov.setup, gadget = ov.gadgetId?.let { Catalog.gadget(it) })
        }
    }
}
