package ua.promt.svitlo

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Refresher {
    private val lock = Mutex()

    /** Оновлює графіки всіх регіонів, групи будинків, шле сповіщення про зміни й перепланує нагадування. */
    suspend fun refresh(ctx: Context): Result<Unit> = lock.withLock {
        val places = Repo.places(ctx)
        val regions = places.map { it.region }.distinct()
        val errors = ArrayList<String>()
        for (r in regions) {
            try {
                refreshRegion(ctx, r)
            } catch (e: Exception) {
                errors += "${r.title}: ${e.message ?: "помилка"}"
            }
        }
        Repo.setLastCheck(ctx)
        Alarms.reschedule(ctx)
        val msg = errors.joinToString("\n")
        Repo.setLastError(ctx, msg)
        if (errors.isNotEmpty()) Result.failure(DtekException(msg)) else Result.success(Unit)
    }

    private suspend fun refreshRegion(ctx: Context, r: Region) {
        val s = Repo.settings(ctx)
        val loaded = Sources.load(ctx, r)
        val fact = loaded.fact
        loaded.streets?.let { Repo.saveStreets(ctx, r, it) }

        val hadBefore = Repo.fetchedAt(ctx, r) > 0
        val old = Repo.days(ctx, r)
        val new = Sched.parseFact(fact)
        if (new.isNotEmpty()) Repo.saveFact(ctx, r, fact)

        // групи будинків за адресою
        for (p in Repo.places(ctx).filter { it.region == r && it.byAddress }) {
            val info = runCatching { Sources.house(ctx, r, p.city, p.street, p.house) }.getOrNull() ?: continue
            val groups = info.groups
            var np = p.copy(outage = info.outage, extraGroups = groups.drop(1))
            val g = groups.firstOrNull()
            if (g != null && g != p.group) {
                np = np.copy(group = g, changedFrom = p.group)
                if (s.notifyGroupChange) Notify.show(
                    ctx, ("grp" + p.id + g).hashCode(),
                    "🔄 ${p.name}: змінилась група",
                    "Будинок ${p.address} тепер у групі ${groupLabel(g)} (було ${groupLabel(p.group)}). " +
                        "Нагадування переналаштовано.",
                    Notify.CH_CHANGES, p.id,
                )
            }
            Repo.upsert(ctx, np)
        }

        if (!hadBefore || new.isEmpty()) return
        val today = Sched.today()
        for (p in Repo.places(ctx).filter { it.region == r && it.notify }) {
            val nd = new[p.group].orEmpty().filter { !it.date.isBefore(today) }
            val od = old[p.group].orEmpty()
            for (d in nd) {
                val o = od.firstOrNull { it.date == d.date }
                val label = if (d.date == today) "сьогодні" else "завтра"
                if (o == null && d.date.isAfter(today) && s.notifyTomorrow) {
                    val off = d.hours(Slot.OFF, s.maybeAsOff)
                    Notify.show(
                        ctx, ("tmr" + p.id + d.date).hashCode(),
                        "📅 ${p.name}: графік на $label",
                        if (off == 0.0) "Відключень не заплановано. Група ${groupLabel(p.group)}"
                        else "Без світла ${fmtHours(off)}: " + offList(d, s.maybeAsOff) + ". Група ${groupLabel(p.group)}",
                        Notify.CH_CHANGES, p.id,
                    )
                } else if (o != null && !d.sameAs(o) && s.notifyChanges) {
                    Notify.show(
                        ctx, ("chg" + p.id + d.date + System.currentTimeMillis() / 60000).hashCode(),
                        "✏️ ${p.name}: графік на $label змінено",
                        "Тепер без світла: " + offList(d, s.maybeAsOff).ifBlank { "відключень немає" } +
                            ". Група ${groupLabel(p.group)}",
                        Notify.CH_CHANGES, p.id,
                    )
                }
            }
        }
    }

    fun offList(d: Day, maybeAsOff: Boolean): String =
        Sched.spans(d, maybeAsOff).filter { it.slot == Slot.OFF }.joinToString(", ") { Sched.spanLabel(it, d.date) }

    fun fmtHours(h: Double): String =
        if (h % 1.0 == 0.0) "${h.toInt()} год" else String.format("%.1f год", h).replace('.', ',')
}

class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val r = Refresher.refresh(applicationContext)
        return if (r.isSuccess || runAttemptCount >= 2) Result.success() else Result.retry()
    }

    companion object {
        /** Запускає оновлення зараз (з будильника), якщо є інтернет. */
        fun runNow(ctx: Context) {
            val req = androidx.work.OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniqueWork("refresh_now", androidx.work.ExistingWorkPolicy.KEEP, req)
        }

        /**
         * Точний будильник «оновити графік» кожні N хвилин. WorkManager на Xiaomi/HyperOS часто
         * відкладає періодичні задачі на години, а будильник спрацьовує вчасно навіть у сні.
         */
        fun scheduleAlarm(ctx: Context) {
            val am = ctx.getSystemService(android.app.AlarmManager::class.java)
            val pi = android.app.PendingIntent.getBroadcast(
                ctx, 4343,
                android.content.Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.REFRESH),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val min = Repo.settings(ctx).refreshMin.coerceAtLeast(15)
            val at = System.currentTimeMillis() + min * 60_000L
            try {
                if (Alarms.canExact(ctx)) am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
                else am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
            } catch (_: SecurityException) {
                am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
            }
            Repo.setNextCheck(ctx, at)
        }

        fun schedule(ctx: Context) {
            scheduleAlarm(ctx)
            val min = Repo.settings(ctx).refreshMin.coerceAtLeast(15).toLong()
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(min, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
