package ua.promt.svitlo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class SchedTest {
    private val date = LocalDate.of(2026, 12, 2)
    private val ts = date.atStartOfDay(Sched.TZ).toEpochSecond()

    private val page = """
        <script>var x = 1; DisconSchedule.fact = {"data":{"$ts":{"GPV3.1":{"1":"yes","9":"no","10":"first","15":"second","16":"no","20":"maybe"}}},
        "update":"02.12.2026 21:40","today":$ts}; DisconSchedule.streets = ["вул. Хрещатик","просп. Перемоги"];</script>
    """.trimIndent()

    @Test fun extractAndParse() {
        val fact = Sched.extract(page, "fact") as JSONObject
        assertEquals("02.12.2026 21:40", fact.getString("update"))
        val streets = Sched.extract(page, "streets") as org.json.JSONArray
        assertEquals(2, streets.length())
        val days = Sched.parseFact(fact)
        val d = days["GPV3.1"]!!.single()
        assertEquals(date, d.date)
        // 08:00–09:30 off (9 = 08-09, 10 first = 09:00-09:30)
        val off = Sched.spans(d, false).filter { it.slot == Slot.OFF }
        assertEquals(listOf("08:00–09:30", "14:30–16:00"), off.map { Sched.spanLabel(it, date) })
        assertEquals(3.0, d.hours(Slot.OFF, false), 0.0)
        assertEquals(1.0, d.hours(Slot.MAYBE, false), 0.0)
        assertEquals(4.0, d.hours(Slot.OFF, true), 0.0)
    }

    @Test fun currentAndNext() {
        val d = Sched.parseFact(Sched.extract(page, "fact") as JSONObject)["GPV3.1"]!!
        val tl = Sched.timeline(d, false)
        val now = ZonedDateTime.of(date, java.time.LocalTime.of(7, 50), Sched.TZ)
        val n = Sched.at(tl, now)
        assertEquals(Slot.ON, n.current!!.slot)
        assertNotNull(n.next)
        assertEquals("08:00", Sched.hm(n.next!!.start))
    }

    @Test fun houseGroups() {
        val info = JSONObject("""{"sub_type":"","start_date":"","end_date":"","sub_type_reason":["GPV4.2"]}""")
        assertEquals(listOf("GPV4.2"), Sched.groupsOf(info))
        assertEquals(null, Sched.outageOf(info))
    }

    @Test fun quietHours() {
        val s = Settings(quiet = true, quietFrom = 23, quietTo = 7)
        assertEquals(true, s.inQuiet(23)); assertEquals(true, s.inQuiet(3)); assertEquals(false, s.inQuiet(7))
    }
}

class GroupsTest {
    @Test fun normalize() {
        assertEquals("GPV14.1", normalizeGroup("14.1"))
        assertEquals("GPV3.2", normalizeGroup("гр 3,2"))
        assertEquals("GPV14.1", normalizeGroup("GPV14.1"))
        assertEquals(null, normalizeGroup("abc"))
    }

    @Test fun order() {
        val days = listOf("GPV14.1", "GPV2.1", "GPV9.2", "GPV10.1", "GPV1.1").associateWith { emptyList<Day>() }
        assertEquals(listOf("GPV1.1", "GPV2.1", "GPV9.2", "GPV10.1", "GPV14.1"), groupsOf(days))
        assertEquals(18, FALLBACK_GROUPS.size)
    }
}

class CekTest {
    private val html = """
        <select id="queue"><option value="all">Усі</option><option value="1.1"> 1.1 черга </option><option value="2.1"> 2.1 черга </option></select>
        <h2 class="queue-heading">Черга 1.1</h2> <table><tr> <td><div>1</td> <td>01:30:00</td> <td>09:00:00</td> <td>7.5</div></td></tr>
        <tr> <td><div>2</td> <td>20:30:00</td> <td>23:59:00</td> <td>3.5</div></td></tr></table>
    """.trimIndent()

    @Test fun parse() {
        val m = Cek.parseDay(html)!!
        assertEquals(listOf(90 to 540, 1230 to 1440), m["1.1"])
        assertEquals(emptyList<Pair<Int, Int>>(), m["2.1"])
        val h = Cek.toHours(m["1.1"]!!)
        assertEquals("second", h.getString("2"))   // 01:30–02:00
        assertEquals("no", h.getString("9"))       // 08:00–09:00
        assertEquals("yes", h.getString("10"))
        assertEquals("second", h.getString("21"))  // 20:30–21:00
        assertEquals("no", h.getString("24"))
    }

    @Test fun noRecords() {
        val m = Cek.parseDay("""<option value="1.1">x</option><h2 class="no-records-message">На цей день відключень немає.</h2>""")!!
        assertEquals(emptyList<Pair<Int, Int>>(), m["1.1"])
        assertEquals(null, Cek.parseDay("<html>error</html>"))
    }
}
