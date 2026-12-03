package ua.promt.svitlo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun RegionPicker(region: Region, onPick: (Region) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Регіон ДТЕК", style = MaterialTheme.typography.labelSmall)
                Text(region.title, style = MaterialTheme.typography.bodyLarge)
            }
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Region.entries.forEach { r ->
                DropdownMenuItem(text = { Text(r.title) }, onClick = { open = false; onPick(r) })
            }
        }
    }
}

private fun norm(s: String) = s.lowercase().replace('’', '\'').replace('ʼ', '\'').replace("ё", "е")

/** Поле з пошуком по довіднику: друкуєш частину назви — бачиш варіанти. */
@Composable
fun SearchPick(
    label: String,
    icon: ImageVector,
    value: String,
    options: List<String>,
    allowFree: Boolean = false,
    onPick: (String) -> Unit,
) {
    var q by remember(value) { mutableStateOf(value) }
    var editing by remember { mutableStateOf(value.isBlank()) }
    val matches = remember(q, options) {
        val n = norm(q.trim())
        if (n.isEmpty()) options.take(30)
        else {
            val parts = n.split(' ').filter { it.isNotBlank() }
            options.filter { o -> val no = norm(o); parts.all { no.contains(it) } }
                .sortedBy { o -> val no = norm(o); if (no.contains(parts.last())) no.indexOf(parts.last()) else 99 }
                .take(30)
        }
    }
    OutlinedTextField(
        value = q,
        onValueChange = { q = it; editing = true },
        label = { Text(label) },
        leadingIcon = { Icon(icon, null) },
        trailingIcon = {
            if (q.isNotEmpty()) IconButton(onClick = { q = ""; editing = true }) { Icon(Icons.Default.Clear, "Очистити") }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (editing) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            if (options.isEmpty()) {
                if (allowFree && q.isNotBlank()) {
                    TextButton(onClick = { editing = false; onPick(q.trim()) }, modifier = Modifier.padding(4.dp)) {
                        Text("Шукати «${q.trim()}»")
                    }
                } else Text("Довідник ще не завантажено", Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall)
            } else if (matches.isEmpty()) {
                Text("Нічого не знайдено", Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall)
            } else {
                Column {
                    matches.forEachIndexed { i, m ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                        Text(
                            m,
                            Modifier.fillMaxWidth().clickable { q = m; editing = false; onPick(m) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HousePicker(
    houses: List<House>?,
    loading: Boolean,
    error: String?,
    selected: String,
    onRetry: () -> Unit,
    onPick: (House) -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    Text("Будинок", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(6.dp))
    when {
        loading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("Питаю ДТЕК, які будинки на вулиці…")
        }
        error != null -> {
            Text(error, color = Pal.Off, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onRetry) { Text("Спробувати ще раз") }
        }
        houses != null -> {
            if (houses.size > 24) OutlinedTextField(
                value = filter, onValueChange = { filter = it },
                label = { Text("Номер будинку") }, leadingIcon = { Icon(Icons.Default.Home, null) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            val shown = houses.filter { filter.isBlank() || it.number.lowercase().startsWith(filter.trim().lowercase()) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.take(150).forEach { h ->
                    FilterChip(selected = h.number == selected, onClick = { onPick(h) }, label = { Text(h.number) })
                }
            }
            if (shown.size > 150) Text(
                "…ще ${shown.size - 150}. Уточніть номер у полі вище.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
