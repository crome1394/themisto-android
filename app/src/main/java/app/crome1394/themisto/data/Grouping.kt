package app.crome1394.themisto.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Group {
    const val NONE = 0; const val FEED = 1; const val DATE = 2
    val NAMES = listOf("No groups", "By podcast", "By date")

    /** A run of episodes under one heading. [key] tells sections apart; names may repeat. */
    class Section(val key: String, val name: String, val pinned: Boolean, val rows: List<Row>)

    private fun key(r: Row, mode: Int, today: LocalDate, pinned: Boolean): String = when {
        mode == FEED -> "feed:${r.e.feedId}"
        pinned -> "pin"
        mode == DATE -> "date:" + bucket(Instant.ofEpochMilli(r.e.pubDate).atZone(ZoneId.systemDefault()).toLocalDate(), today)
        else -> "rest"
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
            Section(k, when { mode == FEED -> l.first().feedTitle; pinned -> "Pinned"; mode == DATE -> k.removePrefix("date:"); else -> if (pins) "Everything else" else "" }, pinned, l)
        }
    }

    /**
     * The shown order: pinned podcasts first, then by group. Date groups follow the sort; podcast
     * groups follow their first episode. With [Sort.MANUAL] episodes keep the order they came in.
     */
    fun order(rows: List<Row>, mode: Int, sort: Int, pin: (Row) -> Boolean, today: LocalDate = LocalDate.now()): List<Row> {
        val (top, rest) = Sort.of(rows, sort).partition(pin)
        val g = sections(top + rest, mode, pin, today)
        // Sorted rows already bring date groups in order; hand-ordered ones need it done here.
        val sorted = if (mode == DATE && sort == Sort.MANUAL) g.sortedWith(compareByDescending<Section> { it.pinned }.thenByDescending { it.rows.maxOf { r -> r.e.pubDate } }) else g
        return sorted.flatMap { it.rows }
    }
}

object Sort {
    const val MANUAL = 0; const val NEWEST = 1; const val OLDEST = 2
    val NAMES = listOf("My order", "Newest first", "Oldest first")
    fun of(rows: List<Row>, sort: Int) = when (sort) {
        NEWEST -> rows.sortedByDescending { it.e.pubDate }
        OLDEST -> rows.sortedBy { it.e.pubDate }
        else -> rows
    }
}
