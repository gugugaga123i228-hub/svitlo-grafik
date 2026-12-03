package ua.promt.svitlo

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime

@Composable
fun DetailScreen(vm: MainVM, id: String, now: ZonedDateTime, back: () -> Unit, go: (Scr) -> Unit) {
    val ctx = LocalContext.current
    val v by vm.changes.collectAsState()
    val p = remember(v) { vm.places().firstOrNull { it.id == id } }
    if (p == null) {
        androidx.compose.runtime.LaunchedEffect(Unit) { back() }
        return
    }
    val s = remember(v) { vm.settings() }
    val today = now.toLocalDate()
    val days = remember(v, p.group) { vm.days(p.region)[p.group].orEmpty().filter { !it.date.isBefore(today) } }
    var sel by rememberSaveable { mutableStateOf(0) }
    var askDelete by remember { mutableStateOf(false) }
    val day = days.getOrNull(sel.coerceAtMost((days.size - 1).coerceAtLeast(0)))

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(p.name, fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    IconButton(onClick = { vm.move(p.id, -1) }) { Icon(Icons.Default.ArrowUpward, "Вище") }
                    IconButton(onClick = { vm.move(p.id, 1) }) { Icon(Icons.Default.ArrowDownward, "Нижче") }
                    IconButton(onClick = { go(Scr.Edit(p.id)) }) { Icon(Icons.Default.Edit, "Змінити") }
                    IconButton(onClick = { askDelete = true }) { Icon(Icons.Default.Delete, "Видалити") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (p.byAddress) p.address else "Група ${groupLabel(p.group)}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        p.region.supplier + if (p.byAddress) " · група з сайту ${p.region.short}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (p.extraGroups.isNotEmpty()) Text(
                        "Також у групах: " + p.extraGroups.joinToString { groupLabel(it) },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                GroupBadge(p.group, big = true)
            }
            Spacer(Modifier.height(14.dp))
            val st = statusOf(vm.days(p.region)[p.group].orEmpty(), s, now)
            StatusPill(st.text, st.color)
            if (st.hint.isNotBlank()) Text(
                st.hint, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(Modifier.height(18.dp))
            if (days.isEmpty()) {
                Text(
                    "Графік для цієї групи ще не завантажено. Потягніть вниз на головному екрані, щоб оновити.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                if (days.size > 1) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        days.forEachIndexed { i, d ->
                            SegmentedButton(
                                selected = sel == i, onClick = { sel = i },
                                shape = SegmentedButtonDefaults.itemShape(i, days.size),
                            ) { Text(dayTitle(d.date, today)) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                day?.let { d -> DayCard(d, s, now) }
            }

            Spacer(Modifier.height(16.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(20.dp),
            ) {
                SwitchRow(
                    "Сповіщення для цього місця",
                    "За ${s.leads.sorted().joinToString(", ")} хв до відключення" +
                        (if (s.atStart) ", у момент відключення" else "") +
                        (if (s.atEnd) ", коли світло з'явиться" else ""),
                    p.notify,
                ) { vm.save(p.copy(notify = it)) }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.region.siteUrl))) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null)
                Spacer(Modifier.width(8.dp))
                Text("Відкрити графік на сайті ДТЕК")
            }
            Text(
                "Графік ДТЕК оновлено: ${vm.updateLabel(p.region).ifBlank { "—" }} · перевірено ${agoText(vm.fetchedAt(p.region))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }

    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text("Видалити «${p.name}»?") },
        text = { Text("Нагадування для цього місця більше не надходитимуть.") },
        confirmButton = { TextButton(onClick = { askDelete = false; vm.remove(p.id); back() }) { Text("Видалити") } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Скасувати") } },
    )
}

@Composable
fun DayCard(d: Day, s: Settings, now: ZonedDateTime) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(dayLong(d.date), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            TimelineBar(d, now, s.maybeAsOff, height = 30.dp, style = s.barStyle)
            Spacer(Modifier.height(12.dp))
            val on = d.hours(Slot.ON, s.maybeAsOff)
            val off = d.hours(Slot.OFF, s.maybeAsOff)
            val maybe = d.hours(Slot.MAYBE, s.maybeAsOff)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend(Pal.On, "Зі світлом ${Refresher.fmtHours(on)}")
                Legend(Pal.Off, "Без світла ${Refresher.fmtHours(off)}")
            }
            if (maybe > 0) Legend(Pal.Maybe, "Можливо ${Refresher.fmtHours(maybe)}")
            Spacer(Modifier.height(12.dp))
            SpanList(d, s, now)
        }
    }
}

/** Список проміжків доби («00:00–04:30 · Світла немає · 4 год 30 хв»). */
@Composable
fun SpanList(d: Day, s: Settings, now: ZonedDateTime, showSummary: Boolean = false) {
    Column {
            val spans = Sched.spans(d, s.maybeAsOff)
            spans.forEach { sp ->
                val active = !now.isBefore(sp.start) && now.isBefore(sp.end)
                val past = !now.isBefore(sp.end)
                val off = sp.slot != Slot.ON
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            when {
                                active -> Pal.slot(sp.slot).copy(alpha = 0.18f)
                                off -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        )
                        .then(
                            if (active) Modifier.border(2.dp, Pal.slot(sp.slot), RoundedCornerShape(16.dp))
                            else Modifier,
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (off) Icon(
                        Icons.Default.FlashOff, null, Modifier.size(16.dp),
                        tint = Pal.slot(sp.slot).copy(alpha = if (past) 0.45f else 1f),
                    ) else Dot(Pal.On.copy(alpha = if (past) 0.45f else 1f))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        Sched.spanLabel(sp, d.date).replace("–", " – "), fontWeight = FontWeight.SemiBold,
                        color = when {
                            active -> Pal.slot(sp.slot)
                            past -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.width(124.dp),
                    )
                    Text(
                        when (sp.slot) {
                            Slot.ON -> "Світло є"
                            Slot.OFF -> "Світла немає"
                            Slot.MAYBE -> "Можливо"
                        },
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        Sched.duration(sp.minutes), style = MaterialTheme.typography.bodySmall,
                        color = if (active) Pal.slot(sp.slot) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (showSummary) {
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .border(1.dp, MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Legend(Pal.On, "Світло є")
                        Legend(Pal.Off, "Світла немає")
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Refresher.fmtHours(d.hours(Slot.ON, s.maybeAsOff)), fontWeight = FontWeight.SemiBold)
                        Text(Refresher.fmtHours(d.hours(Slot.OFF, s.maybeAsOff)), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
    }
}

@Composable
fun Legend(c: androidx.compose.ui.graphics.Color, t: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Dot(c, 8.dp)
        Spacer(Modifier.width(6.dp))
        Text(t, style = MaterialTheme.typography.bodySmall)
    }
}
