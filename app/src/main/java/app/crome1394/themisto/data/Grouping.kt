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

    /** Groups in shown order. Inside a group episodes keep the order they came in. */
    fun of(rows: List<Row>, mode: Int, today: LocalDate = LocalDate.now()): List<Pair<String, List<Row>>> {
        if (mode == NONE) return if (rows.isEmpty()) emptyList() else listOf("" to rows)
        val g = rows.groupBy { key(it, mode, today) }.toList()
        return if (mode == DATE) g.sortedByDescending { it.second.maxOf { r -> r.e.pubDate } } else g
    }

    fun order(rows: List<Row>, mode: Int): List<Row> = if (mode == NONE) rows else of(rows, mode).flatMap { it.second }
}
