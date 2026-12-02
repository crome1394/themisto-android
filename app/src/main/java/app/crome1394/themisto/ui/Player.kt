package app.crome1394.themisto.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.OrientationEventListener
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import app.crome1394.themisto.App
import app.crome1394.themisto.data.Collapse
import app.crome1394.themisto.data.Dl
import app.crome1394.themisto.play.Now
import app.crome1394.themisto.play.PlaybackService
import app.crome1394.themisto.play.Sleep
import app.crome1394.themisto.play.videoShown
import app.crome1394.themisto.widget.PlayerWidget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

class Clock(val pos: MutableLongState, val dur: MutableLongState)

/** The playing position. It only ticks while something showing it is in front. */
@Composable
fun rememberClock(m: MediaController?, now: Now.State): Clock {
    val k = remember(now.id) { Clock(mutableLongStateOf(now.pos), mutableLongStateOf(now.dur)) }
    LifecycleResumeEffect(m, now) {
        val job = App.it.scope.launch {
            while (true) {
                if (m != null && m.currentMediaItem != null) { k.pos.longValue = m.currentPosition; if (m.duration > 0) k.dur.longValue = m.duration }
                if (!now.playing) break
                delay(500)
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    return k
}

@Composable
fun PlayerScreen(nav: Nav) {
    val now by Now.state.collectAsStateWithLifecycle()
    val m by App.it.link.controller.collectAsState()
    val row by remember(now.id) { App.it.repo.episodes.watch(now.id) }.collectAsStateWithLifecycle(null)
    val r = row
    if (r == null) {
        Scaffold(topBar = { TopAppBar({}, navigationIcon = { BackButton(nav) }) }) { p ->
            Box(Modifier.padding(p)) { Empty(Icons.Default.Headphones, "Nothing playing", "Pick an episode to start.") }
        }
        return
    }
    val clock = rememberClock(m, now)
    var pos by clock.pos
    val dur by clock.dur
    val land = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val live = m?.currentMediaItem?.mediaId == "ep:${r.e.id}"
    val screen = rememberScreenMode(land)
    val controls = remember { mutableStateOf(true) }
    val video: @Composable (Modifier, Boolean) -> Unit = { mod, full ->
        val spot by App.it.prefs.collapse.flow.collectAsState()
        val mc = m
        if (mc != null) {
            Video(mc, mod, onTap = { controls.value = !controls.value }.takeIf { full },
                collapse = { nav.back() }.takeIf { !full && spot == Collapse.VIDEO }) { wide -> if (full) screen.leave() else screen.enter(wide) }
        }
    }
    if (r.e.video && live && (screen.mode == ScreenMode.FULL || (screen.mode == ScreenMode.AUTO && land))) {
        BackHandler(screen.mode == ScreenMode.FULL) { screen.leave() }
        FullVideo(m!!, pos, dur, now.playing, r.e.id, nav, controls, { video(Modifier.fillMaxSize(), true) }) { screen.leave() }
        return
    }

    val spot by App.it.prefs.collapse.flow.collectAsState()
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing, topBar = {
        TopAppBar({}, navigationIcon = { IconButton({ nav.back() }) { Icon(Icons.Default.KeyboardArrowDown, "Close player") } }, actions = {
            SleepButton()
            IconButton({ nav.go("episode/${r.e.id}") }) { Icon(Icons.Default.Info, "Show notes") }
        })
    }) { pad ->
        val art: @Composable (Modifier) -> Unit = { mod ->
            if (r.e.video && live) video(mod, false) else FeedArt(r.e.feedId, r.artVersion, mod.aspectRatio(1f), 20)
        }
        val controls: @Composable () -> Unit = {
            Text(r.e.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(r.feedTitle, Modifier.clickable { nav.go("feed/${r.e.feedId}") }.padding(4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            SeekBar(pos, dur.coerceAtLeast(r.e.durationMs)) { pos = it; m?.seekTo(it) }
            Transport(m, now.playing, r.e.id, 64)
            SpeedRow(m)
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                val ink = LocalContentColor.current
                if (spot == Collapse.RIGHT || spot == Collapse.LEFT)
                    TinyCollapse("Collapse player", ink, ink.copy(alpha = 0.12f), Modifier.align(if (spot == Collapse.RIGHT) Alignment.CenterEnd else Alignment.CenterStart)) { nav.back() }
                TextButton({ m?.sendCustomCommand(PlaybackService.NEXT, android.os.Bundle.EMPTY) }) { Icon(Icons.Default.SkipNext, null); Spacer(Modifier.width(6.dp)); Text("Next in queue") }
            }
        }
        if (land) Row(Modifier.padding(pad).fillMaxSize().padding(16.dp), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
            art(Modifier.weight(0.7f))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { controls() }
        } else Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { art(if (r.e.video && live) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) }
            controls()
        }
    }
}

@Composable
fun SeekBar(pos: Long, dur: Long, seek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val d = dur.coerceAtLeast(1)
    val shown = drag?.let { (it * d).toLong() } ?: pos
    Column(Modifier.fillMaxWidth()) {
        Slider(drag ?: (pos.toFloat() / d).coerceIn(0f, 1f), { drag = it }, onValueChangeFinished = { drag?.let { seek((it * d).toLong()) }; drag = null },
            colors = SliderDefaults.colors(inactiveTrackColor = LocalContentColor.current.copy(alpha = 0.22f)))
        Ruler(shown.toFloat() / d)
        Row { Text(clock(shown), style = MaterialTheme.typography.labelMedium); Spacer(Modifier.weight(1f)); Text("-" + clock(dur - shown), style = MaterialTheme.typography.labelMedium) }
    }
}

/** Ruler marks under the seek bar, every 2.5%: taller at 5, 10 and 25, named at the quarters. Those behind the position light up. */
@Composable
private fun Ruler(at: Float) {
    val measure = rememberTextMeasurer()
    val on = MaterialTheme.colorScheme.primary
    val off = LocalContentColor.current
    val style = MaterialTheme.typography.labelSmall
    Canvas(Modifier.fillMaxWidth().height(26.dp)) {
        // The slider's thumb is 4dp wide and stays inside the track, so 0% sits 2dp in.
        val inset = 2.dp.toPx()
        val w = size.width - inset * 2
        for (i in 0..40) {
            val x = inset + w * i / 40
            val quarter = i % 10 == 0
            val h = when { quarter -> 10.dp; i % 4 == 0 -> 7.dp; i % 2 == 0 -> 5.dp; else -> 3.dp }.toPx()
            val lit = i / 40f <= at
            val color = if (lit) on else off.copy(alpha = if (quarter) 0.6f else 0.35f)
            drawLine(color, Offset(x, 0f), Offset(x, h), (if (quarter) 2.dp else 1.25.dp).toPx(), StrokeCap.Round)
            if (quarter) {
                val t = measure.measure(if (i == 0) "0" else "${i * 5 / 2}%", style.copy(color = if (lit) on else off.copy(alpha = 0.75f), fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Normal))
                drawText(t, topLeft = Offset((x - t.size.width / 2f).coerceIn(0f, size.width - t.size.width), 11.dp.toPx()))
            }
        }
    }
}

@Composable
fun Transport(m: MediaController?, playing: Boolean, id: Long, size: Int, tint: Color = LocalContentColor.current, next: Boolean = false) {
    val back by App.it.prefs.skipBack.flow.collectAsState()
    val fwd by App.it.prefs.skipForward.flow.collectAsState()
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { IconButton({ m?.seekBack() }, Modifier.size(56.dp)) { Icon(Icons.Default.FastRewind, "Back $back seconds", Modifier.size(34.dp), tint) }; Text("${back}s", style = MaterialTheme.typography.labelSmall, color = tint) }
        FilledIconButton({ App.it.link.toggle(id) }, Modifier.size(size.dp)) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(36.dp)) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { IconButton({ m?.seekForward() }, Modifier.size(56.dp)) { Icon(Icons.Default.FastForward, "Forward $fwd seconds", Modifier.size(34.dp), tint) }; Text("${fwd}s", style = MaterialTheme.typography.labelSmall, color = tint) }
        if (next) Column(horizontalAlignment = Alignment.CenterHorizontally) { IconButton({ m?.sendCustomCommand(PlaybackService.NEXT, android.os.Bundle.EMPTY) }, Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, "Next in queue", Modifier.size(34.dp), tint) }; Text("Next", style = MaterialTheme.typography.labelSmall, color = tint) }
    }
}

