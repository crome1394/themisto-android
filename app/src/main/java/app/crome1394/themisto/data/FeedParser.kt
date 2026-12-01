package app.crome1394.themisto.data

import org.xmlpull.v1.XmlPullParser
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Locale

data class ParsedItem(
    val guid: String, val title: String, val html: String, val pubDate: Long, val mediaUrl: String,
    val mime: String, val video: Boolean, val link: String, val durationMs: Long, val author: String,
)

data class ParsedFeed(
    val title: String, val author: String, val description: String, val link: String,
    val imageUrl: String, val items: List<ParsedItem>,
)

/** Reads RSS 2.0 and Atom. Items without an audio or video file are left out. */
class FeedParser(private val x: XmlPullParser) {
    private var title = ""; private var author = ""; private var desc = ""; private var link = ""
    private var image = ""; private var itunesImage = ""
    private val items = ArrayList<ParsedItem>()

    fun parse(): ParsedFeed {
        var sawFeed = false
        while (x.next() != XmlPullParser.END_DOCUMENT) {
            if (x.eventType != XmlPullParser.START_TAG) continue
            when (x.name.lowercase()) {
                "rss", "rdf:rdf", "channel", "feed" -> sawFeed = true
                "item", "entry" -> if (sawFeed) item()
                "image" -> image = rssImage() ?: image
                "itunes:image" -> itunesImage = attr("href") ?: itunesImage
                "title" -> if (title.isEmpty()) title = text()
                "itunes:author" -> author = text()
                "description", "subtitle" -> if (desc.isEmpty()) desc = text()
                "logo", "icon" -> if (image.isEmpty()) image = text()
                "link" -> {
                    val href = attr("href")
                    if (href == null) { val t = text(); if (link.isEmpty()) link = t }
                    else if (attr("rel") in setOf(null, "alternate") && link.isEmpty()) link = href
                }
            }
        }
        if (!sawFeed) throw IllegalArgumentException("This address isn't a podcast feed")
        return ParsedFeed(title.trim(), author.trim(), desc.trim(), link.trim(), itunesImage.ifEmpty { image }.trim(), items)
    }

    private fun item() {
        val depth = x.depth
        var t = ""; var guid = ""; var body = ""; var date = 0L; var url = ""; var mime = ""; var lnk = ""; var dur = 0L
        val authors = LinkedHashSet<String>()
        while (!(x.next() == XmlPullParser.END_TAG && x.depth == depth)) {
            if (x.eventType == XmlPullParser.END_DOCUMENT) return
            if (x.eventType != XmlPullParser.START_TAG) continue
            when (x.name.lowercase()) {
                "title" -> if (t.isEmpty()) t = text()
                "guid", "id" -> guid = text()
                "description", "summary", "content:encoded", "content", "itunes:summary" -> {
                    val b = text(); if (b.length > body.length) body = b
                }
                "pubdate", "published", "dc:date" -> date = parseDate(text()).takeIf { it > 0 } ?: date
                "updated" -> if (date == 0L) date = parseDate(text())
                "itunes:author", "dc:creator", "author", "podcast:person" -> text().trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() }?.let { authors += it }
                "itunes:duration" -> dur = parseDuration(text())
                "enclosure" -> {
                    val u = attr("url")
                    if (u != null && url.isEmpty() && isMedia(attr("type"), u)) { url = u; mime = attr("type").orEmpty() }
                }
                "media:content" -> {
                    val u = attr("url")
                    val type = attr("type") ?: attr("medium")?.let { "$it/*" }
                    if (u != null && url.isEmpty() && isMedia(type, u)) { url = u; mime = type.orEmpty() }
                }
                "link" -> {
                    val href = attr("href")
                    if (href == null) lnk = text()
                    else if (attr("rel") == "enclosure") {
                        if (url.isEmpty() && isMedia(attr("type"), href)) { url = href; mime = attr("type").orEmpty() }
                    } else if (lnk.isEmpty()) lnk = href
                }
            }
        }
        url = url.trim()
        if (url.isEmpty()) return
        items += ParsedItem(
            guid = guid.trim().ifEmpty { url }, title = t.trim().ifEmpty { "Untitled" }, html = body.trim(), pubDate = date,
            mediaUrl = url, mime = mime, video = mime.startsWith("video") || ext(url) in VIDEO, link = lnk.trim(), durationMs = dur, author = authors.joinToString(", "),
        )
    }

    private fun rssImage(): String? {
        // Media and iTunes images carry the address as an attribute; RSS nests it in <url>.
        val depth = x.depth
        var found: String? = null
        while (!(x.next() == XmlPullParser.END_TAG && x.depth == depth)) {
            if (x.eventType == XmlPullParser.END_DOCUMENT) return found
            if (x.eventType == XmlPullParser.START_TAG && x.name.lowercase() == "url") found = text()
        }
        return found
    }

    private fun attr(name: String): String? = x.getAttributeValue(null, name)?.takeIf { it.isNotBlank() }

    /** All text inside the current element, including XHTML children. */
    private fun text(): String {
        val depth = x.depth
        val b = StringBuilder()
        while (!(x.next() == XmlPullParser.END_TAG && x.depth == depth)) {
            when (x.eventType) {
                XmlPullParser.END_DOCUMENT -> return b.toString()
                XmlPullParser.TEXT -> b.append(x.text)
            }
        }
        return b.toString()
    }

    companion object {
        private val VIDEO = setOf("mp4", "m4v", "mov", "webm", "mkv")
        private val AUDIO = setOf("mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav")
        private fun ext(url: String) = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()
        private fun isMedia(type: String?, url: String): Boolean {
            if (type != null && (type.startsWith("audio") || type.startsWith("video"))) return true
            if (type != null && type.startsWith("image")) return false
            return ext(url).let { it in VIDEO || it in AUDIO }
        }

        fun parseDuration(s: String): Long {
            val parts = s.trim().split(':').map { it.trim().toDoubleOrNull() ?: return 0 }
            return (parts.fold(0.0) { acc, p -> acc * 60 + p } * 1000).toLong().coerceAtLeast(0)
        }

        private val FORMATS = listOf(
            "EEE, d MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss z", "EEE, d MMM yyyy HH:mm Z", "EEE, d MMM yyyy HH:mm z",
            "d MMM yyyy HH:mm:ss Z", "d MMM yyyy HH:mm:ss z", "EEE, d MMM yyyy", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd",
        )

        fun parseDate(raw: String): Long {
            val s = raw.trim().replace(Regex("\\s+"), " ")
            if (s.isEmpty()) return 0
            runCatching { return OffsetDateTime.parse(s).toInstant().toEpochMilli() }
            // Some publishers put the wrong weekday; it isn't needed, so drop it.
            val noDay = s.replace(Regex("^[A-Za-z]+, ?"), "")
            for (f in FORMATS) {
                val fmt = f.removePrefix("EEE, ")
                runCatching { return SimpleDateFormat(fmt, Locale.US).apply { isLenient = true }.parse(noDay)!!.time }
            }
            return 0
        }
    }
}
