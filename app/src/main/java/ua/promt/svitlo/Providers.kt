package ua.promt.svitlo

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.TreeMap

/*
 * Парсери графіків обленерго. Формати джерел вивчено за відкритим проєктом
 * fastiuk/ukraine-energy-monitor (MIT) — код тут написаний окремо під Android.
 */

// ---------------------------------------------------------------- HTTP

object Http {
    /** Застосунок чесно представляється своєю назвою. Якщо джерело таких не пускає — беремо запасне. */
    const val UA = "SvitloGrafik/2.0 (Android; +https://github.com/gugugaga123i228-hub/svitlo-grafik)"

    fun get(url: String, accept: String = "*/*", charset: Charset? = null): String = request(url, null, accept, charset, UA)

    fun post(url: String, form: List<Pair<String, String>>, accept: String = "*/*"): String = request(url, form, accept, null, UA)

    private fun request(url: String, form: List<Pair<String, String>>?, accept: String, charset: Charset?, ua: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", ua)
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("Accept-Language", "uk-UA,uk;q=0.9")
        if (form != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            c.setRequestProperty("X-Requested-With", "XMLHttpRequest")
            val body = form.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        if (code !in 200..299) throw DtekException("сервер відповів $code")
        val bytes = c.inputStream.use { it.readBytes() }
        if (bytes.size > 12 * 1024 * 1024) throw DtekException("завелика відповідь")
        val cs = charset ?: c.contentType?.let { Regex("(?iu)charset=([\\w-]+)").find(it)?.groupValues?.get(1) }
            ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        return String(bytes, cs)
    }
}

// ---------------------------------------------------------------- побудова графіка

/** Збирає графік по днях і групах і віддає його у форматі DisconSchedule.fact. */
class FactBuilder {
    private val days = TreeMap<LocalDate, LinkedHashMap<String, Array<Slot>>>()

    val isEmpty: Boolean get() = days.isEmpty()
    fun has(date: LocalDate) = days.containsKey(date)
    fun groups(date: LocalDate): Set<String> = days[date]?.keys ?: emptySet()

    /** Група без відключень (якщо ще не задана). */
    fun on(date: LocalDate, group: String) {
        days.getOrPut(date) { LinkedHashMap() }.getOrPut(key(group)) { Array(48) { Slot.ON } }
    }

    fun slots(date: LocalDate, group: String, slots: Array<Slot>) {
        days.getOrPut(date) { LinkedHashMap() }[key(group)] = slots
    }

    /** Проміжки у хвилинах доби (0..1440). Пів години вважається відключеною, якщо перетин ≥ 15 хв. */
    fun ranges(date: LocalDate, group: String, ranges: List<Pair<Int, Int>>, kind: Slot = Slot.OFF) {
        val arr = days.getOrPut(date) { LinkedHashMap() }.getOrPut(key(group)) { Array(48) { Slot.ON } }
        for (i in 0 until 48) {
            val s = i * 30
            val overlap = ranges.sumOf { (a, b) -> maxOf(0, minOf(b, s + 30) - maxOf(a, s)) }
            if (overlap >= 15 && arr[i] != Slot.OFF) arr[i] = kind
        }
    }

    /** Усім стандартним групам дня, яких немає в переліку, — «світло є». */
    fun fillStandard(date: LocalDate) = STANDARD.forEach { on(date, it) }

    fun clearDay(date: LocalDate) { days.remove(date) }

    fun build(update: String = Sched.now().format(UPD), window: Boolean = true): JSONObject {
        val data = JSONObject()
        val t = Sched.today()
        for ((date, groups) in days) {
            if (window && (date.isBefore(t.minusDays(1)) || date.isAfter(t.plusDays(2)))) continue
            val g = JSONObject()
            for ((name, slots) in groups) {
                val h = JSONObject()
                for (hr in 1..24) h.put(hr.toString(), status(slots[(hr - 1) * 2], slots[(hr - 1) * 2 + 1]))
                g.put(name, h)
            }
            data.put(date.atStartOfDay(Sched.TZ).toEpochSecond().toString(), g)
        }
        return JSONObject().put("data", data).put("update", update)
    }

