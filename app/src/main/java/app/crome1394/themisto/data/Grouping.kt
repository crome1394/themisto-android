package app.crome1394.themisto.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Group {
    const val NONE = 0; const val FEED = 1; const val DATE = 2; const val DAY = 3
    val NAMES = listOf("No groups", "By podcast", "By date", "By day")

    private fun local(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()

    /** A run of episodes under one heading. [key] tells sections apart; names may repeat. */
    class Section(val key: String, val name: String, val pinned: Boolean, val rows: List<Row>)

    private fun key(r: Row, mode: Int, today: LocalDate, pinned: Boolean): String = when {
        mode == FEED -> "feed:${r.e.feedId}"
        pinned -> "pin"
        mode == DATE -> "date:" + bucket(local(r.e.pubDate), today)
        mode == DAY -> "day:" + day(local(r.e.pubDate), today)
        else -> "rest"
    }

    /** One heading per calendar day; the year only when it isn't this one. */
    fun day(d: LocalDate, today: LocalDate): String = when {
        d == today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEEE, MMMM d" else "EEEE, MMMM d, yyyy"))
    }

    fun bucket(d: LocalDate, today: LocalDate): String = when {
        d >= today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        d > today.minusDays(7) -> "Last 7 days"
        else -> d.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    }

    /** Splits rows that are already in shown order. */
    fun sections(rows: List<Row>, mode: Int, pin: (Row) -> Boolean, today: LocalDate = LocalDate.now()): List<Section> {
        val pins = rows.any(pin)
        return rows.groupBy { key(it, mode, today, pin(it)) }.map { (k, l) ->
            val pinned = pin(l.first())
            Section(k, when { mode == FEED -> l.first().feedTitle; pinned -> "Pinned"; mode == DATE || mode == DAY -> k.substringAfter(':'); else -> if (pins) "Everything else" else "" }, pinned, l)
        }
    }

    /**
     * The shown order: pinned podcasts first, then by group. Date groups follow the sort; podcast
     * groups follow their first episode. With [Sort.MANUAL] episodes keep the order they came in.
     * Sorted by title, date groups still run newest first and the titles sort within each.
     */
    fun order(rows: List<Row>, mode: Int, sort: Int, pin: (Row) -> Boolean, today: LocalDate = LocalDate.now()): List<Row> {
        val (top, rest) = Sort.of(rows, sort).partition(pin)
        val g = sections(top + rest, mode, pin, today)
        // Date-sorted rows already bring date groups in order; the others need it done here.
        val sorted = if ((mode == DATE || mode == DAY) && !Sort.byDate(sort)) g.sortedWith(compareByDescending<Section> { it.pinned }.thenByDescending { it.rows.maxOf { r -> r.e.pubDate } }) else g
        return sorted.flatMap { it.rows }
    }
}

object Sort {
    const val MANUAL = 0; const val NEWEST = 1; const val OLDEST = 2; const val TITLE_AZ = 3; const val TITLE_ZA = 4
    /** Newest day first, and a day's episodes by title, for feeds that post many a day. */
    const val NEWEST_DAY_AZ = 5
    val NAMES = listOf("My order", "Newest first", "Oldest first", "Title A–Z", "Title Z–A", "Newest first, then A–Z")
    fun byDate(sort: Int) = sort == NEWEST || sort == OLDEST || sort == NEWEST_DAY_AZ
    private fun day(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()
    fun of(rows: List<Row>, sort: Int) = when (sort) {
        NEWEST_DAY_AZ -> rows.sortedWith(compareByDescending<Row> { day(it.e.pubDate) }.thenBy(Natural) { it.e.title })
        NEWEST -> rows.sortedByDescending { it.e.pubDate }
        OLDEST -> rows.sortedBy { it.e.pubDate }
        TITLE_AZ -> rows.sortedWith(compareBy(Natural) { it.e.title })
        TITLE_ZA -> rows.sortedWith(compareByDescending(Natural) { it.e.title })
        else -> rows
    }

    /** Ignores case and compares runs of digits as numbers, so "Episode 9" comes before "Episode 10". */
    object Natural : Comparator<String> {
        private val runs = Regex("\\d+|\\D+")
        override fun compare(a: String, b: String): Int {
            val x = runs.findAll(a).map { it.value }.iterator(); val y = runs.findAll(b).map { it.value }.iterator()
            while (x.hasNext() && y.hasNext()) {
                val p = x.next(); val q = y.next()
                val c = if (p[0].isDigit() && q[0].isDigit()) p.trimStart('0').let { m -> q.trimStart('0').let { n -> if (m.length != n.length) m.length - n.length else m.compareTo(n) } }
                    else p.compareTo(q, ignoreCase = true)
                if (c != 0) return c
            }
            return if (x.hasNext()) 1 else if (y.hasNext()) -1 else a.compareTo(b)
        }
    }
}
