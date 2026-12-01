package app.crome1394.themisto.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.crome1394.themisto.BuildConfig
import app.crome1394.themisto.R
import kotlinx.coroutines.launch

private const val SOURCE = "https://github.com/crome1394/themisto-android"

private val LIBRARIES = listOf(
    "AndroidX Media3" to "Playback and Android Auto", "Jetpack Compose and AndroidX" to "Screens and Android support", "AndroidX Room" to "Database",
    "AndroidX WorkManager" to "Refresh and downloads", "OkHttp and Okio" to "Network", "Coil" to "Images", "Kotlin and coroutines" to "Language",
    "Guava" to "Used by Media3", "Material icons" to "Icons",
)

@Composable
fun AboutScreen(nav: Nav) {
    val c = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    fun open(url: String) { try { c.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } catch (_: android.content.ActivityNotFoundException) { scope.launch { snack.showSnackbar("No app can open links") } } }
    val version = "Themisto ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    Column {
        Bar({ Text("About") }, { BackButton(nav) })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.ic_launcher_fg), null, Modifier.size(96.dp).clip(CircleShape).background(colorResource(R.color.icon_bg)), contentScale = ContentScale.Crop)
                Text("Themisto", style = MaterialTheme.typography.headlineSmall)
                Text("A small, quiet podcast player", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Named for the sea nymph, and the small moon of Jupiter.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Section("App") {
                Line(Icons.Default.Info, "Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") {
                    // What a bug report needs.
                    c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Version", "$version, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}"))
                    if (Build.VERSION.SDK_INT < 33) scope.launch { snack.showSnackbar("Copied") }
                }
                Line(Icons.Default.Person, "Made by", "crome1394") { open("https://github.com/crome1394") }
                Line(Icons.Default.Code, "Source code", SOURCE.removePrefix("https://")) { open(SOURCE) }
                Line(Icons.Default.BugReport, "Report a problem", "Tap the version first to copy it") { open("$SOURCE/issues") }
                Line(Icons.Default.Balance, "License", "MIT") { nav.go("license/mit") }
            }
            Section("Privacy") {
                Text("No account, ads, analytics or tracking. Themisto contacts only your podcasts' own servers, and Apple's podcast directory when you search for new podcasts. Feed logins stay on this phone and go only to that feed's server.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
            Section("Built with") {
                LIBRARIES.forEach { (n, d) -> ListItem({ Text(n) }, Modifier.clickable { nav.go("license/apache") }, supportingContent = { Text("$d. Apache License 2.0") }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)) }
            }
        }
    }
}

@Composable
private fun Line(icon: ImageVector, t: String, v: String, click: () -> Unit) =
    ListItem({ Text(t) }, Modifier.clickable(onClick = click), leadingContent = { Icon(icon, null) }, supportingContent = { Text(v) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent))

@Composable
fun LicenseScreen(nav: Nav, which: String) {
    val c = LocalContext.current
    val text = remember(which) { c.resources.openRawResource(if (which == "mit") R.raw.license_mit else R.raw.license_apache).bufferedReader().use { it.readText() } }
    Column {
        Bar({ Text(if (which == "mit") "MIT License" else "Apache License 2.0") }, { BackButton(nav) })
        Text(text, Modifier.verticalScroll(rememberScrollState()).padding(16.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace.takeIf { which == "apache" })
    }
}
