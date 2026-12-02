package app.crome1394.themisto.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.crome1394.themisto.widget.WidgetConfigActivity
import app.crome1394.themisto.widget.PlayerWidget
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
import app.crome1394.themisto.App
import app.crome1394.themisto.data.Collapse
import app.crome1394.themisto.data.TabSwipe
import app.crome1394.themisto.BuildConfig
import app.crome1394.themisto.work.Work
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(nav: Nav) {
    val p = App.it.prefs
    val snack = LocalSnack.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        if (uri != null) scope.launch { runCatching { App.it.repo.exportOpml(uri) }.onSuccess { snack.showSnackbar("Exported") }.onFailure { snack.showSnackbar("Export failed: ${it.message}") } }
    }
    Column {
        Bar({ Text("Settings") }, navigationIcon = { BackButton(nav) })
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section("Appearance") {
                Toggle("Show counts", p.counts, "New episodes on the Inbox tab and podcast icons, and beside headings")
                ListItem({ Text("Themes") }, Modifier.clickable { nav.go("themes") }, supportingContent = { Text("Colors, light and dark") }, colors = clear)
            }
            Section("Podcasts grid") {
                Choice("Columns", p.columns, listOf(2, 3, 4, 5).map { it to "$it" })
                Choice("Order", p.gridByName, listOf(true to "By name", false to "My order"))
                Toggle("Show names under icons", p.showTitles)
            }
            Section("Updates") {
                Choice("Check for new episodes", p.refreshHours, listOf(0 to "Only by hand", 1 to "Every hour", 2 to "Every 2 hours", 4 to "Every 4 hours", 8 to "Every 8 hours", 12 to "Twice a day", 24 to "Once a day")) { Work.scheduleRefresh(App.it, it, replace = true) }
                Toggle("Only check on Wi-Fi", p.refreshWifi) { Work.scheduleRefresh(App.it, p.refreshHours.value, replace = true) }
                Toggle("Notify about new episodes", p.notifyNew)
            }
            Section("Downloads") {
                Toggle("Download over mobile data", p.mobileDownloads, "Otherwise downloads wait for Wi-Fi") { App.it.scope.launch { Work.requeue(App.it) } }
                Toggle("Add finished downloads to the queue", p.queueDownloads)
                Toggle("Delete downloads when played", p.deletePlayed)
            }
            Section("Playback") {
                Toggle("Continue with the next in queue", p.playNext)
                Choice("Collapse button on the player", p.collapse, listOf(Collapse.RIGHT to "Bottom right", Collapse.LEFT to "Bottom left", Collapse.VIDEO to "On the video", Collapse.OFF to "Off"))
                Choice("Skip back", p.skipBack, listOf(5, 10, 15, 30).map { it to "$it seconds" })
                Choice("Skip forward", p.skipForward, listOf(10, 15, 30, 45, 60).map { it to "$it seconds" })
            }
            Section("Widget") {
                ListItem({ Text("Add widget to home screen") }, Modifier.clickable {
                    val m = AppWidgetManager.getInstance(App.it)
                    if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(ComponentName(App.it, PlayerWidget::class.java), null, null)
                    else scope.launch { snack.showSnackbar("This home screen adds widgets from its own menu") }
                }, colors = clear)
                val ids = remember { mutableStateOf(intArrayOf()) }
                LifecycleResumeEffect(Unit) { ids.value = PlayerWidget.ids(App.it); onPauseOrDispose {} }
                ids.value.forEachIndexed { i, w ->
                    ListItem({ Text(if (ids.value.size == 1) "Customize widget" else "Customize widget ${i + 1}") }, Modifier.clickable {
                        context.startActivity(Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, w))
                    }, supportingContent = { Text("Transparency, colors, text size and buttons") }, colors = clear)
                }
            }
            Section("Swipe between tabs") {
                Choice("Where", p.tabSwipe, listOf(TabSwipe.BAR to "On the tab bar", TabSwipe.ANYWHERE to "Anywhere", TabSwipe.OFF to "Off"))
                val t by p.tabSwipe.flow.collectAsState()
                if (t == TabSwipe.ANYWHERE) Text("Swipes on episodes are off, so the two don't compete.", Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp), style = MaterialTheme.typography.bodySmall)
            }
            SwipeSettings()
            Section("Backup") {
                ListItem({ Text("Export OPML file") }, Modifier.clickable { export.launch("themisto-podcasts.opml") }, supportingContent = { Text("Your list of podcasts, readable by other apps") }, colors = clear)
            }
            Section("About") {
                ListItem({ Text("About Themisto") }, Modifier.clickable { nav.go("about") }, supportingContent = { Text("Version ${BuildConfig.VERSION_NAME}, privacy and licenses") }, colors = clear)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun Head(t: String) = Text(t, Modifier.padding(16.dp, 20.dp, 16.dp, 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)

@Composable
fun Section(t: String, content: @Composable ColumnScope.() -> Unit) {
    Head(t)
    Card(Modifier.fillMaxWidth().padding(horizontal = 8.dp), shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), content = content)
}

private val clear @Composable get() = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)

@Composable
private fun Toggle(t: String, p: app.crome1394.themisto.data.Prefs.P<Boolean>, hint: String? = null, then: () -> Unit = {}) {
    val on by p.flow.collectAsState()
    val set = { v: Boolean -> p.value = v; then() }
    ListItem({ Text(t) }, Modifier.clickable { set(!on) }, supportingContent = hint?.let { { Text(it) } }, trailingContent = { Switch(on, set) }, colors = clear)
}

@Composable
private fun <T> Choice(t: String, p: app.crome1394.themisto.data.Prefs.P<T>, options: List<Pair<T, String>>, then: (T) -> Unit = {}) {
    val v by p.flow.collectAsState()
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem({ Text(t) }, Modifier.clickable { open = true }, trailingContent = { Text(options.firstOrNull { it.first == v }?.second ?: "$v", style = MaterialTheme.typography.bodyMedium) }, colors = clear)
        Box(Modifier.align(androidx.compose.ui.Alignment.CenterEnd)) {
            DropdownMenu(open, { open = false }) { options.forEach { (o, l) -> DropdownMenuItem({ Text(l) }, { open = false; p.value = o; then(o) }) } }
        }
    }
}