@Composable
fun SpeedRow(m: MediaController?) {
    val all by App.it.prefs.speed.flow.collectAsState()
    val own by Now.speed.collectAsState()
    val speed = if (own > 0) own else all
    val scroll = rememberScrollState()
    val i = PlaybackService.SPEEDS.indexOfFirst { abs(it - speed) < 0.01f }
    // Keep the chosen speed in view.
    LaunchedEffect(scroll.maxValue) { if (i >= 0) scroll.scrollTo(scroll.maxValue * i / (PlaybackService.SPEEDS.size - 1)) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), Arrangement.spacedBy(8.dp)) {
        PlaybackService.SPEEDS.forEach { v ->
            FilterChip(abs(v - speed) < 0.01f, { m?.playbackParameters = PlaybackParameters(v) }, { Text(PlayerWidget.speedText(v)) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary))
        }
    }
}

@Composable
private fun SleepButton() {
    val at by Sleep.at.collectAsState()
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Default.Bedtime, "Sleep timer", tint = if (at != Sleep.OFF) MaterialTheme.colorScheme.primary else LocalContentColor.current) }
        DropdownMenu(open, { open = false }) {
            if (at > 0) DropdownMenuItem({ Text("${((at - System.currentTimeMillis()) / 60000 + 1)} min left") }, {}, enabled = false)
            if (at != Sleep.OFF) DropdownMenuItem({ Text("Turn off") }, { open = false; Sleep.at.value = Sleep.OFF })
            for (min in listOf(10, 15, 30, 45, 60)) DropdownMenuItem({ Text("$min minutes") }, { open = false; Sleep.at.value = System.currentTimeMillis() + min * 60_000L })
            DropdownMenuItem({ Text("End of episode") }, { open = false; Sleep.at.value = Sleep.END_OF_EPISODE })
        }
    }
}

