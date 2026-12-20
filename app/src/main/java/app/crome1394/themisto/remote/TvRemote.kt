package app.crome1394.themisto.remote

import android.content.Context
import android.graphics.BitmapFactory
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import app.crome1394.themisto.App
import org.json.JSONObject
import java.io.BufferedWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume

/** A television running Themisto, as found on the local network. */
data class Tv(val id: String, val name: String, val host: String, val port: Int)

/** What a television is playing. */
data class TvNow(
    val id: Long, val title: String, val feed: String, val playing: Boolean, val pos: Long, val dur: Long, val speed: Float,
    val prev: Boolean, val folder: Boolean, val video: Boolean, val back: Int, val fwd: Int, val art: String,
)

/** An episode in a television's inbox or queue. */
data class TvRow(val id: Long, val title: String, val feed: String, val date: Long, val dur: Long, val pos: Long, val played: Boolean, val video: Boolean, val art: String)

/** Replacing a television's podcasts with this phone's, one step at a time. */
sealed interface TvSync {
    data object Idle : TvSync
    /** Just paired: offer to send the podcasts. */
    data object Offer : TvSync
    data object Checking : TvSync
    data class Plan(val add: List<String>, val remove: List<String>, val keep: Int) : TvSync
    data object Working : TvSync
    data class Done(val added: Int, val failed: List<String>, val removed: Int) : TvSync
    data class Failed(val why: String) : TvSync
}

sealed interface TvLink {
    data object Idle : TvLink
    data object Connecting : TvLink
    /** The television shows a code to type; [wrong] after a mistyped one. */
    data class Code(val wrong: Boolean) : TvLink
    data object Connected : TvLink
    data class Lost(val why: String) : TvLink
}

/**
 * The phone as a remote for Themisto on a television. Nothing here is kept but the pairings: while the
 * remote screen is open it finds televisions and talks to one; [stop] ends both.
 */
class TvRemote(private val c: Context) {
    val found = MutableStateFlow<List<Tv>>(emptyList())
    val tv = MutableStateFlow<Tv?>(null)
    val link = MutableStateFlow<TvLink>(TvLink.Idle)
    val now = MutableStateFlow<TvNow?>(null)
    val inbox = MutableStateFlow<List<TvRow>?>(null)
    val queue = MutableStateFlow<List<TvRow>?>(null)
    /** Pictures by key, for this session only. */
    val art = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val sync = MutableStateFlow<TvSync>(TvSync.Idle)
    /** Plan a sync as soon as the television answers. */
    @Volatile private var syncOnConnect = false
    /** Settings started the search only to sync; it ends with the sync. */
    private var heldForSync = false
    /** Screens using the remote; the search and connection end when the last one leaves. */
    private var users = 0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsd = c.getSystemService(NsdManager::class.java)
    private var discovery: NsdManager.DiscoveryListener? = null
    private var session: Job? = null
    @Volatile private var out: BufferedWriter? = null
    private val asked = mutableSetOf<String>()
    /** The picture key already written for the widget. */
    @Volatile private var nowArt: String? = null
    private fun saveArt(key: String) {
        // Only the encoded bytes can be written; ask again when they were decoded already.
        synchronized(asked) { asked.remove(key) }
        art.update { it - key }
        want(key)
    }
    private val resolving = kotlinx.coroutines.sync.Mutex()

    private val sp get() = c.getSharedPreferences("tvs", Context.MODE_PRIVATE)
    private fun token(id: String) = sp.getString("token:$id", null)
    val lastTv: String? get() = sp.getString("last", null)

