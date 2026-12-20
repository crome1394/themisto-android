package app.crome1394.themisto.ui

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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

/**
 * The phone as a remote for Themisto on a television: pick a television, see what it plays, work it
 * with this player's controls, and start episodes from its own queue and inbox. Connected only while open.
 */
@Composable
fun RemoteScreen(nav: Nav) {
    val r = App.it.remote
    LifecycleStartEffect(Unit) { r.start(); onStopOrDispose { r.stop() } }
    val found by r.found.collectAsState()
    val tv by r.tv.collectAsState()
    val link by r.link.collectAsState()
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Bar({ Text("TV remote") }, { IconButton(nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) {
            if (link == TvLink.Connected) IconButton({ r.refreshLists() }) { Icon(Icons.Default.Refresh, "Refresh lists") }
            val t = tv
            if (t != null && r.paired(t)) Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Forget ${t.name}") }, { menu = false; r.forget(t) })
                }
            }
        }
        // Every television found, paired ones marked; the chosen one is selected.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            found.forEach { t ->
                FilterChip(tv?.id == t.id, { if (tv?.id == t.id) r.disconnect() else r.connect(t) }, { Text(t.name) },
                    leadingIcon = { Icon(if (r.paired(t)) Icons.Default.Tv else Icons.Default.AddLink, null, Modifier.size(18.dp)) })
            }
        }
        val t = tv
        when {
            t == null && found.isEmpty() -> Empty(Icons.Default.Tv, "Looking for televisions", "Themisto for TV must be installed, and the television on and on this network.")
            t == null -> Empty(Icons.Default.Tv, "Pick a television", "The first time, the television shows a code to type here.")
            link is TvLink.Code -> CodeEntry(t, (link as TvLink.Code).wrong) { r.code(it) }
            link is TvLink.Lost -> Empty(Icons.Default.WifiOff, "Not connected", (link as TvLink.Lost).why) { Button({ r.connect(t) }) { Text("Try again") } }
            link != TvLink.Connected -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            else -> Connected(t)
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

@Composable
private fun Connected(t: Tv) {
    val r = App.it.remote
    val now by r.now.collectAsState()
    val queue by r.queue.collectAsState()
    val inbox by r.inbox.collectAsState()
    val art by r.art.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        val n = now
        if (n == null) Text("Nothing playing on ${t.name}. Pick an episode below.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else NowPlaying(n, art[n.art])
        SecondaryTabRow(tab) {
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
private fun NowPlaying(n: TvNow, picture: androidx.compose.ui.graphics.ImageBitmap?) {
    val r = App.it.remote
    // The television reports each second; a seek shows at once rather than on the next report.
    var pos by remember(n.id) { mutableLongStateOf(n.pos) }
    LaunchedEffect(n.pos) { pos = n.pos }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(picture, 64)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(n.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(n.feed, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
        SeekBar(pos, n.dur) { pos = it; r.send("seek", "pos" to it) }
        TransportKeys(n.playing, n.prev, n.back, n.fwd, 56, LocalContentColor.current, n.folder,
            prev = { r.send("prev") }, rewind = { pos = (pos - n.back * 1000L).coerceAtLeast(0); r.send("back") }, toggle = { r.send("toggle") },
            forward = { pos = (pos + n.fwd * 1000L).coerceAtMost(n.dur); r.send("forward") }, next = { r.send("next") })
        Spacer(Modifier.height(8.dp))
        SpeedChips(n.speed) { r.send("speed", "speed" to it.toDouble()) }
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
private fun Art(picture: androidx.compose.ui.graphics.ImageBitmap?, size: Int) {
    val m = Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
    if (picture != null) Image(picture, null, m, contentScale = ContentScale.Crop) else Box(m)
}
