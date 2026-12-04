package ua.promt.svitlo

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notify.channels(this)
        if (!Repo.flag(this, "mig_refresh15")) {
            val s = Repo.settings(this)
            if (s.refreshMin == 30) Repo.saveSettings(this, s.copy(refreshMin = 15))
            Repo.setFlag(this, "mig_refresh15")
        }
        RefreshWorker.schedule(this)
    }
}

/** Будинок з відповіді ДТЕК. */
data class House(val number: String, val groups: List<String>, val outage: Outage?)

class MainVM(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()

    val changes: StateFlow<Long> = Repo.changes

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast
    fun toastShown() { _toast.value = null }

    fun places() = Repo.places(ctx)
    fun settings() = Repo.settings(ctx)
    fun days(r: Region) = Repo.days(ctx, r)
    fun fetchedAt(r: Region) = Repo.fetchedAt(ctx, r)
    fun updateLabel(r: Region) = Repo.updateLabel(ctx, r)
    fun lastError() = Repo.lastError(ctx)

    fun refresh(silent: Boolean = false) {
        if (_refreshing.value) return
        if (Repo.places(ctx).isEmpty()) return
        viewModelScope.launch {
            _refreshing.value = true
            val r = Refresher.refresh(ctx)
            _refreshing.value = false
            if (!silent) _toast.value = if (r.isSuccess) "Графік оновлено" else "Не вдалося оновити: ${r.exceptionOrNull()?.message}"
        }
    }

    /** Завантажує графік постачальника (для перегляду груп і довідника адрес). */
    fun loadRegion(r: Region, done: (String?) -> Unit) {
        viewModelScope.launch {
            val err = runCatching {
                val l = Sources.load(ctx, r)
                l.streets?.let { Repo.saveStreets(ctx, r, it) }
                Repo.saveFact(ctx, r, l.fact)
            }.exceptionOrNull()?.message
            done(err)
        }
    }

    fun streets(r: Region) = Repo.streets(ctx, r)

    /** Довідник вулиць із сайту ДТЕК (запасний пошук адреси, якщо YASNO недоступний). */
    fun loadDtekStreets(r: Region, done: (String?) -> Unit) {
        viewModelScope.launch {
            done(runCatching {
                val text = Dtek.page(ctx, r, fresh = true)
                Sched.extract(text, "streets")?.let { Repo.saveStreets(ctx, r, it) } ?: throw DtekException("на сторінці немає вулиць")
            }.exceptionOrNull()?.message)
        }
    }

    fun dtekHouses(r: Region, city: String, street: String, done: (Result<List<House>>) -> Unit) {
        viewModelScope.launch { done(runCatching { Sources.dtekHouses(ctx, r, city, street) }) }
    }

    fun houses(r: Region, city: String, street: String, done: (Result<List<House>>) -> Unit) {
        viewModelScope.launch { done(runCatching { Sources.houses(ctx, r, city, street) }) }
    }

    fun yasno(r: Region, kind: String, cityId: String?, streetId: String?, q: String, done: (Result<List<Choice>>) -> Unit) {
        viewModelScope.launch {
            val res = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching {
                    when (kind) {
                        "city" -> Yasno.cities(r, q)
                        "street" -> Yasno.streets(r, cityId, q)
                        else -> Yasno.houses(r, cityId, streetId ?: "", q)
                    }
                }
            }
            done(res)
        }
    }

    fun yasnoGroup(r: Region, cityId: String?, streetId: String, houseId: String, done: (String?) -> Unit) {
        viewModelScope.launch {
            done(kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { Yasno.group(r, cityId, streetId, houseId) }.getOrNull() })
        }
    }

    fun source(r: Region) = Repo.source(ctx, r)

    fun save(p: Place) {
        val place = if (p.id.isBlank()) p.copy(id = UUID.randomUUID().toString()) else p
        Repo.upsert(ctx, place)
        viewModelScope.launch(Dispatchers.Default) { Alarms.reschedule(ctx) }
        if (Repo.fetchedAt(ctx, place.region) == 0L) refresh(silent = true)
    }

    fun remove(id: String) {
        Repo.remove(ctx, id)
        viewModelScope.launch(Dispatchers.Default) { Alarms.reschedule(ctx) }
    }

    fun move(id: String, d: Int) = Repo.move(ctx, id, d)

    fun dismissChange(p: Place) = Repo.upsert(ctx, p.copy(changedFrom = null))

    fun saveSettings(s: Settings) {
        val old = Repo.settings(ctx)
        Repo.saveSettings(ctx, s)
        viewModelScope.launch(Dispatchers.Default) {
            Alarms.reschedule(ctx)
            if (old.refreshMin != s.refreshMin) withContext(Dispatchers.Main) { RefreshWorker.schedule(ctx) }
        }
    }

    fun nextCheck() = Repo.nextCheck(ctx)

    fun nextEvents() = Alarms.events(ctx).take(5)

    fun testNotification() {
        Notify.show(ctx, 1, "⚡ Тест: через 10 хв відключення світла", "Так виглядатиме нагадування перед відключенням.")
    }
}