    companion object {
        val UPD: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
        val STANDARD = (1..6).flatMap { listOf("$it.1", "$it.2") }

        fun key(group: String): String = if (group.startsWith("GPV")) group else "GPV$group"

        fun status(a: Slot, b: Slot): String = when {
            a == Slot.ON && b == Slot.ON -> "yes"
            a == Slot.OFF && b == Slot.OFF -> "no"
            a == Slot.OFF && b == Slot.ON -> "first"
            a == Slot.ON && b == Slot.OFF -> "second"
            a == Slot.MAYBE && b == Slot.MAYBE -> "maybe"
            a == Slot.MAYBE && b == Slot.ON -> "mfirst"
            a == Slot.ON && b == Slot.MAYBE -> "msecond"
            else -> "no" // відключення + «можливо» в одній годині — показуємо як відключення
        }
    }
}

// ---------------------------------------------------------------- текстові графіки

object TextSched {
    private val MONTHS = listOf(
        "січ", "лют", "берез", "квіт", "трав", "черв", "лип", "серп", "верес", "жовт", "листоп", "груд",
    )

    /** HTML → текст з переносами рядків. */
    fun text(html: String): String = html
        .replace(Regex("(?iu)<br\\s*/?>|</p>|</div>|</li>|</tr>|</h\\d>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&laquo;", "«").replace("&raquo;", "»")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: "" }
        .replace(Regex("[ \\t\\u00A0]+"), " ")

    fun minutes(h: String, m: String): Int = (h.toInt() * 60 + m.toInt()).coerceIn(0, 1440)

    private val TIME_RANGE = Regex("""(?iu)(\d{1,2})\s*:\s*(\d{2})\s*(?:[-–—]|до)\s*(\d{1,2})\s*:\s*(\d{2})""")
    private val GROUP = Regex("""(?<![\d.:,])(\d{1,2})\s*\.\s*(\d)(?!\d)(?!\s*:\s*\d{2}\s*[-–—])""")

    /**
     * «1.1: 10:00-12:00, 16:00-18:00  1.2 з 08:00 до 10:00 ...» → група → проміжки.
     * Групи, що згадані без годин, вважаються без відключень (порожній список).
     */
    fun groupRanges(raw: String): Map<String, List<Pair<Int, Int>>> {
        // склеюємо зламані розміткою числа: «0 2 :00» → «02:00», «10 :00» → «10:00»
        var t = raw.replace(Regex("""(?<=\d)\s+(?=\d\s*:)"""), "").replace(Regex("""(\d)\s+:"""), "$1:")
        t = t.replace(Regex("""(\d{1,2}:\d{2})\s*до\s*(\d{1,2}:\d{2})"""), "$1-$2")
        data class Tok(val pos: Int, val end: Int, val group: String?, val range: Pair<Int, Int>?)
        val toks = ArrayList<Tok>()
        TIME_RANGE.findAll(t).forEach { m ->
            val a = minutes(m.groupValues[1], m.groupValues[2])
            var b = minutes(m.groupValues[3], m.groupValues[4])
            if (b <= a) b = 1440 // через північ — до кінця доби
            toks += Tok(m.range.first, m.range.last, null, a to b)
        }
        GROUP.findAll(t).forEach { m ->
            if (toks.none { it.range != null && m.range.first >= it.pos && m.range.first <= it.end }) {
                toks += Tok(m.range.first, m.range.last, "${m.groupValues[1].toInt()}.${m.groupValues[2]}", null)
            }
        }
        toks.sortBy { it.pos }
        val out = LinkedHashMap<String, MutableList<Pair<Int, Int>>>()
        var cur: String? = null
        for (tk in toks) {
            if (tk.group != null) {
                cur = tk.group
                out.getOrPut(cur) { ArrayList() }
            } else if (cur != null) out[cur]!!.add(tk.range!!)
        }
        return out
    }

