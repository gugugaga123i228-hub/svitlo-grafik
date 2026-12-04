package ua.promt.svitlo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ProvidersTest {
    @Test fun textRanges() {
        val m = TextSched.groupRanges("1.1: 10:30 – 13:30, 17:00 – 18:30\n1.2 з 09:30 до 13:30\nЧерга 2.1: 21:00-02:00\n2.2")
        assertEquals(listOf(630 to 810, 1020 to 1110), m["1.1"])
        assertEquals(listOf(570 to 810), m["1.2"])
        assertEquals(listOf(1260 to 1440), m["2.1"]) // через північ — до кінця доби
        assertEquals(emptyList<Pair<Int, Int>>(), m["2.2"])
    }

    @Test fun brokenMarkup() {
        val m = TextSched.groupRanges("3.2 0 2 :00 - 04:00, 08 :00 - 10:00")
        assertEquals(listOf(120 to 240, 480 to 600), m["3.2"])
    }

    @Test fun dates() {
        val today = LocalDate.of(2026, 12, 31)
        assertEquals(LocalDate.of(2027, 1, 2), TextSched.dayMonth("ГПВ НА 2 СІЧНЯ", today))
        assertEquals(LocalDate.of(2026, 12, 30), TextSched.dayMonth("на 30 грудня", today))
    }

    @Test fun yasno() {
        val d = LocalDate.now(Sched.TZ)
        val j = JSONObject("""{"1.1":{"today":{"slots":[{"start":0,"end":300,"type":"NotPlanned"},{"start":300,"end":570,"type":"Definite"},
            {"start":570,"end":1440,"type":"NotPlanned"}],"date":"${d}T00:00:00+02:00","status":"ScheduleApplies"},
            "tomorrow":{"status":"WaitingForSchedule"}},"2.1":{"today":{"date":"${d}T00:00:00+02:00","status":"NoOutages"}}}""")
        val days = Sched.parseFact(Providers.parseYasno(j))
        assertEquals("05:00–09:30", Refresher.offList(days["GPV1.1"]!!.single(), false))
        assertEquals("", Refresher.offList(days["GPV2.1"]!!.single(), false))
    }

    @Test fun builderStatuses() {
        val b = FactBuilder()
        val d = LocalDate.now(Sched.TZ)
        b.ranges(d, "1.1", listOf(60 to 90, 150 to 240))
        val h = b.build().getJSONObject("data").getJSONObject(d.atStartOfDay(Sched.TZ).toEpochSecond().toString()).getJSONObject("GPV1.1")
        assertEquals("first", h.getString("2"))   // 01:00–01:30
        assertEquals("second", h.getString("3"))  // 02:30–03:00
        assertEquals("no", h.getString("4"))
        assertEquals("yes", h.getString("5"))
    }
}
