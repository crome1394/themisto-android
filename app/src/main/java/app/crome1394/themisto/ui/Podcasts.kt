package app.crome1394.themisto.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crome1394.themisto.App
import app.crome1394.themisto.data.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PodcastsScreen(nav: Nav) {
    val byName by App.it.prefs.gridByName.flow.collectAsState()
    val feeds by remember(byName) { App.it.repo.feeds.tiles(byName) }.collectAsStateWithLifecycle(null)
    val list = remember { mutableStateListOf<FeedTile>() }
    var held by remember { mutableStateOf<Long?>(null) }
    var off by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(feeds, held) { if (held == null) feeds?.let { list.clear(); list.addAll(it) } }
    val state = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val cols by App.it.prefs.columns.flow.collectAsState()
    val titles by App.it.prefs.showTitles.flow.collectAsState()
    val counts by App.it.prefs.counts.flow.collectAsState()
    var icon by remember { mutableStateOf<Feed?>(null) }
    Column {
        TabHeader(nav, "Podcasts", null) {}
        Refreshable {
            val l = feeds
            if (l != null && l.isEmpty()) Empty(Icons.Default.Podcasts, "No podcasts yet", "Search, paste a feed address, or import an OPML file from another app.") { Button({ nav.go("add") }) { Text("Add podcast") } }
            else LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize(), state, contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.f.id }) { t ->
                    val id = t.f.id
                    val mine = held == id
                    var menu by remember { mutableStateOf(false) }
                    ElevatedCard(Modifier.zIndex(if (mine) 1f else 0f).graphicsLayer { if (mine) { translationX = off.x; translationY = off.y; scaleX = 1.05f; scaleY = 1.05f } }.let { if (mine) it else it.animateItem() }) {
                        Box(Modifier.semantics { contentDescription = t.f.title }.clickable(onClickLabel = "Open") { nav.go("feed/$id") }.pointerInput(id) {
                            var moved = 0f
                            detectDragGesturesAfterLongPress(
                                onDragStart = { held = id; off = Offset.Zero; moved = 0f; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragEnd = {
                                    if (moved < 12.dp.toPx()) { held = null; off = Offset.Zero; menu = true }
                                    else {
                                        val order = list.map { it.f.id }
                                        scope.launch { App.it.repo.feeds.reorder(order); App.it.prefs.gridByName.value = false; delay(80); held = null; off = Offset.Zero }
                                    }
                                },
                                onDragCancel = { held = null; off = Offset.Zero },
                            ) { ch, d ->
                                ch.consume(); off += d; moved = maxOf(moved, off.getDistance())
                                val vis = state.layoutInfo.visibleItemsInfo
                                val me = vis.firstOrNull { it.key == id } ?: return@detectDragGesturesAfterLongPress
                                val x = me.offset.x + off.x + me.size.width / 2; val y = me.offset.y + off.y + me.size.height / 2
                                val over = vis.firstOrNull { it.key != id && x > it.offset.x && x < it.offset.x + it.size.width && y > it.offset.y && y < it.offset.y + it.size.height } ?: return@detectDragGesturesAfterLongPress
                                val from = list.indexOfFirst { it.f.id == id }; val to = list.indexOfFirst { it.f.id == over.key }
                                if (from >= 0 && to >= 0) {
                                    list.add(to, list.removeAt(from))
                                    off += Offset((me.offset.x - over.offset.x).toFloat(), (me.offset.y - over.offset.y).toFloat())
                                    moved = Float.MAX_VALUE
                                }
                            }
                        }) {
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Change icon") }, { menu = false; icon = t.f })
                                DropdownMenuItem({ Text("Podcast settings") }, { menu = false; nav.go("feedset/$id") })
                                DropdownMenuItem({ Text("Auto-download") }, { menu = false; nav.go("auto/$id") })
                                DropdownMenuItem({ Text("Update now") }, { menu = false; App.it.scope.launch { App.it.repo.refresh(t.f) } })
                            }
                            FeedArt(t.f.id, t.f.artVersion, Modifier.fillMaxWidth().aspectRatio(1f), 0)
                            if (t.fresh > 0 && counts) Badge(Modifier.align(Alignment.TopEnd).padding(6.dp), containerColor = MaterialTheme.colorScheme.primary) { Text("${t.fresh}") }
                            if (t.f.error.isNotEmpty()) Icon(Icons.Default.Warning, "Last update failed", Modifier.align(Alignment.BottomEnd).padding(6.dp).size(20.dp), tint = MaterialTheme.colorScheme.error)
                        }
                        if (titles) Text(t.f.title, Modifier.fillMaxWidth().padding(6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
    icon?.let { f -> IconDialog(f) { icon = null } }
}

private val SYMBOLS = with(Icons.Default) { listOf(Podcasts, Mic, Headphones, Radio, MusicNote, LiveTv, Movie, Newspaper, Public, Gavel, Business, TrendingUpIcon, Science, Computer, RocketLaunch, Psychology, School, MenuBook_, History, Lightbulb, SportsSoccer, SportsEsports, Restaurant, DirectionsCar, Flight, Anchor, Forest, Pets, Favorite, Church) }
private val TrendingUpIcon get() = Icons.AutoMirrored.Filled.TrendingUp
private val MenuBook_ get() = Icons.AutoMirrored.Filled.MenuBook

@Composable
fun IconDialog(f: Feed, close: () -> Unit) {
    val scope = App.it.scope
    val snack = LocalSnack.current
    var color by remember { mutableIntStateOf(Art.COLORS[0]) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { scope.launch { if (!App.it.repo.setArt(f.id, uri)) snack.showSnackbar("That picture couldn't be read") }; close() }
    }
    AlertDialog(close, title = { Text("Icon for ${f.title}", maxLines = 2, overflow = TextOverflow.Ellipsis) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            FilledTonalButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Image, null); Spacer(Modifier.width(8.dp)); Text("Choose a picture")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Art.COLORS.forEachIndexed { i, c ->
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(c)).semantics { contentDescription = "Color ${i + 1}" }.clickable { color = c }, Alignment.Center) { if (c == color) Icon(Icons.Default.Check, "Selected", tint = Color.White) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SYMBOLS.forEach { s ->
                    Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.small).background(Color(color)).clickable { scope.launch { App.it.repo.setArt(f.id, Art.symbol(s, color), ArtKind.CUSTOM) }; close() }, Alignment.Center) {
                        Icon(s, s.name.substringAfterLast('.'), tint = Color.White)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text("Close") } }, dismissButton = {
        if (f.artKind == ArtKind.CUSTOM) TextButton({ scope.launch { App.it.repo.resetArt(f.id) }; close() }) { Text("Use feed icon") }
    })
}

@Composable
fun AddScreen(nav: Nav) {
    var q by remember { mutableStateOf(nav.prefill.also { nav.prefill = "" }) }
    var busy by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Found>?>(null) }
    var error by remember { mutableStateOf("") }
    var noArt by remember { mutableStateOf<Feed?>(null) }
    val scope = rememberCoroutineScope()
    val feeds by remember { App.it.repo.feeds.tiles(true) }.collectAsStateWithLifecycle(emptyList())
    val isUrl = q.contains("://") || (q.contains('.') && !q.trim().contains(' '))

    fun run(f: suspend () -> Unit) { if (busy) return; scope.launch { busy = true; error = ""; try { f() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "Something went wrong" }; busy = false } }
    fun add(url: String) = run {
        val f = App.it.repo.subscribe(url)
        if (f.artKind == ArtKind.LETTER) noArt = f
        else { nav.back(); nav.go("feed/${f.id}") }
    }
    fun submit() { if (q.isNotBlank()) { if (isUrl) add(q) else run { found = App.it.repo.search(q.trim()) } } }
    val opml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run { val (ok, bad) = App.it.repo.importOpml(uri); error = if (bad > 0) "Added $ok. $bad couldn't be loaded." else ""; if (bad == 0) nav.back() }
    }
    var needAccess by remember { mutableStateOf(false) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val dir = uri?.let { Folders.path(it) }
        if (uri != null && dir == null) error = "That folder isn't on the phone's storage or a memory card"
        if (dir != null) run { val f = App.it.repo.addFolder(dir); nav.back(); nav.go("feed/${f.id}") }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    Column {
        Bar({ Text("Add podcast") }, navigationIcon = { BackButton(nav) })
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("Search, or paste a feed address") }, singleLine = true,
            trailingIcon = { IconButton({ submit() }) { Icon(if (isUrl) Icons.Default.Add else Icons.Default.Search, if (isUrl) "Add" else "Search") } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { submit() })
        Box(Modifier.fillMaxWidth().height(4.dp).padding(horizontal = 16.dp)) { if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.fillMaxSize()) {
            if (found == null) item {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ opml.launch(arrayOf("*/*")) }) { Icon(Icons.Default.FileOpen, null); Spacer(Modifier.width(8.dp)); Text("Import OPML file") }
                    OutlinedButton({ if (Storage.shared()) folder.launch(null) else needAccess = true }) { Icon(Icons.Default.Folder, null); Spacer(Modifier.width(8.dp)); Text("Add a folder") }
                    Text("A folder of your own music, lectures or episodes shows up as a podcast. Subfolders can be collapsed to skip them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Moving from AntennaPod? Export an OPML file there (Settings, Import/Export) and open it here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Search uses Apple's podcast directory.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (found!!.isEmpty()) item { Text("Nothing found", Modifier.padding(16.dp)) }
            items(found.orEmpty()) { r ->
                val have = feeds.any { it.f.url == r.url }
                ListItem({ Text(r.title, maxLines = 2) }, Modifier.clickable(!have && !busy) { add(r.url) }, supportingContent = { Text(r.author, maxLines = 1) },
                    leadingContent = { AsyncImage(r.image, null, Modifier.size(52.dp).clip(MaterialTheme.shapes.small)) },
                    trailingContent = { Icon(if (have) Icons.Default.Check else Icons.Default.Add, if (have) "Subscribed" else "Subscribe") })
            }
        }
    }
    noArt?.let { f -> IconDialog(f) { noArt = null; nav.back(); nav.go("feed/${f.id}") } }
    if (needAccess) AlertDialog({ needAccess = false }, title = { Text("Allow All files access") },
        text = { Text(if (android.os.Build.VERSION.SDK_INT < 30) "Folders need Android 11 or later." else "Themisto needs All files access to play files from your folders. It reads only the folders you add, and its own downloads folder. Turn it on, come back, and tap Add a folder again.") },
        confirmButton = { if (android.os.Build.VERSION.SDK_INT >= 30) TextButton({ needAccess = false; context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))) }) { Text("Open settings") } },
        dismissButton = { TextButton({ needAccess = false }) { Text("Cancel") } })
}