    /** «17 жовтня», «4 грудня» → дата, найближча до сьогодні. */
    fun dayMonth(text: String, today: LocalDate = Sched.today()): LocalDate? {
        val m = Regex("""(?<!\d)(\d{1,2})\s+(січ\w*|лют\w*|берез\w*|квіт\w*|трав\w*|черв\w*|лип\w*|серп\w*|верес\w*|жовт\w*|листоп\w*|груд\w*)""")
            .find(text.lowercase()) ?: return null
        val month = MONTHS.indexOfFirst { m.groupValues[2].lowercase().startsWith(it) } + 1
        if (month <= 0) return null
        val day = m.groupValues[1].toInt()
        return listOf(today.year - 1, today.year, today.year + 1)
            .mapNotNull { y -> runCatching { LocalDate.of(y, month, day) }.getOrNull() }
            .minByOrNull { kotlin.math.abs(it.toEpochDay() - today.toEpochDay()) }
    }

    fun dmy(text: String): LocalDate? = Regex("""(?<!\d)(\d{1,2})\.(\d{1,2})\.(\d{4})""").find(text)?.let {
        runCatching { LocalDate.of(it.groupValues[3].toInt(), it.groupValues[2].toInt(), it.groupValues[1].toInt()) }.getOrNull()
    }
}

// ---------------------------------------------------------------- джерела

object Providers {
    private val today get() = Sched.today()

    fun fetch(src: Src, r: Region): JSONObject = when (src) {
        Src.YASNO -> yasno(r)
        Src.MIRROR -> mirror(r)
        Src.LOE -> loe()
        Src.MYKOLAIV -> mykolaiv()
        Src.PRYKARPATTIA -> prykarpattia()
        Src.RIVNE -> rivne(Http.get("https://www.roe.vsei.ua/disconnections", "text/html"))
        Src.CHERKASY -> cherkasy()
        Src.ZHYTOMYR -> zhytomyr(Http.get("https://www.ztoe.com.ua/unhooking-search.php", "text/html", Charset.forName("windows-1251")))
        Src.ZOE -> zoe(Http.get("https://www.zoe.com.ua/outage/", "text/html"))
        Src.CHERNIVTSI -> chernivtsi()
        Src.POLTAVA -> poltava()
        Src.KHARKIV_TG -> telegramKharkiv(Http.get("https://t.me/s/kharkivenergy", "text/html"))
        Src.KIROVOHRAD_TG -> telegramKirovohrad()
        Src.DTEK_PAGE, Src.CEK -> throw IllegalStateException("handled in Sources")
    }

    /** Тести можуть вимкнути відсікання старих днів. */
    var window = true

    private fun result(b: FactBuilder): JSONObject {
        if (b.isEmpty) throw DtekException("графік не опубліковано або формат змінився")
        val f = b.build(window = window)
        if (f.getJSONObject("data").length() == 0) throw DtekException("немає графіка на сьогодні чи завтра")
        return f
    }

    // ---- YASNO

    const val YASNO = "https://app.yasno.ua/api/blackout-service/public/shutdowns"

    fun yasno(r: Region): JSONObject {
        val (reg, dso) = r.yasno ?: throw DtekException("немає YASNO")
        return parseYasno(JSONObject(Http.get("$YASNO/regions/$reg/dsos/$dso/planned-outages", "application/json")))
    }

    fun parseYasno(o: JSONObject): JSONObject {
        val b = FactBuilder()
        for (g in o.keys()) {
            if (!Regex("""\d{1,3}\.\d{1,2}""").matches(g)) continue
            val entry = o.optJSONObject(g) ?: continue
            for (k in listOf("today", "tomorrow")) {
                val e = entry.optJSONObject(k) ?: continue
                val date = runCatching { LocalDate.parse(e.optString("date").take(10)) }.getOrNull() ?: continue
                when (e.optString("status")) {
                    "NoOutages" -> b.on(date, g)
                    "ScheduleApplies" -> {
                        val arr = Array(48) { Slot.ON }
                        val slots = e.optJSONArray("slots") ?: JSONArray()
                        for (i in 0 until 48) {
                            val mid = i * 30 + 15
                            for (j in 0 until slots.length()) {
                                val s = slots.optJSONObject(j) ?: continue
                                if (mid >= s.optInt("start") && mid < s.optInt("end")) {
                                    val t = s.optString("type")
                                    arr[i] = when {
                                        t == "Definite" -> Slot.OFF
                                        t.startsWith("Possib") || t.startsWith("Probab") -> Slot.MAYBE
                                        else -> Slot.ON
                                    }
                                }
                            }
                        }
                        b.slots(date, g, arr)
                    }
                }
            }
        }
        return result(b)
    }

