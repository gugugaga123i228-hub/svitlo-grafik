package ua.promt.svitlo

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(vm: MainVM, back: () -> Unit) {
    val ctx = LocalContext.current
    val v by vm.changes.collectAsState()
    val s = remember(v) { vm.settings() }
    val events = remember(v) { vm.nextEvents() }
    fun set(n: Settings) = vm.saveSettings(n)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Налаштування", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 32.dp),
        ) {
            Section("Нагадування про відключення") {
                Label("За скільки хвилин попереджати (можна кілька)")
                Chips(listOf(5, 10, 15, 20, 30, 60, 120), { s.leads.contains(it) }, { "$it хв" }) { m ->
                    val l = if (s.leads.contains(m)) s.leads - m else s.leads + m
                    set(s.copy(leads = l.sorted()))
                }
                SwitchRow("У момент відключення", "«Світло вимикають» рівно за графіком", s.atStart) {
                    set(s.copy(atStart = it))
                }
                SwitchRow("Коли світло з'являється", null, s.atEnd) { set(s.copy(atEnd = it)) }
                Label("Нагадати перед появою світла")
                Chips(listOf(0, 5, 10, 15, 30), { s.beforeOn == it }, { if (it == 0) "Ні" else "$it хв" }) {
                    set(s.copy(beforeOn = it))
                }
                SwitchRow("Також про можливі відключення", "Жовті години («можливо») у графіку", s.notifyMaybe) {
                    set(s.copy(notifyMaybe = it))
                }
            }

            Section("Сповіщення про зміни") {
                SwitchRow("Новий графік на завтра", "Коли оператор опублікує графік", s.notifyTomorrow) {
                    set(s.copy(notifyTomorrow = it))
                }
                SwitchRow("Графік змінено", "Якщо оператор змінив години на сьогодні/завтра", s.notifyChanges) {
                    set(s.copy(notifyChanges = it))
                }
                SwitchRow(
                    "Змінилась група будинку", "Для адрес: оператор переніс будинок в іншу групу", s.notifyGroupChange,
                ) { set(s.copy(notifyGroupChange = it)) }
            }

            Section("Тихі години") {
                SwitchRow("Не турбувати вночі", "Без нагадувань у цей проміжок", s.quiet) { set(s.copy(quiet = it)) }
                if (s.quiet) {
                    Label("З")
                    Chips(listOf(21, 22, 23, 0), { s.quietFrom == it }, { "%02d:00".format(it) }) { set(s.copy(quietFrom = it)) }
                    Label("До")
                    Chips(listOf(5, 6, 7, 8, 9), { s.quietTo == it }, { "%02d:00".format(it) }) { set(s.copy(quietTo = it)) }
                }
            }

            Section("Графік") {
                SwitchRow(
                    "«Можливі» вважати відключенням", "Показувати жовті години червоними", s.maybeAsOff,
                ) { set(s.copy(maybeAsOff = it)) }
                Label("Перевіряти графік у фоні кожні")
                Chips(listOf(15, 30, 60, 120), { s.refreshMin == it }, { if (it < 60) "$it хв" else "${it / 60} год" }) {
                    set(s.copy(refreshMin = it))
                }
                val next = remember(v) { vm.nextCheck() }
                if (next > 0) Text(
                    "Наступна автоматична перевірка о " +
                        java.time.Instant.ofEpochMilli(next).atZone(Sched.TZ).let { Sched.hm(it) } +
                        " · також щоразу, коли відкриваєте застосунок",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            Section("Головний екран") {
                Label("Вигляд карток")
                Chips(listOf(0, 1), { s.homeView == it }, { if (it == 0) "Шкали" else "Список проміжків" }) {
                    set(s.copy(homeView = it))
                }
                Label("Стиль шкали")
                Chips(listOf(0, 1), { s.barStyle == it }, { if (it == 0) "По годинах" else "Суцільна" }) {
                    set(s.copy(barStyle = it))
                }
                SwitchRow("Показувати завтра", "Графік на завтра одразу в картці", s.showTomorrow) {
                    set(s.copy(showTomorrow = it))
                }
                SwitchRow("Проміжки під шкалою", "Час відключень маленькими мітками", s.showRanges) {
                    set(s.copy(showRanges = it))
                }
                SwitchRow("Підсумки годин", "Скільки годин зі світлом і без", s.showStats) {
                    set(s.copy(showStats = it))
                }
                SwitchRow("Зворотний відлік", "«через 1 год 20 хв» поруч із часом", s.countdown) {
                    set(s.copy(countdown = it))
                }
                SwitchRow("Назви груп як на сайті", "GPV14.1 замість 14.1", s.gpv) { set(s.copy(gpv = it)) }
            }

            Section("Віджети (безкоштовно)") {
                Text(
                    "Затисніть порожнє місце на робочому столі → Віджети → «Світло Графік». " +
                        "Є великий (сьогодні + завтра) і компактний. Для кожного віджета можна обрати своє місце.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                Label("Тема віджета")
                Chips(listOf(true, false), { s.widgetDark == it }, { if (it) "Темна" else "Світла" }) {
                    set(s.copy(widgetDark = it))
                }
                Label("Непрозорість фону")
                Chips(listOf(0, 40, 70, 90, 100), { s.widgetAlpha == it }, { "$it%" }) { set(s.copy(widgetAlpha = it)) }
                SwitchRow("Завтра у великому віджеті", null, s.widgetTomorrow) { set(s.copy(widgetTomorrow = it)) }
                Btn("Додати віджет на робочий стіл") {
                    val mgr = android.appwidget.AppWidgetManager.getInstance(ctx)
                    val ok = Build.VERSION.SDK_INT >= 26 && mgr.isRequestPinAppWidgetSupported &&
                        mgr.requestPinAppWidget(android.content.ComponentName(ctx, ScheduleWidget::class.java), null, null)
                    if (!ok) android.widget.Toast.makeText(
                        ctx, "Додайте вручну: затисніть робочий стіл → Віджети", android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            }

            Section("Вигляд") {
                Label("Тема")
                Chips(listOf(0, 1, 2, 3), { s.theme == it }, { listOf("Системна", "Світла", "Темна", "Чорна")[it] }) {
                    set(s.copy(theme = it))
                }
                Label("Колір")
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Pal.accents.forEachIndexed { i, (_, c) ->
                        Box(
                            Modifier.size(38.dp).background(c, CircleShape)
                                .border(
                                    if (s.accent == i) 3.dp else 0.dp,
                                    MaterialTheme.colorScheme.onSurface, CircleShape,
                                )
                                .clickable { set(s.copy(accent = i)) },
                            contentAlignment = Alignment.Center,
                        ) { if (s.accent == i) Icon(Icons.Default.Check, null, tint = Color.Black) }
                    }
                }
            }

            Section("Щоб нагадування точно приходили") {
                Text(
                    "На Xiaomi / Redmi (HyperOS, MIUI) система може «приспати» застосунок. " +
                        "Дозвольте роботу без обмежень батареї та автозапуск.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                val pm = ctx.getSystemService(PowerManager::class.java)
                val unrestricted = pm.isIgnoringBatteryOptimizations(ctx.packageName)
                Btn(if (unrestricted) "✅ Батарея: без обмежень" else "Батарея: зняти обмеження") {
                    runCatching {
                        ctx.startActivity(
                            Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
                        )
                    }
                }
                Btn("Автозапуск і дозволи застосунку") {
                    val miui = Intent().setClassName(
                        "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity",
                    )
                    runCatching { ctx.startActivity(miui) }.onFailure {
                        ctx.startActivity(
                            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
                        )
                    }
                }
                Btn(if (Notify.allowed(ctx)) "✅ Сповіщення дозволені" else "Дозволити сповіщення") {
                    ctx.startActivity(
                        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName),
                    )
                }
                if (!Alarms.canExact(ctx) && Build.VERSION.SDK_INT >= 31) Btn("Дозволити точні нагадування") {
                    runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) }
                }
                Btn("Звук і вібрація сповіщень") {
                    runCatching {
                        ctx.startActivity(
                            Intent(AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName)
                                .putExtra(AndroidSettings.EXTRA_CHANNEL_ID, Notify.CH_OUTAGE),
                        )
                    }
                }
                Btn("Надіслати тестове сповіщення") { vm.testNotification() }
            }

            Section("Найближчі нагадування") {
                if (events.isEmpty()) Text(
                    "Немає запланованих — додайте місце або дочекайтесь графіка.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                )
                events.forEach { e ->
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            dayTitle(e.at.toLocalDate(), Sched.today()) + ", " + Sched.hm(e.at),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        )
                        Text(e.title, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Text(
                "Світло Графік 2.0 · без реклами і без платних функцій\nДані — з сайтів, API і Telegram-каналів операторів мереж " +
                    "(ДТЕК, ЦЕК та обленерго); для ДТЕК є запасне джерело — відкрита копія outage-data-ua. Застосунок неофіційний; " +
                    "у разі розбіжностей правильним є графік оператора.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 20.dp, start = 6.dp, end = 6.dp),
            )
        }
    }
}

@Composable
private fun Label(t: String) {
    Text(
        t, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
    )
}

@Composable
private fun <T> Chips(items: List<T>, isSel: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { FilterChip(selected = isSel(it), onClick = { onClick(it) }, label = { Text(label(it)) }) }
    }
}

@Composable
private fun Btn(t: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(t)
    }
}
