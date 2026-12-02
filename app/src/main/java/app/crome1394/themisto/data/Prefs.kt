package app.crome1394.themisto.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Where a sideways swipe changes tabs. ANYWHERE turns off swipes on episodes, which would compete. */
object TabSwipe { const val OFF = 0; const val BAR = 1; const val ANYWHERE = 2 }

object Collapse { const val OFF = 0; const val RIGHT = 1; const val LEFT = 2; const val VIDEO = 3 }

/** Settings as flows over one SharedPreferences file. */
class Prefs(c: Context) {
    private val sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    inner class P<T>(private val key: String, private val def: T) {
        @Suppress("UNCHECKED_CAST")
        private val state = MutableStateFlow((sp.all[key] as T?) ?: def)
        val flow: StateFlow<T> get() = state
        var value: T
            get() = state.value
            set(v) {
                state.value = v
                sp.edit {
                    when (v) {
                        is Boolean -> putBoolean(key, v)
                        is Int -> putInt(key, v)
                        is Float -> putFloat(key, v)
                        else -> putString(key, v.toString())
                    }
                }
            }
    }

    val columns = P("columns", 3)
    val gridByName = P("gridByName", true)
    val showTitles = P("showTitles", false)
    val refreshHours = P("refreshHours", 4)
    val refreshWifi = P("refreshWifi", false)
    val notifyNew = P("notifyNew", true)
    val mobileDownloads = P("mobileDownloads", false)
    val queueDownloads = P("queueDownloads", true)
    val deletePlayed = P("deletePlayed", true)
    val playNext = P("playNext", true)
    val skipBack = P("skipBack", 10)
    val skipForward = P("skipForward", 30)
    val speed = P("speed", 1f)
    val inboxGroup = P("inboxGroup", Group.NONE)
    val queueGroup = P("queueGroup", Group.NONE)
    val inboxSort = P("inboxSort", Sort.NEWEST)
    val queueSort = P("queueSort", Sort.MANUAL)
    val feedGroup = P("feedGroup", Group.NONE)
    val feedSort = P("feedSort", Sort.NEWEST)
    val theme = P("theme", "system")
    val mode = P("mode", 0)
    val black = P("black", false)
    val inboxRight = P("inboxRight", 1)
    val inboxLeft = P("inboxLeft", 3)
    val listRight = P("listRight", 1)
    val listLeft = P("listLeft", 4)
    /** Where the small collapse button sits; see [Collapse]. */
    val collapse = P("collapse", Collapse.RIGHT)
    val tabSwipe = P("tabSwipe", TabSwipe.BAR)
    val counts = P("counts", true)
    val tab = P("tab", 0)
}
