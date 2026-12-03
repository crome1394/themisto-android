package app.crome1394.themisto

import app.crome1394.themisto.data.*
import org.junit.Assert.*
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.StringReader

class DataTest {
    private fun x(s: String) = KXmlParser().apply { setInput(StringReader(s)) }

    private val rss = """<?xml version="1.0"?><rss xmlns:itunes="i" xmlns:content="c"><channel>
        <title>Harbor Talk</title><link>https://h.example</link><itunes:author>Harbor</itunes:author><description>About &amp; more</description>
        <image><url>https://h.example/rss.png</url><title>wrong</title><link>https://wrong</link></image><itunes:image href="https://h.example/it.png"/>
        <item><title>One</title><guid>g1</guid><pubDate>Tue, 01 Dec 2026 08:00:00 +0000</pubDate><itunes:duration>1:02:03</itunes:duration>
          <itunes:author>Ann Lee</itunes:author><description>short</description><content:encoded><![CDATA[<p>Longer notes</p>]]></content:encoded><enclosure url="https://h.example/1.mp3?x=1" type="audio/mpeg" length="5"/></item>
        <item><title>Two</title><enclosure url="https://h.example/2.mp4" type="video/mp4"/></item>
        <item><title>Text only</title><guid>g3</guid></item>
        </channel></rss>"""

    @Test fun rss() {
        val f = FeedParser(x(rss)).parse()
        assertEquals("Harbor Talk", f.title); assertEquals("https://h.example", f.link)
        assertEquals("https://h.example/it.png", f.imageUrl); assertEquals("About & more", f.description)
        assertEquals(2, f.items.size)
        val (a, b) = f.items
        assertEquals("g1", a.guid); assertEquals(3723000L, a.durationMs); assertEquals("<p>Longer notes</p>", a.html); assertEquals("Ann Lee", a.author)
        assertEquals(1796112000000L, a.pubDate); assertFalse(a.video)
        assertTrue(b.video); assertEquals("https://h.example/2.mp4", b.guid)
    }

    @Test fun atom() {
        val f = FeedParser(x("""<feed><title>A</title><link rel="self" href="https://self"/><link href="https://site"/><logo>https://l.png</logo>
            <entry><title>E</title><id>i</id><updated>2026-11-30T10:00:00Z</updated><author><name>Bo</name></author><link rel="enclosure" type="audio/mp4" href="https://e.m4a"/><link href="https://page"/></entry></feed>""")).parse()
        assertEquals("https://site", f.link); assertEquals("https://l.png", f.imageUrl)
        val e = f.items.single(); assertEquals("Bo", e.author); assertEquals("https://e.m4a", e.mediaUrl); assertEquals("https://page", e.link)
    }

    @Test fun notAFeed() { assertThrows(Exception::class.java) { FeedParser(x("<html><body>hi</body></html>")).parse() } }

    @Test fun dates() {
        val want = 1796112000000L
        for (s in listOf("Tue, 01 Dec 2026 08:00:00 GMT", "Fri, 1 Dec 2026 08:00:00 +0000", "1 Dec 2026 08:00:00 +0000", "2026-12-01T08:00:00Z", "Tue, 01 Dec 2026 03:00:00 EST")) assertEquals(s, want, FeedParser.parseDate(s))
        assertEquals(0L, FeedParser.parseDate("soon"))
    }

    @Test fun durations() { assertEquals(90000L, FeedParser.parseDuration("90")); assertEquals(90000L, FeedParser.parseDuration("1:30")); assertEquals(0L, FeedParser.parseDuration("x")) }

    private fun rule(i: String, e: String = "", w: Int = 7) = AutoRule(Auto.MATCHING, i, e, w)

    @Test fun autoRule() {
        assertTrue(rule("ann lee").wants("Show", "Ann  Lee", ""))
        assertFalse("whole words only", rule("Ann").wants("Annual review", "", ""))
        assertTrue(rule("Bo, Ann").wants("With Ann!", "", ""))
        assertFalse(rule("Ann", "rerun").wants("Ann (Rerun)", "", ""))
        assertTrue("only exclusions", rule("", "rerun").wants("New", "", ""))
        assertFalse("empty rule takes nothing", rule("").wants("New", "", ""))
        assertFalse("notes off", rule("Ann", w = AutoRule.TITLE or AutoRule.HOST).wants("X", "Bo", "<p>with Ann</p>"))
        assertTrue(rule("Ann", w = AutoRule.NOTES).wants("X", "Bo", "<b>Ann</b>"))
        assertTrue("accents", rule("José").wants("JOSÉ talks", "", ""))
        assertTrue("literal", rule("C++").wants("On C++ today", "", ""))
        assertTrue(AutoRule(Auto.ALL, "", "", 0).wants("", "", "")); assertFalse(AutoRule(Auto.OFF, "Ann", "", 7).wants("Ann", "", ""))
    }