    // ---- відкрита копія графіків ДТЕК (github.com/Baskerville42/outage-data-ua, MIT)

    fun mirror(r: Region): JSONObject {
        val name = r.mirror ?: throw DtekException("немає копії")
        val o = JSONObject(Http.get("https://raw.githubusercontent.com/Baskerville42/outage-data-ua/main/data/$name.json", "application/json"))
        val fact = o.optJSONObject("fact") ?: throw DtekException("у копії немає графіка")
        if (!fact.has("update")) fact.put("update", o.optString("lastUpdated"))
        return fact
    }

    // ---- Львівобленерго: текст «Група 1.1. Електроенергії немає з 20:00 до 22:30.»

    fun loe(): JSONObject {
        val body = Http.get("https://api.loe.lviv.ua/api/menus?page=1&type=photo-grafic&_=${System.currentTimeMillis() / 1000}", "application/ld+json")
        return parseLoe(body)
    }

    fun parseLoe(json: String): JSONObject {
        val htmls = ArrayList<String>()
        fun walk(v: Any?) {
            when (v) {
                is JSONObject -> v.keys().forEach { k -> val x = v.opt(k); if (k == "rawHtml" && x is String) htmls += x else walk(x) }
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
            }
        }
        walk(org.json.JSONTokener(json).nextValue())
        val b = FactBuilder()
        for (h in htmls) {
            val t = TextSched.text(h)
            val date = Regex("""на\s+(\d{1,2}\.\d{1,2}\.\d{4})""").find(t)?.let { TextSched.dmy(it.value) } ?: continue
            if (b.has(date)) continue // перший (найновіший) блок для дня виграє
            val groups = TextSched.groupRanges(t)
            if (groups.isEmpty()) continue
            groups.forEach { (g, rs) -> b.ranges(date, g, rs) }
        }
        return result(b)
    }

    // ---- Миколаївобленерго

    fun mykolaiv(): JSONObject {
        val base = "https://off.energy.mk.ua/api"
        return parseMykolaiv(
            Http.get("$base/outage-queue/by-type/3", "application/json"),
            Http.get("$base/schedule/time-series", "application/json"),
            Http.get("$base/v2/schedule/active", "application/json"),
        )
    }

    fun parseMykolaiv(queuesJson: String, seriesJson: String, activeJson: String): JSONObject {
        val queues = JSONArray(queuesJson).let { a -> (0 until a.length()).associate { a.getJSONObject(it).let { q -> q.optInt("id") to q.optString("name") } } }
        val series = JSONArray(seriesJson).let { a ->
            (0 until a.length()).associate {
                val s = a.getJSONObject(it)
                val p = s.optString("start").split(":")
                s.optInt("id") to ((p[0].toInt() * 60 + p[1].toInt()) / 30)
            }
        }
        val active = JSONArray(activeJson)
        val b = FactBuilder()
        for (i in 0 until active.length()) {
            val day = active.getJSONObject(i)
            val date = runCatching { Instant.parse(day.optString("from").replace(Regex("\\.\\d+Z$"), "Z")).atZone(Sched.TZ).plusHours(1).toLocalDate() }.getOrNull() ?: continue
            val arrs = HashMap<String, Array<Slot>>()
            queues.values.filter { Regex("""\d{1,2}\.\d""").matches(it) }.forEach { arrs[it] = Array(48) { Slot.ON } }
            val ser = day.optJSONArray("series") ?: JSONArray()
            for (j in 0 until ser.length()) {
                val s = ser.getJSONObject(j)
                val q = queues[s.optInt("outage_queue_id")] ?: continue
                val idx = series[s.optInt("time_series_id")] ?: continue
                if (idx !in 0 until 48) continue
                val arr = arrs.getOrPut(q) { Array(48) { Slot.ON } }
                arr[idx] = when (s.optString("type")) {
                    "OFF", "SURE_OFF" -> Slot.OFF
                    "PROBABLY_OFF" -> Slot.MAYBE
                    else -> Slot.ON
                }
            }
            arrs.forEach { (g, a) -> b.slots(date, g, a) }
        }
        return result(b)
    }

