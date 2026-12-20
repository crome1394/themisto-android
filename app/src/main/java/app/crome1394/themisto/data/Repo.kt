package app.crome1394.themisto.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Xml
import androidx.room.withTransaction
import app.crome1394.themisto.work.Work
import kotlinx.coroutines.*
import app.crome1394.themisto.play.Now
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Credentials
import app.crome1394.themisto.App
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit

data class Found(val title: String, val author: String, val url: String, val image: String)

class Repo(private val c: Context, val db: Db, private val prefs: Prefs) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val r = chain.request(); val u = r.url
            val b = r.newBuilder().header("User-Agent", "Themisto (Android podcast player)")
            // Private feeds carry user:password@ in the address, or a login in their settings. A login
            // is sent only to the feed's own server; OkHttp drops it when redirected elsewhere.
            if (u.username.isNotEmpty()) b.header("Authorization", Credentials.basic(u.username, u.password))
            else if (r.header("Authorization") == null) logins[origin(u)]?.let { b.header("Authorization", it) }
            chain.proceed(b.build())
        }.build()

    val feeds = db.feeds()
    val episodes = db.episodes()
    val queue = db.queue()
    @Volatile private var logins = emptyMap<String, String>()

    init {
        App.it.scope.launch { feeds.withLogin().collect { l -> logins = l.mapNotNull { f -> f.url.toHttpUrlOrNull()?.let { origin(it) to Credentials.basic(f.user, f.pass) } }.toMap() } }
    }

    private fun origin(u: HttpUrl) = "${u.scheme}://${u.host}:${u.port}"

    val refreshing = MutableStateFlow(false)

    // ---- Feeds

    /** Adds a feed, or returns the one already there. */
    suspend fun subscribe(raw: String): Feed = withContext(Dispatchers.IO) {
        val url = clean(raw)
        feeds.byUrl(url)?.let { return@withContext it }
        val got = fetch(url, "", "", "", "") ?: throw IOException("The server sent nothing")
        val title = got.feed.title.ifEmpty { url.toHttpUrl().host }
        val id = db.withTransaction {
            val id = feeds.insert(Feed(url = url, title = title, sort = feeds.lastSort() + 1))
            store(id, got, first = true)
            id
        }
        updateArt(id)
        feeds.get(id)!!
    }

    suspend fun unsubscribe(id: Long) = withContext(Dispatchers.IO) {
        for (e in episodes.ids(id)) { Work.stopDownload(c, e); deleteFiles(e, episodes.row(e)?.e?.dlFile.orEmpty()) }
        feeds.delete(id)
        Art.file(c, id).delete()
        Art.prune(c, episodes.arts().toSet())
    }

    /** Refreshes every feed; returns titles of new episodes. */
    suspend fun refreshAll(): List<String> = withContext(Dispatchers.IO) {
        refreshing.value = true
        try {
            val gate = Semaphore(4)
            coroutineScope { feeds.all(prefs.gridByName.value).filter { it.updates }.map { f -> async { gate.withPermit { refresh(f).takeIf { _ -> f.notify }.orEmpty() } } }.awaitAll() }.flatten()
        } finally { refreshing.value = false }
    }

    suspend fun refresh(f: Feed): List<String> = withContext(Dispatchers.IO) {
        if (f.folder) return@withContext scan(f)
        try {
            val got = fetch(f.url, f.etag, f.lastModified, f.user, f.pass)
            val fresh = if (got == null) { feeds.checked(f.id, now(), ""); emptyList() }
            else db.withTransaction { store(f.id, got, first = false) }
            if (f.artKind == ArtKind.LETTER) updateArt(f.id)
            val cur = feeds.get(f.id) ?: f
            val rule = AutoRule.of(cur)
            fresh.forEach { (id, e) -> if (!tooOld(cur, e.pubDate) && rule.wants(e.title, e.author, e.html)) download(id) }
            fillWindow(f.id)
            fresh.map { it.second.title }
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            feeds.checked(f.id, now(), e.message ?: e.javaClass.simpleName)
            emptyList()
        }
    }

    // ---- Folders

    /** Adds a folder of the user's own files, or returns the one already there. */
    suspend fun addFolder(dir: File): Feed = withContext(Dispatchers.IO) {
        val url = Folders.url(dir)
        feeds.byUrl(url)?.let { return@withContext it }
        if (!dir.isDirectory) throw IOException("That folder can't be read")
        // New files stay out of the inbox; a folder is played from its own page.
        val id = feeds.insert(Feed(url = url, title = dir.name.ifEmpty { "Folder" }, kind = Kind.FOLDER, dest = Dest.NOWHERE, notify = false, sort = feeds.lastSort() + 1))
        scan(feeds.get(id)!!, first = true)
        feeds.get(id)!!
    }

    private val scanning = java.util.concurrent.ConcurrentHashMap<Long, kotlinx.coroutines.sync.Mutex>()

    /** Brings a folder's episodes in line with its files; returns titles of new ones. Never changes a file. */
    private suspend fun scan(f: Feed, first: Boolean = false): List<String> = withContext(Dispatchers.IO) {
        scanning.getOrPut(f.id) { kotlinx.coroutines.sync.Mutex() }.withLock { scanLocked(feeds.get(f.id) ?: f, first) }
    }

    private suspend fun scanLocked(f: Feed, first: Boolean): List<String> {
        val dir = Folders.dir(f)
        if (!dir.isDirectory || !dir.canRead()) {
            feeds.checked(f.id, now(), if (!Storage.shared()) "Themisto needs All files access to read this folder (Settings, Downloads, Download folder)" else "The folder is gone or can't be read")
            return emptyList()
        }
        val files = Folders.list(dir)
        val known = episodes.guids(f.id).toHashSet()
        val gone = known - files.map { it.rel }.toSet()
        if (gone.isNotEmpty()) gone.chunked(500).forEach { episodes.gone(f.id, it) }
        val fresh = ArrayList<String>()
        for (x in files) {
            if (x.rel in known) continue
            val t = Folders.tags(x.file)
            val eid = episodes.insert(Episode(feedId = f.id, guid = x.rel, title = t.title, pubDate = x.file.lastModified(), mediaUrl = Uri.fromFile(x.file).toString(),
                mime = Folders.mime(x.file), video = x.video, author = t.artist, durationMs = t.durationMs, track = t.track, inbox = f.dest == Dest.INBOX && !first))
            if (eid <= 0) continue
            if (!first) { fresh += t.title; if (f.dest == Dest.QUEUE) enqueue(eid) }
        }
        feeds.checked(f.id, now(), "")
        // The tile: a cover.jpg or the like in the folder, else a designed record, never one song's cover.
        if (f.artKind != ArtKind.CUSTOM) {
            val b = Folders.cover(dir)?.let { Art.decode(it) }
            if (b != null) { if (first || f.artKind != ArtKind.FEED || fresh.isNotEmpty()) setArt(f.id, b, ArtKind.FEED) }
            else if (f.artKind != ArtKind.LETTER || f.artVersion == 0L) setArt(f.id, Art.folder(f.title), ArtKind.LETTER)
        }
        // Each file's own cover, looked at once; files from one album share the cached picture.
        val todo = episodes.noArt(f.id)
        for (m in todo) {
            currentCoroutineContext().ensureActive()
            val bytes = Uri.parse(m.mediaUrl).path?.let { Folders.picture(File(it)) }
            episodes.art(m.id, bytes?.let { Art.saveTrack(c, it) } ?: Art.NONE)
        }
        if (todo.isNotEmpty() || gone.isNotEmpty()) Art.prune(c, episodes.arts().toSet())
        return fresh
    }

    /** Collapses every subfolder, or with [none], opens them all. Files at the top always stay open. */
    suspend fun collapseAll(f: Feed, sections: Collection<String>, none: Boolean) =
        feeds.collapsed(f.id, if (none) "" else sections.filter { it.isNotEmpty() }.sorted().joinToString("\n"))

    suspend fun toggleCollapsed(f: Feed, section: String) {
        val now = Folders.collapsed(f)
        feeds.collapsed(f.id, (if (section in now) now - section else now + section).sorted().joinToString("\n"))
    }

    private class Got(val feed: ParsedFeed, val etag: String, val lastModified: String)

    /** Null when the feed hasn't changed since the last check. */
    private fun fetch(url: String, etag: String, lm: String, user: String, pass: String): Got? {
        val req = Request.Builder().url(url)
        if (user.isNotEmpty()) req.header("Authorization", Credentials.basic(user, pass))
        if (etag.isNotEmpty()) req.header("If-None-Match", etag)
        if (lm.isNotEmpty()) req.header("If-Modified-Since", lm)
        http.newCall(req.build()).execute().use { r ->
            if (r.code == 304) return null
            if (!r.isSuccessful) throw IOException(if (r.code == 401) "This feed needs a login" else "The server answered ${r.code}")
            val x = xml().apply { setInput(r.body.byteStream(), null) }
            return Got(FeedParser(x).parse(), r.header("ETag").orEmpty(), r.header("Last-Modified").orEmpty())
        }
    }

    private suspend fun store(id: Long, got: Got, first: Boolean): List<Pair<Long, ParsedItem>> {
        val p = got.feed
        val old = feeds.get(id) ?: return emptyList()
        feeds.refreshed(id, old.customTitle.ifEmpty { p.title }.ifEmpty { old.title }, p.author, p.description, p.link, p.imageUrl, got.etag, got.lastModified, now())
        val known = episodes.guids(id).toHashSet()
        val newest = p.items.maxByOrNull { it.pubDate }
        val fresh = ArrayList<Pair<Long, ParsedItem>>()
        for (it in p.items) {
            if (it.guid in known) { episodes.touch(id, it.guid, it.title, it.mediaUrl); continue }
            // A new subscription puts only its latest episode in the inbox.
            val inbox = old.dest == Dest.INBOX && (!first || it === newest)
            val eid = episodes.insert(Episode(feedId = id, guid = it.guid, title = it.title, pubDate = it.pubDate.takeIf { d -> d > 0 } ?: now(),
                mediaUrl = it.mediaUrl, mime = it.mime, video = it.video, link = it.link, author = it.author, durationMs = it.durationMs, inbox = inbox))
            if (eid <= 0) continue
            if (it.html.isNotEmpty()) episodes.notes(Notes(eid, it.html))
            if (!first) { fresh += eid to it; if (old.dest == Dest.QUEUE && !tooOld(old, it.pubDate)) enqueue(eid) }
        }
        return fresh
    }

    private fun clean(raw: String): String {
        var u = raw.trim()
        for (p in listOf("feed:", "pcast:", "itpc:", "podcast:", "rss:")) if (u.startsWith(p, true)) u = u.substring(p.length).removePrefix("//")
        if (!u.startsWith("http", true)) u = "https://$u"
        return try { u.toHttpUrl().toString() } catch (_: IllegalArgumentException) { throw IOException("That isn't a web address") }
    }

    private fun xml(): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setFeature(Xml.FEATURE_RELAXED, true)
    }

    suspend fun search(q: String): List<Found> = withContext(Dispatchers.IO) {
        val u = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("media", "podcast").addQueryParameter("limit", "30").addQueryParameter("term", q).build()
        http.newCall(Request.Builder().url(u).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Search answered ${r.code}")
            val a = JSONObject(r.body.string()).getJSONArray("results")
            (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("feedUrl").isNotEmpty() }
                .map { Found(it.optString("collectionName"), it.optString("artistName"), it.getString("feedUrl"), it.optString("artworkUrl100")) }
        }
    }

    suspend fun importOpml(uri: Uri): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val urls = c.contentResolver.openInputStream(uri)!!.use { Opml.read(xml().apply { setInput(it, null) }) }
        val gate = Semaphore(4)
        val ok = coroutineScope { urls.map { async { gate.withPermit { runCatching { subscribe(it) }.isSuccess } } }.awaitAll() }
        ok.count { it } to ok.count { !it }
    }

    suspend fun exportOpml(uri: Uri) = withContext(Dispatchers.IO) {
        c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Opml.write(feeds.all(prefs.gridByName.value).filter { f -> !f.folder }).toByteArray()) }
    }

    // ---- Feed settings

    suspend fun saveSettings(s: FeedSettings) {
        feeds.settings(s)
        if (s.customTitle.isNotEmpty()) feeds.title(s.id, s.customTitle)
    }

    /** Points a subscription at a new address, keeping its episodes. Throws when that address has no feed. */
    suspend fun moveFeed(id: Long, raw: String) = withContext(Dispatchers.IO) {
        val url = clean(raw)
        val f = feeds.get(id)!!
        if (url == f.url) return@withContext
        if (feeds.byUrl(url) != null) throw IOException("You already have that feed")
        fetch(url, "", "", f.user, f.pass)
        feeds.url(id, url)
        refresh(feeds.get(id)!!)
    }

    suspend fun resetTitle(id: Long) {
        feeds.url(id, feeds.get(id)!!.url) // Forgets the ETag, so the next refresh brings the name back.
        refresh(feeds.get(id)!!)
    }

    suspend fun markAllPlayed(id: Long) = db.withTransaction {
        val ids = episodes.ids(id).toSet()
        episodes.allPlayed(id)
        queue.edit { it - ids }
    }

    /** Downloads age even when nothing new arrives, so every refresh checks all limits. */
    suspend fun trimAll() { for (f in feeds.all(true)) if (f.keep > 0) trim(f.id) }

    /** Removes the oldest downloads past the feed's limit. Saved and started episodes are left alone. */
    suspend fun trim(feedId: Long) {
        val f = feeds.get(feedId) ?: return
        if (f.keep <= 0) return
        val playing = Now.state.value.id
        val gone = if (f.keepDays) episodes.olderThan(feedId, windowStart(f), playing) else episodes.surplus(feedId, f.keep, playing)
        for (id in gone) { dequeue(id); removeDownload(id) }
        // "Published in the last N days" holds for the queue too, downloaded or not. The episode stays in the podcast.
        if (f.keepDays) {
            val old = episodes.queuedOlderThan(feedId, windowStart(f), playing).toSet()
            if (old.isNotEmpty()) queue.edit { it - old }
        }
    }

    /** The start of a feed's "published in the last N days" window. */
    private fun windowStart(f: Feed) = System.currentTimeMillis() - f.keep * 86_400_000L

    /** True when [pubDate] is older than the feed's day limit, so it neither downloads nor joins the queue. */
    private fun tooOld(f: Feed, pubDate: Long) = f.keepDays && f.keep > 0 && pubDate < windowStart(f)

    /**
     * With a day limit and auto-download on, every wanted episode in the window is downloaded,
     * including ones that came before the rule or were missed, not only the newest arrivals.
     */
    suspend fun fillWindow(feedId: Long) {
        val f = feeds.get(feedId) ?: return
        if (!f.keepDays || f.keep <= 0 || f.folder) return
        val rule = AutoRule.of(f)
        if (rule.mode == Auto.OFF) return
        for (x in episodes.undownloadedSince(feedId, windowStart(f))) if (rule.wants(x.title, x.author, x.html)) download(x.id)
    }

    // ---- Icons

    private suspend fun updateArt(id: Long) {
        val f = feeds.get(id) ?: return
        if (f.artKind == ArtKind.CUSTOM) return
        val b = if (f.imageUrl.isEmpty()) null else runCatching {
            http.newCall(Request.Builder().url(f.imageUrl).build()).execute().use { if (it.isSuccessful) Art.decode(it.body.bytes()) else null }
        }.getOrNull()
        if (b != null) setArt(id, b, ArtKind.FEED)
        else if (f.artVersion == 0L) setArt(id, Art.letter(f.title), ArtKind.LETTER)
    }

    suspend fun setArt(id: Long, b: Bitmap, kind: Int) = withContext(Dispatchers.IO) {
        Art.save(c, id, b)
        feeds.art(id, kind, now())
    }

    suspend fun setArt(id: Long, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val b = runCatching { c.contentResolver.openInputStream(uri)!!.use { Art.decode(it.readBytes()) } }.getOrNull() ?: return@withContext false
        setArt(id, b, ArtKind.CUSTOM); true
    }

    suspend fun resetArt(id: Long) = withContext(Dispatchers.IO) {
        feeds.art(id, ArtKind.LETTER, 0)
        feeds.get(id)?.takeIf { it.folder }?.let { scan(it); return@withContext }
        updateArt(id)
    }

    // ---- Queue and played state

    suspend fun enqueue(id: Long, next: Boolean = false) = db.withTransaction {
        val ids = queue.ids()
        val rest = ids - id
        // After the episode that's playing, or at the front when it isn't in the queue.
        val at = rest.indexOf(Now.state.value.id) + 1
        queue.replace(if (next) rest.take(at) + id + rest.drop(at) else if (id in ids) ids else ids + id)
        episodes.setInbox(id, false)
    }

    /** The queue in the order it's shown, which is also the order it plays. */
    fun queueRows(): Flow<List<Row>> = combine(episodes.queue(), prefs.queueGroup.flow, prefs.queueSort.flow) { rows, g, s -> Group.order(rows, g, s, Row::pinQueue) }

    fun inboxRows(): Flow<List<Row>> = combine(episodes.inbox(), prefs.inboxGroup.flow, prefs.inboxSort.flow) { rows, g, s -> Group.order(rows, g, s, Row::pinInbox) }

    /** True when the queue is exactly the stored order, so "play next" can keep its promise. */
    suspend fun queueIsPlain() = prefs.queueGroup.value == Group.NONE && prefs.queueSort.value == Sort.MANUAL && episodes.queue().first().none { it.pinQueue }

    suspend fun dequeue(id: Long) = queue.edit { it - id }

    /**
     * What plays after [id]. A file from a folder that isn't in the queue goes on through its folder;
     * anything else goes to the next in the queue, or the first other one, when [queue] allows.
     */
    suspend fun nextAfter(id: Long?, queue: Boolean = true): Long? {
        val r = id?.let { episodes.row(it) }
        if (r != null && !r.queued) feeds.get(r.e.feedId)?.takeIf { it.folder }?.let { f -> return Folders.next(episodes.forFeed(f.id).first(), r.e.id, f) }
        if (!queue) return null
        val ids = queueRows().first().map { it.e.id }
        val i = ids.indexOf(id)
        return ids.getOrNull(i + 1) ?: ids.firstOrNull { it != id }
    }

    /** The file before [id] in its folder, when it's a folder's file outside the queue. */
    suspend fun previousBefore(id: Long?): Long? {
        val r = id?.let { episodes.row(it) } ?: return null
        if (r.queued) return null
        val f = feeds.get(r.e.feedId)?.takeIf { it.folder } ?: return null
        return Folders.previous(episodes.forFeed(f.id).first(), r.e.id, f)
    }

    /** True for a folder's file outside the queue, which steps through its folder rather than the history. */
    suspend fun inFolder(id: Long?): Boolean {
        val r = id?.let { episodes.row(it) } ?: return false
        return r.e.local && !r.queued
    }

    suspend fun started(id: Long) = db.withTransaction {
        episodes.started(id, now())
        // A folder's files play through their folder; they join the queue only when put there.
        val local = episodes.row(id)?.e?.local == true
        if (!local) queue.edit { if (id in it) it else listOf(id) + it }
    }

    suspend fun markPlayed(id: Long, on: Boolean) {
        setPlayed(id, on)
        if (on) cleanPlayed(id)
    }

    suspend fun setPlayed(id: Long, on: Boolean) = db.withTransaction {
        episodes.played(id, on)
        if (on) queue.edit { it - id }
    }

    /** Puts an episode back as it was before it was marked played. */
    suspend fun unplay(was: Episode) = db.withTransaction {
        episodes.played(was.id, was.played)
        episodes.position(was.id, was.positionMs)
        episodes.setInbox(was.id, was.inbox)
    }

    /** Deletes a played episode's download, unless it's kept. */
    suspend fun cleanPlayed(id: Long) {
        if (prefs.deletePlayed.value && episodes.row(id)?.e?.saved == false) { cancelDownload(id); episodes.setInbox(id, false); removeDownload(id) }
    }

    // ---- Downloads

    private val dir get() = File(c.getExternalFilesDir(null) ?: c.filesDir, "episodes").apply { mkdirs() }

    /** Partial downloads stay private, so a canceled one can resume and Files never shows half an episode. */
    fun partFile(id: Long) = File(dir, "$id.part")

    /**
     * Where a finished download goes: Themisto/<podcast>/<date> <title> at the top of the phone's
     * storage once All files access is allowed (Android 11 and later), otherwise the private folder.
     */
    fun mediaFile(r: Row, ext: String): File {
        if (!Storage.shared()) return File(dir, "${r.e.id}.$ext")
        val d = File(Storage.root(), Storage.clean(r.feedTitle).ifEmpty { "Podcast" })
        val base = (Storage.day(r.e.pubDate) + " " + Storage.clean(r.e.title)).trim().take(120)
        val f = File(d, "$base.$ext")
        return if (f.exists()) File(d, "$base (${r.e.id}).$ext") else f
    }

    /** Moves a file, copying when the two folders are on different file systems. */
    private fun move(from: File, to: File): Boolean {
        to.parentFile?.mkdirs()
        if (from.renameTo(to)) return true
        return try {
            from.inputStream().use { i -> to.outputStream().use { o -> i.copyTo(o) } }
            from.delete(); true
        } catch (e: IOException) { to.delete(); false }
    }

    /** Puts a finished part file in its place; the file it ended up as, or null. */
    fun finish(part: File, r: Row, ext: String): File? {
        if (Storage.shared()) Storage.prepare()
        val out = mediaFile(r, ext)
        return if (move(part, out)) out else if (out.parentFile != dir && move(part, File(dir, "${r.e.id}.$ext"))) File(dir, "${r.e.id}.$ext") else null
    }

    private val moving = kotlinx.coroutines.sync.Mutex()

    /** Once the Themisto folder can be used, moves downloads made before into it. Safe to call often. */
    suspend fun moveDownloads() = withContext(Dispatchers.IO) {
        if (!Storage.shared() || moving.isLocked) return@withContext
        moving.withLock {
            Storage.prepare()
            val private = dir.path + File.separator
            for (r in episodes.downloads().first()) {
                if (r.e.dlState != Dl.DONE || !r.e.dlFile.startsWith(private)) continue
                val from = File(r.e.dlFile)
                if (!from.exists()) continue
                val to = mediaFile(r, from.extension)
                if (move(from, to) && episodes.dlMoved(r.e.id, to.path) == 0) to.delete()
            }
        }
    }

    suspend fun download(id: Long) {
        if (episodes.row(id)?.e?.local == true) return
        if (episodes.dlWait(id) > 0) Work.startDownload(c, id, prefs.mobileDownloads.value)
    }

    /** Stops it and leaves the episode in the inbox. The part already fetched is kept for a restart. */
    suspend fun cancelDownload(id: Long) {
        if (episodes.dlCancel(id) > 0) Work.stopDownload(c, id)
    }

    suspend fun removeDownload(id: Long) = withContext(Dispatchers.IO) {
        Work.stopDownload(c, id)
        val file = episodes.row(id)?.e?.dlFile.orEmpty()
        episodes.dlClear(id)
        deleteFiles(id, file)
    }

    /** Copies a download to a place the user picked. */
    suspend fun exportFile(id: Long, to: Uri) = withContext(Dispatchers.IO) {
        val f = File(episodes.row(id)!!.e.dlFile)
        c.contentResolver.openOutputStream(to, "w")!!.use { o -> f.inputStream().use { it.copyTo(o) } }
    }

    private fun deleteFiles(id: Long, file: String) {
        dir.listFiles { f -> f.name.substringBefore('.') == "$id" }?.forEach { it.delete() }
        if (file.isNotEmpty()) File(file).let { f ->
            f.delete()
            // An emptied podcast folder goes too.
            f.parentFile?.takeIf { it.parentFile == Storage.root() && it.list()?.isEmpty() == true }?.delete()
        }
    }

    private fun now() = System.currentTimeMillis()
}
