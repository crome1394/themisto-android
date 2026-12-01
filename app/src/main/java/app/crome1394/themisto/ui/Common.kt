package app.crome1394.themisto.ui

import android.content.Intent
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.crome1394.themisto.App
import app.crome1394.themisto.data.Art
import app.crome1394.themisto.data.Dl
import app.crome1394.themisto.data.Group
import app.crome1394.themisto.data.Prefs
import app.crome1394.themisto.data.Row
import app.crome1394.themisto.data.Sort
import app.crome1394.themisto.play.Now
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ThemistoTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
        dark -> darkColorScheme(primary = Color(0xFFFFC857), onPrimary = Color(0xFF3F2E00))
        else -> lightColorScheme(primary = Color(0xFF12557D))
    }
    MaterialTheme(scheme, content = content)
}

/** Where the app is: one of the tabs, with screens stacked on top of it. */
class Nav {
    var tab by mutableIntStateOf(0)
    val stack = mutableStateListOf<String>()
    var prefill by mutableStateOf("")
    fun go(r: String) { if (stack.lastOrNull() != r) stack.add(r) }
    fun back() { stack.removeLastOrNull() }
    companion object { val TABS = listOf("podcasts", "inbox", "queue", "downloads") }
}

val LocalSnack = staticCompositionLocalOf { SnackbarHostState() }

