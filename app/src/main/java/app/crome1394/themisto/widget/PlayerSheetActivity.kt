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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.requiredSize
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
import app.crome1394.themisto.ui.TvControls
import app.crome1394.themisto.ui.Art
import app.crome1394.themisto.remote.TvLast
import app.crome1394.themisto.remote.TvLink
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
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
        setContent { ThemistoTheme { Sheet(onClose = ::finish, onOpenApp = ::openApp, onOpenMain = ::openMain) } }
    }

    /** The app as it was left, on whichever tab. */
    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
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
private fun Sheet(onClose: () -> Unit, onOpenApp: () -> Unit, onOpenMain: () -> Unit) {
    val now by Now.state.collectAsStateWithLifecycle()
    val row by remember(now.id) { App.it.repo.episodes.watch(now.id) }.collectAsStateWithLifecycle(null)
    val c = androidx.compose.ui.platform.LocalContext.current
    // This phone comes first; while it is idle and a paired television was last seen playing, the sheet works that.
    val seen = remember { TvLast.load(c) }
    val canTv = seen != null && App.it.remote.lastTv == seen.tvId
    var tvMode by remember { mutableStateOf(canTv && seen!!.playing && !Now.state.value.playing) }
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
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (canTv) {
                            FilterChip(!tvMode, { tvMode = false }, { Text("This phone") })
                            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                            FilterChip(tvMode, { tvMode = true }, { Text(seen!!.tv) }, leadingIcon = { Icon(Icons.Default.Tv, null, Modifier.size(18.dp)) })
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        AppMark(onOpenMain)
                    }
                    val r = row
                    if (tvMode) TvSheet(seen!!.tv)
                    else if (r == null) {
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

/** The television's player in the sheet. It connects while shown and lets go when the sheet closes. */
@Composable
private fun TvSheet(name: String) {
    val remote = App.it.remote
    DisposableEffect(Unit) { remote.start(); onDispose { remote.stop() } }
    val link by remote.link.collectAsStateWithLifecycle()
    val now by remote.now.collectAsStateWithLifecycle()
    val art by remote.art.collectAsStateWithLifecycle()
    val n = now
    when {
        link is TvLink.Lost -> Text((link as TvLink.Lost).why, Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge)
        link != TvLink.Connected -> Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp)); Text("Connecting to $name…", Modifier.padding(start = 16.dp))
        }
        n == null -> Text("Nothing playing on $name", Modifier.padding(24.dp), style = MaterialTheme.typography.titleMedium)
        else -> {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(art[n.art], 48, 24)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp), Arrangement.Center) {
                    Text(n.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text("On $name · ${n.feed}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ remote.send("toggle") }) { Icon(if (n.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (n.playing) "Pause" else "Play") }
            }
            TvControls(n)
        }
    }
}

/** The app's icon on its tile, as the launcher shows it; opens Themisto. */
@Composable
private fun AppMark(open: () -> Unit) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(androidx.compose.ui.res.colorResource(app.crome1394.themisto.R.color.icon_bg))
        .clickable(onClickLabel = "Open Themisto", onClick = open), Alignment.Center) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.crome1394.themisto.R.drawable.ic_launcher_fg), "Themisto", Modifier.requiredSize(60.dp))
    }
}
