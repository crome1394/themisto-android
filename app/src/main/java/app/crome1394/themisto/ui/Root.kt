package app.crome1394.themisto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crome1394.themisto.App
import app.crome1394.themisto.data.Collapse
import app.crome1394.themisto.data.TabSwipe
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import app.crome1394.themisto.data.Group
import app.crome1394.themisto.data.Row
import app.crome1394.themisto.data.Sort
import app.crome1394.themisto.play.Now
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun Root(nav: Nav) {
    val snack = remember { SnackbarHostState() }
    val err by App.it.link.error.collectAsState()
    LaunchedEffect(err) { err?.let { snack.showSnackbar(it); App.it.link.error.value = null } }
    LaunchedEffect(Unit) { Now.load(App.it) }
    BackHandler(nav.stack.isNotEmpty()) { nav.back() }
    CompositionLocalProvider(LocalSnack provides snack) {
        val player = nav.stack.lastOrNull() == "player"
        // The player lies over the screen it was opened from, which shows as it's swiped away.
        val top = nav.stack.lastOrNull { it != "player" || !player }
        // Phones held sideways have little height; the tabs move to the side.
        val compact = LocalConfiguration.current.screenHeightDp < 480
        Scaffold(
            // Sideways, a three-button bar or camera cutout sits beside the content.
            modifier = (if (player) Modifier.clearAndSetSemantics {} else Modifier)
                .background(MaterialTheme.colorScheme.surfaceContainer).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            snackbarHost = { SnackbarHost(snack) },
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            floatingActionButton = { if (top == null && nav.tab == 0) AddButton(nav) },
            bottomBar = {
                Column {
                    // On the TV remote, the phone's own player would be mistaken for the television's.
                    if (top != null || nav.tab != REMOTE_TAB) MiniPlayer(nav)
                    if (top == null && !compact) Tabs(nav) else Spacer(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding())
                }
            },
        ) { pad ->
            Row(Modifier.padding(pad).consumeWindowInsets(pad).imePadding()) {
                if (compact && top == null) Rail(nav)
                Box(Modifier.weight(1f)) { when {
                    top == null -> TabPages(nav)
                    top == "add" -> AddScreen(nav)
                    top == "about" -> AboutScreen(nav)
                    top.startsWith("license/") -> LicenseScreen(nav, top.substringAfter('/'))
                    top == "themes" -> ThemesScreen(nav)
                    top == "search" -> SearchScreen(nav)
                    top == "settings" -> SettingsScreen(nav)
                    top.startsWith("feed/") -> FeedScreen(nav, top.substringAfter('/').toLong())
                    top.startsWith("feedset/") -> FeedSettingsScreen(nav, top.substringAfter('/').toLong())
                    top.startsWith("auto/") -> AutoScreen(nav, top.substringAfter('/').toLong())
                    top.startsWith("episode/") -> EpisodeScreen(nav, top.substringAfter('/').toLong())
                } }
            }
        }
        if (player) SwipeDown({ nav.back() }) { PlayerScreen(nav) }
        TvSyncDialog()
    }
}

@Composable
private fun Tabs(nav: Nav) {
    val inbox by remember { App.it.repo.episodes.inboxCount() }.collectAsStateWithLifecycle(0)
    val counts by App.it.prefs.counts.flow.collectAsState()
    val mode by App.it.prefs.tabSwipe.flow.collectAsState()
    NavigationBar(if (mode == TabSwipe.OFF) Modifier else Modifier.tabSwipe(nav), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        TAB_ITEMS.forEachIndexed { i, (icon, label) ->
            NavigationBarItem(nav.tab == i, { nav.tab = i }, { BadgedBox({ if (i == 1 && inbox > 0 && counts) Badge { Text("$inbox") } }) { Icon(icon, null) } }, label = { Text(label) })
        }
    }
}

private val TAB_ITEMS = listOf(Icons.Default.GridView to "Podcasts", Icons.Default.Inbox to "Inbox", Icons.AutoMirrored.Filled.QueueMusic to "Queue", Icons.Default.Download to "Downloads", Icons.Default.Tv to "Remote")
private const val REMOTE_TAB = 4

@Composable
private fun Rail(nav: Nav) {
    val inbox by remember { App.it.repo.episodes.inboxCount() }.collectAsStateWithLifecycle(0)
    val counts by App.it.prefs.counts.flow.collectAsState()
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer, windowInsets = WindowInsets.statusBars) {
        Spacer(Modifier.weight(1f))
        TAB_ITEMS.forEachIndexed { i, (icon, label) ->
            NavigationRailItem(nav.tab == i, { nav.tab = i }, { BadgedBox({ if (i == 1 && inbox > 0 && counts) Badge { Text("$inbox") } }) { Icon(icon, null) } }, label = { Text(label) })
        }
        Spacer(Modifier.weight(1f))
    }
}

