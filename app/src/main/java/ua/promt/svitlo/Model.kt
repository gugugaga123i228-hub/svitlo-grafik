package ua.promt.svitlo

import org.json.JSONArray
import org.json.JSONObject

/** Область, у якій обирають постачальника. */
enum class Area(val title: String) {
    KYIV_CITY("м. Київ"),
    KYIV("Київська область"),
    DNIPRO("Дніпропетровська область"),
    ODESA("Одеська область"),
    DONETSK("Донецька область"),
}

/** Оператор мереж (джерело графіка). Назва «Region» лишилась з першої версії, щоб не губити збережені дані. */
enum class Region(
    val key: String,
    val area: Area,
    val supplier: String,
    val base: String,
    val hasCities: Boolean,
    val isCek: Boolean = false,
) {
    KYIV("kem", Area.KYIV_CITY, "ПрАТ «ДТЕК Київські електромережі»", "https://www.dtek-kem.com.ua", false),
    KYIV_OBL("krem", Area.KYIV, "ПрАТ «ДТЕК Київські регіональні електромережі»", "https://www.dtek-krem.com.ua", true),
    DNIPRO("dnem", Area.DNIPRO, "ПрАТ «ДТЕК Дніпровські електромережі»", "https://www.dtek-dnem.com.ua", true),
    CEK("cek", Area.DNIPRO, "АТ «ЦЕК»", "https://cek.dp.ua", true, isCek = true),
    ODESA("oem", Area.ODESA, "ПрАТ «ДТЕК Одеські електромережі»", "https://www.dtek-oem.com.ua", true),
    DONETSK("dem", Area.DONETSK, "ПрАТ «ДТЕК Донецькі електромережі»", "https://www.dtek-dem.com.ua", true);

    /** Коротка назва для списків: область, а для не-ДТЕК — ще й постачальник. */
    val title: String get() = if (isCek) "${area.title} · ЦЕК" else area.title
    val short: String get() = if (isCek) "ЦЕК" else "ДТЕК"

    val siteUrl: String get() =
        if (isCek) "$base/index.php/cpojivaham/vidkliuchennia/2-uncategorised/921-grafik-pogodinikh-vidklyuchen.html"
        else "$base/ua/shutdowns"

    companion object {
        fun of(k: String?) = entries.firstOrNull { it.key == k } ?: KYIV
    }
}

/** Запасний список, поки графік ще не завантажено (ДТЕК зараз публікує до 18 груп). */
val FALLBACK_GROUPS: List<String> = (1..9).flatMap { listOf("GPV$it.1", "GPV$it.2") }

private fun groupKey(g: String): List<Int> =
    g.removePrefix("GPV").split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }

val groupOrder: Comparator<String> = Comparator { a, b ->
    val ka = groupKey(a)
    val kb = groupKey(b)
    for (i in 0 until maxOf(ka.size, kb.size)) {
        val c = ka.getOrElse(i) { 0 }.compareTo(kb.getOrElse(i) { 0 })
        if (c != 0) return@Comparator c
    }
    a.compareTo(b)
}

/** Усі групи, які є в опублікованому графіку регіону (скільки ДТЕК опублікував — стільки й буде). */
fun groupsOf(days: Map<String, List<Day>>): List<String> =
    days.keys.filter { it.startsWith("GPV") }.sortedWith(groupOrder)

/** Нормалізує введену вручну групу: «14.1», «гр 14.1», «GPV14.1» → «GPV14.1». */
fun normalizeGroup(input: String): String? {
    val m = Regex("""(\d{1,2})\s*[.,]\s*(\d)""").find(input) ?: Regex("""^\s*(\d{1,2})\s*$""").find(input)
    return m?.let { if (it.groupValues.size > 2 && it.groupValues[2].isNotEmpty()) "GPV${it.groupValues[1]}.${it.groupValues[2]}" else "GPV${it.groupValues[1]}" }
}

@Volatile var gpvNames: Boolean = false

fun groupLabel(g: String): String = if (gpvNames) g else g.removePrefix("GPV")

/** Поточне відключення по будинку, яке повертає ДТЕК (аварійне / планове / стабілізаційне). */
data class Outage(val type: String, val start: String, val end: String) {
    fun toJson(): JSONObject = JSONObject().put("t", type).put("s", start).put("e", end)

    companion object {
        fun from(j: JSONObject?): Outage? =
            j?.let { Outage(it.optString("t"), it.optString("s"), it.optString("e")) }
    }
}

/** Місце, за яким стежимо: або просто група, або конкретна адреса (група визначається сайтом). */
data class Place(
    val id: String,
    val name: String,
    val region: Region,
    val byAddress: Boolean,
    val group: String,
    val city: String = "",
    val street: String = "",
    val house: String = "",
    val notify: Boolean = true,
    val outage: Outage? = null,
    /** Якщо група будинку змінилась — тут стара група (поки користувач не закриє банер). */
    val changedFrom: String? = null,
    val extraGroups: List<String> = emptyList(),
) {
    val address: String
        get() = listOf(city, street, house).filter { it.isNotBlank() }.joinToString(", ")

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("region", region.key)
        .put("byAddress", byAddress).put("group", group)
        .put("city", city).put("street", street).put("house", house)
        .put("notify", notify)
        .put("outage", outage?.toJson() ?: JSONObject.NULL)
        .put("changedFrom", changedFrom ?: JSONObject.NULL)
        .put("extra", JSONArray(extraGroups))

    companion object {
        fun from(j: JSONObject): Place = Place(
            id = j.getString("id"),
            name = j.optString("name"),
            region = Region.of(j.optString("region")),
            byAddress = j.optBoolean("byAddress"),
            group = j.optString("group"),
            city = j.optString("city"),
            street = j.optString("street"),
            house = j.optString("house"),
            notify = j.optBoolean("notify", true),
            outage = Outage.from(j.optJSONObject("outage")),
            changedFrom = j.optString("changedFrom").takeIf { it.isNotBlank() && it != "null" },
            extraGroups = j.optJSONArray("extra")?.let { a -> (0 until a.length()).map { a.getString(it) } }
                ?: emptyList(),
        )
    }
}