    // ---- Прикарпаттяобленерго

    fun prykarpattia(): JSONObject {
        val b = FactBuilder()
        val got = HashSet<String>()
        for (q in FactBuilder.STANDARD) {
            if (q in got) continue
            val arr = runCatching { JSONArray(Http.get("https://be-svitlo.oe.if.ua/schedule-by-queue?queue=$q", "application/json")) }.getOrNull() ?: continue
            got += parsePrykarpattia(arr, b)
        }
        return result(b)
    }

    fun parsePrykarpattia(arr: JSONArray, b: FactBuilder): Set<String> {
        val got = HashSet<String>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val date = TextSched.dmy(d.optString("eventDate")) ?: continue
            val qs = d.optJSONObject("queues") ?: continue
            for (q in qs.keys()) {
                val list = qs.optJSONArray(q) ?: continue
                val ranges = (0 until list.length()).mapNotNull { j ->
                    val it = list.optJSONObject(j) ?: return@mapNotNull null
                    val f = it.optString("from").split(":"); val t = it.optString("to").split(":")
                    if (f.size < 2 || t.size < 2) null else {
                        val a = TextSched.minutes(f[0], f[1]); var e = TextSched.minutes(t[0], t[1]); if (e <= a) e = 1440; a to e
                    }
                }
                b.on(date, q)
                b.ranges(date, q, ranges)
                got += q
            }
        }
        return got
    }

    // ---- Рівнеобленерго: таблиця «дата | 1.1 | 1.2 ...»

    fun rivne(html: String): JSONObject {
        val i = html.indexOf("fetched-data-container")
        val t = if (i >= 0) html.substring(i) else html
        val rows = Regex("<tr[^>]*>(.*?)</tr>", RegexOption.DOT_MATCHES_ALL).findAll(t).map { it.groupValues[1] }.toList()
        val cell = Regex("<td[^>]*>(.*?)</td>", RegexOption.DOT_MATCHES_ALL)
        var header: List<String>? = null
        val b = FactBuilder()
        for (row in rows) {
            val cells = cell.findAll(row).map { TextSched.text(it.groupValues[1]).trim() }.toList()
            if (cells.isEmpty()) continue
            val groups = cells.map { Regex("""^\d\.\d$""").find(it)?.value }
            if (groups.count { it != null } >= 6) { header = groups.filterNotNull(); continue }
            val date = TextSched.dmy(cells.first()) ?: continue
            val h = header ?: continue
            val rest = cells.drop(1)
            if (rest.size < h.size) continue
            h.forEachIndexed { k, g ->
                val c = rest[k]
                if (c.contains("Очікується", true)) return@forEachIndexed
                b.on(date, g)
                b.ranges(date, g, TextSched.groupRanges("$g $c")[g].orEmpty())
            }
        }
        return result(b)
    }

    // ---- Черкасиобленерго: пости CMS «Графік погодинних відключень (ГПВ) на 4 грудня»

    fun cherkasy(): JSONObject {
        val base = "https://www.cherkasyoblenergo.com/api/v1/posts"
        val list = JSONObject(Http.get("$base/main?lang=uk&limit=60", "application/json")).optJSONArray("data") ?: JSONArray()
        val b = FactBuilder()
        val want = setOf(today, today.plusDays(1))
        for (i in 0 until list.length()) {
            val p = list.optJSONObject(i) ?: continue
            val title = p.optString("title")
            if (!title.contains("ГПВ") && !title.contains("погодинних відключень", true)) continue
            if (title.contains("ГОП") || title.contains("промисловості", true)) continue
            val date = TextSched.dayMonth(title) ?: continue
            if (date !in want || b.has(date)) continue
            val post = runCatching { JSONObject(Http.get("$base/${p.optString("slug")}?lang=uk", "application/json")) }.getOrNull() ?: continue
            parseTextDay(TextSched.text(post.optJSONObject("data")?.optString("content") ?: ""), date, b)
        }
        return result(b)
    }

