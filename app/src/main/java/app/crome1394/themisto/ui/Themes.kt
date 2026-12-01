package app.crome1394.themisto.ui

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.crome1394.themisto.App
import app.crome1394.themisto.widget.PlayerWidget

object Mode { const val SYSTEM = 0; const val LIGHT = 1; const val DARK = 2; val NAMES = listOf("System", "Light", "Dark") }

/** A palette. Both schemes are mixed from a few colors, so every screen part stays in tune. */
class Palette(
    val id: String, val name: String, private val light: Long, private val dark: Long,
    private val second: Long, private val third: Long, private val tint: Long, private val night: Long, private val wash: Float = 1f,
) {
    fun scheme(isDark: Boolean): ColorScheme = if (isDark) darkScheme() else lightScheme()

    private fun lightScheme(): ColorScheme {
        val p = Color(light); val s = Color(second); val t = Color(third); val n = Color(tint)
        fun paper(a: Float) = lerp(Color.White, n, a * wash)
        fun soft(c: Color) = lerp(Color.White, c, 0.2f)
        fun deep(c: Color) = lerp(c, Color.Black, 0.5f)
        return lightColorScheme(
            primary = p, onPrimary = Color.White, primaryContainer = soft(p), onPrimaryContainer = deep(p), inversePrimary = Color(dark),
            secondary = s, onSecondary = Color.White, secondaryContainer = soft(s), onSecondaryContainer = deep(s),
            tertiary = t, onTertiary = Color.White, tertiaryContainer = soft(t), onTertiaryContainer = deep(t),
            background = paper(0.04f), onBackground = lerp(Color.Black, n, 0.15f), surface = paper(0.04f), onSurface = lerp(Color.Black, n, 0.15f),
            surfaceVariant = paper(0.16f), onSurfaceVariant = lerp(Color.Black, n, 0.45f), surfaceTint = p,
            surfaceBright = paper(0.03f), surfaceDim = paper(0.2f), surfaceContainerLowest = Color.White, surfaceContainerLow = paper(0.075f),
            surfaceContainer = paper(0.1f), surfaceContainerHigh = paper(0.13f), surfaceContainerHighest = paper(0.16f),
            inverseSurface = lerp(Color.Black, n, 0.25f), inverseOnSurface = paper(0.05f),
            outline = lerp(Color.White, lerp(n, Color.Black, 0.25f), 0.8f), outlineVariant = paper(0.35f),
        )
    }

    private fun darkScheme(): ColorScheme {
        val p = Color(dark); val n = Color(night); val ink = lerp(Color.White, Color(tint), 0.1f)
        val s = lerp(Color(second), Color.White, 0.45f); val t = lerp(Color(third), Color.White, 0.45f)
        fun rise(a: Float) = lerp(n, lerp(Color(tint), Color.White, 0.4f), a)
        fun box(c: Color) = lerp(n, c, 0.3f)
        fun onBox(c: Color) = lerp(c, Color.White, 0.5f)
        fun on(c: Color) = lerp(c, Color.Black, 0.75f)
        return darkColorScheme(
            primary = p, onPrimary = on(p), primaryContainer = box(p), onPrimaryContainer = onBox(p), inversePrimary = Color(light),
            secondary = s, onSecondary = on(s), secondaryContainer = lerp(n, s, 0.4f), onSecondaryContainer = onBox(s),
            tertiary = t, onTertiary = on(t), tertiaryContainer = box(t), onTertiaryContainer = onBox(t),
            background = n, onBackground = ink, surface = n, onSurface = ink,
            surfaceVariant = rise(0.2f), onSurfaceVariant = lerp(ink, n, 0.25f), surfaceTint = p,
            surfaceBright = rise(0.25f), surfaceDim = n, surfaceContainerLowest = lerp(n, Color.Black, 0.3f), surfaceContainerLow = rise(0.07f),
            surfaceContainer = rise(0.09f), surfaceContainerHigh = rise(0.13f), surfaceContainerHighest = rise(0.18f),
            inverseSurface = ink, inverseOnSurface = n, outline = lerp(n, ink, 0.5f), outlineVariant = rise(0.3f),
        )
    }
}

object Themes {
    const val SYSTEM = "system"
    val ALL = listOf(
        Palette("themisto", "Themisto", 0xFF1B4965, 0xFFF2C14E, 0xFF7A5F1E, 0xFF1F6F7E, 0xFF3A5A78, 0xFF0E1822),
        Palette("harbor", "Harbor", 0xFF0B6660, 0xFF7FD1C7, 0xFF44635F, 0xFF3F6080, 0xFF3F6B67, 0xFF0D1817),
        Palette("pine", "Pine", 0xFF3B6939, 0xFFA3D39A, 0xFF53634E, 0xFF38656A, 0xFF566B4F, 0xFF10160F),
        Palette("ember", "Ember", 0xFF9A4522, 0xFFFFB59A, 0xFF77574B, 0xFF6A5E2F, 0xFF8A5A44, 0xFF1A1210),
        Palette("rosewood", "Rosewood", 0xFF8C3A4F, 0xFFFFB2BF, 0xFF75565C, 0xFF7A5733, 0xFF86525E, 0xFF1A1113),
        Palette("plum", "Plum", 0xFF6C4A86, 0xFFDDB9F5, 0xFF665A6F, 0xFF80515A, 0xFF6B5A7A, 0xFF16121A),
        Palette("slate", "Slate", 0xFF44546A, 0xFFB6C6DE, 0xFF565E6A, 0xFF5F5A70, 0xFF566070, 0xFF121417),
        Palette("paper", "Paper", 0xFF6B4F2A, 0xFFE3C48F, 0xFF6A5C48, 0xFF4F6146, 0xFF9C7B4A, 0xFF17130C, wash = 1.5f),
    )