data class Settings(
    /** 0 — як у системі, 1 — світла, 2 — темна, 3 — чорна (AMOLED) */
    val theme: Int = 2,
    val accent: Int = 0,
    /** За скільки хвилин до відключення нагадувати (можна кілька). */
    val leads: List<Int> = listOf(10),
    /** Сповіщення в момент відключення. */
    val atStart: Boolean = true,
    /** За скільки хвилин до появи світла нагадувати (0 — ні). */
    val beforeOn: Int = 0,
    /** Сповіщення, коли світло має з'явитися. */
    val atEnd: Boolean = true,
    /** Сповіщати також про «можливі» відключення. */
    val notifyMaybe: Boolean = false,
    /** Показувати «можливі» як відключення. */
    val maybeAsOff: Boolean = false,
    val notifyChanges: Boolean = true,
    val notifyTomorrow: Boolean = true,
    val notifyGroupChange: Boolean = true,
    val refreshMin: Int = 15,
    val quiet: Boolean = false,
    val quietFrom: Int = 23,
    val quietTo: Int = 7,
    /** Шкала: 0 — погодинні сегменти, 1 — суцільна смуга. */
    val barStyle: Int = 0,
    /** Головний екран: 0 — шкали, 1 — список проміжків. */
    val homeView: Int = 0,
    val showTomorrow: Boolean = true,
    val showRanges: Boolean = true,
    val showStats: Boolean = true,
    /** Показувати назви груп як на сайті (GPV14.1). */
    val gpv: Boolean = false,
    /** Віджет: непрозорість фону 0..100 і тема. */
    val widgetAlpha: Int = 90,
    val widgetDark: Boolean = true,
    val widgetTomorrow: Boolean = true,
    /** Час: показувати хвилинний відлік («через 1 год 20 хв») чи лише годину. */
    val countdown: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("barStyle", barStyle).put("homeView", homeView).put("showTomorrow", showTomorrow)
        .put("showRanges", showRanges).put("showStats", showStats).put("gpv", gpv)
        .put("widgetAlpha", widgetAlpha).put("widgetDark", widgetDark).put("widgetTomorrow", widgetTomorrow)
        .put("countdown", countdown)
        .put("theme", theme).put("accent", accent).put("leads", JSONArray(leads))
        .put("atStart", atStart).put("beforeOn", beforeOn).put("atEnd", atEnd)
        .put("notifyMaybe", notifyMaybe).put("maybeAsOff", maybeAsOff)
        .put("notifyChanges", notifyChanges).put("notifyTomorrow", notifyTomorrow)
        .put("notifyGroupChange", notifyGroupChange).put("refreshMin", refreshMin)
        .put("quiet", quiet).put("quietFrom", quietFrom).put("quietTo", quietTo)

    fun inQuiet(hour: Int): Boolean {
        if (!quiet || quietFrom == quietTo) return false
        return if (quietFrom < quietTo) hour in quietFrom until quietTo
        else hour >= quietFrom || hour < quietTo
    }

    companion object {
        fun from(j: JSONObject?): Settings {
            if (j == null) return Settings()
            val d = Settings()
            return Settings(
                theme = j.optInt("theme", d.theme),
                accent = j.optInt("accent", d.accent),
                leads = j.optJSONArray("leads")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: d.leads,
                atStart = j.optBoolean("atStart", d.atStart),
                beforeOn = j.optInt("beforeOn", d.beforeOn),
                atEnd = j.optBoolean("atEnd", d.atEnd),
                notifyMaybe = j.optBoolean("notifyMaybe", d.notifyMaybe),
                maybeAsOff = j.optBoolean("maybeAsOff", d.maybeAsOff),
                notifyChanges = j.optBoolean("notifyChanges", d.notifyChanges),
                notifyTomorrow = j.optBoolean("notifyTomorrow", d.notifyTomorrow),
                notifyGroupChange = j.optBoolean("notifyGroupChange", d.notifyGroupChange),
                refreshMin = j.optInt("refreshMin", d.refreshMin),
                quiet = j.optBoolean("quiet", d.quiet),
                quietFrom = j.optInt("quietFrom", d.quietFrom),
                quietTo = j.optInt("quietTo", d.quietTo),
                barStyle = j.optInt("barStyle", d.barStyle),
                homeView = j.optInt("homeView", d.homeView),
                showTomorrow = j.optBoolean("showTomorrow", d.showTomorrow),
                showRanges = j.optBoolean("showRanges", d.showRanges),
                showStats = j.optBoolean("showStats", d.showStats),
                gpv = j.optBoolean("gpv", d.gpv),
                widgetAlpha = j.optInt("widgetAlpha", d.widgetAlpha),
                widgetDark = j.optBoolean("widgetDark", d.widgetDark),
                widgetTomorrow = j.optBoolean("widgetTomorrow", d.widgetTomorrow),
                countdown = j.optBoolean("countdown", d.countdown),
            )
        }
    }
}

class DtekException(msg: String) : Exception(msg)
