package ua.promt.svitlo

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

sealed interface Scr {
    data object Home : Scr
    data class Detail(val id: String) : Scr
    data class Edit(val id: String?) : Scr
    data object Settings : Scr
    data object All : Scr
}

class MainActivity : ComponentActivity() {
    private val vm: MainVM by viewModels()
    private val openPlace = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openPlace.value = intent.getStringExtra("place")
        setContent {
            val v by vm.changes.collectAsState()
            val s = remember(v) { vm.settings() }
            SvitloTheme(s) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Root(vm, openPlace.value) { openPlace.value = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        openPlace.value = intent.getStringExtra("place")
    }

    override fun onResume() {
        super.onResume()
        refreshIfStale()
    }

    fun refreshIfStale() {
        val last = vm.places().map { vm.fetchedAt(it.region) }.minOrNull() ?: 0L
        val every = vm.settings().refreshMin.coerceAtLeast(15) * 60_000L
        if (System.currentTimeMillis() - last > minOf(every, 10 * 60_000L)) vm.refresh(silent = true)
    }
}

@Composable
private fun Root(vm: MainVM, openPlace: String?, consumed: () -> Unit) {
    val ctx = LocalContext.current
    var stack by rememberSaveable(stateSaver = ScrSaver) { mutableStateOf(listOf<Scr>(Scr.Home)) }
    fun go(s: Scr) { stack = stack + s }
    fun back() { if (stack.size > 1) stack = stack.dropLast(1) }

    LaunchedEffect(openPlace) {
        if (openPlace != null) {
            stack = listOf(Scr.Home, Scr.Detail(openPlace))
            consumed()
        }
    }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Notify.allowed(ctx)) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val toast by vm.toast.collectAsState()
    LaunchedEffect(toast) {
        toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.toastShown() }
    }

    val now by produceState(Sched.now()) {
        var ticks = 0
        while (true) {
            delay(15_000)
            value = Sched.now()
            // раз на хвилину перевіряємо, чи не час оновити дані з ДТЕК
            if (++ticks % 4 == 0) (ctx as? MainActivity)?.refreshIfStale()
        }
    }

    BackHandler(enabled = stack.size > 1) { back() }

    AnimatedContent(stack.last(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "scr") { scr ->
        when (scr) {
            Scr.Home -> HomeScreen(vm, now, ::go)
            is Scr.Detail -> DetailScreen(vm, scr.id, now, ::back, ::go)
            is Scr.Edit -> EditScreen(vm, scr.id, ::back) { id ->
                stack = listOf(Scr.Home) + if (id != null && scr.id != null) listOf(Scr.Detail(id)) else emptyList()
            }
            Scr.Settings -> SettingsScreen(vm, ::back)
            Scr.All -> AllGroupsScreen(vm, now, ::back)
        }
    }
}

private val ScrSaver = androidx.compose.runtime.saveable.Saver<List<Scr>, String>(
    save = { list ->
        list.joinToString(";") {
            when (it) {
                Scr.Home -> "h"
                is Scr.Detail -> "d:${it.id}"
                is Scr.Edit -> "e:${it.id ?: ""}"
                Scr.Settings -> "s"
                Scr.All -> "a"
            }
        }
    },
    restore = { str ->
        str.split(";").mapNotNull {
            when {
                it == "h" -> Scr.Home
                it.startsWith("d:") -> Scr.Detail(it.substring(2))
                it.startsWith("e:") -> Scr.Edit(it.substring(2).ifBlank { null })
                it == "s" -> Scr.Settings
                it == "a" -> Scr.All
                else -> null
            }
        }.ifEmpty { listOf(Scr.Home) }
    },
)
