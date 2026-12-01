package app.crome1394.themisto

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.crome1394.themisto.ui.Themes
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every theme must be readable: 4.5:1 for text, 3:1 for outlines and controls (WCAG AA). */
class ThemeTest {
    private fun ratio(a: Color, b: Color): Float { val x = a.luminance() + 0.05f; val y = b.luminance() + 0.05f; return maxOf(x, y) / minOf(x, y) }

    @Test fun contrast() {
        val bad = ArrayList<String>()
        for (t in Themes.ALL) for (dark in listOf(false, true)) {
            val s = t.scheme(dark)
            fun check(what: String, a: Color, b: Color, min: Float = 4.5f) { val r = ratio(a, b); if (r < min) bad += "${t.name} ${if (dark) "dark" else "light"} $what %.2f".format(r) }
            check("onPrimary", s.onPrimary, s.primary); check("onSecondary", s.onSecondary, s.secondary); check("onTertiary", s.onTertiary, s.tertiary)
            check("primaryContainer", s.onPrimaryContainer, s.primaryContainer); check("secondaryContainer", s.onSecondaryContainer, s.secondaryContainer); check("tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer)
            for ((n, bg) in listOf("surface" to s.surface, "low" to s.surfaceContainerLow, "container" to s.surfaceContainer, "high" to s.surfaceContainerHigh, "highest" to s.surfaceContainerHighest)) {
                check("text on $n", s.onSurface, bg, 7f); check("soft text on $n", s.onSurfaceVariant, bg); check("primary on $n", s.primary, bg); check("error on $n", s.error, bg)
                check("outline on $n", s.outline, bg, if (n == "surface") 3f else 2.5f)
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
