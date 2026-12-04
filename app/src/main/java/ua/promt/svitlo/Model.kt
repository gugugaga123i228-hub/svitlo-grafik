package ua.promt.svitlo

import org.json.JSONArray
import org.json.JSONObject

/** Область, у якій обирають постачальника. */
enum class Area(val title: String) {
    KYIV_CITY("м. Київ"),
    VINNYTSIA("Вінницька область"),
    VOLYN("Волинська область"),
    DNIPRO("Дніпропетровська область"),
    DONETSK("Донецька область"),
    ZHYTOMYR("Житомирська область"),
    ZAKARPATTIA("Закарпатська область"),
    ZAPORIZHZHIA("Запорізька область"),
    IVANO_FRANKIVSK("Івано-Франківська область"),
    KYIV("Київська область"),
    KIROVOHRAD("Кіровоградська область"),
    LUHANSK("Луганська область"),
    LVIV("Львівська область"),
    MYKOLAIV("Миколаївська область"),
    ODESA("Одеська область"),
    POLTAVA("Полтавська область"),
    RIVNE("Рівненська область"),
    SUMY("Сумська область"),
    TERNOPIL("Тернопільська область"),
    KHARKIV("Харківська область"),
    KHERSON("Херсонська область"),
    KHMELNYTSKYI("Хмельницька область"),
    CHERKASY("Черкаська область"),
    CHERNIVTSI("Чернівецька область"),
    CHERNIHIV("Чернігівська область"),
}

/** Звідки береться графік. */
enum class Src(val label: String, val official: Boolean = true) {
    YASNO("API YASNO (ДТЕК)"),
    DTEK_PAGE("сайт ДТЕК"),
    MIRROR("відкрита копія графіка ДТЕК (outage-data-ua)", official = false),
    CEK("сайт ЦЕК"),
    LOE("API Львівобленерго"),
    MYKOLAIV("API Миколаївобленерго"),
    PRYKARPATTIA("API Прикарпаттяобленерго"),
    RIVNE("сайт Рівнеобленерго"),
    CHERKASY("сайт Черкасиобленерго"),
    ZHYTOMYR("сайт Житомиробленерго"),
    ZOE("сайт Запоріжжяобленерго"),
    CHERNIVTSI("сайт Чернівціобленерго"),
    POLTAVA("сайт Полтаваобленерго"),
    KHARKIV_TG("Telegram-канал Харківобленерго"),
    KIROVOHRAD_TG("Telegram-канали Кіровоградобленерго"),
}

/** Як знайти групу за адресою. */
enum class Addr { NONE, DTEK, YASNO, CEK }

private const val NOT_PUBLISHED = "Оператор не публікує графіків погодинних відключень у відкритому доступі."

/**
 * Оператор мереж (постачальник графіка). Назва «Region» лишилась з першої версії:
 * ключі (key) зберігаються в даних користувача, їх не можна міняти.
 */