/** A sideways swipe of 56dp moves one tab, in the swipe's direction. */
@Composable
private fun Modifier.tabSwipe(nav: Nav): Modifier {
    val need = with(LocalDensity.current) { 56.dp.toPx() }
    var moved by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticFeedback.current
    val state = rememberDraggableState { moved += it }
    return draggable(state, Orientation.Horizontal, onDragStarted = { moved = 0f }, onDragStopped = {
        val to = (nav.tab + if (moved < -need) 1 else if (moved > need) -1 else 0).coerceIn(0, TAB_ITEMS.lastIndex)
        if (to != nav.tab) { nav.tab = to; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    })
}

/** The tabs, sliding in from the side they're on. */
@Composable
private fun TabPages(nav: Nav) {
    val mode by App.it.prefs.tabSwipe.flow.collectAsState()
    AnimatedContent(nav.tab, if (mode == TabSwipe.ANYWHERE) Modifier.tabSwipe(nav) else Modifier, transitionSpec = {
        val dir = if (targetState > initialState) 1 else -1
        (slideInHorizontally(tween(220)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(180)) { -it / 5 * dir } + fadeOut(tween(160)))
    }, label = "tabs") { t ->
        when (t) { 0 -> PodcastsScreen(nav); 1 -> InboxScreen(nav); 2 -> QueueScreen(nav); 3 -> DownloadsScreen(nav); else -> RemoteScreen(nav) }
    }
}

@Composable
private fun AddButton(nav: Nav) = ExtendedFloatingActionButton({ nav.go("add") }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
    Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Add podcast")
}

@Composable
private fun MiniPlayer(nav: Nav) {
    val now by Now.state.collectAsStateWithLifecycle()
    if (now.id == 0L) return
    val row by remember(now.id) { App.it.repo.episodes.watch(now.id) }.collectAsStateWithLifecycle(null)
    val r = row ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val need = with(LocalDensity.current) { 28.dp.toPx() }
    val drag = rememberDraggableState { d -> dragged += d; if (dragged < -need) open = true else if (dragged > need) open = false }
    Card(Modifier.padding(horizontal = 8.dp, vertical = 6.dp).draggable(drag, Orientation.Vertical, onDragStarted = { dragged = 0f })
        .semantics { customActions = listOf(CustomAccessibilityAction(if (open) "Hide controls" else "Show controls") { open = !open; true }) },
        shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface)) {
        Column {
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).size(32.dp, 4.dp).background(LocalContentColor.current.copy(alpha = 0.35f), CircleShape))
            }
            Row(Modifier.clickable(onClickLabel = "Open player") { nav.go("player") }.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                EpisodeArt(r, Modifier.size(44.dp), 22)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(r.e.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(r.feedTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                val spot by App.it.prefs.collapse.flow.collectAsState()
                if (open && spot != Collapse.OFF) TinyCollapse("Hide controls", LocalContentColor.current, LocalContentColor.current.copy(alpha = 0.12f)) { open = false }
                IconButton({ App.it.link.toggle(r.e.id) }) { Icon(if (now.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (now.playing) "Pause" else "Play") }
            }
            AnimatedVisibility(open) { MiniControls(now, folder = r.e.local && !r.queued) }
            if (now.dur > 0 && !open) LinearProgressIndicator({ (now.pos.toFloat() / now.dur).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(2.dp), drawStopIndicator = {})
        }
    }
}

@Composable
internal fun MiniControls(now: Now.State, folder: Boolean) {
    val m by App.it.link.controller.collectAsState()
    val clock = rememberClock(m, now)
    var pos by clock.pos
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SeekBar(pos, clock.dur.longValue) { pos = it; m?.seekTo(it) }
        Transport(m, now.playing, now.id, 52, folder = folder)
        SpeedRow(m)
    }
}

@Composable
fun Refreshable(content: @Composable () -> Unit) {
    val busy by App.it.repo.refreshing.collectAsState()
    PullToRefreshBox(busy, { App.it.scope.launch { if (!busy) App.it.repo.refreshAll() } }, Modifier.fillMaxSize()) { content() }
}