    /** Текст графіка на один день → у builder. Порожньо — нічого не додаємо. */
    fun parseTextDay(text: String, date: LocalDate, b: FactBuilder) {
        val groups = TextSched.groupRanges(text)
        if (groups.isEmpty()) {
            if (Regex("(?iu)не\\s+заплановані|не\\s+застосовуватимуться|не\\s+застосовуються|не\\s+діятимуть").containsMatchIn(text)) {
                b.fillStandard(date)
            }
            return
        }
        b.fillStandard(date) // групи, яких немає в переліку, — без відключень
        groups.forEach { (g, rs) -> b.ranges(date, g, rs) }
    }

    // ---- Житомиробленерго: кольорова таблиця (windows-1251)

    fun zhytomyr(html: String): JSONObject {
        val b = FactBuilder()
        val heads = Regex("""colspan="48"[^>]*>\s*<b[^>]*>(\d{2}\.\d{2}\.\d{4})</b>""").findAll(html).toList()
        if (heads.isEmpty() && html.contains("наразі не діють")) {
            if (!html.contains("аварійн")) b.fillStandard(today)
            return result(b)
        }
        heads.forEachIndexed { k, h ->
            val date = TextSched.dmy(h.groupValues[1]) ?: return@forEachIndexed
            val end = heads.getOrNull(k + 1)?.range?.first ?: html.length
            val sec = html.substring(h.range.last, end)
            val labels = Regex("""<b[^>]*>(\d\.\d)</b></a>""").findAll(sec).toList()
            labels.forEachIndexed { li, lm ->
                val stop = labels.getOrNull(li + 1)?.range?.first ?: sec.length
                val colors = Regex("""background:\s*(#[0-9a-fA-F]{6}|white)""").findAll(sec.substring(lm.range.last, stop))
                    .map { it.groupValues[1].lowercase() }.take(48).toList()
                if (colors.size == 48) b.slots(date, lm.groupValues[1], Array(48) { if (colors[it] == "#ffffff" || colors[it] == "white") Slot.ON else Slot.OFF })
            }
        }
        return result(b)
    }

    // ---- Запоріжжяобленерго: статті «ОНОВЛЕНО ГПВ НА 17 ЖОВТНЯ ...»

    fun zoe(html: String): JSONObject {
        val b = FactBuilder()
        val arts = html.split(Regex("(?iu)<article")).drop(1)
        for (a in arts) {
            val title = Regex("<h2[^>]*>(.*?)</h2>", RegexOption.DOT_MATCHES_ALL).find(a)?.groupValues?.get(1)?.let { TextSched.text(it) } ?: continue
            if (Regex("(?iu)ПРОМИСЛОВ|БІЗНЕС").containsMatchIn(title)) continue
            if (!Regex("(?iu)ГПВ|ПОГОДИНН").containsMatchIn(title)) continue
            val date = TextSched.dayMonth(title) ?: continue
            if (b.has(date)) continue // новіші статті вище
            val body = TextSched.text(a)
            if (Regex("(?iu)НЕ\\s+ЗАПЛАНОВАН").containsMatchIn(title)) { b.fillStandard(date); continue }
            parseTextDay(body.substringAfter(title), date, b)
        }
        return result(b)
    }

    // ---- Чернівціобленерго: сітка «з/в/мз» для 12 груп

    fun chernivtsi(): JSONObject {
        val b = FactBuilder()
        val base = "https://oblenergo.cv.ua/shutdowns/"
        parseChernivtsi(Http.get(base, "text/html"), b)
        runCatching { parseChernivtsi(Http.get("$base?next", "text/html"), b) }
        return result(b)
    }

