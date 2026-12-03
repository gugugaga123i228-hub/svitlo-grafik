package ua.promt.svitlo

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.ZonedDateTime

/** Планує точні сповіщення за графіком (через AlarmManager — працює й коли застосунок закрито). */
object Alarms {
    data class Ev(val at: ZonedDateTime, val title: String, val text: String, val placeId: String)

    private const val MAX = 80

    fun events(ctx: Context, now: ZonedDateTime = Sched.now()): List<Ev> {
        val s = Repo.settings(ctx)
        val out = ArrayList<Ev>()
        for (p in Repo.places(ctx).filter { it.notify }) {
            val days = Repo.days(ctx, p.region)[p.group]?.filter { !it.date.isBefore(now.toLocalDate().minusDays(1)) }
            if (days.isNullOrEmpty()) continue
            val firstKnown = days.first().date.atStartOfDay(Sched.TZ)
            val lastKnown = days.last().date.plusDays(1).atStartOfDay(Sched.TZ)
            val tl = Sched.timeline(days, s.maybeAsOff)
            val g = groupLabel(p.group)
            for (sp in tl) {
                val maybe = sp.slot == Slot.MAYBE
                if (sp.slot == Slot.ON || (maybe && !s.notifyMaybe)) continue
                if (!sp.end.isAfter(now)) continue
                val what = if (maybe) "можливе відключення" else "відключення світла"
                val range = "${Sched.hm(sp.start)}–${Sched.hm(sp.end)}"
                val dur = Sched.duration(sp.minutes)
                val knownEnd = sp.end != lastKnown
                val knownStart = sp.start != firstKnown

                if (knownStart) {
                    for (lead in s.leads.distinct()) {
                        val at = sp.start.minusMinutes(lead.toLong())
                        if (at.isAfter(now)) out += Ev(
                            at, "⚡ ${p.name}: через ${Sched.duration(lead.toLong())} $what",
                            "За графіком без світла $range" + (if (knownEnd) " ($dur)" else "") + ". Група $g",
                            p.id,
                        )
                    }
                    if (s.atStart && sp.start.isAfter(now)) out += Ev(
                        sp.start,
                        if (maybe) "🟠 ${p.name}: можливе відключення зараз" else "🔌 ${p.name}: світло вимикають",
                        if (knownEnd) "За графіком світла не буде до ${Sched.hm(sp.end)} ($dur). Група $g"
                        else "За графіком почалось відключення. Група $g",
                        p.id,
                    )
                }
                if (knownEnd) {
                    if (s.beforeOn > 0) {
                        val at = sp.end.minusMinutes(s.beforeOn.toLong())
                        if (at.isAfter(now) && at.isAfter(sp.start)) out += Ev(
                            at, "💡 ${p.name}: світло через ${Sched.duration(s.beforeOn.toLong())}",
                            "За графіком світло з'явиться о ${Sched.hm(sp.end)}. Група $g", p.id,
                        )
                    }
                    if (s.atEnd && sp.end.isAfter(now)) out += Ev(
                        sp.end, "💡 ${p.name}: світло має з'явитися",
                        "За графіком відключення ($range) закінчилось. Група $g", p.id,
                    )
                }
            }
        }
        return out.filter { !s.inQuiet(it.at.hour) }.sortedBy { it.at }.take(MAX)
    }

    private fun pi(ctx: Context, code: Int, ev: Ev?): PendingIntent? {
        val i = Intent(ctx, AlarmReceiver::class.java).apply {
            action = "ua.promt.svitlo.ALARM"
            if (ev != null) {
                putExtra("title", ev.title)
                putExtra("text", ev.text)
                putExtra("place", ev.placeId)
                putExtra("at", ev.at.toEpochSecond())
            }
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or
            if (ev == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getBroadcast(ctx, 7000 + code, i, flags)
    }

    fun canExact(ctx: Context): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    @Synchronized
    fun reschedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val prev = Repo.alarmCount(ctx)
        for (i in 0 until maxOf(prev, MAX)) pi(ctx, i, null)?.let { am.cancel(it); it.cancel() }
        val evs = events(ctx)
        val exact = canExact(ctx)
        evs.forEachIndexed { i, ev ->
            val p = pi(ctx, i, ev) ?: return@forEachIndexed
            val t = ev.at.toInstant().toEpochMilli()
            try {
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p)
            } catch (_: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p)
            }
        }
        Repo.setAlarmCount(ctx, evs.size)
        runCatching { Widgets.updateAll(ctx) }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    companion object { const val REFRESH = "ua.promt.svitlo.REFRESH" }

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == REFRESH) {
            RefreshWorker.runNow(ctx)
            RefreshWorker.scheduleAlarm(ctx)
            return
        }
        runCatching { Widgets.updateAll(ctx) }
        val title = intent.getStringExtra("title") ?: return
        val text = intent.getStringExtra("text") ?: ""
        val at = intent.getLongExtra("at", 0)
        // застаріле нагадування (телефон довго спав) — не показуємо
        if (at > 0 && System.currentTimeMillis() / 1000 - at > 20 * 60) return
        Notify.show(ctx, (title + at).hashCode(), title, text, Notify.CH_OUTAGE, intent.getStringExtra("place"))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Alarms.reschedule(ctx)
        RefreshWorker.schedule(ctx)
        if (Widgets.hasAny(ctx)) Widgets.scheduleTick(ctx)
    }
}
