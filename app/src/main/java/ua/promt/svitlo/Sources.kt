package ua.promt.svitlo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Єдина точка доступу до графіків різних постачальників (ДТЕК, ЦЕК). */
object Sources {
    class Loaded(val fact: JSONObject, val streets: Any?)

    suspend fun load(ctx: Context, r: Region): Loaded {
        if (r.isCek) {
            val fact = Cek.fact()
            val loc = runCatching { Cek.locations(ctx, force = false) }.getOrNull()
            return Loaded(fact, loc)
        }
        val text = Dtek.page(ctx, r, fresh = true)
        val fact = (Sched.extract(text, "factLive") ?: Sched.extract(text, "fact")) as? JSONObject
            ?: throw DtekException("на сторінці немає графіка")
        return Loaded(fact, Sched.extract(text, "streets"))
    }

    suspend fun houses(ctx: Context, r: Region, city: String, street: String): List<House> {
        if (r.isCek) return Cek.houses(ctx, city, street)
        val j = Dtek.homeNum(ctx, r, city, street)
        val data = j.optJSONObject("data") ?: throw DtekException("ДТЕК не повернув будинки")
        return data.keys().asSequence().filter { it != "-" && it.isNotBlank() }.map { k ->
            val info = data.optJSONObject(k)
            House(k, info?.let { Sched.groupsOf(it) } ?: emptyList(), info?.let { Sched.outageOf(it) })
        }.sortedWith(houseOrder).toList()
    }

    suspend fun house(ctx: Context, r: Region, city: String, street: String, number: String): House? =
        houses(ctx, r, city, street).firstOrNull { it.number == number }

    val houseOrder = Comparator<House> { a, b ->
        val na = a.number.takeWhile { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
        val nb = b.number.takeWhile { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
        if (na != nb) na.compareTo(nb) else a.number.compareTo(b.number)
    }
}

/**
 * АТ «ЦЕК» (Дніпропетровщина). Сайт віддає:
 *  - графік погодинних відключень — таблиці «Черга X.Y» з часом початку/кінця (форма queue/date);
 *  - визначення черги — словник «населений пункт → вулиця → будинок → Черга X.Y».
 */
object Cek {
    private const val BASE = "https://cek.dp.ua"
    private const val SCHEDULE = "$BASE/index.php/cpojivaham/vidkliuchennia/2-uncategorised/921-grafik-pogodinikh-vidklyuchen.html"
    private const val QUEUES = "$BASE/index.php/cpojivaham/pobutovi-spozhyvachi/viznachennya-chergy.html"
    private const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    private val UPD = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

    private fun http(url: String, form: List<Pair<String, String>>? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "uk-UA,uk;q=0.9")
        if (form != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            val body = form.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        if (c.responseCode !in 200..299) throw DtekException("сайт ЦЕК відповів ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    /** Розбір сторінки графіка на конкретну дату. null — у відповіді немає ні таблиць, ні «відключень немає». */
    fun parseDay(html: String): Map<String, List<Pair<Int, Int>>>? {
        val queues = Regex("""<option value="(\d{1,2}\.\d)"""").findAll(html).map { it.groupValues[1] }.toList()
        val tables = Regex("""queue-heading">\s*Черга\s*(\d{1,2}\.\d)\s*</h2>(.*?)</table>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(html).toList()
        val noRecords = html.contains("no-records-message")
        if (tables.isEmpty() && !noRecords) return null
        val out = LinkedHashMap<String, List<Pair<Int, Int>>>()
        queues.forEach { out[it] = emptyList() }
        for (t in tables) {
            val q = t.groupValues[1]
            val rows = Regex("""<td>\s*(\d{1,2}):(\d{2})(?::\d{2})?\s*</td>\s*<td>\s*(\d{1,2}):(\d{2})(?::\d{2})?\s*</td>""")
                .findAll(t.groupValues[2]).map { m ->
                    val a = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
                    var b = m.groupValues[3].toInt() * 60 + m.groupValues[4].toInt()
                    if (b >= 23 * 60 + 59 || b == 0) b = 1440
                    a to b
                }.filter { it.second > it.first }.toList()
            out[q] = (out[q].orEmpty() + rows)
        }
        return out
    }

    /** Проміжки (хвилини доби) → статуси годин у форматі ДТЕК. */
    fun toHours(ranges: List<Pair<Int, Int>>): JSONObject {
        fun off(s: Int, e: Int) = ranges.sumOf { (a, b) -> maxOf(0, minOf(b, e) - maxOf(a, s)) } >= 15
        val o = JSONObject()
        for (h in 1..24) {
            val st = (h - 1) * 60
            val a = off(st, st + 30)
            val b = off(st + 30, st + 60)
            o.put(h.toString(), when {
                a && b -> "no"
                a -> "first"
                b -> "second"
                else -> "yes"
            })
        }
        return o
    }

    private suspend fun day(date: LocalDate): Map<String, List<Pair<Int, Int>>>? = withContext(Dispatchers.IO) {
        parseDay(http(SCHEDULE, listOf("queue" to "all", "date" to date.toString())))
    }

    /** Графік на сьогодні й завтра у форматі DisconSchedule.fact. */
    suspend fun fact(): JSONObject {
        val today = Sched.today()
        val data = JSONObject()
        val t = day(today) ?: throw DtekException("не вдалося прочитати графік ЦЕК")
        put(data, today, t)
        // на завтра: порожня відповідь може означати «ще не опубліковано», тому додаємо лише якщо є записи
        runCatching { day(today.plusDays(1)) }.getOrNull()
            ?.takeIf { m -> m.values.any { it.isNotEmpty() } }
            ?.let { put(data, today.plusDays(1), it) }
        return JSONObject().put("data", data).put("update", Sched.now().format(UPD)).put("source", "cek")
    }

    private fun put(data: JSONObject, date: LocalDate, m: Map<String, List<Pair<Int, Int>>>) {
        val groups = JSONObject()
        m.forEach { (q, ranges) -> groups.put("GPV$q", toHours(ranges)) }
        data.put(date.atStartOfDay(Sched.TZ).toEpochSecond().toString(), groups)
    }

    // ---------- адреси ----------

    private fun file(ctx: Context) = File(ctx.filesDir, "cek_locations.json")

    /** Словник адрес. Кешується на добу. */
    suspend fun locations(ctx: Context, force: Boolean): JSONObject = withContext(Dispatchers.IO) {
        val f = file(ctx)
        if (!force && f.exists() && System.currentTimeMillis() - f.lastModified() < 24 * 3600_000L) {
            runCatching { return@withContext JSONObject(f.readText()) }
        }
        val html = http(QUEUES)
        val i = html.indexOf("const locations")
        val eq = if (i >= 0) html.indexOf('=', i) else -1
        val o = if (eq > 0) runCatching { JSONTokener(html.substring(eq + 1)).nextValue() as? JSONObject }.getOrNull() else null
        if (o == null || o.length() == 0) {
            if (f.exists()) return@withContext JSONObject(f.readText())
            throw DtekException("не вдалося прочитати адреси ЦЕК")
        }
        f.writeText(o.toString())
        o
    }

    suspend fun houses(ctx: Context, city: String, street: String): List<House> {
        val loc = locations(ctx, force = false)
        val s = loc.optJSONObject(city)?.optJSONObject(street) ?: return emptyList()
        return s.keys().asSequence().map { h ->
            House(h, listOfNotNull(normalizeGroup(s.optString(h))), null)
        }.sortedWith(Sources.houseOrder).toList()
    }
}