    fun parseChernivtsi(html: String, b: FactBuilder) {
        val date = Regex("""id="gsv_t"[^>]*>\s*<div>\s*<b>(\d{2}\.\d{2}\.\d{4})</b>""").find(html)?.let { TextSched.dmy(it.groupValues[1]) } ?: return
        if (b.has(date)) return
        Regex("""id="inf(\d{1,2})"[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL).findAll(html).forEach { m ->
            val cells = Regex("<u>(.*?)</u>").findAll(m.groupValues[2]).map { it.groupValues[1].trim().lowercase() }.toList()
            if (cells.size < 48) return@forEach
            b.slots(date, m.groupValues[1], Array(48) {
                when (cells[it]) {
                    "в" -> Slot.OFF
                    "мз", "мв" -> Slot.MAYBE
                    else -> Slot.ON
                }
            })
        }
    }

    // ---- Полтаваобленерго: POST з датою → таблиця gpv-table

    fun poltava(): JSONObject {
        val b = FactBuilder()
        for (d in listOf(today, today.plusDays(1))) {
            val body = runCatching {
                Http.post(
                    "https://www.poe.pl.ua/customs/newgpv-info.php",
                    listOf("seldate" to "{\"date_in\":\"${d.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))}\"}"),
                    "text/html",
                )
            }.getOrNull() ?: continue
            parsePoltava(body, d, b)
        }
        return result(b)
    }

    fun parsePoltava(html: String, date: LocalDate, b: FactBuilder) {
        val t = html.substringAfter("class=\"gpv-table", "")
        if (t.isEmpty()) return
        val body = t.substringBefore("</table>")
        val labels = Regex("""<td class="gpv-q"[^>]*>\s*(\d\.\d)\s*</td>""").findAll(body).toList()
        labels.forEachIndexed { k, lm ->
            val stop = labels.getOrNull(k + 1)?.range?.first ?: body.length
            val cls = Regex("""class="gpv-c([^"]*)"""").findAll(body.substring(lm.range.last, stop)).map { it.groupValues[1] }.take(48).toList()
            if (cls.size == 48) b.slots(date, lm.groupValues[1], Array(48) {
                when {
                    "gpv-s2" in cls[it] -> Slot.OFF
                    "gpv-s3" in cls[it] -> Slot.MAYBE
                    else -> Slot.ON
                }
            })
        }
    }

    // ---- Telegram (публічна веб-версія t.me/s/<канал>)

    data class TgPost(val time: ZonedDateTime?, val text: String)

    fun tgPosts(html: String): List<TgPost> =
        html.split("tgme_widget_message_wrap").drop(1).mapNotNull { part ->
            val txt = Regex("""tgme_widget_message_text[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL).find(part)?.groupValues?.get(1)
                ?: return@mapNotNull null
            val time = Regex("""<time datetime="([^"]+)"""").find(part)?.groupValues?.get(1)
                ?.let { runCatching { ZonedDateTime.parse(it).withZoneSameInstant(Sched.TZ) }.getOrNull() }
            TgPost(time, TextSched.text(txt))
        }

    fun telegramKharkiv(html: String): JSONObject {
        val b = FactBuilder()
        // пости йдуть від старих до нових: новіший пост для дня замінює старіший
        for (p in tgPosts(html)) {
            if (!Regex("(?iu)погодинних\\s+відключень|ГПВ").containsMatchIn(p.text)) continue
            val date = TextSched.dayMonth(p.text, p.time?.toLocalDate() ?: today) ?: continue
            val groups = TextSched.groupRanges(p.text.substringAfter("перемикання", p.text))
            if (groups.size < 3) continue
            b.clearDay(date)
            b.fillStandard(date)
            groups.forEach { (g, rs) -> b.ranges(date, g, rs) }
        }
        return result(b)
    }

    fun telegramKirovohrad(): JSONObject {
        var last: Exception? = null
        for (ch in listOf("SvitloKropyvnytskyiMisto", "SvitloOleksandriyskohoRaionu")) {
            try {
                return parseKirovohrad(Http.get("https://t.me/s/$ch", "text/html"))
            } catch (e: Exception) { last = e }
        }
        throw last ?: DtekException("немає даних")
    }

    fun parseKirovohrad(html: String): JSONObject {
        val b = FactBuilder()
        for (p in tgPosts(html)) {
            if (!p.text.contains("погодинних відключень", true)) continue
            val date = Regex("""(\d{2}\.\d{2}\.\d{4})\s+(буде|внесено|застосування)""").find(p.text)?.let { TextSched.dmy(it.groupValues[1]) }
                ?: TextSched.dmy(p.text) ?: continue
            val body = p.text.substringAfter("(ГПВ)", p.text)
            val groups = TextSched.groupRanges(body)
            b.clearDay(date)
            b.fillStandard(date)
            groups.forEach { (g, rs) -> b.ranges(date, g, rs) }
        }
        return result(b)
    }
}