    fun start() {
        users++
        if (discovery != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {}
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { scope.launch { resolve(info) } }
            override fun onServiceLost(info: NsdServiceInfo) { found.update { l -> l.filterNot { it.name == info.serviceName } } }
        }
        discovery = l
        runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        discovery = null
        disconnect()
        found.value = emptyList()
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(info: NsdServiceInfo) = resolving.withLock {
        val r = withTimeoutOrNull(5000) {
            suspendCancellableCoroutine<NsdServiceInfo?> { k ->
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) { if (k.isActive) k.resume(null) }
                    override fun onServiceResolved(i: NsdServiceInfo) { if (k.isActive) k.resume(i) }
                })
            }
        } ?: return@withLock
        val host = (if (Build.VERSION.SDK_INT >= 34) r.hostAddresses.firstOrNull { it is Inet4Address } ?: r.hostAddresses.firstOrNull() else r.host)?.hostAddress ?: return@withLock
        val id = r.attributes["id"]?.let { String(it) } ?: r.serviceName
        val t = Tv(id, r.serviceName, host, r.port)
        found.update { l -> (l.filterNot { it.id == t.id } + t).sortedBy { it.name.lowercase() } }
        // Straight back to the television used last, when it is paired.
        if (tv.value == null && id == lastTv && token(id) != null) connect(t)
    }

    fun connect(t: Tv) {
        disconnect()
        synchronized(asked) { asked.clear() }
        tv.value = t
        link.value = TvLink.Connecting
        session = scope.launch { run(t) }
    }

    fun disconnect() {
        syncOnConnect = false
        if (sync.value != TvSync.Idle && sync.value !is TvSync.Done) sync.value = TvSync.Idle
        session?.cancel(); session = null
        out = null
        tv.value = null; now.value = null; inbox.value = null; queue.value = null
        link.value = TvLink.Idle
    }

    private suspend fun run(t: Tv) {
        val s = Socket()
        try {
            runInterruptible { s.connect(InetSocketAddress(t.host, t.port), 5000) }
            s.tcpNoDelay = true
            val w = s.getOutputStream().bufferedWriter(); out = w
            val r = s.getInputStream().bufferedReader()
            val token = token(t.id)
            if (token != null) send("hello", "token" to token) else send("pair", "name" to phoneName())
            // Closing the socket is what wakes a blocked read when the session is canceled.
            currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { s.close() } }
            while (true) {
                val line = runInterruptible { r.readLine() } ?: break
                val o = runCatching { JSONObject(line) }.getOrNull() ?: continue
                when (o.optString("op")) {
                    "unpaired" -> {
                        sp.edit { remove("token:${t.id}") }
                        // A sync from Settings has nowhere to type a code.
                        if (syncOnConnect) { syncOnConnect = false; sync.value = TvSync.Failed("${t.name} no longer knows this phone. Pair it again in the Remote tab."); break }
                        send("pair", "name" to phoneName())
                    }
                    "pairing" -> link.value = TvLink.Code(false)
                    "wrong" -> link.value = TvLink.Code(true)
                    "canceled" -> { link.value = TvLink.Lost("Pairing was canceled on ${t.name}."); break }
                    "paired" -> { sp.edit { putString("token:${t.id}", o.getString("token")) }; if (!syncOnConnect) sync.value = TvSync.Offer }
                    "welcome" -> {
                        sp.edit { putString("last", t.id) }; link.value = TvLink.Connected; send("list", "what" to "queue"); send("list", "what" to "inbox")
                        if (syncOnConnect) { syncOnConnect = false; planSync() }
                    }
                    "feeds-plan" -> {
                        val titles = myFeeds().associate { it.url to it.title }
                        fun strings(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
                        sync.value = TvSync.Plan(strings("add").map { titles[it] ?: it }, strings("remove"), o.optInt("keep"))
                    }
                    "feeds-done" -> {
                        sync.value = TvSync.Done(o.optInt("added"), o.optJSONArray("failed")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(), o.optInt("removed"))
                        refreshLists()
                    }
                    "now" -> {
                        val n = parseNow(o)?.also { want(it.art) }
                        if (n?.art != now.value?.art) nowArt = null
                        now.value = n
                        TvLast.save(c, n?.let { TvLast.Seen(t.id, t.name, it.title, it.feed, it.playing, it.pos, it.dur) })
                        // The widget's picture of what the television plays.
                        if (n != null && nowArt == null) art.value[n.art]?.let { saveArt(n.art) }
                    }
                    "list" -> {
                        val rows = o.optJSONArray("rows")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { j ->
                            TvRow(j.getLong("id"), j.optString("title"), j.optString("feed"), j.optLong("date"), j.optLong("dur"), j.optLong("pos"), j.optBoolean("played"), j.optBoolean("video"), j.optString("art"))
                        } } ?: emptyList()
                        rows.forEach { want(it.art) }
                        if (o.optString("what") == "inbox") inbox.value = rows else queue.value = rows
                    }
                    "art" -> {
                        val key = o.optString("key")
                        val bytes = runCatching { Base64.decode(o.optString("data"), Base64.DEFAULT) }.getOrNull()
                        val bmp = bytes?.takeIf { it.isNotEmpty() }?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
                        if (bmp != null) art.update { it + (key to bmp) }
                        if (bytes != null && key == now.value?.art) { nowArt = key; runCatching { TvLast.artFile(c).writeBytes(bytes) }; app.crome1394.themisto.widget.PlayerWidget.refresh(c) }
                    }
                }
            }
            if (link.value !is TvLink.Lost) link.value = TvLink.Lost("${t.name} closed the connection.")
            syncLost(t)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            link.value = TvLink.Lost("Can't reach ${t.name}. Is it on, with Themisto installed?")
            syncLost(t)
        } finally {
            out = null
            runCatching { s.close() }
        }
    }

    private fun syncLost(t: Tv) {
        syncOnConnect = false
        if (sync.value == TvSync.Checking || sync.value == TvSync.Working) sync.value = TvSync.Failed("Lost the connection to ${t.name}.")
    }

    private fun want(key: String) {
        if (key.isEmpty() || key in art.value) return
        synchronized(asked) { if (!asked.add(key)) return }
        send("art", "key" to key)
    }

    private fun parseNow(o: JSONObject): TvNow? {
        val id = o.optLong("id")
        if (id == 0L) return null
        return TvNow(id, o.optString("title"), o.optString("feed"), o.optBoolean("playing"), o.optLong("pos"), o.optLong("dur"), o.optDouble("speed", 1.0).toFloat(),
            o.optBoolean("prev"), o.optBoolean("folder"), o.optBoolean("video"), o.optInt("back", 10), o.optInt("fwd", 30), o.optString("art"))
    }

    fun send(op: String, vararg kv: Pair<String, Any?>) {
        val w = out ?: return
        val line = JSONObject().put("op", op).apply { kv.forEach { (k, v) -> put(k, v) } }.toString()
        scope.launch { runCatching { synchronized(w) { w.write(line); w.write("\n"); w.flush() } } }
    }

    fun code(digits: String) { link.value = TvLink.Connecting; send("code", "code" to digits) }

    /** Plays an episode from the television's own lists, then reads them again. */
    fun play(id: Long) { send("play", "id" to id); scope.launch { delay(800); refreshLists() } }
    fun refreshLists() { send("list", "what" to "queue"); send("list", "what" to "inbox") }

    private suspend fun myFeeds() = App.it.repo.feeds.all(true).filter { !it.folder }

    private suspend fun feedsJson() = org.json.JSONArray().apply { myFeeds().forEach { put(JSONObject().put("url", it.url).put("user", it.user).put("pass", it.pass)) } }

    /** Asks the television what taking this phone's podcasts would change. */
    fun planSync() { sync.value = TvSync.Checking; scope.launch { send("feeds", "apply" to false, "feeds" to feedsJson()) } }

    fun applySync() {
        // Leaving the Remote tab mid-way mustn't drop the connection before the television answers.
        if (!heldForSync) { heldForSync = true; users++ }
        sync.value = TvSync.Working; scope.launch { send("feeds", "apply" to true, "feeds" to feedsJson()) }
    }

    /** From Settings: connect to [t] if need be, then plan. The search started for it ends with it. */
    fun syncTo(t: Tv, held: Boolean) {
        heldForSync = heldForSync || held
        if (tv.value?.id == t.id && link.value == TvLink.Connected) planSync() else { connect(t); syncOnConnect = true; sync.value = TvSync.Checking }
    }

    fun endSync() {
        sync.value = TvSync.Idle
        if (heldForSync) { heldForSync = false; stop() }
    }

    /** Forgets this pairing on both sides. */
    fun forget(t: Tv) {
        send("unpair")
        sp.edit { remove("token:${t.id}"); if (sp.getString("last", null) == t.id) remove("last") }
        scope.launch { delay(300); disconnect() }
    }

    fun paired(t: Tv) = token(t.id) != null

    private fun phoneName() = Settings.Global.getString(c.contentResolver, "device_name")?.takeIf { it.isNotBlank() } ?: Build.MODEL

    companion object { const val TYPE = "_themisto._tcp" }
}

