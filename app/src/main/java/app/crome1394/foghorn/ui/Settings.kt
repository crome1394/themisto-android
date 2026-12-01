package app.crome1394.foghorn.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.crome1394.foghorn.App
import app.crome1394.foghorn.BuildConfig
import app.crome1394.foghorn.work.Work
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(nav: Nav) {
    val p = App.it.prefs
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        if (uri != null) scope.launch { runCatching { App.it.repo.exportOpml(uri) }.onSuccess { snack.showSnackbar("Exported") }.onFailure { snack.showSnackbar("Export failed: ${it.message}") } }
    }
    Column {
        TopAppBar({ Text("Settings") }, navigationIcon = { BackButton(nav) })
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Head("Podcasts grid")
            Choice("Columns", p.columns, listOf(2, 3, 4, 5).map { it to "$it" })
            Toggle("Show names under icons", p.showTitles)
            Head("Updates")
            Choice("Check for new episodes", p.refreshHours, listOf(0 to "Only by hand", 1 to "Every hour", 2 to "Every 2 hours", 4 to "Every 4 hours", 8 to "Every 8 hours", 12 to "Twice a day", 24 to "Once a day")) { Work.scheduleRefresh(App.it, it, replace = true) }
            Toggle("Notify about new episodes", p.notifyNew)
            Head("Downloads")
            Toggle("Download over mobile data", p.mobileDownloads, "Otherwise downloads wait for Wi-Fi") { App.it.scope.launch { Work.requeue(App.it) } }
            Toggle("Add finished downloads to the queue", p.queueDownloads)
            Toggle("Delete downloads when played", p.deletePlayed)
            Head("Playback")
            Toggle("Continue with the next in queue", p.playNext)
            Choice("Skip back", p.skipBack, listOf(5, 10, 15, 30).map { it to "$it seconds" })
            Choice("Skip forward", p.skipForward, listOf(10, 15, 30, 45, 60).map { it to "$it seconds" })
            Head("Backup")
            ListItem({ Text("Export OPML file") }, Modifier.clickable { export.launch("foghorn-podcasts.opml") }, supportingContent = { Text("Your list of podcasts, readable by other apps") })
            Text("Foghorn ${BuildConfig.VERSION_NAME}", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun Head(t: String) = Text(t, Modifier.padding(16.dp, 20.dp, 16.dp, 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)

@Composable
private fun Toggle(t: String, p: app.crome1394.foghorn.data.Prefs.P<Boolean>, hint: String? = null, then: () -> Unit = {}) {
    val on by p.flow.collectAsState()
    val set = { v: Boolean -> p.value = v; then() }
    ListItem({ Text(t) }, Modifier.clickable { set(!on) }, supportingContent = hint?.let { { Text(it) } }, trailingContent = { Switch(on, set) })
}

@Composable
private fun <T> Choice(t: String, p: app.crome1394.foghorn.data.Prefs.P<T>, options: List<Pair<T, String>>, then: (T) -> Unit = {}) {
    val v by p.flow.collectAsState()
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem({ Text(t) }, Modifier.clickable { open = true }, trailingContent = { Text(options.firstOrNull { it.first == v }?.second ?: "$v", style = MaterialTheme.typography.bodyMedium) })
        Box(Modifier.align(androidx.compose.ui.Alignment.CenterEnd)) {
            DropdownMenu(open, { open = false }) { options.forEach { (o, l) -> DropdownMenuItem({ Text(l) }, { open = false; p.value = o; then(o) }) } }
        }
    }
}