    @Test fun opml() {
        val out = Opml.write(listOf(Feed(url = "https://a/?x=1&y=2", title = "A \"B\" <C>")))
        assertEquals(listOf("https://a/?x=1&y=2"), Opml.read(x(out)))
    }

    @Test fun grouping() {
        val today = java.time.LocalDate.of(2026, 12, 1)
        assertEquals(listOf("Today", "Yesterday", "Last 7 days", "November 2026"), listOf(0L, 1, 6, 7).map { Group.bucket(today.minusDays(it), today) }.map { it.replace("novembre", "November") })
        fun row(id: Long, feed: Long, pin: Boolean = false) = Row(Episode(id = id, feedId = feed, guid = "$id", title = "", pubDate = id, mediaUrl = "", mime = "", video = false), "F$feed", 0, true, pinInbox = pin)
        val l = listOf(row(1, 2), row(2, 1), row(3, 2))
        fun ids(g: Int, s: Int, rows: List<Row> = l) = Group.order(rows, g, s, Row::pinInbox).map { it.e.id }
        assertEquals(listOf(1L, 3L, 2L), ids(Group.FEED, Sort.MANUAL))
        assertEquals(listOf(1L, 2L, 3L), ids(Group.NONE, Sort.MANUAL))
        assertEquals("newest, then its podcast's older ones", listOf(3L, 1L, 2L), ids(Group.FEED, Sort.NEWEST))
        assertEquals(listOf(1L, 3L, 2L), ids(Group.FEED, Sort.OLDEST))
        assertEquals(listOf(3L, 2L, 1L), ids(Group.NONE, Sort.NEWEST))
        val p = listOf(row(1, 2), row(2, 1, pin = true), row(3, 2))
        assertEquals("pinned first, then the sort", listOf(2L, 3L, 1L), ids(Group.NONE, Sort.NEWEST, p))
        assertEquals(listOf(2L, 1L, 3L), ids(Group.FEED, Sort.OLDEST, p))
        assertEquals(listOf("Pinned", "Everything else"), Group.sections(Group.order(p, Group.NONE, Sort.NEWEST, Row::pinInbox), Group.NONE, Row::pinInbox).map { it.name })
        assertEquals("no pins, no heading", listOf(""), Group.sections(l, Group.NONE, Row::pinInbox).map { it.name })
    }

