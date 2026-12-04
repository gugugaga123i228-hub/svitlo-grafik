package ua.promt.svitlo

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

/** Дашборд: усі групи регіону на сьогодні/завтра + статистика. */
@Composable
fun AllGroupsScreen(vm: MainVM, now: ZonedDateTime, back: () -> Unit) {
    val ctx = LocalContext.current
    val v by vm.changes.collectAsState()
    val s = remember(v) { vm.settings() }
    var region by rememberSaveable { mutableStateOf(vm.places().firstOrNull()?.region ?: Region.KYIV) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    var stats by rememberSaveable { mutableStateOf(false) }
    var q by rememberSaveable { mutableStateOf("") }
    val days = remember(v, region) { vm.days(region) }
    val mine = remember(v) { vm.places().filter { it.region == region }.map { it.group }.toSet() }
    val groups = remember(days) { groupsOf(days) }

    fun load() {
        loading = true; err = null
        vm.loadRegion(region) { e -> loading = false; err = e }
    }
    LaunchedEffect(region) {
        if (System.currentTimeMillis() - vm.fetchedAt(region) > 10 * 60_000L) load()
    }

    val date = now.toLocalDate().plusDays(if (tomorrow) 1 else 0)
    val shown = groups.filter { g -> q.isBlank() || groupLabel(g).contains(q.trim().replace(',', '.'), true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Дашборд", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    IconButton(onClick = {
                        val txt = buildString {
                            append("⚡ ${region.title} · ${dayLong(date)}\n")
                            for (g in groups) {
                                val d = days[g]?.firstOrNull { it.date == date } ?: continue
                                val off = Refresher.offList(d, s.maybeAsOff)
                                append("\nГрупа ${groupLabel(g)}: ${off.ifBlank { "без відключень" }}")
                            }
                            append("\n\nДжерело: ${region.siteUrl}")
                        }
                        share(ctx, txt)
                    }) { Icon(Icons.Default.Share, "Поділитися") }
                    if (loading) CircularProgressIndicator(Modifier.size(22.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = { load() }) { Icon(Icons.Default.Refresh, "Оновити") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Region.entries.filter { it.available }.sortedBy { it.area.ordinal }.forEach { r ->
                    FilterChip(
                        selected = r == region, onClick = { region = r; q = "" },
                        label = { Text(r.title) }, shape = RoundedCornerShape(50),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!stats, { stats = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Графік") }
                SegmentedButton(stats, { stats = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Статистика") }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    SegmentedButton(!tomorrow, { tomorrow = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Сьогодні") }
                    SegmentedButton(tomorrow, { tomorrow = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Завтра") }
                }
                Spacer(Modifier.width(10.dp))
                OutlinedTextField(
                    value = q, onValueChange = { q = it.take(6) },
                    placeholder = { Text("Група…") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    modifier = Modifier.width(140.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                dayLong(date) + vm.updateLabel(region).let { if (it.isNotBlank()) " · ДТЕК оновив $it" else "" } +
                    (if (groups.isNotEmpty()) " · груп: ${groups.size}" else "") +
                    (vm.source(region)?.let { " · джерело: ${it.label}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            err?.let { Text("Помилка: $it", color = Pal.Off, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(10.dp))
            val any = groups.any { g -> days[g]?.any { it.date == date } == true }
            if (!any && !loading) {
                Text(
                    if (tomorrow) "Графік на завтра ще не опубліковано." else "Графіка на цей день немає.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
            }
            if (any) Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(26.dp),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(region.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    if (stats) StatsBlock(shown, days, date, s, mine)
                    else shown.forEachIndexed { i, g ->
                        val d = days[g]?.firstOrNull { it.date == date }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(
                                groupLabel(g),
                                fontWeight = if (g in mine) FontWeight.ExtraBold else FontWeight.Medium,
                                color = if (g in mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.width(if (s.gpv) 70.dp else 44.dp),
                            )
                            TimelineBar(
                                d, now, s.maybeAsOff, Modifier.weight(1f), height = 22.dp,
                                labels = i == shown.lastIndex, style = s.barStyle,
                            )
                            Text(
                                d?.let { Refresher.fmtHours(it.hours(Slot.OFF, s.maybeAsOff)) } ?: "—",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.width(58.dp).padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Legend(Pal.Off, "Відключення")
                Legend(Pal.On, "Світло є")
                Legend(Pal.Maybe, "Можливо")
            }
        }
    }
}

@Composable
private fun StatsBlock(groups: List<String>, days: Map<String, List<Day>>, date: java.time.LocalDate, s: Settings, mine: Set<String>) {
    val rows = groups.mapNotNull { g -> days[g]?.firstOrNull { it.date == date }?.let { g to it.hours(Slot.OFF, s.maybeAsOff) } }
    if (rows.isEmpty()) return
    val avg = rows.sumOf { it.second } / rows.size
    val best = rows.minBy { it.second }
    val worst = rows.maxBy { it.second }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        StatTile("Середнє", Refresher.fmtHours(Math.round(avg * 10) / 10.0), Modifier.weight(1f))
        StatTile("Найменше", "${groupLabel(best.first)} · ${Refresher.fmtHours(best.second)}", Modifier.weight(1f))
        StatTile("Найбільше", "${groupLabel(worst.first)} · ${Refresher.fmtHours(worst.second)}", Modifier.weight(1f))
    }
    Spacer(Modifier.height(14.dp))
    Text("Годин без світла", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
    rows.sortedByDescending { it.second }.forEach { (g, h) ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
            Text(
                groupLabel(g), modifier = Modifier.width(if (s.gpv) 70.dp else 44.dp),
                fontWeight = if (g in mine) FontWeight.ExtraBold else FontWeight.Medium,
                color = if (g in mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Box(
                Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Box(
                    Modifier.fillMaxHeight().fillMaxWidth((h / 24.0).toFloat().coerceIn(0.01f, 1f))
                        .clip(RoundedCornerShape(8.dp)).background(Pal.Off),
                )
            }
            Text(Refresher.fmtHours(h), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(58.dp).padding(start = 8.dp))
        }
    }
}

@Composable
private fun StatTile(title: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}