/**
 * Whether video fills the screen. [AUTO] follows the phone's rotation; double-tapping overrides it
 * either way until the phone is upright again or the player closes.
 */
private enum class ScreenMode { AUTO, FULL, WINDOW }

private class ScreenState(private val a: Activity) {
    var mode by mutableStateOf(ScreenMode.AUTO)
    fun enter(wide: Boolean) {
        mode = ScreenMode.FULL
        // A tall video fills the screen upright.
        a.requestedOrientation = if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    fun leave() { mode = ScreenMode.WINDOW; a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT }
    fun auto() { mode = ScreenMode.AUTO; a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
}

@Composable
private fun rememberScreenMode(land: Boolean): ScreenState {
    val a = LocalView.current.context as Activity
    val s = remember(a) { ScreenState(a) }
    DisposableEffect(s) { onDispose { s.auto() } }
    // After leaving full screen while holding the phone sideways, wait until it's upright to follow rotation again.
    DisposableEffect(s.mode, land) {
        val l = object : OrientationEventListener(a) {
            override fun onOrientationChanged(deg: Int) { if (deg != ORIENTATION_UNKNOWN && (deg < 30 || deg > 330)) s.auto() }
        }
        if (s.mode == ScreenMode.WINDOW && !land) l.enable()
        onDispose { l.disable() }
    }
    return s
}

/** A very small collapse arrow with a full-size touch area. */
@Composable
fun TinyCollapse(label: String, tint: Color, back: Color, modifier: Modifier = Modifier, click: () -> Unit) =
    Box(modifier.size(40.dp).clickable(remember { MutableInteractionSource() }, null, onClickLabel = label, onClick = click).semantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.size(18.dp).background(back, CircleShape), Alignment.Center) { Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(14.dp), tint) }
    }

