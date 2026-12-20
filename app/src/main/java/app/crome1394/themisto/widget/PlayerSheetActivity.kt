package app.crome1394.themisto.widget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.crome1394.themisto.App
import app.crome1394.themisto.MainActivity
import app.crome1394.themisto.play.Now
import app.crome1394.themisto.ui.EpisodeArt
import app.crome1394.themisto.ui.MiniControls
import app.crome1394.themisto.ui.ThemistoTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The player's controls as a sheet over the home screen, opened from a widget. It is not the app:
 * nothing behind it changes, a swipe down or a tap above it closes it, and it stays out of Recents.
 */
class PlayerSheetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ThemistoTheme { Sheet(onClose = ::finish, onOpenApp = ::openApp) } }
    }

    private fun openApp() {
        startActivity(MainActivity.intent(this, "player").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    override fun onStart() { super.onStart(); lifecycleScope.launch { runCatching { App.it.link.open() } } }
    override fun onStop() { App.it.link.close(); super.onStop(); if (!isChangingConfigurations) finish() }

    companion object {
        fun intent(c: Context): Intent = Intent(c, PlayerSheetActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

@Composable
private fun Sheet(onClose: () -> Unit, onOpenApp: () -> Unit) {
    val now by Now.state.collectAsStateWithLifecycle()
    val row by remember(now.id) { App.it.repo.episodes.watch(now.id) }.collectAsStateWithLifecycle(null)
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    fun close() { shown.targetState = false }
    // Leave once the slide down has finished.
    LaunchedEffect(shown.currentState, shown.targetState) { if (!shown.targetState && !shown.currentState) onClose() }
    var dragged by remember { mutableFloatStateOf(0f) }
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    val drag = rememberDraggableState { d -> dragged = (dragged + d).coerceAtLeast(0f) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { close() }) {
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            Surface(
                Modifier.fillMaxWidth().offset { IntOffset(0, dragged.roundToInt()) }
                    .draggable(drag, Orientation.Vertical, onDragStopped = { if (dragged > limit) close() else dragged = 0f })
                    // A tap on the sheet itself stays on the sheet.
                    .clickable(remember { MutableInteractionSource() }, null) {},
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 8.dp)) {
                    Box(Modifier.fillMaxWidth().padding(top = 10.dp), Alignment.Center) {
                        Box(Modifier.size(32.dp, 4.dp).background(LocalContentColor.current.copy(alpha = 0.35f), CircleShape))
                    }
                    val r = row
                    if (r == null) {
                        Text("Nothing playing", Modifier.padding(24.dp), style = MaterialTheme.typography.titleMedium)
                    } else {
                        Row(Modifier.clickable(onClickLabel = "Open Themisto") { onOpenApp() }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            EpisodeArt(r, Modifier.size(48.dp), 24)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp), Arrangement.Center) {
                                Text(r.e.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                                Text(r.feedTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton({ App.it.link.toggle(r.e.id) }) {
                                Icon(if (now.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (now.playing) "Pause" else "Play")
                            }
                        }
                        MiniControls(now, folder = r.e.local && !r.queued)
                    }
                }
            }
        }
    }
    // Closing by Back slides it down too.
    androidx.activity.compose.BackHandler { close() }
}
