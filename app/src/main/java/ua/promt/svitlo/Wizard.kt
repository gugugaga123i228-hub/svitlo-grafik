package ua.promt.svitlo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val STEP_NAMES = listOf("Регіон", "Постачальник", "Адреса", "Будинок і назва")

/** Додавання/зміна місця покроково: регіон → постачальник → адреса (або група) → будинок і назва. */
@Composable
fun EditScreen(vm: MainVM, editId: String?, back: () -> Unit, saved: (String?) -> Unit) {
    val orig = remember { editId?.let { id -> vm.places().firstOrNull { it.id == id } } }
    var step by rememberSaveable { mutableIntStateOf(if (orig != null) 2 else 0) }
    var area by rememberSaveable { mutableStateOf(orig?.region?.area ?: Area.KYIV_CITY) }
    var region by rememberSaveable { mutableStateOf(orig?.region ?: Region.KYIV) }
    var byAddress by rememberSaveable { mutableStateOf(orig?.byAddress ?: true) }
    var group by rememberSaveable { mutableStateOf(orig?.group ?: "") }
    var city by rememberSaveable { mutableStateOf(orig?.city ?: "") }
    var street by rememberSaveable { mutableStateOf(orig?.street ?: "") }
    var house by rememberSaveable { mutableStateOf(orig?.house ?: "") }
    var cityId by rememberSaveable { mutableStateOf("") }
    // спосіб пошуку адреси: як у постачальника, або запасний — через сайт ДТЕК
    var addrMode by rememberSaveable { mutableStateOf(orig?.region?.let { if (it.addr == Addr.YASNO) Addr.YASNO else it.addr } ?: Addr.YASNO) }
    var streetId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(orig?.name ?: "") }
    var notify by rememberSaveable { mutableStateOf(orig?.notify ?: true) }
    var houseGroups by remember { mutableStateOf(orig?.let { listOf(it.group) + it.extraGroups } ?: emptyList()) }
    var outage by remember { mutableStateOf(orig?.outage) }

    var dataVersion by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var houses by remember { mutableStateOf<List<House>?>(null) }
    var loadingHouses by remember { mutableStateOf(false) }
    var housesError by remember { mutableStateOf<String?>(null) }

    fun loadData() {
        loading = true; loadError = null
        vm.loadRegion(region) { e -> loading = false; loadError = e; dataVersion++ }
    }

    fun loadHouses() {
        if (street.isBlank()) return
        loadingHouses = true; housesError = null; houses = null
        val load: (Region, String, String, (Result<List<House>>) -> Unit) -> Unit =
            if (addrMode == Addr.DTEK && region.addr == Addr.YASNO) vm::dtekHouses else vm::houses
        load(region, city, street) { res ->
            loadingHouses = false
            res.onSuccess { list ->
                houses = list
                if (list.isEmpty()) housesError = "Для цієї вулиці постачальник не повернув будинків"
                list.firstOrNull { it.number == house }?.let { houseGroups = it.groups; outage = it.outage }
            }.onFailure { housesError = it.message ?: "Помилка" }
        }
    }

    fun goBack() = if (step > 0 && !(orig != null && step == 2)) step-- else back()
    BackHandler { goBack() }

    val title = if (orig == null) "Додавання адреси" else "Зміна адреси"
    val canNext = when (step) {
        2 -> if (byAddress) street.isNotBlank() && (!region.hasCities || city.isNotBlank()) &&
            (region.addr != Addr.YASNO || addrMode == Addr.DTEK || streetId.isNotBlank()) else group.isNotBlank()
        3 -> name.isNotBlank() && (!byAddress || (house.isNotBlank() && houseGroups.isNotEmpty()))
        else -> false
    }

    Scaffold(
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    title = {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(title, fontWeight = FontWeight.Bold, fontSize = 26.sp)
                            Text(
                                "Крок ${step + 1} з 4 — ${STEP_NAMES[step]}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { goBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                    },
                    actions = { Spacer(Modifier.width(48.dp)) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                LinearProgressIndicator(
                    progress = { (step + 1) / 4f },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        },
        bottomBar = {
            if (step >= 2) Box(Modifier.fillMaxWidth().imePadding().padding(16.dp)) {
                Button(
                    enabled = canNext,
                    onClick = {
                        if (step == 2) {
                            if (byAddress && (region.addr != Addr.YASNO || addrMode == Addr.DTEK) && houses == null && !loadingHouses) loadHouses()
                            if (name.isBlank()) name = defaultName(vm)
                            step = 3
                        } else {
                            val p = Place(
                                id = orig?.id ?: "",
                                name = name.trim(),
                                region = region,
                                byAddress = byAddress,
                                group = if (byAddress) houseGroups.first() else group,
                                city = if (byAddress && region.hasCities) city else "",
                                street = if (byAddress) street else "",
                                house = if (byAddress) house else "",
                                notify = notify,
                                outage = if (byAddress) outage else null,
                                extraGroups = if (byAddress) houseGroups.drop(1) else emptyList(),
                            )
                            vm.save(p)
                            saved(orig?.id)
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text(if (step == 2) "Далі" else "Зберегти", fontSize = 17.sp) }
            }
        },
    ) { pad ->
        AnimatedContent(
            step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                slideInHorizontally { it * dir / 3 } togetherWith slideOutHorizontally { -it * dir / 3 }
            },
            label = "step",
            modifier = Modifier.padding(pad),
        ) { st ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .padding(top = 12.dp, bottom = 24.dp),
            ) {
                when (st) {
                    0 -> Area.entries.forEach { a ->
                        val ops = Region.entries.filter { it.area == a }
                        ChoiceCard(
                            a.title,
                            sub = if (ops.none { it.available }) "графік не публікується у відкритому вигляді"
                            else ops.filter { it.available }.joinToString(" · ") { it.supplier.removePrefix("ПрАТ ").removePrefix("АТ ") },
                            selected = a == area,
                            dim = ops.none { it.available },
                        ) {
                            if (a != area) { area = a; region = ops.firstOrNull { it.available } ?: ops.first() }
                            step = 1
                        }
                    }

                    1 -> {
                        val list = Region.entries.filter { it.area == area }
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        list.forEachIndexed { i, r ->
                            ChoiceCard(
                                r.supplier, tag = if (i == 0 && r.available) "основний" else null, selected = r == region && r.available,
                                sub = when {
                                    !r.available -> r.note
                                    r.isCek -> "Дніпро та частина області · графік і групи за адресою"
                                    r.addr != Addr.NONE -> "Графік і пошук групи за адресою"
                                    else -> "Графік за групою · джерело: ${r.sources.first().label}"
                                },
                                enabled = r.available,
                            ) {
                                if (r != region) {
                                    region = r; city = ""; street = ""; house = ""; houses = null; houseGroups = emptyList(); group = ""
                                    cityId = ""; streetId = ""; addrMode = r.addr
                                }
                                byAddress = r.addr != Addr.NONE && byAddress
                                if (r.addr == Addr.NONE) byAddress = false
                                step = 2
                            }
                            if (!r.available && r.site.isNotBlank()) TextButton(onClick = {
                                runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(r.site))) }
                            }) { Text("Відкрити сайт оператора") }
                        }
                        ChoiceCard(
                            "АТ «Укрзалізниця»",
                            sub = "Для будинків, живлених від мереж залізниці. Графік не публікується у відкритому вигляді — додати автоматично поки неможливо",
                            enabled = false,
                        ) {}
                        Text(
                            "Постачальника вказано в рахунку за світло або в особистому кабінеті.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(6.dp),
                        )
                    }

                    2 -> {
                        Text(
                            region.supplier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                        )
                        if (region.addr != Addr.NONE) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            SegmentedButton(byAddress, { byAddress = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("За адресою") }
                            SegmentedButton(!byAddress, { byAddress = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("За групою") }
                        } else {
                            val ctx = androidx.compose.ui.platform.LocalContext.current
                            Text(
                                "${region.supplier} не має відкритого пошуку групи за адресою. Оберіть свою групу — " +
                                    "її можна дізнатися на сайті оператора або в рахунку.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = {
                                runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(region.site))) }
                            }) { Text("Дізнатися групу на сайті оператора") }
                        }
                        Spacer(Modifier.height(16.dp))
                        val streetMap = remember(region, dataVersion) { vm.streets(region) }
                        val groupsFromSite = remember(region, dataVersion) { groupsOf(vm.days(region)) }
                        LaunchedEffect(region, byAddress) {
                            val localList = region.addr == Addr.DTEK || region.addr == Addr.CEK || addrMode == Addr.DTEK
                            val need = if (byAddress && localList) vm.streets(region).isEmpty() else groupsOf(vm.days(region)).isEmpty()
                            if (need && !loading) loadData()
                        }
                        if (loading) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Завантажую дані з сайту ${region.short}… (до 30 с)")
                        }
                        loadError?.let {
                            Text("Не вдалося завантажити: $it", color = Pal.Off, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { loadData() }) { Text("Спробувати ще раз") }
                        }
                        if (byAddress && region.addr == Addr.YASNO && addrMode != Addr.DTEK) {
                            if (region.hasCities) {
                                RemotePick("Населений пункт", Icons.Default.LocationCity, city, "Дніпро",
                                    onPick = { c -> city = c.label; cityId = c.id; street = ""; streetId = ""; house = ""; houseGroups = emptyList() },
                                ) { q, done -> vm.yasno(region, "city", null, null, q, done) }
                                Spacer(Modifier.height(10.dp))
                            }
                            if (!region.hasCities || cityId.isNotBlank()) {
                                RemotePick("Вулиця", Icons.Default.Search, street, "Шевченка",
                                    onPick = { c -> street = c.label; streetId = c.id; house = ""; houseGroups = emptyList() },
                                ) { q, done -> vm.yasno(region, "street", cityId.ifBlank { null }, null, q, done) }
                            }
                            if (region.dtek != null) TextButton(onClick = {
                                addrMode = Addr.DTEK; city = ""; street = ""; cityId = ""; streetId = ""
                                loading = true; loadError = null
                                vm.loadDtekStreets(region) { e -> loading = false; loadError = e; dataVersion++ }
                            }) { Text("Не знаходить? Шукати через сайт ДТЕК") }
                        } else if (byAddress) {
                            if (region.hasCities) {
                                SearchPick(
                                    label = "Населений пункт", icon = Icons.Default.LocationCity,
                                    value = city, options = streetMap.keys.sorted(),
                                    onPick = { if (it != city) { city = it; street = ""; house = ""; houses = null; houseGroups = emptyList() } },
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            if (!region.hasCities || city.isNotBlank()) {
                                SearchPick(
                                    label = "Вулиця", icon = Icons.Default.Search, value = street,
                                    options = streetMap[if (region.hasCities) city else ""].orEmpty()
                                        .ifEmpty { if (!region.hasCities) streetMap.values.firstOrNull().orEmpty() else emptyList() }
                                        .sorted(),
                                    allowFree = streetMap.isEmpty(),
                                    onPick = { if (it != street) { street = it; house = ""; houseGroups = emptyList(); outage = null; houses = null } },
                                )
                            }
                        } else {
                            val list = (groupsFromSite.ifEmpty { FALLBACK_GROUPS } + listOfNotNull(group.takeIf { it.isNotBlank() }))
                                .distinct().sortedWith(groupOrder)
                            Text(
                                if (groupsFromSite.isNotEmpty()) "${groupsFromSite.size} груп у графіку ${region.short}"
                                else "Графік ще не завантажено — показано групи 1.1–9.2",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                list.forEach { g ->
                                    FilterChip(
                                        selected = group == g, onClick = { group = g },
                                        label = { Text(groupLabel(g), fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                                        modifier = Modifier.width(76.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            var custom by remember { mutableStateOf("") }
                            OutlinedTextField(
                                value = custom,
                                onValueChange = { custom = it.take(12); normalizeGroup(it)?.let { g -> group = g } },
                                label = { Text("Або введіть номер групи, напр. 14.1") },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    else -> {
                        LaunchedEffect(Unit) { if (byAddress && (region.addr != Addr.YASNO || addrMode == Addr.DTEK) && houses == null && !loadingHouses) loadHouses() }
                        if (byAddress) {
                            Text(
                                listOf(city, street).filter { it.isNotBlank() }.joinToString(", "),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                            )
                            if (region.addr == Addr.YASNO && addrMode != Addr.DTEK) {
                                var resolving by remember { mutableStateOf(false) }
                                var resolveErr by remember { mutableStateOf<String?>(null) }
                                RemotePick("Номер будинку", Icons.Default.Search, house, "12", minLen = 1,
                                    onPick = { c ->
                                        house = c.label; houseGroups = emptyList(); resolving = true; resolveErr = null
                                        vm.yasnoGroup(region, cityId.ifBlank { null }, streetId, c.id) { g ->
                                            resolving = false
                                            if (g != null) houseGroups = listOf("GPV$g") else resolveErr = "Оператор не вказав групу для цього будинку"
                                        }
                                    },
                                ) { q, done -> vm.yasno(region, "house", cityId.ifBlank { null }, streetId, q, done) }
                                if (resolving) Text("Визначаю групу…", style = MaterialTheme.typography.bodySmall)
                                resolveErr?.let { Text(it, color = Pal.Maybe, style = MaterialTheme.typography.bodySmall) }
                            } else HousePicker(houses, loadingHouses, housesError, house, onRetry = { loadHouses() }) { h ->
                                house = h.number; houseGroups = h.groups; outage = h.outage
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                        OutlinedTextField(
                            value = name, onValueChange = { name = it.take(30) },
                            label = { Text("Назва (Дім, Дача, Робота…)") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Дім", "Дача", "Робота", "Батьки").forEach { n ->
                                FilterChip(selected = name == n, onClick = { name = n }, label = { Text(n) })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            shape = RoundedCornerShape(20.dp),
                        ) { SwitchRow("Сповіщення", "Нагадування перед відключенням і коли світло з'явиться", notify) { notify = it } }
                        val g = if (byAddress) houseGroups.firstOrNull() else group
                        if (g != null && (!byAddress || house.isNotBlank())) {
                            Spacer(Modifier.height(14.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                shape = RoundedCornerShape(22.dp),
                            ) {
                                Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(if (byAddress) "Будинок $house" else "Обрано групу", fontWeight = FontWeight.SemiBold)
                                        Text(region.supplier, style = MaterialTheme.typography.bodySmall)
                                        if (byAddress && houseGroups.size > 1) Text(
                                            "Також у групах: " + houseGroups.drop(1).joinToString { groupLabel(it) },
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        outage?.let {
                                            Text("Зараз: ${it.type} ${it.start} – ${it.end}".trim(), style = MaterialTheme.typography.bodySmall, color = Pal.Off)
                                        }
                                    }
                                    GroupBadge(g)
                                }
                            }
                        } else if (byAddress && house.isNotBlank() && houses != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Постачальник не вказав групу для цього будинку. Поверніться і додайте «За групою».",
                                color = Pal.Maybe, style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun defaultName(vm: MainVM): String {
    val used = vm.places().map { it.name }.toSet()
    return listOf("Дім", "Дача", "Робота", "Батьки").firstOrNull { it !in used } ?: ""
}

/** Великий пункт вибору (регіон / постачальник). */
@Composable
private fun ChoiceCard(
    title: String,
    sub: String? = null,
    tag: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    dim: Boolean = false,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
        ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(Modifier.padding(horizontal = 22.dp, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = if (enabled && !dim) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (sub != null) Text(
                    sub, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (tag != null) {
                Spacer(Modifier.width(10.dp))
                Text(
                    tag, color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            } else if (enabled) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Поле з пошуком через API: друкуєте — приходять варіанти з сервера оператора. Повертає вибраний пункт. */
@Composable
private fun RemotePick(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    example: String,
    minLen: Int = 3,
    onPick: (Choice) -> Unit,
    search: (String, (Result<List<Choice>>) -> Unit) -> Unit,
) {
    var q by remember(value) { mutableStateOf(value) }
    var editing by remember { mutableStateOf(value.isBlank()) }
    var results by remember { mutableStateOf<List<Choice>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q, editing) {
        if (!editing || q.trim().length < minLen) { results = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(450)
        busy = true; err = null
        search(q.trim()) { r ->
            busy = false
            r.onSuccess { results = it }.onFailure { err = it.message; results = emptyList() }
        }
    }
    OutlinedTextField(
        value = q, onValueChange = { q = it; editing = true },
        label = { Text(label) }, placeholder = { Text("напр. $example") },
        leadingIcon = { Icon(icon, null) },
        trailingIcon = { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    if (editing) {
        val hint = when {
            q.trim().length < minLen -> if (minLen > 1) "Введіть щонайменше $minLen літери" else null
            err != null -> "Помилка пошуку: $err"
            !busy && results.isEmpty() -> "Нічого не знайдено — спробуйте частину назви"
            else -> null
        }
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(6.dp))
        if (results.isNotEmpty()) Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            Column {
                results.take(20).forEach { c ->
                    Text(
                        c.label,
                        Modifier.fillMaxWidth().clickable { q = c.label; editing = false; onPick(c) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
