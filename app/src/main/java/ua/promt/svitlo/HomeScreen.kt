package ua.promt.svitlo

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Cottage
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZonedDateTime

@Composable
fun HomeScreen(vm: MainVM, now: ZonedDateTime, go: (Scr) -> Unit) {
    val v by vm.changes.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val places = remember(v) { vm.places() }
    val s = remember(v) { vm.settings() }
    val err = remember(v) { vm.lastError() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Графіки світла", fontWeight = FontWeight.Bold, fontSize = 24.sp) },
                actions = {
                    IconButton(onClick = { go(Scr.All) }) { Icon(Icons.Default.Dashboard, "Дашборд усіх груп") }
                    IconButton(onClick = { vm.saveSettings(s.copy(homeView = 1 - s.homeView)) }) {
                        Icon(
                            if (s.homeView == 0) Icons.AutoMirrored.Filled.ViewList else Icons.Default.BarChart,
                            if (s.homeView == 0) "Показати списком" else "Показати шкалами",
                        )
                    }
                    IconButton(onClick = { go(Scr.Settings) }) { Icon(Icons.Default.Settings, "Налаштування") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { vm.refresh() },
            modifier = Modifier.padding(pad).fillMaxSize(),
        ) {
            if (places.isEmpty()) {
                EmptyState(onAdd = { go(Scr.Edit(null)) }, onAll = { go(Scr.All) })
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (err.isNotBlank() && !refreshing) item {
                        Banner(Icons.Default.Warning, Pal.Maybe, "Не вдалося оновити", err)
                    }
                    items(places, key = { it.id }) { p ->
                        PlaceCard(vm, p, vm.days(p.region)[p.group].orEmpty(), s, now) { go(Scr.Detail(p.id)) }
                    }
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            OutlinedButton(
                                onClick = { go(Scr.Edit(null)) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.height(58.dp),
                            ) {
                                Icon(Icons.Default.Add, null)
                                Spacer(Modifier.width(10.dp))
                                Text("Додати графік", fontSize = 18.sp)
                            }
                        }
                    }
                    item {
                        val r = places.first().region
                        Text(
                            "Дані з сайтів операторів мереж · перевірено ${agoText(vm.fetchedAt(r))}" +
                                vm.updateLabel(r).let { if (it.isNotBlank()) "\nДТЕК оновив графік: $it" else "" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit, onAll: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(96.dp).clip(RoundedCornerShape(32.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.ElectricBolt, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(24.dp))
        Text("Графіки відключень ДТЕК", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Додайте адресу (місто, вулиця, будинок) — застосунок сам дізнається вашу групу " +
                "і нагадає за 10 хвилин до відключення. Або просто оберіть групу.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("Додати адресу або групу")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onAll, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Переглянути всі групи")
        }
    }
}

@Composable
fun Banner(icon: ImageVector, c: Color, title: String, text: String, onClose: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = 0.14f)).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = c)
            if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodySmall)
        }
        if (onClose != null) IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Default.Close, "Закрити", Modifier.size(18.dp))
        }
    }
}

data class Status(val text: String, val color: Color, val hint: String, val sub: String = "")

fun statusOf(days: List<Day>, s: Settings, now: ZonedDateTime): Status {
    if (days.none { it.date == now.toLocalDate() }) {
        return Status("Графіка ще немає", Color.Gray, "ДТЕК поки не опублікував графік на сьогодні")
    }
    val tl = Sched.timeline(days, s.maybeAsOff)
    val (cur, next) = Sched.at(tl, now)
    if (cur == null) return Status("Графіка немає", Color.Gray, "")
    fun inT(t: ZonedDateTime) = if (s.countdown) " · через ${untilText(now, t)}" else ""
    return when (cur.slot) {
        Slot.ON -> Status(
            "Світло є", Pal.On,
            when {
                next == null -> "відключень не заплановано"
                next.slot == Slot.OFF -> "вимкнуть о ${Sched.hm(next.start)}${inT(next.start)}"
                else -> "можливе відключення о ${Sched.hm(next.start)}${inT(next.start)}"
            },
        )
        Slot.OFF -> Status(
            "Світла немає", Pal.Off,
            if (next == null) "увімкнення — після кінця графіка"
            else "увімкнуть о ${Sched.hm(cur.end)}${inT(cur.end)}",
        )
        Slot.MAYBE -> Status(
            "Можливе відключення", Pal.Maybe,
            if (next == null) "" else "до ${Sched.hm(cur.end)}${inT(cur.end)}",
        )
    }
}

fun placeIcon(p: Place): ImageVector {
    val n = p.name.lowercase()
    return when {
        "дач" in n || "село" in n || "бабус" in n -> Icons.Default.Cottage
        "робот" in n || "офіс" in n || "работ" in n -> Icons.Default.Business
        "дім" in n || "дом" in n || "квартир" in n || "хата" in n -> Icons.Default.Home
        else -> Icons.Default.Place
    }
}

/** Текст для «Поділитися». */
fun shareText(p: Place, days: List<Day>, s: Settings): String {
    val today = Sched.today()
    val sb = StringBuilder("⚡ ${p.name} · Група ${groupLabel(p.group)}")
    if (p.byAddress) sb.append("\n📍 ").append(p.address)
    for (d in days.filter { !it.date.isBefore(today) }) {
        val off = Refresher.offList(d, s.maybeAsOff)
        sb.append("\n\n").append(dayTitle(d.date, today)).append(", ").append(dayLong(d.date).substringAfter(", "))
        sb.append(if (off.isBlank()) "\n✅ відключень немає" else "\n🔴 без світла: $off (${Refresher.fmtHours(d.hours(Slot.OFF, s.maybeAsOff))})")
    }
    sb.append("\n\nДжерело: ").append(p.region.siteUrl)
    return sb.toString()
}

