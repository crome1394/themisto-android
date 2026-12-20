package app.crome1394.themisto.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.crome1394.themisto.ui.ThemistoTheme
import app.crome1394.themisto.ui.Head

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        // Leaving without Save still places the widget, with its current look.
        setResult(Activity.RESULT_OK, result)
        PlayerWidget.refresh(this)
        enableEdgeToEdge()
        setContent {
            ThemistoTheme {
                var s by remember { mutableStateOf(WidgetStyle.load(this, id)) }
                val popup = remember { PlayerWidget.isPopup(this, id) }
                var data by remember { mutableStateOf<WidgetData?>(null) }
                LaunchedEffect(Unit) { data = PlayerWidget.data(this@WidgetConfigActivity) }
                Scaffold(topBar = { TopAppBar({ Text("Widget") }) }, bottomBar = {
                    Surface { Button({
                        s.save(this, id); PlayerWidget.refresh(this); finish()
                    }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) { Text("Save") } }
                }) { pad ->
                    Column(Modifier.padding(pad)) {
                        // The real widget, drawn as the launcher would.
                        Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.primary))).padding(20.dp)) {
                            val h = if (s.list) 216 else 120
                            data?.let { d ->
                                AndroidView({ FrameLayout(it) }, Modifier.fillMaxWidth().height(h.dp)) { f ->
                                    f.removeAllViews()
                                    f.addView(PlayerWidget.views(this@WidgetConfigActivity, s, d, 320, h, popup).apply(this@WidgetConfigActivity, f))
                                }
                            }
                        }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Level("Transparency ${100 - s.opacity}%", 100 - s.opacity, 0..100) { s = s.copy(opacity = 100 - it) }
                            Head("Background")
                            Chips(WidgetStyle.THEMES, s.theme) { s = s.copy(theme = it) }
                            Head("Text and buttons")
                            Chips(WidgetStyle.INKS, s.ink) { s = s.copy(ink = it) }
                            Level("Text size ${s.textSize}", s.textSize, 11..20) { s = s.copy(textSize = it) }
                            Head("Show")
                            Check("Podcast icon", s.art) { s = s.copy(art = it) }
                            Check("Episode name", s.title) { s = s.copy(title = it) }
                            Check("Podcast name", s.feed) { s = s.copy(feed = it) }
                            Check("Inbox count", s.inbox) { s = s.copy(inbox = it) }
                            Check("Progress", s.progress) { s = s.copy(progress = it) }
                            Check("Queue, when the widget is tall enough", s.list) { s = s.copy(list = it) }
                            // The pop-up widget has no buttons and always opens the pop-up player.
                            if (!popup) {
                                Head("Buttons")
                                Check("Skip back", s.back) { s = s.copy(back = it) }
                                Check("Skip forward", s.forward) { s = s.copy(forward = it) }
                                Check("Next in queue", s.next) { s = s.copy(next = it) }
                                Check("Speed", s.speed) { s = s.copy(speed = it) }
                                Check("TV remote", s.remote) { s = s.copy(remote = it) }
                                Head("Tapping the widget opens")
                                Chips(WidgetStyle.TAPS, s.tap) { s = s.copy(tap = it) }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chips(l: List<String>, v: Int, set: (Int) -> Unit) = FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    l.forEachIndexed { i, t -> FilterChip(i == v, { set(i) }, { Text(t) }) }
}

@Composable
private fun Level(t: String, v: Int, r: IntRange, set: (Int) -> Unit) = Column(Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)) {
    Text(t); Slider(v.toFloat(), { set(Math.round(it)) }, valueRange = r.first.toFloat()..r.last.toFloat())
}

@Composable
private fun Check(t: String, v: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!v) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(v, set); Text(t) }