/**
 * Video goes to a plain SurfaceView. When layouts switch, an old view can let go of the player just
 * after the new one took it, which left the picture black. So each view takes the player again once
 * its surface has settled; the last view shown always wins.
 */
@Composable
private fun VideoSurface(m: MediaController, modifier: Modifier) = AndroidView({ c ->
    SurfaceView(c).apply {
        val claim = Runnable { if (holder.surface.isValid) { m.clearVideoSurface(); m.setVideoSurfaceView(this) } }
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) { removeCallbacks(claim); postDelayed(claim, 300) }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {}
            override fun surfaceDestroyed(h: SurfaceHolder) { removeCallbacks(claim) }
        })
        m.setVideoSurfaceView(this)
    }
}, modifier, onRelease = { m.clearVideoSurfaceView(it) })

@Composable
private fun darkScheme(): ColorScheme {
    val c = LocalContext.current
    val p = App.it.prefs
    return remember { Themes.scheme(c, p.theme.value, true, p.black.value) }
}

@Composable
private fun Video(m: MediaController, modifier: Modifier, onTap: (() -> Unit)? = null, collapse: (() -> Unit)? = null, onDouble: (wide: Boolean) -> Unit) {
    var ratio by remember { mutableFloatStateOf(ratio(m.videoSize)) }
    DisposableEffect(m) {
        val l = object : Player.Listener { override fun onVideoSizeChanged(v: VideoSize) { ratio = ratio(v) } }
        m.addListener(l)
        onDispose { m.removeListener(l) }
    }
    LifecycleStartEffect(m) {
        videoShown.update { it + 1 }
        onStopOrDispose { videoShown.update { it - 1 } }
    }
    val tap by rememberUpdatedState(onTap)
    val double by rememberUpdatedState(onDouble)
    Box(modifier, Alignment.Center) {
        Box(Modifier.aspectRatio(ratio)) {
        VideoSurface(m, Modifier.fillMaxSize().background(Color.Black).semantics { contentDescription = "Video" }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { double(ratio >= 1f) }, onTap = { tap?.invoke() }) })
        if (collapse != null) TinyCollapse("Collapse video", Color.White, Color(0x88000000), Modifier.align(Alignment.BottomEnd), collapse)
        }
    }
}

private fun ratio(v: VideoSize) = if (v.width > 0 && v.height > 0) v.width * v.pixelWidthHeightRatio / v.height else 16 / 9f

@Composable
private fun FullVideo(m: MediaController, pos: Long, dur: Long, playing: Boolean, id: Long, nav: Nav, controls: MutableState<Boolean>, video: @Composable () -> Unit, leave: () -> Unit) {
    var show by controls
    LaunchedEffect(Unit) { show = true }
    LaunchedEffect(show, playing) { if (show && playing) { delay(3500); show = false } }
    val view = LocalView.current
    DisposableEffect(Unit) {
        val w = (view.context as Activity).window
        val ic = WindowCompat.getInsetsController(w, view)
        ic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ic.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { ic.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(playing) { view.keepScreenOn = playing; onDispose { view.keepScreenOn = false } }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures(onDoubleTap = { leave() }, onTap = { show = !show }) }, Alignment.Center) {
        video()
        // Over video the controls use the dark version of the theme.
        if (show) MaterialTheme(darkScheme()) {
            Box(Modifier.fillMaxSize().background(Color(0x77000000)))
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                IconButton({ nav.back() }, Modifier.align(Alignment.TopStart).padding(16.dp)) { Icon(Icons.Default.KeyboardArrowDown, "Close player") }
                Box(Modifier.width(360.dp)) { Transport(m, playing, id, 64, Color.White) }
                val spot by App.it.prefs.collapse.flow.collectAsState()
                if (spot != Collapse.OFF) TinyCollapse("Collapse player", Color.White, Color(0x55FFFFFF), Modifier.align(if (spot == Collapse.LEFT) Alignment.BottomStart else Alignment.BottomEnd).padding(4.dp)) { nav.back() }
                Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 48.dp, vertical = 16.dp)) { SeekBar(pos, dur) { m.seekTo(it) } }
            }
        }
    }
}