    /** The scheme for a theme id. [SYSTEM] takes the wallpaper's colors on Android 12 and up. */
    fun scheme(c: Context, id: String, dark: Boolean, black: Boolean): ColorScheme {
        val s = ALL.firstOrNull { it.id == id }?.scheme(dark) ?: when {
            Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
            else -> ALL.first().scheme(dark)
        }
        return if (dark && black) s.copy(background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
            surfaceContainerLow = lerp(Color.Black, s.surfaceContainerLow, 0.75f), surfaceContainer = lerp(Color.Black, s.surfaceContainer, 0.6f)) else s
    }

    /** Tells Android 12+ too, so the launch screen and system menus match. */
    fun applyMode(c: Context, mode: Int) {
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (mode) { Mode.LIGHT -> UiModeManager.MODE_NIGHT_NO; Mode.DARK -> UiModeManager.MODE_NIGHT_YES; else -> UiModeManager.MODE_NIGHT_AUTO })
    }
}

@Composable
fun isDark(): Boolean {
    val mode by App.it.prefs.mode.flow.collectAsState()
    return when (mode) { Mode.LIGHT -> false; Mode.DARK -> true; else -> isSystemInDarkTheme() }
}

@Composable
fun ThemistoTheme(content: @Composable () -> Unit) {
    val dark = isDark()
    val id by App.it.prefs.theme.flow.collectAsState()
    val black by App.it.prefs.black.flow.collectAsState()
    val c = LocalContext.current
    LaunchedEffect(dark) {
        val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
        (c as? ComponentActivity)?.enableEdgeToEdge(style, style)
    }
    MaterialTheme(remember(dark, id, black, c) { Themes.scheme(c, id, dark, black) }, content = content)
}

@Composable
fun ThemesScreen(nav: Nav) {
    val p = App.it.prefs
    val c = LocalContext.current
    val mode by p.mode.flow.collectAsState()
    val id by p.theme.flow.collectAsState()
    val black by p.black.flow.collectAsState()
    val dark = isDark()
    Column {
        Bar({ Text("Themes") }, navigationIcon = { BackButton(nav) })
        LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        Mode.NAMES.forEachIndexed { i, n ->
                            SegmentedButton(mode == i, { p.mode.value = i; Themes.applyMode(c, i); PlayerWidget.refresh(c) }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(n) }
                        }
                    }
                    Row(Modifier.fillMaxWidth().clickable { p.black.value = !black; PlayerWidget.refresh(c) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Pure black in dark mode")
                            Text("Saves battery on OLED screens", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(black, { p.black.value = it; PlayerWidget.refresh(c) })
                    }
                }
            }
            items(listOf(Themes.SYSTEM to if (Build.VERSION.SDK_INT >= 31) "Wallpaper" else "Default") + Themes.ALL.map { it.id to it.name }) { (t, name) ->
                val on = t == id
                Card({ p.theme.value = t; PlayerWidget.refresh(c) }, Modifier.semantics { selected = on },
                    border = if (on) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                    Row(Modifier.fillMaxWidth().height(92.dp)) {
                        Swatch(remember(t) { Themes.scheme(c, t, false, false) }, Modifier.weight(1f))
                        Swatch(remember(t, black) { Themes.scheme(c, t, true, black) }, Modifier.weight(1f))
                    }
                    Row(Modifier.padding(12.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Icon(Icons.Default.CheckCircle, if (on) "Selected" else null, Modifier.size(20.dp), tint = if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    }
                }
            }
        }
    }
}

/** A tiny screen in a scheme's colors. */
@Composable
private fun Swatch(s: ColorScheme, modifier: Modifier) = Column(modifier.fillMaxHeight().background(s.surface).padding(8.dp), Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(36.dp, 5.dp).background(s.onSurface, CircleShape))
    Row(Modifier.fillMaxWidth().background(s.surfaceContainerLow, RoundedCornerShape(6.dp)).padding(5.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).background(s.primaryContainer, RoundedCornerShape(4.dp)))
        Box(Modifier.weight(1f).height(4.dp).background(s.onSurfaceVariant, CircleShape))
    }
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).background(s.primary, CircleShape))
        Box(Modifier.size(12.dp).background(s.secondary, CircleShape))
        Box(Modifier.size(12.dp).background(s.tertiary, CircleShape))
    }
}
