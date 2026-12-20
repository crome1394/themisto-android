package app.crome1394.themisto.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import app.crome1394.themisto.data.Collapse
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.crome1394.themisto.App
import app.crome1394.themisto.remote.Tv
import app.crome1394.themisto.remote.TvLink
import app.crome1394.themisto.remote.TvNow
import app.crome1394.themisto.remote.TvRow
import app.crome1394.themisto.remote.TvSync
import androidx.compose.foundation.verticalScroll

/**
 * The phone as a remote for Themisto on a television: its queue and inbox on top, the televisions and
 * a player that works like this phone's own at the bottom. Connected only while the tab is open.
 */
@Composable
fun RemoteScreen(nav: Nav) {
    val r = App.it.remote
    LifecycleStartEffect(Unit) { r.start(); onStopOrDispose { r.stop() } }
    val found by r.found.collectAsState()
    val tv by r.tv.collectAsState()
    val link by r.link.collectAsState()
    val now by r.now.collectAsState()
    val art by r.art.collectAsState()
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TabHeader(nav, "Remote", tv?.name) {
            if (link == TvLink.Connected) IconButton({ r.refreshLists() }) { Icon(Icons.Default.Refresh, "Refresh lists") }
            val t = tv
            if (t != null && r.paired(t)) Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Send my podcasts to ${t.name}") }, { menu = false; r.planSync() })
                    DropdownMenuItem({ Text("Forget ${t.name}") }, { menu = false; r.forget(t) })
                }
            }
        }
        Box(Modifier.weight(1f)) {
            val t = tv
            when {
                t == null && found.isEmpty() -> Empty(Icons.Default.Tv, "Looking for televisions", "Themisto for TV must be installed, and the television on and on this network.")
                t == null -> Empty(Icons.Default.Tv, "Pick a television", "Below. The first time, the television shows a code to type here.")
                link is TvLink.Code -> CodeEntry(t, (link as TvLink.Code).wrong) { r.code(it) }
                link is TvLink.Lost -> Empty(Icons.Default.WifiOff, "Not connected", (link as TvLink.Lost).why) { Button({ r.connect(t) }) { Text("Try again") } }
                link != TvLink.Connected -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                else -> TvLists(t, now)
            }
        }
        // Every television found, paired ones marked; the chosen one is selected.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 6.dp), Arrangement.spacedBy(8.dp)) {
            found.forEach { t ->
                FilterChip(tv?.id == t.id, { if (tv?.id == t.id) r.disconnect() else r.connect(t) }, { Text(t.name) },
                    leadingIcon = { Icon(if (r.paired(t)) Icons.Default.Tv else Icons.Default.AddLink, null, Modifier.size(18.dp)) })
            }
        }
        val n = now
        if (link == TvLink.Connected && n != null) TvMiniPlayer(n, art[n.art])
    }
}