@Composable
fun FeedArt(id: Long, version: Long, modifier: Modifier, corner: Int = 10) {
    val c = LocalContext.current
    val req = remember(id, version) {
        ImageRequest.Builder(c).data(Art.file(c, id)).memoryCacheKey("art-$id-$version").diskCachePolicy(CachePolicy.DISABLED).build()
    }
    AsyncImage(req, null, modifier.clip(RoundedCornerShape(corner.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
}

fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun length(ms: Long): String { val m = (ms + 30_000) / 60_000; return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min" }
fun size(b: Long) = if (b >= 1_000_000_000) "%.1f GB".format(b / 1e9) else "${(b / 1_000_000).coerceAtLeast(if (b > 0) 1 else 0)} MB"

fun day(t: Long): String {
    val c = App.it
    return if (DateUtils.isToday(t)) "Today"
    else if (DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS)) "Yesterday"
    else DateUtils.formatDateTime(c, t, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
}

@Composable
fun Empty(icon: ImageVector, title: String, hint: String, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}

/** What happens on a sideways swipe past the threshold. */
class Swipe(val icon: ImageVector, val label: String, val run: () -> Unit)

/**
 * Swipes only on a deliberate sideways drag: 40% of the width, a haptic tick at that point, and a
 * fast flick alone never counts.
 */
@Composable
fun Swipeable(right: Swipe?, left: Swipe?, content: @Composable () -> Unit) {
    val x = remember { Animatable(0f) }
    var w by remember { mutableIntStateOf(1) }
    var armed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val drag = rememberDraggableState { d ->
        val to = (x.value + d).coerceIn(if (left != null) -w.toFloat() else 0f, if (right != null) w.toFloat() else 0f)
        val now = abs(to) > w * 0.4f
        if (now != armed) { armed = now; if (now) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
        scope.launch { x.snapTo(to) }
    }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).onSizeChanged { w = it.width.coerceAtLeast(1) }.draggable(drag, Orientation.Horizontal, onDragStopped = {
        val s = if (x.value > 0) right else left
        val go = armed
        armed = false
        scope.launch { x.animateTo(0f) }
        if (go) s?.run?.invoke()
    })) {
        val s = if (x.value > 0) right else if (x.value < 0) left else null
        if (s != null) {
            val cs = MaterialTheme.colorScheme
            Row(
                Modifier.matchParentSize().clip(MaterialTheme.shapes.medium).background(if (armed) cs.primaryContainer else cs.surfaceVariant).padding(horizontal = 20.dp),
                if (x.value > 0) Arrangement.Start else Arrangement.End, Alignment.CenterVertically,
            ) { Icon(s.icon, null); Spacer(Modifier.width(8.dp)); Text(s.label) }
        }
        Box(Modifier.offset { IntOffset(x.value.roundToInt(), 0) }) { content() }
    }
}

/** A full screen that follows a downward drag and closes past a quarter of its height, or on a flick. */
@Composable
fun SwipeDown(close: () -> Unit, content: @Composable () -> Unit) {
    val y = remember { Animatable(0f) }
    var h by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val drag = rememberDraggableState { d -> scope.launch { y.snapTo((y.value + d).coerceIn(0f, h.toFloat())) } }
    Box(Modifier.fillMaxSize().onSizeChanged { h = it.height.coerceAtLeast(1) }.draggable(drag, Orientation.Vertical, onDragStopped = { v ->
        if (y.value > h * 0.25f || (v > 2500f && y.value > h * 0.06f)) { y.animateTo(h.toFloat()); close() } else y.animateTo(0f)
    })) { Box(Modifier.offset { IntOffset(0, y.value.roundToInt()) }) { content() } }
}

@Composable
fun EpisodeRow(r: Row, nav: Nav, showFeed: Boolean = true, showHost: Boolean = false, drag: ((openMenu: () -> Unit) -> Modifier)? = null) {
    val scope = App.it.scope
    val repo = App.it.repo
    var menu by remember { mutableStateOf(false) }
    val now by Now.state.collectAsState()
    ElevatedCard(Modifier.fillMaxWidth()) {
        Box {
            Row(
                Modifier.fillMaxWidth()
                    // Inside the clickable, so a finished drag uses up the release before it counts as a tap.
                    .let { m -> if (drag == null) m.combinedClickable(onLongClick = { menu = true }, onLongClickLabel = "More") { nav.go("episode/${r.e.id}") }
                        else m.clickable { nav.go("episode/${r.e.id}") }.then(drag { menu = true }) }
                    
                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FeedArt(r.e.feedId, r.artVersion, Modifier.size(52.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp).alpha(if (r.e.played) 0.5f else 1f)) {
                    Text(r.e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (r.e.inbox) FontWeight.SemiBold else FontWeight.Normal)
                    Text(meta(r, showFeed, showHost), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    status(r)?.let { (t, bad) -> Text(t, style = MaterialTheme.typography.labelMedium, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
                    if (r.e.positionMs > 0 && r.e.durationMs > 0)
                        LinearProgressIndicator({ (r.e.positionMs.toFloat() / r.e.durationMs).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp), drawStopIndicator = {})
                }
                RowButton(r, now.id == r.e.id && now.playing)
            }
            DropdownMenu(menu, { menu = false }) {
                val c = LocalContext.current
                @Composable fun item(t: String, f: suspend () -> Unit) = DropdownMenuItem({ Text(t) }, { menu = false; scope.launch { f() } })
                if (r.e.dlState != Dl.DONE) item("Stream") { App.it.link.play(r.e.id) }
                if (!r.queued) item("Add to queue") { repo.enqueue(r.e.id) }
                if (App.it.prefs.queueGroup.value == Group.NONE && App.it.prefs.queueSort.value == Sort.MANUAL) item("Play next") { repo.enqueue(r.e.id, next = true) }
                if (r.queued) item("Remove from queue") { repo.dequeue(r.e.id) }
                if (r.e.inbox) item("Remove from inbox") { repo.episodes.setInbox(r.e.id, false) } else item("Put in inbox") { repo.episodes.setInbox(r.e.id, true) }
                item(if (r.e.played) "Mark unplayed" else "Mark played") { repo.markPlayed(r.e.id, !r.e.played) }
                when (r.e.dlState) {
                    Dl.DONE -> item("Delete download") { repo.removeDownload(r.e.id) }
                    Dl.WAITING, Dl.RUNNING -> item("Cancel download") { repo.cancelDownload(r.e.id) }
                    else -> item("Download") { repo.download(r.e.id) }
                }
                item(if (r.e.saved) "Remove from saved" else "Save") { repo.episodes.setSaved(r.e.id, !r.e.saved) }
                if (r.e.link.isNotEmpty() || r.e.mediaUrl.isNotEmpty()) item("Share link") { share(c, r) }
            }
        }
    }
}

fun share(c: android.content.Context, r: Row) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r.e.title + "\n" + r.e.link.ifEmpty { r.e.mediaUrl })
    c.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun meta(r: Row, feed: Boolean, host: Boolean): String {
    val left = r.e.durationMs - r.e.positionMs
    return listOfNotNull(
        r.feedTitle.takeIf { feed }, r.e.author.takeIf { host && it.isNotEmpty() }, day(r.e.pubDate), "Video".takeIf { r.e.video }, "Saved".takeIf { r.e.saved },
        when { r.e.durationMs <= 0 -> null; r.e.positionMs > 0 -> length(left) + " left"; else -> length(r.e.durationMs) },
    ).joinToString(" · ")
}

fun status(r: Row): Pair<String, Boolean>? = when (r.e.dlState) {
    Dl.WAITING -> (if (App.it.prefs.mobileDownloads.value) "Waiting to download" else "Waiting for Wi-Fi or a free slot") to false
    Dl.RUNNING -> (if (r.e.dlTotal > 0) "Downloading ${r.e.dlBytes * 100 / r.e.dlTotal}% of ${size(r.e.dlTotal)}" else "Downloading ${size(r.e.dlBytes)}") to false
    Dl.FAILED -> "Download failed. Tap to retry" to true
    Dl.CANCELED -> "Download canceled. Tap to restart" to true
    else -> null
}

/** One button that always shows the obvious next step for an episode. */
@Composable
fun RowButton(r: Row, playing: Boolean) {
    val scope = App.it.scope
    val repo = App.it.repo
    val id = r.e.id
    when {
        r.e.dlState == Dl.DONE || playing -> IconButton({ App.it.link.toggle(id) }) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play")
        }
        r.e.dlState == Dl.WAITING || r.e.dlState == Dl.RUNNING -> IconButton({ scope.launch { repo.cancelDownload(id) } }) {
            Box(contentAlignment = Alignment.Center) {
                if (r.e.dlState == Dl.RUNNING && r.e.dlTotal > 0) CircularProgressIndicator({ r.e.dlBytes.toFloat() / r.e.dlTotal }, Modifier.size(34.dp), strokeWidth = 3.dp)
                else if (r.e.dlState == Dl.RUNNING) CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp)
                else CircularProgressIndicator({ 0f }, Modifier.size(34.dp), strokeWidth = 3.dp)
                Icon(Icons.Default.Close, "Cancel download", Modifier.size(18.dp))
            }
        }
        r.e.dlState == Dl.FAILED || r.e.dlState == Dl.CANCELED -> IconButton({ scope.launch { repo.download(id) } }) {
            Icon(Icons.Default.Refresh, "Restart download", tint = MaterialTheme.colorScheme.error)
        }
        else -> IconButton({ scope.launch { repo.download(id) } }) { Icon(Icons.Default.Download, "Download") }
    }
}

/** Grouping and sorting in one menu. It stays open so both can be set. */
@Composable
fun ArrangeButton(group: Prefs.P<Int>?, sort: Prefs.P<Int>, sorts: List<Int>) {
    val g = group?.flow?.collectAsState()?.value ?: Group.NONE
    val s by sort.flow.collectAsState()
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Default.FilterList, "Group and sort", tint = if (g != Group.NONE || s != sorts.first()) MaterialTheme.colorScheme.primary else LocalContentColor.current) }
        DropdownMenu(open, { open = false }) {
            @Composable fun head(t: String) = Text(t, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            @Composable fun choice(t: String, on: Boolean, set: () -> Unit) = DropdownMenuItem({ Text(t) }, set, leadingIcon = { RadioButton(on, null) })
            if (group != null) {
                head("Group")
                Group.NAMES.forEachIndexed { i, n -> choice(n, i == g) { group.value = i } }
                HorizontalDivider()
            }
            head("Sort by date")
            sorts.forEach { i -> choice(Sort.NAMES[i], i == s) { sort.value = i } }
        }
    }
}

@Composable
fun GroupHead(title: String, count: Int) = Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun inboxSwipes(r: Row): Pair<Swipe, Swipe> {
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val repo = App.it.repo
    fun undo(msg: String, back: suspend () -> Unit) = scope.launch {
        if (snack.showSnackbar(msg, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) back()
    }
    return Swipe(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to queue") {
        App.it.scope.launch { repo.enqueue(r.e.id) }
        undo("Added to queue") { repo.dequeue(r.e.id); repo.episodes.setInbox(r.e.id, true) }
    } to Swipe(Icons.Default.Check, "Remove from inbox") {
        App.it.scope.launch { repo.episodes.setInbox(r.e.id, false) }
        undo("Removed from inbox") { repo.episodes.setInbox(r.e.id, true) }
    }
}
