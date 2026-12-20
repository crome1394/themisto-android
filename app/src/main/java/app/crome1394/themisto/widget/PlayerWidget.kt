package app.crome1394.themisto.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import app.crome1394.themisto.App
import app.crome1394.themisto.MainActivity
import app.crome1394.themisto.R
import app.crome1394.themisto.data.Art
import app.crome1394.themisto.data.Row
import app.crome1394.themisto.play.Now
import app.crome1394.themisto.play.PlaybackService
import app.crome1394.themisto.play.PlayerLink
import androidx.compose.ui.graphics.toArgb
import app.crome1394.themisto.ui.Mode
import app.crome1394.themisto.ui.Themes
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject

/** One widget's look. Every placed widget has its own. */
data class WidgetStyle(
    val theme: Int = SYSTEM, val opacity: Int = 100, val art: Boolean = true, val title: Boolean = true, val feed: Boolean = true,
    val progress: Boolean = true, val back: Boolean = true, val forward: Boolean = true, val next: Boolean = false, val speed: Boolean = false,
    val inbox: Boolean = false, val list: Boolean = true, val textSize: Int = 14, val tap: Int = 0, val ink: Int = 0,
    /** A button that opens the TV remote. */
    val remote: Boolean = true,
) {
    fun save(c: Context, id: Int) = sp(c).edit {
        putString("$id", JSONObject().put("theme", theme).put("opacity", opacity).put("art", art).put("title", title).put("feed", feed)
            .put("progress", progress).put("back", back).put("forward", forward).put("next", next).put("speed", speed)
            .put("inbox", inbox).put("list", list).put("textSize", textSize).put("tap", tap).put("ink", ink).put("remote", remote).toString())
    }

    companion object {
        const val SYSTEM = 0; const val LIGHT = 1; const val DARK = 2; const val BLACK = 3; const val APP = 4
        val THEMES = listOf("System", "Light", "Dark", "Black", "App theme")
        /** Text and button color: matching the background, or fixed for see-through widgets. */
        val INKS = listOf("Match", "White", "Black")
        val TAPS = listOf("Player", "Queue", "Inbox", "Podcasts", "Pop-up player")
        val TAP_ROUTES = listOf("player", "queue", "inbox", "podcasts", "popup")
        const val TAP_POPUP = 4
        /** The pop-up widget starts as one row that opens the sheet. */
        private val POPUP_DEFAULT = WidgetStyle(tap = TAP_POPUP, list = false)
        private fun sp(c: Context) = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        fun load(c: Context, id: Int): WidgetStyle {
            val d = if (PlayerWidget.isPopup(c, id)) POPUP_DEFAULT else WidgetStyle()
            val o = sp(c).getString("$id", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return d
            return WidgetStyle(o.optInt("theme", d.theme), o.optInt("opacity", d.opacity), o.optBoolean("art", d.art), o.optBoolean("title", d.title),
                o.optBoolean("feed", d.feed), o.optBoolean("progress", d.progress), o.optBoolean("back", d.back), o.optBoolean("forward", d.forward),
                o.optBoolean("next", d.next), o.optBoolean("speed", d.speed), o.optBoolean("inbox", d.inbox), o.optBoolean("list", d.list),
                o.optInt("textSize", d.textSize), o.optInt("tap", d.tap), o.optInt("ink", d.ink), o.optBoolean("remote", d.remote))
        }
        fun delete(c: Context, id: Int) = sp(c).edit { remove("$id") }
    }
}

/** Everything a widget shows, read once and drawn into all of them. */
class WidgetData(val now: Row?, val playing: Boolean, val pos: Long, val dur: Long, val art: Bitmap?, val queue: List<Row>, val inbox: Int, val speed: Float,
                 /** What a television was last seen playing, and its picture. */
                 val tv: app.crome1394.themisto.remote.TvLast.Seen? = null, val tvArt: Bitmap? = null)

/** The same widget, placed as one row whose tap opens the pop-up player. */
class PopupWidget : PlayerWidget()

open class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = refresh(c)
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = refresh(c)
    override fun onDeleted(c: Context, ids: IntArray) = ids.forEach { WidgetStyle.delete(c, it) }

    companion object {
        private var job: Job? = null

        /** Redraws all widgets. Calls close together become one redraw; with no widget placed it costs nothing. */
        fun refresh(c: Context) {
            val app = c.applicationContext
            if (ids(app).isEmpty()) return
            job?.cancel()
            job = App.it.scope.launch {
                delay(80)
                val data = data(app)
                val m = AppWidgetManager.getInstance(app)
                for (id in ids(app)) {
                    val o = m.getAppWidgetOptions(id)
                    val land = app.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                    val w = o.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                    val h = o.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
                    m.updateAppWidget(id, views(app, WidgetStyle.load(app, id), data, w, h, isPopup(app, id)))
                }
            }
        }

        fun ids(c: Context): IntArray {
            val m = AppWidgetManager.getInstance(c)
            return m.getAppWidgetIds(ComponentName(c, PlayerWidget::class.java)) + m.getAppWidgetIds(ComponentName(c, PopupWidget::class.java))
        }

        fun isPopup(c: Context, id: Int) = AppWidgetManager.getInstance(c).getAppWidgetInfo(id)?.provider?.className == PopupWidget::class.java.name

        suspend fun data(c: Context): WidgetData = withContext(Dispatchers.IO) {
            val repo = App.it.repo
            val s = Now.load(c)
            val queue = repo.queueRows().first()
            val row = s.id.takeIf { it > 0 }?.let { repo.episodes.row(it) } ?: repo.episodes.lastPlayed() ?: queue.firstOrNull()
            val live = row?.e?.id == s.id
            WidgetData(row, live && s.playing, if (live) s.pos else row?.e?.positionMs ?: 0, if (live && s.dur > 0) s.dur else row?.e?.durationMs ?: 0,
                row?.let { Art.small(c, it.e.feedId, 192, it.e) }, queue.filter { it.e.id != row?.e?.id }, repo.episodes.inboxCount().first(), Now.speed.value.takeIf { it > 0 } ?: App.it.prefs.speed.value,
                app.crome1394.themisto.remote.TvLast.load(c), app.crome1394.themisto.remote.TvLast.artFile(c).takeIf { it.isFile }?.let { f -> runCatching { android.graphics.BitmapFactory.decodeFile(f.path) }.getOrNull() })
        }

        /** With [popup], the widget only shows what's playing: its sheet has every control, so the buttons would repeat them. */
        fun views(c: Context, s: WidgetStyle, d: WidgetData, width: Int, height: Int, popup: Boolean = false): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget)
            val col = Colors(c, s.theme, s.ink)
            col.set(v, R.id.bg, "setColorFilter", col.bg)
            v.setInt(R.id.bg, "setImageAlpha", s.opacity * 255 / 100)

            // While this phone is idle and a television was last seen playing, the pop-up widget shows that.
            val tv = d.tv?.takeIf { popup && !d.playing && it.playing }
            val pos = tv?.pos ?: d.pos
            val dur = tv?.dur ?: d.dur
            show(v, R.id.art, s.art && width >= 150)
            val pic = if (tv != null) d.tvArt else d.art
            if (pic != null) v.setImageViewBitmap(R.id.art, pic) else v.setImageViewResource(R.id.art, R.drawable.ic_themisto)
            show(v, R.id.title, s.title)
            v.setTextViewText(R.id.title, tv?.title ?: d.now?.e?.title ?: "Nothing playing")
            v.setTextViewTextSize(R.id.title, android.util.TypedValue.COMPLEX_UNIT_SP, s.textSize.toFloat())
            val sub = if (tv != null) listOf("On ${tv.tv}", tv.feed) else listOfNotNull(d.now?.feedTitle.takeIf { s.feed }, "Inbox ${d.inbox}".takeIf { s.inbox })
            show(v, R.id.feed, sub.isNotEmpty())
            v.setTextViewText(R.id.feed, sub.joinToString(" · "))
            v.setTextViewTextSize(R.id.feed, android.util.TypedValue.COMPLEX_UNIT_SP, s.textSize - 2f)
            col.set(v, R.id.title, "setTextColor", col.text); col.set(v, R.id.feed, "setTextColor", col.soft)

            show(v, R.id.progress, s.progress && dur > 0)
            if (dur > 0) v.setProgressBar(R.id.progress, 1000, (pos * 1000 / dur).toInt().coerceIn(0, 1000), false)

            v.setImageViewResource(R.id.play, if (d.playing) R.drawable.ic_pause else R.drawable.ic_play)
            for (b in listOf(R.id.back, R.id.play, R.id.forward, R.id.next, R.id.remote)) col.set(v, b, "setColorFilter", col.text)
            col.set(v, R.id.speed, "setTextColor", col.text)
            show(v, R.id.back, s.back && !popup); show(v, R.id.forward, s.forward && !popup); show(v, R.id.next, s.next && !popup); show(v, R.id.speed, s.speed && !popup)
            show(v, R.id.play, !popup)
            show(v, R.id.remote, s.remote && !popup)
            v.setOnClickPendingIntent(R.id.remote, PendingIntent.getActivity(c, 40, MainActivity.intent(c, "remote"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            // The pop-up widget carries the app's icon on the right, where the play button was.
            show(v, R.id.appmark, popup)
            v.setTextViewText(R.id.speed, speedText(d.speed))

            // The list takes whatever height the player part leaves.
            v.removeAllViews(R.id.list)
            val rows = if (s.list) ((height - 96) / 40).coerceIn(0, 8) else 0
            for (r in d.queue.take(rows)) {
                val line = RemoteViews(c.packageName, R.layout.widget_row)
                line.setTextViewText(R.id.line, r.e.title)
                line.setTextViewTextSize(R.id.line, android.util.TypedValue.COMPLEX_UNIT_SP, s.textSize - 1f)
                col.set(line, R.id.line, "setTextColor", col.text)
                col.set(line, R.id.lineplay, "setColorFilter", col.soft)
                line.setOnClickPendingIntent(R.id.row, action(c, "play", r.e.id))
                v.addView(R.id.list, line)
            }
            show(v, R.id.list, rows > 0 && d.queue.isNotEmpty())

            v.setOnClickPendingIntent(R.id.play, action(c, "toggle", d.now?.e?.id ?: 0))
            v.setOnClickPendingIntent(R.id.back, action(c, "back", 0))
            v.setOnClickPendingIntent(R.id.forward, action(c, "forward", 0))
            v.setOnClickPendingIntent(R.id.next, action(c, "next", 0))
            v.setOnClickPendingIntent(R.id.speed, action(c, "speed", 0))
            val open = if (popup || s.tap == WidgetStyle.TAP_POPUP) PlayerSheetActivity.intent(c) else MainActivity.intent(c, WidgetStyle.TAP_ROUTES[s.tap.coerceIn(0, 3)])
            v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 20 + s.tap, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return v
        }

        fun speedText(f: Float) = "%.2f".format(f).removeSuffix("0") + "×"
        private fun show(v: RemoteViews, id: Int, on: Boolean) = v.setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
        private fun action(c: Context, what: String, id: Long) = PendingIntent.getBroadcast(c, 0,
            Intent(c, WidgetAction::class.java).setAction("$what:$id"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Day and night colors; on Android 12+ the launcher switches between them by itself. */
    private class Colors(private val c: Context, theme: Int, ink: Int) {
        private val you = Build.VERSION.SDK_INT >= 31 && theme == WidgetStyle.SYSTEM
        private fun res(id: Int, or: Int) = if (you) c.getColor(id) else or
        private val light = Triple(0xFFF7F7FA.toInt(), 0xFF1A1C1E.toInt(), 0xFF5A5F66.toInt())
        private val dark = Triple(0xFF1E2124.toInt(), 0xFFF0F1F3.toInt(), 0xFFB0B5BC.toInt())
        private val black = Triple(Color.BLACK, Color.WHITE, 0xFFB0B5BC.toInt())
        private fun app(dark: Boolean): Triple<Int, Int, Int> {
            val p = App.it.prefs
            val d = when (p.mode.value) { Mode.LIGHT -> false; Mode.DARK -> true; else -> dark }
            val s = Themes.scheme(c, p.theme.value, d, p.black.value)
            return Triple(s.surfaceContainer.toArgb(), s.onSurface.toArgb(), s.onSurfaceVariant.toArgb())
        }
        private val day = when (theme) { WidgetStyle.APP -> app(false); WidgetStyle.DARK -> dark; WidgetStyle.BLACK -> black; WidgetStyle.LIGHT -> light
            else -> if (Build.VERSION.SDK_INT >= 31) Triple(res(android.R.color.system_accent1_50, light.first), res(android.R.color.system_accent1_900, light.second), res(android.R.color.system_accent1_700, light.third)) else light }
        private val night = when (theme) { WidgetStyle.APP -> app(true); WidgetStyle.DARK -> dark; WidgetStyle.BLACK -> black; WidgetStyle.LIGHT -> light
            else -> if (Build.VERSION.SDK_INT >= 31) Triple(res(android.R.color.system_neutral1_800, dark.first), res(android.R.color.system_neutral1_50, dark.second), res(android.R.color.system_accent1_200, dark.third)) else dark }
        val bg = day.first to night.first
        private val fixed = when (ink) { 1 -> Color.WHITE to 0xFFE2E4E8.toInt(); 2 -> Color.BLACK to 0xFF2A2D31.toInt(); else -> null }
        val text = fixed?.let { it.first to it.first } ?: (day.second to night.second)
        val soft = fixed?.let { it.second to it.second } ?: (day.third to night.third)

        fun set(v: RemoteViews, id: Int, method: String, p: Pair<Int, Int>) {
            if (Build.VERSION.SDK_INT >= 31) v.setColorInt(id, method, p.first, p.second)
            else {
                val n = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                v.setInt(id, method, if (n) p.second else p.first)
            }
        }
    }
}

/** Widget buttons. Each press opens a short connection to the player. */
class WidgetAction : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val (what, id) = (i.action ?: return).split(':').let { it[0] to (it.getOrNull(1)?.toLongOrNull() ?: 0L) }
        val done = goAsync()
        App.it.scope.launch {
            var m: MediaController? = null
            try {
                m = withTimeout(8000) { PlayerLink.connect(c) }
                val loaded = m.currentMediaItem != null
                when (what) {
                    "toggle" -> if (loaded && m.playWhenReady && m.isPlaying) m.pause() else start(m, if (loaded) null else id)
                    "play" -> start(m, id)
                    "back" -> if (loaded) m.seekBack()
                    "forward" -> if (loaded) m.seekForward()
                    "next" -> m.sendCustomCommand(PlaybackService.NEXT, Bundle.EMPTY)
                    "speed" -> m.sendCustomCommand(PlaybackService.SPEED, Bundle.EMPTY)
                }
                // Stay connected long enough for playback to take over as a foreground service.
                delay(1500)
            } catch (_: Exception) {
            } finally { m?.release(); done.finish() }
        }
    }

    private fun start(m: MediaController, id: Long?) {
        if (id != null) { if (id == 0L) return; m.setMediaItem(MediaItem.Builder().setMediaId("ep:$id").build()) }
        m.prepare(); m.play()
    }
}
