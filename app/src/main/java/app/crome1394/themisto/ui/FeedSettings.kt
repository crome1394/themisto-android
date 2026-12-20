package app.crome1394.themisto.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crome1394.themisto.App
import app.crome1394.themisto.data.Dest
import app.crome1394.themisto.data.Feed
import app.crome1394.themisto.data.FeedSettings
import app.crome1394.themisto.data.Folders
import app.crome1394.themisto.play.PlaybackService
import app.crome1394.themisto.widget.PlayerWidget
import kotlinx.coroutines.launch

private fun settings(f: Feed) = FeedSettings(f.id, f.customTitle, f.user, f.pass, f.updates, f.notify, f.dest, f.keep, f.keepDays, f.speed, f.introSec, f.outroSec)

@Composable
fun FeedSettingsScreen(nav: Nav, id: Long) {
    val feed by remember(id) { App.it.repo.feeds.watch(id) }.collectAsStateWithLifecycle(null)
    val f = feed ?: return
    val s = settings(f)
    val scope = App.it.scope
    val snack = LocalSnack.current
    var edit by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(false) }
    fun set(n: FeedSettings) { scope.launch { App.it.repo.saveSettings(n) } }
    fun tryIt(block: suspend () -> Unit) { scope.launch { try { block() } catch (e: Exception) { snack.showSnackbar(e.message ?: "That didn't work") } } }

    Column {
        Bar({ Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = { BackButton(nav) })
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section(if (f.folder) "Folder" else "Feed") {
                Item("Name", f.title) { edit = "name" }
                Item(if (f.folder) "Folder" else "Feed address", if (f.folder) Folders.dir(f).path else f.url, trailing = {
                    val c = androidx.compose.ui.platform.LocalContext.current
                    IconButton({
                        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Feed address", if (f.folder) Folders.dir(f).path else f.url))
                        // Android 13 and later show their own confirmation.
                        if (Build.VERSION.SDK_INT < 33) scope.launch { snack.showSnackbar("Copied") }
                    }) { Icon(Icons.Default.ContentCopy, if (f.folder) "Copy folder path" else "Copy feed address") }
                }) { if (!f.folder) edit = "url" }
                if (!f.folder) Item("Login", if (f.user.isEmpty()) "None" else f.user) { edit = "login" }
                Item("Icon", "Change") { icon = true }
            }
            Section(if (f.folder) "New files" else "New episodes") {
                Flip(if (f.folder) "Look for new files" else "Check for new episodes", f.updates) { set(s.copy(updates = it)) }
                Flip("Notify", f.notify) { set(s.copy(notify = it)) }
                Pick("Put them in", f.dest, listOf(Dest.INBOX to "Inbox", Dest.QUEUE to "Queue", Dest.NOWHERE to "Neither")) { set(s.copy(dest = it)) }
            }
            Section("Keep at the top") {
                Flip("Pin in the inbox", f.pinInbox) { scope.launch { App.it.repo.feeds.pinInbox(id, it) } }
                Flip("Pin in the queue", f.pinQueue) { scope.launch { App.it.repo.feeds.pinQueue(id, it) } }
                if (f.pinQueue) Text("Pinned episodes play first.", Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp), style = MaterialTheme.typography.bodySmall)
            }
            if (!f.folder) Section("Downloads") {
                Item("Automatic downloads", autoText(f).removePrefix("Auto-download: ").replaceFirstChar { it.uppercase() }) { nav.go("auto/$id") }
                Pick("Keep downloads", f.keepDays, listOf(false to "By number", true to "By age")) { set(s.copy(keepDays = it, keep = 0)) }
                if (f.keepDays) Pick("Published in the last", f.keep, listOf(0 to "Keep all", 1 to "1 day", 2 to "2 days", 3 to "3 days", 7 to "7 days", 14 to "14 days", 30 to "30 days", 60 to "60 days")) { set(s.copy(keep = it)); scope.launch { App.it.repo.trim(id); App.it.repo.fillWindow(id) } }
                else Pick("Newest", f.keep, listOf(0 to "Keep all", 1 to "1", 2 to "2", 3 to "3", 5 to "5", 10 to "10", 20 to "20")) { set(s.copy(keep = it)); scope.launch { App.it.repo.trim(id) } }
                if (f.keep > 0) Text(
                    if (f.keepDays) "With automatic downloads on, every episode in this window downloads. Older ones lose their download and leave the queue, " +
                        "but stay in the podcast to download again. Saved and started episodes stay."
                    else "Older downloads are deleted and leave the queue. Saved and started episodes stay.",
                    Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp), style = MaterialTheme.typography.bodySmall)
            }
            Section("Playback") {
                Pick("Speed", f.speed, listOf(0f to "Same as others") + PlaybackService.SPEEDS.map { it to PlayerWidget.speedText(it) }) { set(s.copy(speed = it)) }
                Pick("Skip at the start", f.introSec, SECONDS) { set(s.copy(introSec = it)) }
                Pick("Skip at the end", f.outroSec, SECONDS) { set(s.copy(outroSec = it)) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    when (edit) {
        "name" -> TextDialog("Name", f.customTitle.ifEmpty { f.title }, "Leave empty to use the feed's own name", { edit = "" }) { v ->
            if (v == f.title) return@TextDialog
            set(s.copy(customTitle = v))
            if (v.isEmpty()) tryIt { App.it.repo.saveSettings(s.copy(customTitle = "")); App.it.repo.resetTitle(id) }
        }
        "url" -> TextDialog("Feed address", f.url, "Episodes you already have are kept", { edit = "" }) { v -> tryIt { App.it.repo.moveFeed(id, v) } }
        "login" -> LoginDialog(f, { edit = "" }) { u, p -> tryIt { App.it.repo.saveSettings(s.copy(user = u, pass = p)); App.it.repo.feeds.get(id)?.let { App.it.repo.refresh(it) } } }
    }
    if (icon) IconDialog(f) { icon = false }
}

private val SECONDS = listOf(0 to "Nothing") + listOf(10, 15, 20, 30, 45, 60, 90, 120, 180).map { it to clock(it * 1000L) }

@Composable
private fun none() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun Item(t: String, v: String, trailing: (@Composable () -> Unit)? = null, click: () -> Unit) = ListItem({ Text(t) }, Modifier.clickable(onClick = click), supportingContent = { Text(v, maxLines = 2, overflow = TextOverflow.Ellipsis) }, trailingContent = trailing, colors = none())

@Composable
private fun Flip(t: String, v: Boolean, set: (Boolean) -> Unit) = ListItem({ Text(t) }, Modifier.clickable { set(!v) }, trailingContent = { Switch(v, set) }, colors = none())

@Composable
private fun <T> Pick(t: String, v: T, options: List<Pair<T, String>>, set: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem({ Text(t) }, Modifier.clickable { open = true }, trailingContent = { Text(options.firstOrNull { it.first == v }?.second ?: "$v", style = MaterialTheme.typography.bodyMedium) }, colors = none())
        Box(Modifier.align(Alignment.CenterEnd)) { DropdownMenu(open, { open = false }) { options.forEach { (o, l) -> DropdownMenuItem({ Text(l) }, { open = false; set(o) }) } } }
    }
}

@Composable
private fun TextDialog(title: String, start: String, hint: String, close: () -> Unit, save: (String) -> Unit) {
    var v by remember { mutableStateOf(start) }
    AlertDialog(close, title = { Text(title) }, text = { OutlinedTextField(v, { v = it }, supportingText = { Text(hint) }) },
        confirmButton = { TextButton({ close(); save(v.trim()) }) { Text("Save") } }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
private fun LoginDialog(f: Feed, close: () -> Unit, save: (String, String) -> Unit) {
    var u by remember { mutableStateOf(f.user) }
    var p by remember { mutableStateOf(f.pass) }
    var show by remember { mutableStateOf(false) }
    AlertDialog(close, title = { Text("Login") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("For private feeds. Sent only to this feed's own server.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(u, { u = it }, label = { Text("User name") }, singleLine = true)
            OutlinedTextField(p, { p = it }, label = { Text("Password") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Show password") } })
        }
    }, confirmButton = { TextButton({ close(); save(u.trim(), p) }) { Text("Save") } }, dismissButton = { TextButton(close) { Text("Cancel") } })
}
