package ua.promt.svitlo

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.net.CookieHandler
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Доступ до офіційного сайту ДТЕК.
 *
 * Сайт стоїть за антибот-захистом. Спершу пробуємо звичайний HTTP-запит (швидко),
 * а якщо захист не пускає — відкриваємо сторінку в невидимому WebView: він проходить
 * перевірку як справжній браузер, і запити робляться прямо зі сторінки.
 */
object Dtek {
    const val UA = "Mozilla/5.0 (Linux; Android 13; Redmi Note 11) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private const val MARK = "DisconSchedule.fact"

    private val cookies = java.net.CookieManager()
    private val csrf = ConcurrentHashMap<Region, String>()
    private val directBlockedUntil = ConcurrentHashMap<Region, Long>()

    /** Текст скриптів сторінки, в якому є DisconSchedule.fact / streets. */
    suspend fun page(ctx: Context, r: Region, fresh: Boolean = true): String {
        if (System.currentTimeMillis() > (directBlockedUntil[r] ?: 0)) {
            val html = withContext(Dispatchers.IO) { runCatching { directGet(r) }.getOrNull() }
            if (html != null && html.contains(MARK)) return html
            directBlockedUntil[r] = System.currentTimeMillis() + 6 * 3600_000L
        }
        return Web.page(ctx, r, fresh)
    }

    /** POST /ua/ajax method=getHomeNum — будинки вулиці та їхні групи. */
    suspend fun homeNum(ctx: Context, r: Region, city: String, street: String): JSONObject {
        val fields = buildList {
            if (r.hasCities) add("city" to city)
            add("street" to street)
            add("house_num" to "")
        }
        val form = listOf("method" to "getHomeNum") + fields.flatMapIndexed { n, (k, v) ->
            listOf("data[$n][name]" to k, "data[$n][value]" to v)
        }
        // прямий шлях, якщо сторінка нещодавно віддавалась без захисту
        if (csrf[r] != null && System.currentTimeMillis() > (directBlockedUntil[r] ?: 0)) {
            val t = withContext(Dispatchers.IO) { runCatching { directPost(r, form) }.getOrNull() }
            parseJson(t)?.let { if (it.has("data")) return it }
        }
        val t = Web.ajax(ctx, r, form)
        return parseJson(t) ?: throw DtekException("ДТЕК повернув незрозумілу відповідь")
    }

    private fun parseJson(t: String?): JSONObject? =
        t?.trim()?.takeIf { it.startsWith("{") }?.let { runCatching { JSONObject(it) }.getOrNull() }

    // ---------- прямий HTTP ----------

    private fun conn(url: String): HttpURLConnection {
        if (CookieHandler.getDefault() == null) CookieHandler.setDefault(cookies)
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept-Language", "uk-UA,uk;q=0.9")
        }
    }

    private fun directGet(r: Region): String {
        val c = conn(r.siteUrl)
        c.setRequestProperty("Accept", "text/html,application/xhtml+xml")
        val html = c.inputStream.bufferedReader().use { it.readText() }
        Regex("""name="csrf-token"\s+content="([^"]*)"""").find(html)?.let { csrf[r] = it.groupValues[1] }
        return html
    }

    private fun directPost(r: Region, form: List<Pair<String, String>>): String {
        val c = conn("${r.base}/ua/ajax")
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        c.setRequestProperty("X-Requested-With", "XMLHttpRequest")
        c.setRequestProperty("X-CSRF-Token", csrf[r] ?: "")
        c.setRequestProperty("Referer", r.siteUrl)
        val body = form.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }
        c.outputStream.use { it.write(body.toByteArray()) }
        return c.inputStream.bufferedReader().use { it.readText() }
    }
}

/** Невидимий браузер для сайту ДТЕК. Одна «тепла» сторінка тримається кілька хвилин. */
@SuppressLint("SetJavaScriptEnabled")
object Web {
    private const val KEEP_MS = 3 * 60_000L
    private val main = Handler(Looper.getMainLooper())
    private val lock = Mutex()
    private val waiting = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val seq = AtomicInteger()

    private var view: WebView? = null
    private var region: Region? = null
    private var readyAt = 0L
    private val release = Runnable { destroy() }

    class Bridge {
        @JavascriptInterface
        fun post(id: Int, text: String) {
            waiting.remove(id)?.complete(text)
        }
    }