@Composable
fun EpisodeScreen(nav: Nav, id: Long) {
    val row by remember(id) { App.it.repo.episodes.watch(id) }.collectAsStateWithLifecycle(null)
    var html by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) { html = App.it.repo.episodes.notes(id) ?: "" }
    val now by Now.state.collectAsStateWithLifecycle()
    val r = row ?: return
    val scope = App.it.scope
    val c = androidx.compose.ui.platform.LocalContext.current
    val playing = now.id == id && now.playing
    val snack = LocalSnack.current
    val export = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument(r.e.mime.ifEmpty { "audio/mpeg" })) { uri ->
        if (uri != null) scope.launch { runCatching { App.it.repo.exportFile(id, uri) }.onSuccess { snack.showSnackbar("File saved") }.onFailure { snack.showSnackbar("Couldn't save the file: ${it.message}") } }
    }
    Column {
        Bar({}, navigationIcon = { BackButton(nav) }, actions = {
            if (r.e.dlState == Dl.DONE) IconButton({ export.launch(r.e.title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").take(80) + "." + r.e.dlFile.substringAfterLast('.')) }) { Icon(Icons.Default.SaveAlt, "Save file to phone") }
            IconButton({ scope.launch { App.it.repo.episodes.setSaved(id, !r.e.saved) } }) { Icon(if (r.e.saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, if (r.e.saved) "Remove from saved" else "Save") }
            IconButton({ share(c, r) }) { Icon(Icons.Default.Share, "Share") } })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.clickable { nav.go("feed/${r.e.feedId}") }, verticalAlignment = Alignment.CenterVertically) {
                FeedArt(r.e.feedId, r.artVersion, Modifier.size(64.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(r.feedTitle, color = MaterialTheme.colorScheme.primary)
                    Text(listOfNotNull(day(r.e.pubDate), length(r.e.durationMs).takeIf { r.e.durationMs > 0 }, r.e.author.takeIf { it.isNotEmpty() }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(r.e.title, style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button({ App.it.link.toggle(id) }) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(if (playing) "Pause" else if (r.e.dlState == Dl.DONE) "Play" else "Stream") }
                if (r.e.dlState != Dl.DONE) RowButton(r, false)
                IconButton({ scope.launch { if (r.queued) App.it.repo.dequeue(id) else App.it.repo.enqueue(id) } }) {
                    Icon(if (r.queued) Icons.Default.PlaylistRemove else Icons.AutoMirrored.Filled.PlaylistAdd, if (r.queued) "Remove from queue" else "Add to queue")
                }
                IconButton({ scope.launch { App.it.repo.markPlayed(id, !r.e.played) } }) { Icon(if (r.e.played) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline, if (r.e.played) "Mark unplayed" else "Mark played") }
            }
            status(r)?.let { (t, bad) -> Text(t, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            val link = MaterialTheme.colorScheme.primary
            html?.let { h ->
                val text = remember(h, link) {
                    // Plain-text notes keep their line breaks.
                    val src = if (Regex("<\\w").containsMatchIn(h)) h.replace(Regex("<img[^>]*>"), "") else h.replace("\n", "<br>")
                    AnnotatedString.fromHtml(src, TextLinkStyles(SpanStyle(color = link)))
                }
                SelectionText(text)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SelectionText(t: AnnotatedString) = androidx.compose.foundation.text.selection.SelectionContainer { Text(t) }
