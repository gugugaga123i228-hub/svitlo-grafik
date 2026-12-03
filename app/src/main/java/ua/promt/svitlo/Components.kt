package ua.promt.svitlo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

val UK: Locale = Locale.forLanguageTag("uk-UA")
private val DAY_FMT = DateTimeFormatter.ofPattern("EEEE, d MMMM", UK)
private val SHORT_FMT = DateTimeFormatter.ofPattern("d MMM", UK)

fun dayTitle(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "Сьогодні"
    today.plusDays(1) -> "Завтра"
    today.minusDays(1) -> "Вчора"
    else -> d.format(SHORT_FMT)
}

fun dayLong(d: LocalDate): String = d.format(DAY_FMT).replaceFirstChar { it.uppercase() }

fun untilText(now: ZonedDateTime, t: ZonedDateTime): String {
    val m = ChronoUnit.MINUTES.between(now, t).coerceAtLeast(0) + 1
    return Sched.duration(if (m > 60 && m % 60 == 1L) m - 1 else m)
}

fun agoText(ms: Long): String {
    if (ms <= 0) return "ще не оновлювалось"
    val m = (System.currentTimeMillis() - ms) / 60000
    return when {
        m < 1 -> "щойно"
        m < 60 -> "$m хв тому"
        m < 1440 -> "${m / 60} год тому"
        else -> "${m / 1440} дн тому"
    }
}

/** Смуга доби: 48 півгодинних клітинок, лінія «зараз». */
@Composable
fun TimelineBar(
    day: Day?,
    now: ZonedDateTime,
    maybeAsOff: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 22.dp,
    labels: Boolean = true,
    style: Int = 0,
) {
    if (style == 0) {
        HourBar(day, now, maybeAsOff, modifier, height + 10.dp, labels)
        return
    }
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val grid = MaterialTheme.colorScheme.background.copy(alpha = 0.55f)
    val marker = MaterialTheme.colorScheme.onSurface
    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(height / 3)),
        ) {
            val w = size.width
            val h = size.height
            val cell = w / 48f
            if (day == null) {
                drawRect(empty)
            } else {
                var i = 0
                while (i < 48) {
                    val s = Sched.norm(day.slots[i], maybeAsOff)
                    var j = i + 1
                    while (j < 48 && Sched.norm(day.slots[j], maybeAsOff) == s) j++
                    val c = Pal.slot(s).copy(alpha = if (s == Slot.ON) 0.55f else 0.95f)
                    drawRect(c, Offset(i * cell, 0f), Size((j - i) * cell, h))
                    i = j
                }
            }
            for (k in 1 until 24) {
                val x = k * 2 * cell
                val major = k % 6 == 0
                drawRect(grid, Offset(x - 0.5f, if (major) 0f else h * 0.7f), Size(1.2f, if (major) h else h * 0.3f))
            }
            if (day != null && day.date == now.toLocalDate()) {
                val x = (now.hour * 60 + now.minute) / 1440f * w
                drawRoundRect(marker, Offset(x - 2f, 0f), Size(4f, h), CornerRadius(2f, 2f))
            }
        }
        if (labels) {
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("00", "06", "12", "18", "24").forEach {
                    Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Погодинна шкала: 24 закруглені «таблетки» з проміжками. Якщо пів години є світло,
 * а пів — ні, таблетка ділиться навпіл. Поточний час — лінія з трикутником.
 */
@Composable
fun HourBar(
    day: Day?,
    now: ZonedDateTime,
    maybeAsOff: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    labels: Boolean = true,
) {
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val marker = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.surfaceContainer
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val w = size.width
            val h = size.height
            val top = 6.dp.toPx()
            val bh = h - top
            val gap = (w / 24f) * 0.16f
            val pw = (w - gap * 23f) / 24f
            val r = CornerRadius(minOf(pw * 0.38f, 7.dp.toPx()))
            for (hr in 0 until 24) {
                val x = hr * (pw + gap)
                if (day == null) {
                    drawRoundRect(empty, Offset(x, top), Size(pw, bh), r)
                    continue
                }
                val a = Sched.norm(day.slots[hr * 2], maybeAsOff)
                val b = Sched.norm(day.slots[hr * 2 + 1], maybeAsOff)
                drawRoundRect(Pal.slot(a), Offset(x, top), Size(pw, bh), r)
                if (a != b) {
                    // друга половина години іншим кольором (обрізаємо прямокутник під закруглення)
                    clipRect(left = x + pw / 2f, top = top, right = x + pw, bottom = top + bh) {
                        drawRoundRect(Pal.slot(b), Offset(x, top), Size(pw, bh), r)
                    }
                }
            }
            if (day != null && day.date == now.toLocalDate()) {
                val mx = (now.hour * 60 + now.minute) / 1440f * w
                val lw = 3.dp.toPx()
                drawRect(ring, Offset(mx - lw, top - 2f), Size(lw * 2, bh + 4f))
                drawRoundRect(marker, Offset(mx - lw / 2, top), Size(lw, bh), CornerRadius(lw, lw))
                val t = Path().apply {
                    moveTo(mx - 6.dp.toPx(), 0f)
                    lineTo(mx + 6.dp.toPx(), 0f)
                    lineTo(mx, top + 3.dp.toPx())
                    close()
                }
                drawPath(t, marker)
            }
        }
        if (labels) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                for (hr in 0 until 24 step 2) {
                    Text(
                        "%02d".format(hr), fontSize = 10.sp, modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun Dot(c: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(c))
}

@Composable
fun StatusPill(text: String, c: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(c.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(c, 9.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, color = c, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
fun GroupBadge(g: String, big: Boolean = false) {
    Text(
        "Група ${groupLabel(g)}",
        fontWeight = FontWeight.Bold,
        fontSize = if (big) 17.sp else 14.sp,
        color = MaterialTheme.colorScheme.onPrimary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = if (big) 16.dp else 12.dp, vertical = if (big) 8.dp else 5.dp),
    )
}

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Text(
        title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp),
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
fun SwitchRow(title: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(
                sub, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