    suspend fun page(ctx: Context, r: Region, fresh: Boolean): String = lock.withLock {
        use(ctx, r, fresh) {
            run(
                """
                (function(){
                  var s = Array.prototype.map.call(document.scripts, function(x){ return x.text || ''; })
                    .filter(function(t){ return t.indexOf('DisconSchedule.') >= 0; }).join('\n;\n');
                  try { if (window.DisconSchedule && DisconSchedule.fact)
                    s += '\n;DisconSchedule.factLive = ' + JSON.stringify(DisconSchedule.fact) + ';'; } catch(e) {}
                  SvitloApp.post(%ID%, s);
                })()
                """.trimIndent(),
            )
        }
    }

    suspend fun ajax(ctx: Context, r: Region, form: List<Pair<String, String>>): String = lock.withLock {
        use(ctx, r, false) {
            val fields = form.joinToString("\n") { (k, v) ->
                "b.append(${JSONObject.quote(k)}, ${JSONObject.quote(v)});"
            }
            run(
                """
                (function(){
                  var m = document.querySelector('meta[name="csrf-token"]');
                  var b = new URLSearchParams();
                  $fields
                  fetch('/ua/ajax', {
                    method: 'POST', credentials: 'same-origin',
                    headers: {
                      'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
                      'X-Requested-With': 'XMLHttpRequest',
                      'X-CSRF-Token': m ? m.content : ''
                    },
                    body: b.toString()
                  }).then(function(r){ return r.text(); })
                    .then(function(t){ SvitloApp.post(%ID%, t); },
                          function(e){ SvitloApp.post(%ID%, 'ERR:' + e); });
                })()
                """.trimIndent(),
            )
        }
    }

    private suspend fun <T> use(ctx: Context, r: Region, fresh: Boolean, block: suspend () -> T): T {
        withContext(Dispatchers.Main) { main.removeCallbacks(release) }
        try {
            ensure(ctx, r, fresh)
            return block()
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { destroy() }
            throw e
        } finally {
            withContext(Dispatchers.Main) { main.postDelayed(release, KEEP_MS) }
        }
    }

    private suspend fun ensure(ctx: Context, r: Region, fresh: Boolean) = withContext(Dispatchers.Main) {
        val alive = view != null && region == r && readyAt > 0 &&
            System.currentTimeMillis() - readyAt < KEEP_MS && !fresh
        if (alive) return@withContext
        destroy()
        CookieManager.getInstance().setAcceptCookie(true)
        val w = WebView(ctx.applicationContext)
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.blockNetworkImage = true
        w.settings.userAgentString = Dtek.UA
        w.addJavascriptInterface(Bridge(), "SvitloApp")
        w.webViewClient = WebViewClient()
        view = w
        region = r
        readyAt = 0
        w.loadUrl(r.siteUrl)
        var title = ""
        try {
            withTimeout(55_000) {
                while (true) {
                    delay(1200)
                    val v = eval(
                        w,
                        "(function(){var ok=Array.prototype.some.call(document.scripts,function(s){" +
                            "return (s.text||'').indexOf('DisconSchedule.fact')>=0;});" +
                            "return (ok?'1':'0')+'|'+document.title;})()",
                    )
                    title = v.substringAfter('|')
                    if (v.startsWith("1")) break
                }
            }
        } catch (e: TimeoutCancellationException) {
            destroy()
            throw DtekException("Сайт ДТЕК не відповів" + if (title.isNotBlank()) " ($title)" else "")
        }
        readyAt = System.currentTimeMillis()
    }

    private suspend fun run(jsTemplate: String): String {
        val id = seq.incrementAndGet()
        val d = CompletableDeferred<String>()
        waiting[id] = d
        withContext(Dispatchers.Main) {
            view?.evaluateJavascript(jsTemplate.replace("%ID%", id.toString()), null)
                ?: throw DtekException("Сторінка ДТЕК закрита")
        }
        return try {
            withTimeout(30_000) { d.await() }.also {
                if (it.startsWith("ERR:")) throw DtekException("Помилка запиту до ДТЕК")
            }
        } catch (e: TimeoutCancellationException) {
            throw DtekException("ДТЕК не відповів на запит")
        } finally {
            waiting.remove(id)
        }
    }

    private suspend fun eval(w: WebView, js: String): String = suspendCancellableCoroutine { c ->
        w.evaluateJavascript(js) { raw ->
            val s = raw?.let { runCatching { org.json.JSONTokener(it).nextValue() as? String }.getOrNull() } ?: ""
            if (c.isActive) c.resume(s)
        }
    }

    private fun destroy() {
        view?.run { stopLoading(); removeJavascriptInterface("SvitloApp"); destroy() }
        view = null
        region = null
        readyAt = 0
    }
}
