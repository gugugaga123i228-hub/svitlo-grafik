package ua.promt.svitlo

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Локальне сховище: місця, налаштування, кеш графіків і довідників вулиць. */
object Repo {
    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes

    private fun bump() { _changes.value = _changes.value + 1 }

    private fun p(ctx: Context): SharedPreferences = ctx.getSharedPreferences("svitlo", Context.MODE_PRIVATE)

    // ---------- місця ----------

    fun places(ctx: Context): List<Place> = runCatching {
        val a = JSONArray(p(ctx).getString("places", "[]"))
        (0 until a.length()).map { Place.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun savePlaces(ctx: Context, list: List<Place>) {
        p(ctx).edit().putString("places", JSONArray(list.map { it.toJson() }).toString()).apply()
        bump()
    }

    @Synchronized
    fun upsert(ctx: Context, place: Place) {
        val list = places(ctx).toMutableList()
        val i = list.indexOfFirst { it.id == place.id }
        if (i >= 0) list[i] = place else list += place
        savePlaces(ctx, list)
    }

    @Synchronized
    fun remove(ctx: Context, id: String) = savePlaces(ctx, places(ctx).filterNot { it.id == id })

    @Synchronized
    fun move(ctx: Context, id: String, delta: Int) {
        val list = places(ctx).toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        val t = list[i]; list[i] = list[j]; list[j] = t
        savePlaces(ctx, list)
    }

    // ---------- налаштування ----------

    fun settings(ctx: Context): Settings =
        Settings.from(runCatching { JSONObject(p(ctx).getString("settings", "{}")!!) }.getOrNull())
            .also { gpvNames = it.gpv }

    fun widgetPlace(ctx: Context, widgetId: Int): String? = p(ctx).getString("w_$widgetId", null)
    fun setWidgetPlace(ctx: Context, widgetId: Int, placeId: String) =
        p(ctx).edit().putString("w_$widgetId", placeId).apply()

    fun saveSettings(ctx: Context, s: Settings) {
        p(ctx).edit().putString("settings", s.toJson().toString()).apply()
        bump()
    }

    // ---------- графік (fact) ----------

    private val parsed = ConcurrentHashMap<Region, Pair<Long, Map<String, List<Day>>>>()

    fun saveFact(ctx: Context, r: Region, fact: JSONObject) {
        p(ctx).edit()
            .putString("fact_${r.key}", fact.toString())
            .putLong("fetched_${r.key}", System.currentTimeMillis())
            .apply()
        parsed.remove(r)
        bump()
    }

    fun fetchedAt(ctx: Context, r: Region): Long = p(ctx).getLong("fetched_${r.key}", 0)

    /** Час оновлення графіка на сайті ДТЕК (поле fact.update). */
    fun updateLabel(ctx: Context, r: Region): String =
        runCatching { JSONObject(p(ctx).getString("fact_${r.key}", "{}")!!).optString("update") }.getOrDefault("")

    fun days(ctx: Context, r: Region): Map<String, List<Day>> {
        val stamp = fetchedAt(ctx, r)
        parsed[r]?.let { if (it.first == stamp) return it.second }
        val raw = p(ctx).getString("fact_${r.key}", null) ?: return emptyMap()
        val m = runCatching { Sched.parseFact(JSONObject(raw)) }.getOrDefault(emptyMap())
        parsed[r] = stamp to m
        return m
    }

    // ---------- довідник вулиць ----------

    private fun streetsFile(ctx: Context, r: Region) = File(ctx.filesDir, "streets_${r.key}.json")

    fun saveStreets(ctx: Context, r: Region, v: Any) {
        val ok = (v is JSONArray && v.length() > 10) || (v is JSONObject && v.length() > 3)
        if (ok) {
            streetsFile(ctx, r).writeText(v.toString())
            streetCache.remove(r)
        }
    }

    private val streetCache = ConcurrentHashMap<Region, Map<String, List<String>>>()

    /** Населений пункт → вулиці. Для Києва ключ — порожній рядок. */
    fun streets(ctx: Context, r: Region): Map<String, List<String>> {
        streetCache[r]?.let { return it }
        val f = streetsFile(ctx, r)
        if (!f.exists()) return emptyMap()
        val m: Map<String, List<String>> = runCatching {
            val text = f.readText().trim()
            if (text.startsWith("[")) {
                mapOf("" to jsonStrings(JSONArray(text)))
            } else {
                val o = JSONObject(text)
                o.keys().asSequence().filter { it.isNotBlank() }.associateWith { k ->
                    when (val v = o.opt(k)) {
                        is JSONArray -> jsonStrings(v)
                        is JSONObject -> v.keys().asSequence().toList()
                        else -> emptyList()
                    }
                }
            }
        }.getOrDefault(emptyMap())
        if (m.isNotEmpty()) streetCache[r] = m
        return m
    }

    private fun jsonStrings(a: JSONArray): List<String> =
        (0 until a.length()).mapNotNull { i ->
            when (val v = a.opt(i)) {
                is String -> v
                is JSONObject -> v.optString("name").ifBlank { null }
                else -> null
            }
        }.filter { it.isNotBlank() }.distinct()

    // ---------- службове ----------

    fun alarmCount(ctx: Context) = p(ctx).getInt("alarms", 0)
    fun setAlarmCount(ctx: Context, n: Int) = p(ctx).edit().putInt("alarms", n).apply()

    fun lastError(ctx: Context): String = p(ctx).getString("lastError", "") ?: ""
    fun setLastError(ctx: Context, e: String) { p(ctx).edit().putString("lastError", e).apply(); bump() }

    fun source(ctx: Context, r: Region): Src? = p(ctx).getString("src_${r.key}", null)?.let { k -> Src.entries.firstOrNull { it.name == k } }
    fun setSource(ctx: Context, r: Region, s: Src) = p(ctx).edit().putString("src_${r.key}", s.name).apply()

    fun nextCheck(ctx: Context): Long = p(ctx).getLong("nextCheck", 0)
    fun setNextCheck(ctx: Context, t: Long) = p(ctx).edit().putLong("nextCheck", t).apply()

    fun lastCheck(ctx: Context): Long = p(ctx).getLong("lastCheck", 0)
    fun setLastCheck(ctx: Context) = p(ctx).edit().putLong("lastCheck", System.currentTimeMillis()).apply()

    fun flag(ctx: Context, k: String) = p(ctx).getBoolean(k, false)
    fun setFlag(ctx: Context, k: String) = p(ctx).edit().putBoolean(k, true).apply()
}
