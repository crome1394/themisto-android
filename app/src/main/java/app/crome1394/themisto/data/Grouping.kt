package app.crome1394.themisto.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Group {
    const val NONE = 0; const val FEED = 1; const val DATE = 2
    val NAMES = listOf("No groups", "By podcast", "By date")

    fun key(r: Row, mode: Int, today: LocalDate): String = when (mode) {
        FEED -> r.feedTitle
        DATE -> bucket(Instant.ofEpochMilli(r.e.pubDate).atZone(ZoneId.systemDefault()).toLocalDate(), today)
        else -> ""
    }

    fun bucket(d: LocalDate, today: LocalDate): String = when {
        d >= today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        d > today.minusDays(7) -> "Last 7 days"
        else -> d.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    }

    /**
     * Groups in shown order. By date they follow the sort; by podcast the first comes from the first
     * episode. With [Sort.MANUAL] episodes keep the order they came in.
     */
    fun of(rows: List<Row>, mode: Int, sort: Int, today: LocalDate = LocalDate.now()): List<Pair<String, List<Row>>> {
        if (rows.isEmpty()) return emptyList()
        val l = Sort.of(rows, sort)
        if (mode == NONE) return listOf("" to l)
        val g = l.groupBy { key(it, mode, today) }.toList()
        // Sorted rows already bring date groups in order; hand-ordered ones need it done here.
        return if (mode == DATE && sort == Sort.MANUAL) g.sortedByDescending { it.second.maxOf { r -> r.e.pubDate } } else g
    }

    fun order(rows: List<Row>, mode: Int, sort: Int): List<Row> = of(rows, mode, sort).flatMap { it.second }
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
