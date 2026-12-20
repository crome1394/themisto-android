package app.crome1394.themisto.ui

import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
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

/** Where the app is: one of the tabs, with screens stacked on top of it. */
class Nav {
    var tab by mutableIntStateOf(0)
    val stack = mutableStateListOf<String>()
    var prefill by mutableStateOf("")
    fun go(r: String) { if (stack.lastOrNull() != r) stack.add(r) }
    fun back() { stack.removeLastOrNull() }
    companion object { val TABS = listOf("podcasts", "inbox", "queue", "downloads") }
}

val CardShape = RoundedCornerShape(20.dp)

@Composable
fun Bar(title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}) =
    TopAppBar(title, navigationIcon = navigationIcon, actions = actions, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent))

/** The top of a tab: a search pill, then the tab's name with its own buttons. */
@Composable
fun TabHeader(nav: Nav, title: String, sub: String?, actions: @Composable RowScope.() -> Unit) = Column(Modifier.statusBarsPadding()) {
    Surface({ nav.go("search") }, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(Modifier.padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Search podcasts", Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton({ nav.go("remote") }) { Icon(Icons.Default.Tv, "TV remote") }
            IconButton({ nav.go("settings") }) { Icon(Icons.Default.Settings, "Settings") }
        }
    }
    Row(Modifier.padding(start = 20.dp, end = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(sub.orEmpty(), Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Episodes picked by tapping their icons. */
class Selection {
    val ids = mutableStateListOf<Long>()
    fun toggle(id: Long) { if (!ids.remove(id)) ids.add(id) }
}

@Composable
fun rememberSelection(): Selection {
    val s = remember { Selection() }
    androidx.activity.compose.BackHandler(s.ids.isNotEmpty()) { s.ids.clear() }
    return s
}

@Composable
fun SelectionBar(s: Selection, rows: List<Row>) {
    val repo = App.it.repo
    // Only what's still listed, in the order shown.
    val ids = rows.map { it.e.id }.filter { it in s.ids }
    fun each(f: suspend (Long) -> Unit) { s.ids.clear(); App.it.scope.launch { ids.forEach { f(it) } } }
    Bar({ Text("${ids.size} selected") }, { IconButton({ s.ids.clear() }) { Icon(Icons.Default.Close, "Clear selection") } }) {
        IconButton({ if (ids.size == rows.size) s.ids.clear() else { s.ids.clear(); s.ids.addAll(rows.map { it.e.id }) } }) { Icon(Icons.Default.SelectAll, "Select all") }
        IconButton({ each { repo.enqueue(it) } }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to queue") }
        IconButton({ each { repo.download(it) } }) { Icon(Icons.Default.Download, "Download") }
        IconButton({ each { repo.markPlayed(it, true) } }) { Icon(Icons.Default.DoneAll, "Mark played") }
        IconButton({ each { repo.episodes.setInbox(it, false) } }) { Icon(Icons.Default.Check, "Remove from inbox") }
    }
}

/**
 * The queue's batch actions. Remove offers Undo; deleting downloads asks first, and the
 * episodes stay in their podcasts to download again.
 */
@Composable
fun QueueSelectionBar(s: Selection, rows: List<Row>) {
    val repo = App.it.repo
    val ids = rows.map { it.e.id }.filter { it in s.ids }
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    var askDelete by remember { mutableStateOf(false) }
    fun each(f: suspend (Long) -> Unit) { s.ids.clear(); App.it.scope.launch { ids.forEach { f(it) } } }
    Bar({ Text("${ids.size} selected") }, { IconButton({ s.ids.clear() }) { Icon(Icons.Default.Close, "Clear selection") } }) {
        IconButton({ if (ids.size == rows.size) s.ids.clear() else { s.ids.clear(); s.ids.addAll(rows.map { it.e.id }) } }) { Icon(Icons.Default.SelectAll, "Select all") }
        IconButton({
            val order = rows.map { it.e.id }
            val gone = ids.toSet()
            s.ids.clear()
            App.it.scope.launch { repo.queue.edit { now -> now.filter { it !in gone } } }
            scope.launch {
                val text = if (gone.size == 1) "Removed from queue" else "${gone.size} removed from queue"
                if (snack.showSnackbar(text, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) repo.queue.replace(order)
            }
        }) { Icon(Icons.Default.RemoveCircleOutline, "Remove from queue") }
        IconButton({ askDelete = true }) { Icon(Icons.Default.DeleteOutline, "Delete downloads") }
        IconButton({ each { repo.markPlayed(it, true) } }) { Icon(Icons.Default.DoneAll, "Mark played") }
        IconButton({ each { repo.download(it) } }) { Icon(Icons.Default.Download, "Download") }
    }
    if (askDelete) {
        val n = ids.size
        AlertDialog({ askDelete = false },
            title = { Text(if (n == 1) "Delete this download?" else "Delete $n downloads?") },
            text = { Text("The files are deleted and the episodes leave the queue. They stay in their podcasts to download again.") },
            confirmButton = { TextButton({ askDelete = false; each { repo.dequeue(it); repo.removeDownload(it) } }) { Text("Delete") } },
            dismissButton = { TextButton({ askDelete = false }) { Text("Cancel") } })
    }
}

/** Closes the screen it is inside with a slide; outside a [SwipeDown] it does nothing. */
val LocalDismiss = staticCompositionLocalOf<() -> Unit> { {} }

val LocalSnack = staticCompositionLocalOf { SnackbarHostState() }

@Composable
fun FeedArt(id: Long, version: Long, modifier: Modifier, corner: Int = 10) {
    val c = LocalContext.current
    val req = remember(id, version) {
        ImageRequest.Builder(c).data(Art.file(c, id)).memoryCacheKey("art-$id-$version").diskCachePolicy(CachePolicy.DISABLED).build()
    }
    AsyncImage(req, null, modifier.clip(RoundedCornerShape(corner.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
}

/** An episode's picture: a file's own cover when it has one, else its feed's icon. */
@Composable
fun EpisodeArt(r: Row, modifier: Modifier, corner: Int = 10) {
    if (!Art.has(r.e)) return FeedArt(r.e.feedId, r.artVersion, modifier, corner)
    val c = LocalContext.current
    val req = remember(r.e.art) { ImageRequest.Builder(c).data(Art.track(c, r.e.art)).memoryCacheKey("cover-${r.e.art}").diskCachePolicy(CachePolicy.DISABLED).build() }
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
    val tabs by App.it.prefs.tabSwipe.flow.collectAsState()
    if (tabs == app.crome1394.themisto.data.TabSwipe.ANYWHERE) { Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { content() }; return }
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
    Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp).onSizeChanged { w = it.width.coerceAtLeast(1) }.draggable(drag, Orientation.Horizontal, onDragStopped = {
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
                Modifier.matchParentSize().clip(CardShape).background(if (armed) cs.primaryContainer else cs.surfaceVariant).padding(horizontal = 20.dp),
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
    var leaving by remember { mutableStateOf(false) }
    // Buttons slide it away the same way a swipe does, so it never just vanishes.
    val dismiss: () -> Unit = { if (!leaving) { leaving = true; scope.launch { y.animateTo(h.toFloat(), tween(220)); close() } } }
    val drag = rememberDraggableState { d -> scope.launch { y.snapTo((y.value + d).coerceIn(0f, h.toFloat())) } }
    Box(Modifier.fillMaxSize().onSizeChanged { h = it.height.coerceAtLeast(1) }.draggable(drag, Orientation.Vertical, onDragStopped = { v ->
        if (y.value > h * 0.25f || (v > 2500f && y.value > h * 0.06f)) { y.animateTo(h.toFloat()); close() } else y.animateTo(0f)
    })) { Box(Modifier.offset { IntOffset(0, y.value.roundToInt()) }) { CompositionLocalProvider(LocalDismiss provides dismiss) { content() } } }
}

@Composable
fun EpisodeRow(r: Row, nav: Nav, showFeed: Boolean = true, showHost: Boolean = false, sel: Selection? = null, drag: ((openMenu: () -> Unit) -> Modifier)? = null) {
    val scope = App.it.scope
    val repo = App.it.repo
    var menu by remember { mutableStateOf(false) }
    val now by Now.state.collectAsState()
    val picked = sel != null && r.e.id in sel.ids
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), shape = CardShape, colors = CardDefaults.cardColors(
        containerColor = if (picked) cs.secondaryContainer else if (r.e.played) cs.surfaceContainerLow else cs.surface, contentColor = cs.onSurface)) {
        Box {
            val click = { if (sel != null && sel.ids.isNotEmpty()) sel.toggle(r.e.id) else nav.go("episode/${r.e.id}") }
            Row(
                Modifier.fillMaxWidth()
                    // Inside the clickable, so a finished drag uses up the release before it counts as a tap.
                    // Where episodes can be selected, holding one selects it; elsewhere it opens the menu.
                    .let { m -> if (drag == null) m.combinedClickable(onLongClick = { if (sel != null) sel.toggle(r.e.id) else menu = true }, onLongClickLabel = if (sel != null) "Select" else "More", onClick = click)
                        else m.clickable(onClick = click).then(drag { menu = true }) }
                    .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(if (sel != null) Modifier.clip(CircleShape).clickable(onClickLabel = "Select") { sel.toggle(r.e.id) } else Modifier) {
                    if (picked) Box(Modifier.size(48.dp).background(cs.primary, CircleShape), Alignment.Center) { Icon(Icons.Default.Check, "Selected", tint = cs.onPrimary) }
                    else EpisodeArt(r, Modifier.size(48.dp), 24)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp).alpha(if (r.e.played) 0.6f else 1f)) {
                    val lead = if (showFeed) r.feedTitle else r.e.author.takeIf { showHost && it.isNotEmpty() }
                    val weight = if (r.e.inbox) FontWeight.SemiBold else FontWeight.Normal
                    Row(verticalAlignment = Alignment.Top) {
                        Text(lead ?: r.e.title, Modifier.weight(1f), maxLines = if (lead == null) 2 else 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = weight)
                        Row(Modifier.padding(start = 8.dp, top = 3.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            // A file's date says when it was copied, not anything about it.
                            if (!r.e.local) Text(day(r.e.pubDate), style = MaterialTheme.typography.labelMedium, color = if (r.e.inbox) cs.primary else cs.onSurfaceVariant)
                            if (r.e.inbox) Box(Modifier.size(8.dp).background(cs.primary, CircleShape))
                        }
                    }
                    if (lead != null) Text(r.e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, color = if (r.e.inbox) cs.onSurface else cs.onSurfaceVariant)
                    meta(r).takeIf { it.isNotEmpty() }?.let { Text(it, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
                    status(r)?.let { (t, bad) -> Text(t, style = MaterialTheme.typography.labelMedium, color = if (bad) cs.error else cs.primary) }
                    if (r.e.positionMs > 0 && r.e.durationMs > 0)
                        LinearProgressIndicator({ (r.e.positionMs.toFloat() / r.e.durationMs).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp), drawStopIndicator = {})
                }
                RowButton(r, now.id == r.e.id && now.playing)
            }
            DropdownMenu(menu, { menu = false }) {
                val c = LocalContext.current
                @Composable fun item(t: String, f: suspend () -> Unit) = DropdownMenuItem({ Text(t) }, { menu = false; scope.launch { f() } })
                if (!r.e.ready) item("Stream") { App.it.link.play(r.e.id) }
                if (!r.queued) item("Add to queue") { repo.enqueue(r.e.id) }
                val plain by produceState(false) { value = repo.queueIsPlain() }
                if (plain) item("Play next") { repo.enqueue(r.e.id, next = true) }
                if (r.queued) item("Remove from queue") { repo.dequeue(r.e.id) }
                if (r.e.inbox) item(if (r.pinInbox) "Unpin podcast in inbox" else "Pin podcast in inbox") { repo.feeds.pinInbox(r.e.feedId, !r.pinInbox) }
                if (r.queued) item(if (r.pinQueue) "Unpin podcast in queue" else "Pin podcast in queue") { repo.feeds.pinQueue(r.e.feedId, !r.pinQueue) }
                if (r.e.inbox) item("Remove from inbox") { repo.episodes.setInbox(r.e.id, false) } else item("Put in inbox") { repo.episodes.setInbox(r.e.id, true) }
                item(if (r.e.played) "Mark unplayed" else "Mark played") { repo.markPlayed(r.e.id, !r.e.played) }
                if (!r.e.local) when (r.e.dlState) {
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

private fun meta(r: Row) = listOfNotNull(
    "Video".takeIf { r.e.video },
    when { r.e.durationMs <= 0 -> null; r.e.positionMs > 0 -> length(r.e.durationMs - r.e.positionMs) + " left"; else -> length(r.e.durationMs) },
    "Saved".takeIf { r.e.saved },
).joinToString(" · ")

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
        r.e.ready || playing -> IconButton({ App.it.link.toggle(id) }) {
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
fun ArrangeButton(group: Prefs.P<Int>?, sort: Prefs.P<Int>, sorts: List<Int>, groups: List<Int> = listOf(Group.NONE, Group.FEED, Group.DATE, Group.DAY)) {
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
                groups.forEach { i -> choice(Group.NAMES[i], i == g) { group.value = i } }
                HorizontalDivider()
            }
            head(if (sorts.any { it == Sort.TITLE_AZ || it == Sort.TITLE_ZA || it == Sort.NEWEST_DAY_AZ }) "Sort" else "Sort by date")
            sorts.forEach { i -> choice(Sort.NAMES[i], i == s) { sort.value = i } }
        }
    }
}

/** A section's heading. Over a podcast's episodes, the pin keeps that podcast at the top. */
@Composable
fun GroupHead(s: Group.Section, mode: Int, pin: (Long, Boolean) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 20.dp, end = 12.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    if (s.pinned && mode != Group.FEED) Icon(Icons.Default.PushPin, null, Modifier.padding(end = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.primary)
    Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (App.it.prefs.counts.flow.collectAsState().value) Text("${s.rows.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (mode == Group.FEED) IconButton({ pin(s.rows.first().e.feedId, !s.pinned) }, Modifier.size(40.dp)) {
        Icon(if (s.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, (if (s.pinned) "Unpin " else "Pin ") + s.name, Modifier.size(18.dp),
            tint = if (s.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