@Composable
fun BackButton(nav: Nav) = IconButton({ nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }

@Composable
private fun InboxScreen(nav: Nav) {
    val rows by remember { App.it.repo.inboxRows() }.collectAsStateWithLifecycle(null)
    var ask by remember { mutableStateOf(false) }
    val sel = rememberSelection()
    val mode by App.it.prefs.inboxGroup.flow.collectAsState()
    val groups = remember(rows, mode) { Group.sections(rows.orEmpty(), mode, Row::pinInbox) }
    Column {
        if (sel.ids.isNotEmpty()) SelectionBar(sel, rows.orEmpty()) else TabHeader(nav, "Inbox", rows?.size?.takeIf { it > 0 && App.it.prefs.counts.flow.collectAsState().value }?.let { "$it new" }) {
            ArrangeButton(App.it.prefs.inboxGroup, App.it.prefs.inboxSort, listOf(Sort.NEWEST, Sort.NEWEST_DAY_AZ, Sort.OLDEST, Sort.TITLE_AZ, Sort.TITLE_ZA))
            if (!rows.isNullOrEmpty()) IconButton({ ask = true }) { Icon(Icons.Default.DoneAll, "Clear inbox") }
        }
        Refreshable {
            val l = rows
            if (l != null && l.isEmpty()) Empty(Icons.Default.Inbox, "Inbox is empty", "New episodes land here until you play, queue or download them. Pull down to check your feeds.")
            else LazyColumn(Modifier.fillMaxSize()) {
                for (g in groups) {
                    if (g.name.isNotEmpty()) item("head:${g.key}") { GroupHead(g, mode) { id, on -> App.it.scope.launch { App.it.repo.feeds.pinInbox(id, on) } } }
                    items(g.rows, key = { it.e.id }) { r ->
                    val right = swipeFor(App.it.prefs.inboxRight, r); val left = swipeFor(App.it.prefs.inboxLeft, r)
                    Box(Modifier.animateItem()) { Swipeable(right, left) { EpisodeRow(r, nav, sel = sel) } }
                    }
                }
            }
        }
    }
    if (ask) AlertDialog({ ask = false }, title = { Text("Clear the inbox?") }, text = { Text("The episodes stay in their podcasts.") },
        confirmButton = { TextButton({ ask = false; App.it.scope.launch { App.it.repo.episodes.clearInbox() } }) { Text("Clear") } },
        dismissButton = { TextButton({ ask = false }) { Text("Cancel") } })
}

@Composable
private fun DownloadsScreen(nav: Nav) {
    var saved by rememberSaveable { mutableStateOf(false) }
    val rows by remember(saved) { if (saved) App.it.repo.episodes.saved() else App.it.repo.episodes.downloads() }.collectAsStateWithLifecycle(null)
    Column {
        TabHeader(nav, "Downloads", rows?.takeIf { it.isNotEmpty() }?.let { "${it.size} episodes, ${size(it.sumOf { r -> r.e.dlBytes })}" }) {}
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(!saved, { saved = false }, { Text("Downloaded") })
            FilterChip(saved, { saved = true }, { Text("Saved") })
        }
        val l = rows
        if (l != null && l.isEmpty()) { if (saved) Empty(Icons.Default.BookmarkBorder, "Nothing saved", "Hold an episode and choose Save to keep it. Its download isn't deleted after playing.") else Empty(Icons.Default.Download, "No downloads", "Downloaded episodes play without a connection.") }
        else LazyColumn(Modifier.fillMaxSize()) {
            items(l.orEmpty(), key = { it.e.id }) { r ->
                Box(Modifier.animateItem()) {
                    val toQueue = swipeFor(SwipeAct.QUEUE, r)
                    if (saved) Swipeable(toQueue, Swipe(Icons.Default.BookmarkRemove, "Remove") { App.it.scope.launch { App.it.repo.episodes.setSaved(r.e.id, false) } }) { EpisodeRow(r, nav) }
                    else Swipeable(toQueue, Swipe(Icons.Default.Delete, if (r.e.dlState == app.crome1394.themisto.data.Dl.DONE) "Delete" else "Cancel") {
                        App.it.scope.launch { if (r.e.dlState == app.crome1394.themisto.data.Dl.DONE) App.it.repo.removeDownload(r.e.id) else App.it.repo.cancelDownload(r.e.id) }
                    }) { EpisodeRow(r, nav) }
                }
            }
        }
    }
}

