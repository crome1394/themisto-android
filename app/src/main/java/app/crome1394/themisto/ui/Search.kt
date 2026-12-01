package app.crome1394.themisto.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crome1394.themisto.App
import app.crome1394.themisto.data.Row
import kotlinx.coroutines.delay

@Composable
fun SearchButton(nav: Nav) = IconButton({ nav.go("search") }) { Icon(Icons.Default.Search, "Search") }

/** Searches podcasts and episodes already on the phone, with a way on to the directory. */
@Composable
fun SearchScreen(nav: Nav) {
    var q by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Row>?>(null) }
    val feeds by remember { App.it.repo.feeds.tiles(true) }.collectAsStateWithLifecycle(emptyList())
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (q.isEmpty()) focus.requestFocus() }
    LaunchedEffect(q) {
        val t = q.trim()
        if (t.length < 2) { hits = null; return@LaunchedEffect }
        delay(200)
        App.it.repo.episodes.find("%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%").collect { hits = it }
    }
    Column {
        TopAppBar({
            TextField(q, { q = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text("Podcasts and episodes") }, singleLine = true,
                trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, "Clear") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        }, navigationIcon = { BackButton(nav) })
        val t = q.trim()
        LazyColumn(Modifier.fillMaxSize()) {
            if (t.length >= 2) {
                items(feeds.filter { it.f.title.contains(t, true) || it.f.author.contains(t, true) }, key = { "f${it.f.id}" }) { x ->
                    ListItem({ Text(x.f.title) }, Modifier.clickable { nav.go("feed/${x.f.id}") }, supportingContent = { Text("Podcast") }, leadingContent = { FeedArt(x.f.id, x.f.artVersion, Modifier.size(48.dp)) })
                }
                item("more") {
                    OutlinedButton({ nav.prefill = t; nav.go("add") }, Modifier.fillMaxWidth().padding(12.dp, 8.dp)) { Icon(Icons.Default.Public, null); Spacer(Modifier.width(8.dp)); Text("Find new podcasts for \u201c$t\u201d", maxLines = 1) }
                }
                if (hits?.isEmpty() == true) item("none") { Text("No episodes match.", Modifier.padding(16.dp)) }
                items(hits.orEmpty(), key = { it.e.id }) { r -> Swipeable(swipeFor(App.it.prefs.listRight, r), swipeFor(App.it.prefs.listLeft, r)) { EpisodeRow(r, nav) } }
            }
        }
    }
}
