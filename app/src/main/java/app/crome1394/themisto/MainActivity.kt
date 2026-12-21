package app.crome1394.themisto

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.crome1394.themisto.ui.ThemistoTheme
import app.crome1394.themisto.ui.Nav
import app.crome1394.themisto.ui.Root
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
import app.crome1394.themisto.play.appShown

class MainActivity : ComponentActivity() {
    private val nav = Nav()
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nav.tab = savedInstanceState?.getInt("tab") ?: App.it.prefs.tab.value
        savedInstanceState?.getStringArrayList("stack")?.let { nav.stack.addAll(it) }
        if (savedInstanceState == null) {
            handle(intent)
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { ThemistoTheme { Root(nav) } }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", nav.tab)
        out.putStringArrayList("stack", ArrayList(nav.stack))
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent) {
        i.getStringExtra("route")?.let { r ->
            nav.stack.clear()
            val t = Nav.TABS.indexOf(r)
            if (t >= 0) nav.tab = t else nav.stack.add(r)
        }
        if (i.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) lifecycleScope.launch {
            runCatching {
                App.it.link.open()
                try { App.it.link.playSearch(i.getStringExtra(SearchManager.QUERY).orEmpty()) } finally { App.it.link.close() }
            }
        }
        val url = when (i.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { Regex("\\S+://\\S+").find(it)?.value }
            else -> null
        }
        if (url != null) { nav.prefill = url; nav.stack.clear(); nav.stack.add("add") }
    }

    override fun onStart() { super.onStart(); appShown.update { it + 1 }; lifecycleScope.launch { runCatching { App.it.link.open() } } }
    override fun onStop() { appShown.update { it - 1 }; App.it.link.close(); App.it.prefs.tab.value = nav.tab; super.onStop() }

    companion object {
        fun intent(c: Context, route: String): Intent = Intent(c, MainActivity::class.java).setAction("route:$route").putExtra("route", route)
    }
}
