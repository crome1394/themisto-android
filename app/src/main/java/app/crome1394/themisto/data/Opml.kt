package app.crome1394.themisto.data

import org.xmlpull.v1.XmlPullParser

object Opml {
    fun read(x: XmlPullParser): List<String> {
        val urls = LinkedHashSet<String>()
        while (x.next() != XmlPullParser.END_DOCUMENT) {
            if (x.eventType == XmlPullParser.START_TAG && x.name.equals("outline", true)) {
                for (i in 0 until x.attributeCount)
                    if (x.getAttributeName(i).equals("xmlUrl", true)) x.getAttributeValue(i).trim().takeIf { it.isNotEmpty() }?.let { urls += it }
            }
        }
        return urls.toList()
    }

    fun write(feeds: List<Feed>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n<head><title>Themisto podcasts</title></head>\n<body>\n")
        for (f in feeds) append("<outline type=\"rss\" text=\"${esc(f.title)}\" title=\"${esc(f.title)}\" xmlUrl=\"${esc(f.url)}\" htmlUrl=\"${esc(f.link)}\"/>\n")
        append("</body>\n</opml>\n")
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("\n", " ")
}