fun share(ctx: Context, text: String) {
    ctx.startActivity(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
            "Поділитися графіком",
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

@Composable
private fun PlaceCard(vm: MainVM, p: Place, days: List<Day>, s: Settings, now: ZonedDateTime, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val st = statusOf(days, s, now)
    val todayDate = now.toLocalDate()
    val today = days.firstOrNull { it.date == todayDate }
    val tomorrow = days.firstOrNull { it.date == todayDate.plusDays(1) }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp)) {
            // заголовок: іконка, назва, група, поділитися
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(placeIcon(p), null, Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            p.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false),
                        )
                        if (!p.notify) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Default.NotificationsOff, "Без сповіщень", Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        if (p.byAddress) p.address else p.region.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                GroupBadge(p.group)
                IconButton(onClick = { share(ctx, shareText(p, days, s)) }) {
                    Icon(Icons.Default.Share, "Поділитися", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))

            if (s.homeView == 1) {
                // режим «список»
                val avail = listOfNotNull(today, tomorrow.takeIf { s.showTomorrow })
                var sel by rememberSaveable(p.id) { mutableIntStateOf(0) }
                if (avail.size > 1 || (s.showTomorrow && today != null)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val labels = listOf(
                            "Сьогодні ${todayDate.dayOfMonth}",
                            "Завтра ${todayDate.plusDays(1).dayOfMonth}",
                        )
                        labels.forEachIndexed { i, l ->
                            SegmentedButton(
                                selected = sel == i, onClick = { sel = i },
                                shape = SegmentedButtonDefaults.itemShape(i, 2),
                            ) { Text(l) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                val d = if (sel == 0) today else tomorrow
                if (d != null) SpanList(d, s, now, showSummary = s.showStats)
                else NoData(if (sel == 0) "Графіка на сьогодні немає" else "Графік на завтра ще не опубліковано")
            } else {
                // режим «шкали»
                DayHeader("Сьогодні", today, s)
                Spacer(Modifier.height(6.dp))
                TimelineBar(today, now, s.maybeAsOff, style = s.barStyle)
                if (today == null) NoData("Відсутні дані")
                else if (s.showRanges) Ranges(today, s, now)
                if (s.showTomorrow) {
                    Spacer(Modifier.height(16.dp))
                    DayHeader("Завтра", tomorrow, s)
                    Spacer(Modifier.height(6.dp))
                    TimelineBar(tomorrow, now, s.maybeAsOff, style = s.barStyle)
                    if (tomorrow == null) NoData("Графік ще не опубліковано")
                    else if (s.showRanges) Ranges(tomorrow, s, now)
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(st.color, 14.dp)
                Spacer(Modifier.width(10.dp))
                Text(st.text, color = st.color, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
            if (st.hint.isNotBlank()) Text(
                st.hint.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 2.dp),
            )

            p.changedFrom?.let { old ->
                Spacer(Modifier.height(10.dp))
                Banner(
                    Icons.Default.SwapHoriz, MaterialTheme.colorScheme.primary,
                    "Група будинку змінилась: ${groupLabel(old)} → ${groupLabel(p.group)}",
                    "Графік і нагадування вже для нової групи",
                ) { vm.dismissChange(p) }
            }
            p.outage?.let { o ->
                Spacer(Modifier.height(10.dp))
                Banner(
                    Icons.Default.Warning, Pal.Off,
                    o.type.ifBlank { "Відключення за даними ДТЕК" },
                    listOfNotNull(
                        o.start.takeIf { it.isNotBlank() }?.let { "з $it" },
                        o.end.takeIf { it.isNotBlank() }?.let { "орієнтовно до $it" },
                    ).joinToString(" "),
                )
            }
        }
    }
}

@Composable
private fun DayHeader(title: String, d: Day?, s: Settings) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (d != null) Text(
            " · " + dayLong(d.date).substringAfter(", "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(bottom = 1.dp),
        ) else Spacer(Modifier.weight(1f))
        if (d != null && s.showStats) {
            val off = d.hours(Slot.OFF, s.maybeAsOff)
            Text(
                if (off == 0.0) "без відключень" else "без світла ${Refresher.fmtHours(off)}",
                style = MaterialTheme.typography.labelMedium,
                color = if (off == 0.0) Pal.On else Pal.Off,
            )
        }
    }
}

/** Проміжки без світла під шкалою — маленькими «пігулками». */
@Composable
private fun Ranges(d: Day, s: Settings, now: ZonedDateTime) {
    val spans = Sched.spans(d, s.maybeAsOff).filter { it.slot != Slot.ON }
    if (spans.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        spans.forEach { sp ->
            val past = !now.isBefore(sp.end)
            val active = !now.isBefore(sp.start) && now.isBefore(sp.end)
            val c = Pal.slot(sp.slot)
            Text(
                Sched.spanLabel(sp, d.date),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (past) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.copy(alpha = if (past) 0.06f else 0.16f))
                    .then(if (active) Modifier.border(1.5.dp, c, RoundedCornerShape(50)) else Modifier)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun NoData(t: String) {
    Text(
        t, style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
    )
}