@Composable
fun FeedScreen(nav: Nav, id: Long) {
    val feed by remember(id) { App.it.repo.feeds.watch(id) }.collectAsStateWithLifecycle(null)
    val rows by remember(id) { App.it.repo.episodes.forFeed(id) }.collectAsStateWithLifecycle(emptyList())
    val hosts = remember(rows) { rows.asSequence().map { it.e.author }.filter { it.isNotEmpty() }.distinct().take(2).count() > 1 }
    var hide by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var icon by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val sel = rememberSelection()
    var askPlayed by remember { mutableStateOf(false) }
    val sort by App.it.prefs.feedSort.flow.collectAsState()
    val mode by App.it.prefs.feedGroup.flow.collectAsState()
    val shown = remember(rows, hide, sort, mode) { Group.sections(Group.order(rows.filter { !hide || !it.e.played }, mode, sort, { false }), mode, { false }) }
    val f = feed ?: return
    // A folder lists its files in folder order, under a heading per subfolder.
    val parts = remember(rows, hide, f.folder) {
        if (!f.folder) emptyList() else Folders.order(rows.filter { !hide || !it.e.played }).groupBy { Folders.section(it.e.guid) }.toList()
    }
    LaunchedEffect(f.id) { if (f.folder) App.it.repo.refresh(f) }
    val listed = if (f.folder) parts.flatMap { it.second } else shown.flatMap { it.rows }
    Column {
        if (sel.ids.isNotEmpty()) SelectionBar(sel, listed) else Bar({ Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = { BackButton(nav) }, actions = {
            if (f.folder) IconButton({ App.it.scope.launch { App.it.repo.feeds.loop(f.id, !f.loop) } }) {
                Icon(if (f.loop) Icons.Default.RepeatOn else Icons.Default.Repeat, if (f.loop) "Repeat is on" else "Repeat is off", tint = if (f.loop) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            }
            else ArrangeButton(App.it.prefs.feedGroup, App.it.prefs.feedSort, listOf(Sort.NEWEST, Sort.NEWEST_DAY_AZ, Sort.OLDEST), listOf(Group.NONE, Group.DATE, Group.DAY))
            IconButton({ nav.go("feedset/$id") }) { Icon(Icons.Default.Tune, if (f.folder) "Folder settings" else "Podcast settings") }
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(if (f.folder) "Look for new files" else "Update now") }, { menu = false; App.it.scope.launch { App.it.repo.refresh(f) } })
                DropdownMenuItem({ Text(if (hide) "Show played" else "Hide played") }, { menu = false; hide = !hide })
                DropdownMenuItem({ Text("Mark all played") }, { menu = false; askPlayed = true })
                DropdownMenuItem({ Text(if (f.folder) "Remove folder" else "Unsubscribe") }, { menu = false; ask = true })
            }
        })
        PullToRefreshBox(busy, { busy = true; App.it.scope.launch { try { App.it.repo.refresh(f) } finally { busy = false } } }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) { Row(Modifier.padding(12.dp)) {
                    FeedArt(f.id, f.artVersion, Modifier.size(96.dp).clickable(onClickLabel = "Change icon") { icon = true }, 14)
                    Column(Modifier.padding(start = 16.dp)) {
                        if (f.folder) {
                            Text("${rows.size} files" + (if (parts.size > 1) " in ${parts.size} folders" else ""), style = MaterialTheme.typography.titleSmall)
                            Text(Folders.dir(f).path.removePrefix(android.os.Environment.getExternalStorageDirectory().path + "/"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (f.loop) "Plays through and starts over" else "Plays through to the end", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            if (f.author.isNotEmpty()) Text(f.author, style = MaterialTheme.typography.titleSmall)
                            Text(AutoRule.plain(f.description).trim().replace(Regex("\\s+"), " "), maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } }
                if (!f.folder) AssistChip({ nav.go("auto/$id") }, { Text(autoText(f)) }, Modifier.padding(horizontal = 16.dp), leadingIcon = { Icon(Icons.Default.DownloadForOffline, null, Modifier.size(18.dp)) })
                if (f.error.isNotEmpty()) Text("Last update failed: ${f.error}", Modifier.padding(16.dp, 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (f.folder) {
                val hidden = Folders.collapsed(f)
                val subs = parts.map { it.first }.filter { it.isNotEmpty() }
                if (subs.size > 1) item("dirs") {
                    val allShut = subs.all { it in hidden }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Alignment.CenterEnd) {
                        TextButton({ App.it.scope.launch { App.it.repo.collapseAll(f, subs, none = allShut) } }) {
                            Icon(if (allShut) Icons.Default.UnfoldMore else Icons.Default.UnfoldLess, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(if (allShut) "Expand all" else "Collapse all")
                        }
                    }
                }
                for ((part, l) in parts) {
                    val closed = part in hidden
                    if (parts.size > 1 || part.isNotEmpty()) item("dir:$part") { FolderHead(part.ifEmpty { f.title }, l.size, closed) { App.it.scope.launch { App.it.repo.toggleCollapsed(f, part) } } }
                    if (!closed) items(l, key = { it.e.id }) { r -> Swipeable(swipeFor(App.it.prefs.listRight, r), swipeFor(App.it.prefs.listLeft, r)) { EpisodeRow(r, nav, showFeed = false, showHost = r.e.author.isNotEmpty(), sel = sel) } }
                }
                if (rows.isEmpty() && f.error.isEmpty()) item { Text("No music or video files here yet. Files you add to the folder appear when you open it.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
            }
            else for (g in shown) {
                if (g.name.isNotEmpty()) item("head:${g.key}") { GroupHead(g, mode) { _, _ -> } }
                items(g.rows, key = { it.e.id }) { r -> Swipeable(swipeFor(App.it.prefs.listRight, r), swipeFor(App.it.prefs.listLeft, r)) { EpisodeRow(r, nav, showFeed = false, showHost = hosts, sel = sel) } }
            }
        }
        }
    }
    if (askPlayed) AlertDialog({ askPlayed = false }, title = { Text("Mark all as played?") }, text = { Text("They also leave the inbox and queue.") },
        confirmButton = { TextButton({ askPlayed = false; App.it.scope.launch { App.it.repo.markAllPlayed(id) } }) { Text("Mark played") } },
        dismissButton = { TextButton({ askPlayed = false }) { Text("Cancel") } })
    if (icon) IconDialog(f) { icon = false }
    if (ask) AlertDialog({ ask = false }, title = { Text(if (f.folder) "Remove folder?" else "Unsubscribe?") },
        text = { Text(if (f.folder) "This removes ${f.title} and where you were in each file from Themisto. The files themselves stay in the folder." else "This removes ${f.title}, its history and its downloads from this phone.") },
        confirmButton = { TextButton({ ask = false; nav.back(); App.it.scope.launch { App.it.repo.unsubscribe(id) } }) { Text(if (f.folder) "Remove" else "Unsubscribe") } },
        dismissButton = { TextButton({ ask = false }) { Text("Cancel") } })
}

/** A subfolder's heading; tapping it collapses the subfolder, which playing through then skips. */
@Composable
private fun FolderHead(name: String, count: Int, closed: Boolean, toggle: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (closed) "Expand" else "Collapse", onClick = toggle).heightIn(min = 44.dp).padding(start = 12.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (closed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Default.KeyboardArrowDown, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Text(name, Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (closed) "$count · skipped" else "$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

fun autoText(f: Feed) = when (f.autoMode) {
    Auto.ALL -> "Auto-download: every episode"
    Auto.MATCHING -> "Auto-download: " + (AutoRule.split(f.autoInclude).joinToString(", ").ifEmpty { "all except " + AutoRule.split(f.autoExclude).joinToString(", ") }).take(40)
    else -> "Auto-download: off"
}

@Composable
fun AutoScreen(nav: Nav, id: Long) {
    var f by remember { mutableStateOf<Feed?>(null) }
    var samples by remember { mutableStateOf<List<Sample>>(emptyList()) }
    LaunchedEffect(id) { f = App.it.repo.feeds.get(id); samples = App.it.repo.episodes.samples(id) }
    val feed = f ?: return
    fun set(n: Feed) { f = n; App.it.scope.launch { App.it.repo.feeds.auto(id, n.autoMode, n.autoInclude, n.autoExclude, n.autoWhere) } }
    val hosts = remember(samples) { samples.flatMap { it.author.split(',') }.map { it.trim() }.filter { it.length in 2..40 }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(12) }
    val rule = remember(feed) { AutoRule.of(feed) }
    val hits = remember(rule, samples) { samples.map { it to rule.wants(it.title, it.author, it.html) } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Bar({ Text("Auto-download") }, navigationIcon = { BackButton(nav) })
            listOf(Auto.OFF to "Off", Auto.ALL to "Every new episode", Auto.MATCHING to "Only matching episodes").forEach { (m, t) ->
                Row(Modifier.fillMaxWidth().clickable { set(feed.copy(autoMode = m)) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(feed.autoMode == m, { set(feed.copy(autoMode = m)) }); Text(t) }
            }
            if (feed.autoMode == Auto.MATCHING) Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(feed.autoInclude, { set(feed.copy(autoInclude = it)) }, Modifier.fillMaxWidth(), label = { Text("Download if it mentions") }, supportingText = { Text("Names or phrases, separated by commas. Any one is enough.") })
                OutlinedTextField(feed.autoExclude, { set(feed.copy(autoExclude = it)) }, Modifier.fillMaxWidth(), label = { Text("But never if it mentions") })
                if (hosts.size > 1) {
                    Text("Credited in this feed", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val have = AutoRule.split(feed.autoInclude)
                        hosts.forEach { h ->
                            val on = have.any { it.equals(h, true) }
                            FilterChip(on, { set(feed.copy(autoInclude = (if (on) have.filterNot { it.equals(h, true) } else have + h).joinToString(", "))) }, { Text(h) })
                        }
                    }
                }
                Text("Look in", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(AutoRule.TITLE to "Title", AutoRule.HOST to "Host", AutoRule.NOTES to "Show notes").forEach { (b, t) ->
                        FilterChip(feed.autoWhere and b != 0, { set(feed.copy(autoWhere = feed.autoWhere xor b)) }, { Text(t) })
                    }
                }
            }
            if (feed.autoMode != Auto.OFF) {
                HorizontalDivider()
                Text(if (feed.autoMode == Auto.ALL) "Applies to episodes published from now on." else "Would have picked ${hits.count { it.second }} of the last ${hits.size} episodes. Applies to episodes published from now on.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (feed.autoMode == Auto.MATCHING) items(hits) { (s, on) ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (on) Icons.Default.CheckCircle else Icons.Default.RemoveCircleOutline, if (on) "Matches" else "Skipped", tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.author.isNotEmpty()) Text(s.author, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