@Composable
private fun QueueScreen(nav: Nav) {
    val rows by remember { App.it.repo.queueRows() }.collectAsStateWithLifecycle(null)
    val list = remember { mutableStateListOf<Row>() }
    var held by remember { mutableStateOf<Long?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(rows, held) { if (held == null) rows?.let { list.clear(); list.addAll(it) } }
    val state = rememberLazyListState()
    val mode by App.it.prefs.queueGroup.flow.collectAsState()
    // The rows already come arranged; while one is held, its place in the list is what counts.
    val groups = Group.sections(list, mode, Row::pinQueue)
    val groupOf = { r: Row -> Group.sections(listOf(r), mode, Row::pinQueue).first().key }
    val haptic = LocalHapticFeedback.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val sel = rememberSelection()
    Column {
        val left = list.sumOf { (it.e.durationMs - it.e.positionMs).coerceAtLeast(0) }
        if (sel.ids.isNotEmpty()) QueueSelectionBar(sel, list) else TabHeader(nav, "Queue", if (list.isNotEmpty()) "${list.size} episodes, ${length(left)} left" else null) { ArrangeButton(App.it.prefs.queueGroup, App.it.prefs.queueSort, listOf(Sort.MANUAL, Sort.NEWEST, Sort.NEWEST_DAY_AZ, Sort.OLDEST, Sort.TITLE_AZ, Sort.TITLE_ZA)) }
        if (rows?.isEmpty() == true) Empty(Icons.AutoMirrored.Filled.QueueMusic, "Queue is empty", "Swipe an inbox episode to the right to add it here. Hold an episode and drag to change the order, or hold and let go to select several.")
        else LazyColumn(Modifier.fillMaxSize(), state) {
            for (g in groups) {
                if (g.name.isNotEmpty()) item("head:${g.key}") { GroupHead(g, mode) { id, on -> App.it.scope.launch { App.it.repo.feeds.pinQueue(id, on) } } }
                items(g.rows, key = { it.e.id }) { r ->
                val id = r.e.id
                val mine = held == id
                Box(Modifier.zIndex(if (mine) 1f else 0f).graphicsLayer { translationY = if (mine) dy else 0f; shadowElevation = if (mine) 12f else 0f }
                    .let { if (mine) it else it.animateItem() }) {
                    Swipeable(swipeFor(SwipeAct.PLAY, r), Swipe(Icons.Default.Close, "Remove") {
                        val order = list.map { it.e.id }
                        App.it.scope.launch { App.it.repo.dequeue(id) }
                        scope.launch { if (snack.showSnackbar("Removed from queue", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) App.it.repo.queue.replace(order) }
                    }) {
                        // Hold and let go selects, as in the inbox; hold and drag reorders.
                        EpisodeRow(r, nav, sel = sel, drag = { _ -> Modifier.pointerInput(id) {
                            var moved = 0f
                            detectDragGesturesAfterLongPress(
                                onDragStart = { held = id; dy = 0f; moved = 0f; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragEnd = {
                                    if (moved < 12.dp.toPx()) { held = null; dy = 0f; sel.toggle(id) }
                                    else {
                                        val order = list.map { it.e.id }
                                        // Write first, then let the list follow the database again.
                                        scope.launch { App.it.repo.queue.edit { now -> order.filter { it in now } + now.filter { it !in order } }; if (App.it.prefs.queueSort.value != Sort.MANUAL) { App.it.prefs.queueSort.value = Sort.MANUAL; scope.launch { snack.showSnackbar("Switched to my order") } }; delay(60); held = null; dy = 0f }
                                    }
                                },
                                onDragCancel = { held = null; dy = 0f },
                            ) { ch, d ->
                                ch.consume(); dy += d.y; moved = maxOf(moved, abs(dy))
                                val vis = state.layoutInfo.visibleItemsInfo
                                val me = vis.firstOrNull { it.key == id } ?: return@detectDragGesturesAfterLongPress
                                // Near an edge the list scrolls under the held card.
                                val edge = 64.dp.toPx()
                                val top = me.offset + dy; val bottom = top + me.size
                                if (top < state.layoutInfo.viewportStartOffset + edge && d.y < 0) scope.launch { dy += state.scrollBy(-edge / 3) }
                                else if (bottom > state.layoutInfo.viewportEndOffset - edge && d.y > 0) scope.launch { dy += state.scrollBy(edge / 3) }
                                val mid = me.offset + dy + me.size / 2
                                val over = vis.firstOrNull { it.key != id && mid > it.offset && mid < it.offset + it.size } ?: return@detectDragGesturesAfterLongPress
                                val from = list.indexOfFirst { it.e.id == id }; val to = list.indexOfFirst { it.e.id == over.key }
                                if (from >= 0 && to >= 0 && groupOf(list[from]) == groupOf(list[to]) && ((to > from) == (over.offset > me.offset))) {
                                    list.add(to, list.removeAt(from))
                                    dy += if (to > from) -over.size.toFloat() else over.size.toFloat()
                                    moved = Float.MAX_VALUE
                                }
                            }
                        }
                        })
                    }
                }
                }
            }
        }
    }
}