/** Like the phone's mini player: tap or swipe up for the controls, swipe down or the small arrow to hide them. */
@Composable
private fun TvMiniPlayer(n: TvNow, picture: androidx.compose.ui.graphics.ImageBitmap?) {
    val r = App.it.remote
    var open by rememberSaveable { mutableStateOf(false) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val need = with(LocalDensity.current) { 28.dp.toPx() }
    val drag = rememberDraggableState { d -> dragged += d; if (dragged < -need) open = true else if (dragged > need) open = false }
    // The television reports each second; a seek or skip shows at once rather than on the next report.
    var pos by remember(n.id) { mutableLongStateOf(n.pos) }
    LaunchedEffect(n.pos) { pos = n.pos }
    Card(Modifier.padding(horizontal = 8.dp, vertical = 6.dp).draggable(drag, Orientation.Vertical, onDragStarted = { dragged = 0f })
        .semantics { customActions = listOf(CustomAccessibilityAction(if (open) "Hide controls" else "Show controls") { open = !open; true }) },
        shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface)) {
        Column {
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).size(32.dp, 4.dp).background(LocalContentColor.current.copy(alpha = 0.35f), CircleShape))
            }
            Row(Modifier.clickable(onClickLabel = if (open) "Hide controls" else "Show controls") { open = !open }.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Art(picture, 44, 22)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(n.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(n.feed, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                val spot by App.it.prefs.collapse.flow.collectAsState()
                if (open && spot != Collapse.OFF) TinyCollapse("Hide controls", LocalContentColor.current, LocalContentColor.current.copy(alpha = 0.12f)) { open = false }
                IconButton({ r.send("toggle") }) { Icon(if (n.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (n.playing) "Pause" else "Play") }
            }
            AnimatedVisibility(open) { TvControls(n) }
            if (n.dur > 0 && !open) LinearProgressIndicator({ (pos.toFloat() / n.dur).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(2.dp), drawStopIndicator = {})
        }
    }
}

@Composable
private fun CodeEntry(t: Tv, wrong: Boolean, send: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(wrong) { if (wrong) code = ""; focus.requestFocus() }
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(Icons.Default.Tv, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text("Pair with ${t.name}", style = MaterialTheme.typography.titleMedium)
        Text(if (wrong) "That code didn't match. Try the one on the television again." else "Type the code the television shows.",
            Modifier.padding(top = 4.dp, bottom = 16.dp), textAlign = TextAlign.Center,
            color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(code, { v -> code = v.filter(Char::isDigit).take(4); if (code.length == 4) send(code) },
            Modifier.width(160.dp).focusRequester(focus), singleLine = true, textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
    }
}

/** A television's ruler, buttons and speeds, as the phone's mini player has them. */
@Composable
fun TvControls(n: TvNow) {
    val r = App.it.remote
    // The television reports each second; a seek or skip shows at once rather than on the next report.
    var pos by remember(n.id) { mutableLongStateOf(n.pos) }
    LaunchedEffect(n.pos) { pos = n.pos }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SeekBar(pos, n.dur) { pos = it; r.send("seek", "pos" to it) }
        TransportKeys(n.playing, n.prev, n.back, n.fwd, 52, LocalContentColor.current, n.folder,
            prev = { r.send("prev") }, rewind = { pos = (pos - n.back * 1000L).coerceAtLeast(0); r.send("back") }, toggle = { r.send("toggle") },
            forward = { pos = (pos + n.fwd * 1000L).coerceAtMost(n.dur); r.send("forward") }, next = { r.send("next") })
        SpeedChips(n.speed) { r.send("speed", "speed" to it.toDouble()) }
    }
}

@Composable
private fun TvLists(t: Tv, n: TvNow?) {
    val r = App.it.remote
    val queue by r.queue.collectAsState()
    val inbox by r.inbox.collectAsState()
    val art by r.art.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        SecondaryTabRow(tab, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Queue" + (queue?.size?.let { " ($it)" } ?: "")) })
            Tab(tab == 1, { tab = 1 }, text = { Text("Inbox" + (inbox?.size?.let { " ($it)" } ?: "")) })
        }
        val rows = if (tab == 0) queue else inbox
        when {
            rows == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            rows.isEmpty() -> Empty(Icons.Default.Inbox, if (tab == 0) "Queue is empty" else "Inbox is empty", "On ${t.name}.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.id }) { row -> TvEpisode(row, art[row.art], row.id == n?.id, n?.playing == true) { r.play(row.id) } }
            }
        }
    }
}

@Composable
private fun TvEpisode(row: TvRow, picture: androidx.compose.ui.graphics.ImageBitmap?, current: Boolean, playing: Boolean, play: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Play on the television", onClick = play).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Art(picture, 48)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge,
                color = if (current) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            val left = (row.dur - row.pos).coerceAtLeast(0)
            val parts = listOfNotNull(row.feed, day(row.date), if (row.dur > 0) (if (row.pos > 0) "${length(left)} left" else length(row.dur)) else null, if (row.video) "Video" else null)
            Text(parts.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (row.pos > 0 && row.dur > 0) LinearProgressIndicator({ (row.pos.toFloat() / row.dur).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp), drawStopIndicator = {})
        }
        if (current) Icon(if (playing) Icons.Default.GraphicEq else Icons.Default.Pause, if (playing) "Playing" else "Paused", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun Art(picture: androidx.compose.ui.graphics.ImageBitmap?, size: Int, corner: Int = 10) {
    val m = Modifier.size(size.dp).clip(RoundedCornerShape(corner.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
    if (picture != null) Image(picture, null, m, contentScale = ContentScale.Crop) else Box(m)
}

/** Replacing a television's podcasts with this phone's: offer, what changes, progress, result. Shown over any screen. */
@Composable
fun TvSyncDialog() {
    val r = App.it.remote
    val sync by r.sync.collectAsState()
    val tv by r.tv.collectAsState()
    val name = tv?.name ?: "the television"
    val s = sync
    if (s == TvSync.Idle) return
    val count by produceState(0) { value = App.it.repo.feeds.all(true).count { !it.folder } }
    @Composable fun names(l: List<String>) = l.take(6).joinToString(", ") + if (l.size > 6) " and ${l.size - 6} more" else ""
    when (s) {
        TvSync.Offer -> AlertDialog({ r.endSync() },
            title = { Text("Send your podcasts to $name?") },
            text = { Text("$name will have exactly this phone's $count podcasts. Podcasts there that aren't on this phone are removed, with their episodes and downloads. You'll see what changes first.") },
            confirmButton = { TextButton({ r.planSync() }) { Text("Continue") } },
            dismissButton = { TextButton({ r.endSync() }) { Text("Not now") } })
        TvSync.Checking, TvSync.Working -> AlertDialog({},
            title = { Text(if (s == TvSync.Checking) "Comparing with $name" else "Updating $name") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(if (s == TvSync.Checking) "Checking which podcasts differ…" else "Adding and removing podcasts. Each new one is fetched, so this can take a minute.", Modifier.padding(start = 16.dp))
                }
            },
            confirmButton = {})
        is TvSync.Plan -> if (s.add.isEmpty() && s.remove.isEmpty()) AlertDialog({ r.endSync() },
            title = { Text("Already the same") },
            text = { Text("$name has the same ${s.keep} podcasts as this phone.") },
            confirmButton = { TextButton({ r.endSync() }) { Text("OK") } })
        else AlertDialog({ r.endSync() },
            title = { Text("Replace $name's podcasts?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (s.add.isNotEmpty()) Text("Adds ${s.add.size}: ${names(s.add)}", Modifier.padding(bottom = 8.dp))
                    if (s.remove.isNotEmpty()) Text("Removes ${s.remove.size}, with their episodes and downloads: ${names(s.remove)}", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.error)
                    Text("Keeps ${s.keep}, with their episodes and progress.")
                }
            },
            confirmButton = { TextButton({ r.applySync() }) { Text("Replace", color = if (s.remove.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
            dismissButton = { TextButton({ r.endSync() }) { Text("Cancel") } })
        is TvSync.Done -> AlertDialog({ r.endSync() },
            title = { Text("$name has your podcasts") },
            text = {
                Text(listOfNotNull(
                    "Added ${s.added}, removed ${s.removed}.",
                    if (s.failed.isNotEmpty()) "Couldn't add ${s.failed.size}: ${names(s.failed)}" else null,
                ).joinToString("\n\n"))
            },
            confirmButton = { TextButton({ r.endSync() }) { Text("OK") } })
        is TvSync.Failed -> AlertDialog({ r.endSync() },
            title = { Text("Couldn't send podcasts") },
            text = { Text(s.why) },
            confirmButton = { TextButton({ r.endSync() }) { Text("OK") } })
        TvSync.Idle -> {}
    }
}

/** Settings: pick a paired television to send this phone's podcasts to. */
@Composable
fun SendPodcastsToTv() {
    val r = App.it.remote
    var open by remember { mutableStateOf(false) }
    ListItem({ Text("Send podcasts to a TV") }, Modifier.clickable { open = true; r.start() },
        supportingContent = { Text("Replace a television's podcasts with this phone's") },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
    if (open) {
        val found by r.found.collectAsState()
        val paired = found.filter { r.paired(it) }
        fun close() { open = false; r.stop() }
        AlertDialog({ close() },
            title = { Text("Send podcasts to") },
            text = {
                Column {
                    if (paired.isEmpty()) Text(if (found.isEmpty()) "Looking for televisions…" else "No paired television found. Pair one in the Remote tab first.")
                    paired.forEach { t ->
                        ListItem({ Text(t.name) }, Modifier.clickable { open = false; r.syncTo(t, held = true) }, leadingContent = { Icon(Icons.Default.Tv, null) })
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ close() }) { Text("Cancel") } })
    }
}