/**
 * What a television was last seen playing, for the pop-up widget while this phone is idle. Kept small:
 * a title, its podcast, and its picture. Written only when the remote or pop-up player is open.
 */
object TvLast {
    data class Seen(val tvId: String, val tv: String, val title: String, val feed: String, val playing: Boolean, val pos: Long, val dur: Long)

    private fun sp(c: Context) = c.getSharedPreferences("tvs", Context.MODE_PRIVATE)
    fun artFile(c: Context) = java.io.File(c.filesDir, "tv-now.png")

    fun load(c: Context): Seen? {
        val o = sp(c).getString("seen", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        return Seen(o.optString("tvId"), o.optString("tv"), o.optString("title"), o.optString("feed"), o.optBoolean("playing"), o.optLong("pos"), o.optLong("dur"))
    }

    /** Saves [s]; the widget is redrawn only when what it shows changes, not each second. */
    fun save(c: Context, s: Seen?) {
        val old = load(c)
        if (s == null) { sp(c).edit { remove("seen") }; artFile(c).delete() }
        else sp(c).edit { putString("seen", JSONObject().put("tvId", s.tvId).put("tv", s.tv).put("title", s.title).put("feed", s.feed).put("playing", s.playing).put("pos", s.pos).put("dur", s.dur).toString()) }
        if (old?.title != s?.title || old?.playing != s?.playing || old?.tv != s?.tv) app.crome1394.themisto.widget.PlayerWidget.refresh(c)
    }
}
