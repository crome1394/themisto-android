package app.crome1394.themisto.data

object Auto { const val OFF = 0; const val ALL = 1; const val MATCHING = 2 }

/**
 * Picks episodes to download by words. Phrases are separated by commas or new lines, match whole
 * words in any case, and any one of them is enough. An excluded phrase always wins.
 */
class AutoRule(val mode: Int, include: String, exclude: String, private val where: Int) {
    private val include = phrases(include)
    private val exclude = phrases(exclude)

    fun wants(title: String, author: String, html: String): Boolean = when (mode) {
        Auto.ALL -> true
        Auto.MATCHING -> {
            val text = buildString {
                if (where and TITLE != 0) append(title).append('\n')
                if (where and HOST != 0) append(author).append('\n')
                if (where and NOTES != 0) append(plain(html))
            }
            // With only exclusions filled in, everything else is wanted; with nothing filled in, nothing is.
            (include.isNotEmpty() || exclude.isNotEmpty()) &&
                (include.isEmpty() || include.any { it.containsMatchIn(text) }) && exclude.none { it.containsMatchIn(text) }
        }
        else -> false
    }

    companion object {
        const val TITLE = 1; const val HOST = 2; const val NOTES = 4
        fun of(f: Feed) = AutoRule(f.autoMode, f.autoInclude, f.autoExclude, f.autoWhere)

        fun split(s: String) = s.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }

        private fun phrases(s: String) = split(s).map { p ->
            val body = p.split(Regex("\\s+")).joinToString("\\s+") { Regex.escape(it) }
            Regex("(?<![\\p{L}\\p{N}])$body(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        }

        fun plain(html: String) = html.replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ").replace("&#39;", "'").replace("&rsquo;", "’").replace("&quot;", "\"").replace("&amp;", "&")
    }
}
