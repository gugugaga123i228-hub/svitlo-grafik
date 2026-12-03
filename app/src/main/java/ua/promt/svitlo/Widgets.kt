package ua.promt.svitlo

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime

/** Великий віджет: статус + шкала на сьогодні і завтра. */
open class ScheduleWidget : AppWidgetProvider() {
    open val compact = false

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { Widgets.render(ctx, mgr, it, compact) }
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle?) {
        Widgets.render(ctx, mgr, id, compact)
    }

    override fun onEnabled(ctx: Context) = Widgets.scheduleTick(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Widgets.TICK) {
            Widgets.updateAll(ctx)
            return
        }
        super.onReceive(ctx, intent)
    }
}

/** Компактний віджет: статус + шкала на сьогодні. */
class CompactWidget : ScheduleWidget() {
    override val compact = true
}

object Widgets {
    const val TICK = "ua.promt.svitlo.WIDGET_TICK"

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        mgr.getAppWidgetIds(ComponentName(ctx, ScheduleWidget::class.java)).forEach { render(ctx, mgr, it, false) }
        mgr.getAppWidgetIds(ComponentName(ctx, CompactWidget::class.java)).forEach { render(ctx, mgr, it, true) }
    }

    fun hasAny(ctx: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(ctx)
        return mgr.getAppWidgetIds(ComponentName(ctx, ScheduleWidget::class.java)).isNotEmpty() ||
            mgr.getAppWidgetIds(ComponentName(ctx, CompactWidget::class.java)).isNotEmpty()
    }

    /** Оновлення віджетів кожні ~15 хв (щоб рухалась лінія «зараз» і відлік). */
    fun scheduleTick(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, 4242, Intent(ctx, ScheduleWidget::class.java).setAction(TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.setInexactRepeating(
            AlarmManager.RTC, System.currentTimeMillis() + 60_000L, AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi,
        )
    }

    fun render(ctx: Context, mgr: AppWidgetManager, id: Int, compact: Boolean) {
        val s = Repo.settings(ctx)
        val places = Repo.places(ctx)
        val p = Repo.widgetPlace(ctx, id)?.let { pid -> places.firstOrNull { it.id == pid } } ?: places.firstOrNull()
        val rv = RemoteViews(ctx.packageName, if (compact) R.layout.widget_compact else R.layout.widget_schedule)

        val dark = s.widgetDark
        val fg = if (dark) 0xFFFFFFFF.toInt() else 0xFF15161A.toInt()
        val sub = if (dark) 0xB3FFFFFF.toInt() else 0x99000000.toInt()
        rv.setImageViewResource(R.id.w_bg, if (dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light)
        rv.setInt(R.id.w_bg, "setImageAlpha", (s.widgetAlpha.coerceIn(0, 100) * 255 / 100))
        rv.setTextColor(R.id.w_name, fg)
        rv.setTextColor(R.id.w_hint, sub)

        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (p != null) putExtra("place", p.id)
        }
        rv.setOnClickPendingIntent(
            R.id.w_root,
            PendingIntent.getActivity(ctx, 9000 + id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )

        if (p == null) {
            rv.setTextViewText(R.id.w_name, "Світло Графік")
            rv.setTextViewText(R.id.w_group, "")
            rv.setViewVisibility(R.id.w_group, View.GONE)
            rv.setTextViewText(R.id.w_status, "Додайте місце")
            rv.setTextColor(R.id.w_status, sub)
            rv.setTextViewText(R.id.w_hint, "Натисніть, щоб відкрити застосунок")
            rv.setImageViewBitmap(R.id.w_bar_today, bar(null, Sched.now(), s, dark))
            if (!compact) {
                rv.setViewVisibility(R.id.w_tomorrow_box, View.GONE)
            }
            mgr.updateAppWidget(id, rv)
            return
        }

        val now = Sched.now()
        val days = Repo.days(ctx, p.region)[p.group].orEmpty()
        val st = statusOf(days, s, now)
        val today = days.firstOrNull { it.date == now.toLocalDate() }
        val tomorrow = days.firstOrNull { it.date == now.toLocalDate().plusDays(1) }

        rv.setTextViewText(R.id.w_name, p.name)
        rv.setViewVisibility(R.id.w_group, View.VISIBLE)
        rv.setTextViewText(R.id.w_group, "Група ${groupLabel(p.group)}")
        rv.setTextViewText(R.id.w_status, "● " + st.text)
        rv.setTextColor(R.id.w_status, argb(st.color))
        rv.setTextViewText(R.id.w_hint, st.hint.replaceFirstChar { it.uppercase() })
        rv.setImageViewBitmap(R.id.w_bar_today, bar(today, now, s, dark))

        if (!compact) {
            if (s.widgetTomorrow) {
                rv.setViewVisibility(R.id.w_tomorrow_box, View.VISIBLE)
                rv.setTextColor(R.id.w_tomorrow_label, sub)
                rv.setTextViewText(
                    R.id.w_tomorrow_label,
                    if (tomorrow == null) "Завтра — графік ще не опубліковано"
                    else "Завтра · " + Refresher.offList(tomorrow, s.maybeAsOff).ifBlank { "без відключень" },
                )
                rv.setImageViewBitmap(R.id.w_bar_tomorrow, bar(tomorrow, now, s, dark))
            } else rv.setViewVisibility(R.id.w_tomorrow_box, View.GONE)
            rv.setTextColor(R.id.w_today_label, sub)
            rv.setTextViewText(
                R.id.w_today_label,
                if (today == null) "Сьогодні — немає даних"
                else "Сьогодні · " + Refresher.offList(today, s.maybeAsOff).ifBlank { "без відключень" },
            )
        }
        mgr.updateAppWidget(id, rv)
    }

    private fun argb(c: androidx.compose.ui.graphics.Color): Int =
        android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())

    /** Малює погодинну шкалу в картинку для віджета. */
    fun bar(day: Day?, now: ZonedDateTime, s: Settings, dark: Boolean): Bitmap {
        val w = 960
        val h = 92
        val barTop = 10f
        val barH = 54f
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val gap = w / 24f * 0.16f
        val pw = (w - gap * 23) / 24f
        val r = pw * 0.32f
        val emptyC = if (dark) 0xFF3A3E4C.toInt() else 0xFFDADDE5.toInt()
        for (hr in 0 until 24) {
            val x = hr * (pw + gap)
            val rect = RectF(x, barTop, x + pw, barTop + barH)
            if (day == null) {
                p.color = emptyC; c.drawRoundRect(rect, r, r, p); continue
            }
            val a = Sched.norm(day.slots[hr * 2], s.maybeAsOff)
            val b = Sched.norm(day.slots[hr * 2 + 1], s.maybeAsOff)
            p.color = argb(Pal.slot(a))
            c.drawRoundRect(rect, r, r, p)
            if (a != b) {
                c.save()
                c.clipRect(x + pw / 2, barTop, x + pw, barTop + barH)
                p.color = argb(Pal.slot(b))
                c.drawRoundRect(rect, r, r, p)
                c.restore()
            }
        }
        if (day != null && day.date == now.toLocalDate()) {
            val mx = (now.hour * 60 + now.minute) / 1440f * w
            val accent = argb(Pal.accents.getOrElse(s.accent) { Pal.accents[0] }.second)
            p.color = if (dark) 0xFF1E1E21.toInt() else 0xFFFFFFFF.toInt()
            c.drawRect(mx - 6, barTop - 2, mx + 6, barTop + barH + 2, p)
            p.color = accent
            c.drawRoundRect(RectF(mx - 3, barTop, mx + 3, barTop + barH), 3f, 3f, p)
            val t = Path().apply { moveTo(mx - 11, 0f); lineTo(mx + 11, 0f); lineTo(mx, barTop + 6); close() }
            c.drawPath(t, p)
        }
        p.color = if (dark) 0x99FFFFFF.toInt() else 0x8A000000.toInt()
        p.textSize = 20f
        p.typeface = Typeface.DEFAULT
        for (hr in 0..24 step 3) {
            val x = (hr / 24f * w).coerceIn(0f, w - 26f)
            c.drawText("%02d".format(hr), x, h - 4f, p)
        }
        return bmp
    }
}

/** Вибір місця для віджета. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val places = Repo.places(this)

        fun pick(p: Place) {
            Repo.setWidgetPlace(this, id, p.id)
            Widgets.scheduleTick(this)
            Widgets.updateAll(this)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }
        if (places.size == 1) { pick(places.first()); return }

        setContent {
            SvitloTheme(Repo.settings(this)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(20.dp)) {
                        Spacer(Modifier.height(32.dp))
                        Text("Віджет для якого місця?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(16.dp))
                        if (places.isEmpty()) {
                            Text("Спершу додайте адресу або групу в застосунку.")
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = {
                                startActivity(Intent(this@WidgetConfigActivity, MainActivity::class.java))
                                finish()
                            }) { Text("Відкрити застосунок") }
                        }
                        places.forEach { p ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { pick(p) },
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(placeIcon(p), null)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p.name, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            if (p.byAddress) p.address else p.region.title,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    GroupBadge(p.group)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
