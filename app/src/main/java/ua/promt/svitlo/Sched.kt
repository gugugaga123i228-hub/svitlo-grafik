package ua.promt.svitlo

import org.json.JSONObject
import org.json.JSONTokener
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class Slot { ON, OFF, MAYBE }

/** Доба графіка: 48 півгодинних слотів. */
class Day(val date: LocalDate, val slots: Array<Slot>) {
    fun sameAs(o: Day?): Boolean = o != null && date == o.date && slots.contentEquals(o.slots)
    fun hours(kind: Slot, maybeAsOff: Boolean): Double =
        slots.count { Sched.norm(it, maybeAsOff) == kind } * 0.5
}

data class Span(val start: ZonedDateTime, val end: ZonedDateTime, val slot: Slot) {
    val minutes: Long get() = Duration.between(start, end).toMinutes()
}

object Sched {
    val TZ: ZoneId = ZoneId.of("Europe/Kyiv")
    private val HM = DateTimeFormatter.ofPattern("HH:mm")

    fun now(): ZonedDateTime = ZonedDateTime.now(TZ)
    fun today(): LocalDate = now().toLocalDate()

    /** Статуси години з сайту ДТЕК → дві половинки години. */
    fun halves(s: String): Pair<Slot, Slot> = when (s.trim().lowercase()) {
        "no" -> Slot.OFF to Slot.OFF
        "first" -> Slot.OFF to Slot.ON
        "second" -> Slot.ON to Slot.OFF
        "maybe" -> Slot.MAYBE to Slot.MAYBE
        "mfirst" -> Slot.MAYBE to Slot.ON
        "msecond" -> Slot.ON to Slot.MAYBE
        else -> Slot.ON to Slot.ON
    }

    /** Розбирає DisconSchedule.fact → група → дні (за зростанням дати). */
    fun parseFact(fact: JSONObject): Map<String, List<Day>> {
        val data = fact.optJSONObject("data") ?: return emptyMap()
        val out = HashMap<String, MutableList<Day>>()
        for (k in data.keys()) {
            val ts = k.toLongOrNull() ?: continue
            val date = Instant.ofEpochSecond(ts).atZone(TZ).toLocalDate()
            val groups = data.optJSONObject(k) ?: continue
            for (g in groups.keys()) {
                val hours = groups.optJSONObject(g) ?: continue
                val slots = Array(48) { Slot.ON }
                for (h in 1..24) {
                    val (a, b) = halves(hours.optString(h.toString(), "yes"))
                    slots[(h - 1) * 2] = a
                    slots[(h - 1) * 2 + 1] = b
                }
                out.getOrPut(g) { mutableListOf() }.add(Day(date, slots))
            }
        }
        return out.mapValues { (_, v) -> v.sortedBy { it.date } }
    }

    fun norm(s: Slot, maybeAsOff: Boolean): Slot = if (s == Slot.MAYBE && maybeAsOff) Slot.OFF else s

    fun slotTime(date: LocalDate, i: Int): ZonedDateTime =
        if (i >= 48) date.plusDays(1).atStartOfDay(TZ)
        else ZonedDateTime.of(date, LocalTime.of(i / 2, (i % 2) * 30), TZ)

    fun spans(day: Day, maybeAsOff: Boolean): List<Span> {
        val out = ArrayList<Span>()
        var i = 0
        while (i < 48) {
            val s = norm(day.slots[i], maybeAsOff)
            var j = i + 1
            while (j < 48 && norm(day.slots[j], maybeAsOff) == s) j++
            out += Span(slotTime(day.date, i), slotTime(day.date, j), s)
            i = j
        }
        return out
    }

    /** Безперервна стрічка проміжків по кількох днях (сусідні однакові проміжки зливаються). */
    fun timeline(days: List<Day>, maybeAsOff: Boolean): List<Span> {
        val out = ArrayList<Span>()
        for (d in days.sortedBy { it.date }) for (sp in spans(d, maybeAsOff)) {
            val last = out.lastOrNull()
            if (last != null && last.slot == sp.slot && last.end == sp.start) {
                out[out.size - 1] = last.copy(end = sp.end)
            } else out += sp
        }
        return out
    }

    data class Now(val current: Span?, val next: Span?)

    fun at(tl: List<Span>, now: ZonedDateTime): Now {
        val idx = tl.indexOfFirst { !now.isBefore(it.start) && now.isBefore(it.end) }
        if (idx < 0) return Now(null, null)
        val cur = tl[idx]
        val nxt = tl.getOrNull(idx + 1)?.takeIf { it.start == cur.end }
        return Now(cur, nxt)
    }

    fun hm(t: ZonedDateTime): String =
        if (t.toLocalTime() == LocalTime.MIDNIGHT && t.toLocalDate() != t.minusSeconds(1).toLocalDate()) "24:00"
        else t.format(HM)

    fun spanLabel(sp: Span, day: LocalDate): String {
        val s = if (sp.start.toLocalDate() == day) sp.start.format(HM) else "00:00"
        val e = if (sp.end.toLocalDate() == day) sp.end.format(HM) else "24:00"
        return "$s–$e"
    }

    fun duration(min: Long): String {
        val h = min / 60
        val m = min % 60
        return when {
            h == 0L -> "$m хв"
            m == 0L -> "$h год"
            else -> "$h год $m хв"
        }
    }

    // ---------- витяг даних зі сторінки ----------

    /** Знаходить `DisconSchedule.<name> = {...}` у тексті скриптів і розбирає значення. */
    fun extract(text: String, name: String): Any? {
        val marker = "DisconSchedule.$name"
        var i = text.indexOf(marker)
        while (i >= 0) {
            var j = i + marker.length
            while (j < text.length && text[j].isWhitespace()) j++
            if (j < text.length && text[j] == '=' && text.getOrNull(j + 1) != '=') {
                val v = runCatching { JSONTokener(text.substring(j + 1)).nextValue() }.getOrNull()
                if (v is JSONObject || v is org.json.JSONArray) return v
            }
            i = text.indexOf(marker, i + marker.length)
        }
        return null
    }

    /** Групи будинку з відповіді getHomeNum. */
    fun groupsOf(info: JSONObject): List<String> {
        val r = info.opt("sub_type_reason")
        val list = when (r) {
            is org.json.JSONArray -> (0 until r.length()).map { r.optString(it) }
            is String -> listOf(r)
            else -> emptyList()
        }
        return list.map { it.trim() }.filter { it.startsWith("GPV") }
    }

    fun outageOf(info: JSONObject): Outage? {
        val t = info.optString("sub_type").trim()
        val s = info.optString("start_date").trim()
        val e = info.optString("end_date").trim()
        return if (t.isBlank() && s.isBlank()) null else Outage(t, s, e)
    }
}
