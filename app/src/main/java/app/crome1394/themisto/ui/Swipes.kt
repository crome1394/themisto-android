package app.crome1394.themisto.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.crome1394.themisto.App
import app.crome1394.themisto.data.Dl
import app.crome1394.themisto.data.Prefs
import app.crome1394.themisto.data.Row
import kotlinx.coroutines.launch

/** What a swipe can do. The ids are stored in settings. */
enum class SwipeAct(val id: Int, val label: String) {
    NONE(0, "Nothing"), QUEUE(1, "Add to queue"), DOWNLOAD(2, "Download"), CLEAR(3, "Remove from inbox"), PLAYED(4, "Mark played"), SAVE(5, "Save"), PLAY(6, "Play");

    companion object { fun of(id: Int) = entries.firstOrNull { it.id == id } ?: NONE }
}

/** Builds a swipe for an episode, with Undo wherever something would be lost. */
@Composable
fun swipeFor(act: SwipeAct, r: Row): Swipe? {
    val snack = LocalSnack.current
    val repo = App.it.repo
    val scope = App.it.scope
    val id = r.e.id
    fun undo(msg: String, back: suspend () -> Unit, after: suspend () -> Unit = {}) = scope.launch {
        if (snack.showSnackbar(msg, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) back() else after()
    }
    return when (act) {
        SwipeAct.NONE -> null
        SwipeAct.QUEUE -> if (r.queued) Swipe(Icons.Default.PlaylistRemove, "Remove from queue") {
            scope.launch { val order = repo.queue.ids(); repo.dequeue(id); undo("Removed from queue", { repo.queue.replace(order) }) }
        } else Swipe(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to queue") {
            scope.launch { repo.enqueue(id) }
            undo("Added to queue", { repo.dequeue(id); repo.episodes.setInbox(id, r.e.inbox) })
        }
        SwipeAct.DOWNLOAD -> if (r.e.local) null else when (r.e.dlState) {
            Dl.DONE -> null
            Dl.WAITING, Dl.RUNNING -> Swipe(Icons.Default.Close, "Cancel download") { scope.launch { repo.cancelDownload(id) } }
            else -> Swipe(Icons.Default.Download, "Download") { scope.launch { repo.download(id) } }
        }
        SwipeAct.CLEAR -> if (!r.e.inbox) null else Swipe(Icons.Default.Check, "Remove from inbox") {
            scope.launch { repo.episodes.setInbox(id, false) }
            undo("Removed from inbox", { repo.episodes.setInbox(id, true) })
        }
        SwipeAct.PLAYED -> if (r.e.played) Swipe(Icons.Default.Restore, "Mark unplayed") { scope.launch { repo.markPlayed(id, false) } }
        else Swipe(Icons.Default.DoneAll, "Mark played") {
            scope.launch {
                val order = repo.queue.ids()
                repo.setPlayed(id, true)
                // The file goes only once Undo is no longer offered.
                undo("Marked played", { repo.unplay(r.e); repo.queue.replace(order) }, { repo.cleanPlayed(id) })
            }
        }
        SwipeAct.SAVE -> Swipe(if (r.e.saved) Icons.Default.BookmarkRemove else Icons.Default.Bookmark, if (r.e.saved) "Remove from saved" else "Save") { scope.launch { repo.episodes.setSaved(id, !r.e.saved) } }
        SwipeAct.PLAY -> Swipe(Icons.Default.PlayArrow, "Play") { App.it.link.play(id) }
    }
}

@Composable
fun swipeFor(p: Prefs.P<Int>, r: Row): Swipe? { val v by p.flow.collectAsState(); return swipeFor(SwipeAct.of(v), r) }

@Composable
fun SwipeSettings() {
    val p = App.it.prefs
    Section("Swipes in the inbox") { Pick(p.inboxRight, "Right", true); Pick(p.inboxLeft, "Left", true) }
    Section("Swipes on a podcast's page and in search") { Pick(p.listRight, "Right", false); Pick(p.listLeft, "Left", false) }
}

@Composable
private fun Pick(p: Prefs.P<Int>, side: String, inbox: Boolean) {
    val v by p.flow.collectAsState()
    var open by remember { mutableStateOf(false) }
    val icon: ImageVector = if (side == "Right") Icons.Default.SwipeRight else Icons.Default.SwipeLeft
    Box {
        ListItem({ Text(side) }, Modifier.clickable { open = true }, leadingContent = { Icon(icon, null) },
            trailingContent = { Text(SwipeAct.of(v).label, style = MaterialTheme.typography.bodyMedium) }, colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
        Box(Modifier.align(Alignment.CenterEnd)) {
            DropdownMenu(open, { open = false }) { SwipeAct.entries.filter { inbox || it != SwipeAct.CLEAR }.forEach { a -> DropdownMenuItem({ Text(a.label) }, { open = false; p.value = a.id }) } }
        }
    }
}