enum class Region(
    val key: String,
    val area: Area,
    val supplier: String,
    val short: String,
    val site: String,
    val sources: List<Src> = emptyList(),
    val addr: Addr = Addr.NONE,
    val hasCities: Boolean = true,
    val dtek: String? = null,
    val yasno: Pair<Int, Int>? = null,
    val mirror: String? = null,
    val note: String? = null,
) {
    KYIV(
        "kem", Area.KYIV_CITY, "ПрАТ «ДТЕК Київські електромережі»", "ДТЕК", "https://www.dtek-kem.com.ua/ua/shutdowns",
        listOf(Src.YASNO, Src.MIRROR), Addr.YASNO, hasCities = false, dtek = "kem", yasno = 25 to 902, mirror = "kyiv",
    ),
    KYIV_OBL(
        "krem", Area.KYIV, "ПрАТ «ДТЕК Київські регіональні електромережі»", "ДТЕК", "https://www.dtek-krem.com.ua/ua/shutdowns",
        listOf(Src.DTEK_PAGE, Src.MIRROR), Addr.DTEK, dtek = "krem", mirror = "kyiv-region",
    ),
    DNIPRO(
        "dnem", Area.DNIPRO, "ПрАТ «ДТЕК Дніпровські електромережі»", "ДТЕК", "https://www.dtek-dnem.com.ua/ua/shutdowns",
        listOf(Src.YASNO, Src.DTEK_PAGE, Src.MIRROR), Addr.YASNO, dtek = "dnem", yasno = 3 to 301, mirror = "dnipro",
    ),
    CEK(
        "cek", Area.DNIPRO, "АТ «ЦЕК»", "ЦЕК",
        "https://cek.dp.ua/index.php/cpojivaham/vidkliuchennia/2-uncategorised/921-grafik-pogodinikh-vidklyuchen.html",
        listOf(Src.YASNO, Src.CEK), Addr.CEK, yasno = 3 to 303,
    ),
    ODESA(
        "oem", Area.ODESA, "ПрАТ «ДТЕК Одеські електромережі»", "ДТЕК", "https://www.dtek-oem.com.ua/ua/shutdowns",
        listOf(Src.DTEK_PAGE, Src.MIRROR), Addr.DTEK, dtek = "oem", mirror = "odesa",
    ),
    DONETSK("dem", Area.DONETSK, "ПрАТ «ДТЕК Донецькі електромережі»", "ДТЕК", "https://www.dtek-dem.com.ua/ua/shutdowns", note = NOT_PUBLISHED),
    LVIV("loe", Area.LVIV, "Львівобленерго", "ЛОЕ", "https://poweron.loe.lviv.ua", listOf(Src.LOE)),
    MYKOLAIV("mkoe", Area.MYKOLAIV, "Миколаївобленерго", "МОЕ", "https://off.energy.mk.ua", listOf(Src.MYKOLAIV)),
    IVANO_FRANKIVSK("pkoe", Area.IVANO_FRANKIVSK, "Прикарпаттяобленерго", "ПОЕ", "https://svitlo.oe.if.ua", listOf(Src.PRYKARPATTIA)),
    RIVNE("roe", Area.RIVNE, "Рівнеобленерго", "РОЕ", "https://www.roe.vsei.ua/disconnections", listOf(Src.RIVNE)),
    CHERKASY("choe", Area.CHERKASY, "Черкасиобленерго", "ЧОЕ", "https://www.cherkasyoblenergo.com", listOf(Src.CHERKASY)),
    ZHYTOMYR("ztoe", Area.ZHYTOMYR, "Житомиробленерго", "ЖОЕ", "https://www.ztoe.com.ua/unhooking-search.php", listOf(Src.ZHYTOMYR)),
    ZAPORIZHZHIA("zoe", Area.ZAPORIZHZHIA, "Запоріжжяобленерго", "ЗОЕ", "https://www.zoe.com.ua/outage/", listOf(Src.ZOE)),
    CHERNIVTSI("cvoe", Area.CHERNIVTSI, "Чернівціобленерго", "ЧвОЕ", "https://oblenergo.cv.ua/shutdowns/", listOf(Src.CHERNIVTSI)),
    POLTAVA("poe", Area.POLTAVA, "Полтаваобленерго", "ПолОЕ", "https://www.poe.pl.ua/disconnection/power-outages/", listOf(Src.POLTAVA)),
    KHARKIV("khoe", Area.KHARKIV, "Харківобленерго", "ХОЕ", "https://t.me/s/kharkivenergy", listOf(Src.KHARKIV_TG)),
    KIROVOHRAD("kroe", Area.KIROVOHRAD, "Кіровоградобленерго", "КОЕ", "https://kiroe.com.ua/electricity-blackout", listOf(Src.KIROVOHRAD_TG)),
    VINNYTSIA(
        "voe", Area.VINNYTSIA, "Вінницяобленерго", "ВОЕ", "https://disconnection.voe.com.ua/",
        note = "Графік є лише на сайті disconnection.voe.com.ua, закритому від автоматичних запитів.",
    ),
    VOLYN(
        "vol", Area.VOLYN, "Волиньобленерго", "ВолОЕ",
        "https://energy.volyn.ua/spozhyvacham/perervy-u-elektropostachanni/hrafik-vidkliuchen/",
        note = "Графік публікується лише картинкою — автоматично прочитати його поки не можна.",
    ),
    ZAKARPATTIA(
        "zak", Area.ZAKARPATTIA, "Закарпаттяобленерго", "ЗкОЕ",
        "https://zakarpat.energy/customers/break-in-electricity-supply/schedule/",
        note = "Графік публікується лише картинкою — автоматично прочитати його поки не можна.",
    ),
    TERNOPIL(
        "toe", Area.TERNOPIL, "Тернопільобленерго", "ТОЕ", "https://poweron.toe.com.ua",
        note = "Графік показується лише для конкретної адреси на сайті оператора — підтримку додамо згодом.",
    ),
    KHMELNYTSKYI(
        "hoe", Area.KHMELNYTSKYI, "Хмельницькобленерго", "ХмОЕ", "https://hoe.com.ua/page/pogodinni-vidkljuchennja",
        note = "Графік публікується картинкою — автоматично прочитати його поки не можна.",
    ),
    SUMY(
        "soe", Area.SUMY, "Сумиобленерго", "СОЕ", "https://www.soe.com.ua/consumers/shutdowns",
        note = "Сумиобленерго закрив свій API для сторонніх застосунків. Графік — на сайті soe.com.ua.",
    ),
    CHERNIHIV(
        "cgoe", Area.CHERNIHIV, "Чернігівобленерго", "ЧгОЕ", "https://chernihivoblenergo.com.ua/blackouts",
        note = "Години відключень публікуються лише картинкою — автоматично прочитати їх поки не можна.",
    ),
    KHERSON("ksoe", Area.KHERSON, "Херсонобленерго", "ХсОЕ", "https://ksoe.com.ua", note = "Графік доступний лише в особистому кабінеті оператора."),
    LUHANSK("leo", Area.LUHANSK, "Луганське енергетичне об'єднання", "ЛЕО", "", note = NOT_PUBLISHED);

    val available: Boolean get() = sources.isNotEmpty()
    val base: String get() = if (dtek != null) "https://www.dtek-$dtek.com.ua" else site
    val siteUrl: String get() = site
    val isCek: Boolean get() = this == CEK

    /** Назва для списків: область, а якщо в області кілька операторів — ще й оператор. */
    val title: String
        get() = if (entries.count { it.area == area } > 1) "${area.title} · $short" else area.title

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