    @Test fun dateGroupsFollowTheSort() {
        val today = java.time.LocalDate.now()
        fun row(ago: Long, pin: Boolean = false) = Row(Episode(id = ago + 1, feedId = 1, guid = "$ago", title = "", pubDate = today.minusDays(ago).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), mediaUrl = "", mime = "", video = false), "A", 0, true, pinInbox = pin)
        fun names(s: Int, l: List<Row>) = Group.sections(Group.order(l, Group.DATE, s, Row::pinInbox, today), Group.DATE, Row::pinInbox, today).map { it.name }
        val l = listOf(row(1), row(0), row(3))
        assertEquals(listOf("Today", "Yesterday", "Last 7 days"), names(Sort.NEWEST, l))
        assertEquals(listOf("Last 7 days", "Yesterday", "Today"), names(Sort.OLDEST, l))
        assertEquals(listOf("Today", "Yesterday", "Last 7 days"), names(Sort.MANUAL, l))
        assertEquals(listOf("Pinned", "Today", "Yesterday"), names(Sort.MANUAL, listOf(row(1), row(0), row(3, pin = true))))
    }

    @Test fun byTitle() {
        fun row(id: Long, title: String, day: Long = id) = Row(Episode(id = id, feedId = 1, guid = "$id", title = title, pubDate = java.time.LocalDate.now().minusDays(day).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), mediaUrl = "", mime = "", video = false), "A", 0, true)
        val l = listOf(row(1, "Episode 10"), row(2, "episode 9"), row(3, "Bonus"), row(4, "Episode 009b"))
        fun titles(s: Int, g: Int = Group.NONE, rows: List<Row> = l) = Group.order(rows, g, s, { false }).map { it.e.title }
        assertEquals("numbers as numbers, case ignored", listOf("Bonus", "episode 9", "Episode 009b", "Episode 10"), titles(Sort.TITLE_AZ))
        assertEquals(listOf("Episode 10", "Episode 009b", "episode 9", "Bonus"), titles(Sort.TITLE_ZA))
        val d = listOf(row(1, "B", 0), row(2, "Z", 30), row(3, "A", 0))
        assertEquals("date groups newest first, titles within", listOf("A", "B", "Z"), titles(Sort.TITLE_AZ, Group.DATE, d))
        assertEquals(listOf("B", "A", "Z"), titles(Sort.TITLE_ZA, Group.DATE, d))
    }

    @Test fun folders() {
        var n = 0L
        fun row(rel: String, track: Int = 0) = Row(Episode(id = ++n, feedId = 1, guid = rel, title = rel, pubDate = 0, mediaUrl = "file:///m/$rel", mime = "", video = false, track = track), "M", 0, false)
        val l = listOf(row("Disc 2/01 b.flac"), row("Lecture 10.mp3"), row("Disc 1/x.flac", 2), row("Lecture 2.mp3"), row("Disc 1/y.flac", 1), row("Disc 10/a.mp3"))
        fun titles(rows: List<Row>) = rows.map { it.e.guid }
        assertEquals("top first, numbers as numbers, then track numbers within a subfolder",
            listOf("Lecture 2.mp3", "Lecture 10.mp3", "Disc 1/y.flac", "Disc 1/x.flac", "Disc 2/01 b.flac", "Disc 10/a.mp3"), titles(Folders.order(l)))
        fun id(rel: String) = l.first { it.e.guid == rel }.e.id
        fun rel(id: Long?) = l.firstOrNull { it.e.id == id }?.e?.guid
        val f = Feed(url = "file:///m", title = "M", kind = Kind.FOLDER)
        assertEquals("Disc 1/x.flac", rel(Folders.next(l, id("Disc 1/y.flac"), f)))
        assertEquals("starts over", "Lecture 2.mp3", rel(Folders.next(l, id("Disc 10/a.mp3"), f)))
        assertNull("stops without repeat", Folders.next(l, id("Disc 10/a.mp3"), f.copy(loop = false)))
        val c = f.copy(collapsed = "Disc 1\nDisc 2")
        assertEquals("collapsed subfolders are skipped", "Disc 10/a.mp3", rel(Folders.next(l, id("Lecture 10.mp3"), c)))
        assertEquals("and left when playing one of them", "Disc 10/a.mp3", rel(Folders.next(l, id("Disc 1/y.flac"), c)))
        assertEquals("Lecture 10.mp3", rel(Folders.previous(l, id("Disc 1/y.flac"), f)))
        assertEquals("previous goes round to the last", "Disc 10/a.mp3", rel(Folders.previous(l, id("Lecture 2.mp3"), f)))
        assertNull(Folders.previous(l, id("Lecture 2.mp3"), f.copy(loop = false)))
        assertEquals("and skips collapsed ones", "Lecture 10.mp3", rel(Folders.previous(l, id("Disc 10/a.mp3"), c)))
        assertEquals("", Folders.section("top.mp3"))
        assertEquals("Extras/Bonus", Folders.section("Extras/Bonus/a.mp3"))
    }

    @Test fun safeFileNames() {
        assertEquals("AC DC Live at 9 30", Storage.clean("AC/DC: Live at 9:30?"))
        assertEquals("Hidden", Storage.clean("..Hidden.."))
        assertEquals("a b", Storage.clean("a\t\n b"))
        assertEquals(80, Storage.clean("x".repeat(200)).length)
    }

    @Test fun byDay() {
        val today = java.time.LocalDate.of(2026, 12, 1)
        assertEquals("Today", Group.day(today, today)); assertEquals("Yesterday", Group.day(today.minusDays(1), today))
        assertEquals("Monday, November 23", Group.day(java.time.LocalDate.of(2026, 11, 23), today))
        assertEquals("Wednesday, December 31, 2025", Group.day(java.time.LocalDate.of(2025, 12, 31), today))
        fun row(ago: Long, hour: Int) = Row(Episode(id = ago * 100 + hour, feedId = 1, guid = "$ago$hour", title = "", pubDate = today.minusDays(ago).atTime(hour, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), mediaUrl = "", mime = "", video = false), "A", 0, false)
        val l = listOf(row(2, 9), row(0, 8), row(2, 18), row(0, 20))
        val asc = Group.sections(Group.order(l, Group.DAY, Sort.OLDEST, { false }, today), Group.DAY, { false }, today)
        assertEquals(listOf("Sunday, November 29", "Today"), asc.map { it.name })
        assertEquals("oldest first inside a day too", listOf(209L, 218L), asc.first().rows.map { it.e.id })
        assertEquals(listOf("Today", "Sunday, November 29"), Group.sections(Group.order(l, Group.DAY, Sort.NEWEST, { false }, today), Group.DAY, { false }, today).map { it.name })
    }
}
