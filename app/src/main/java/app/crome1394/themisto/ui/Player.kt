package app.crome1394.themisto.ui

import android.app.Activity
import android.content.res.Configuration
import android.view.TextureView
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
import app.crome1394.themisto.widget.PlayerWidget
import kotlinx.coroutines.delay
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
    val dismiss = LocalDismiss.current
    val controls = remember { mutableStateOf(true) }
    val video: @Composable (Modifier, Boolean) -> Unit = { mod, full ->
        val spot by App.it.prefs.collapse.flow.collectAsState()
        val mc = m
        if (mc != null) {
            Video(mc, mod, onTap = { controls.value = !controls.value }.takeIf { full },
                collapse = dismiss.takeIf { !full && spot == Collapse.VIDEO }) { if (full) screen.leave(land) else screen.enter() }
        }
    }
    if (r.e.video && live && (screen.mode == ScreenMode.FULL || (screen.mode == ScreenMode.AUTO && land))) {
        BackHandler(screen.mode == ScreenMode.FULL) { screen.leave(land) }
        FullVideo(m!!, pos, dur, now.playing, r.e.id, nav, controls, { video(Modifier.fillMaxSize(), true) }) { screen.leave(land) }
        return
    }

    val spot by App.it.prefs.collapse.flow.collectAsState()
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing, topBar = {
        TopAppBar({}, navigationIcon = { IconButton(dismiss) { Icon(Icons.Default.KeyboardArrowDown, "Close player") } }, actions = {
            SleepButton()
            IconButton({ nav.go("episode/${r.e.id}") }) { Icon(Icons.Default.Info, "Show notes") }
        })
    }) { pad ->
        val art: @Composable (Modifier) -> Unit = { mod ->
            if (r.e.video && live) video(mod, false) else EpisodeArt(r, mod.aspectRatio(1f), 20)
        }
        val controls: @Composable () -> Unit = {
            Text(r.e.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(r.feedTitle, Modifier.clickable { nav.go("feed/${r.e.feedId}") }.padding(4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            SeekBar(pos, dur.coerceAtLeast(r.e.durationMs)) { pos = it; m?.seekTo(it) }
            // A folder's file steps through its folder, like a music player; podcasts keep "Next in queue" below.
            val folder = r.e.local && !r.queued
            Transport(m, now.playing, r.e.id, 64, folder = folder)
            SpeedRow(m)
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                val ink = LocalContentColor.current
                if (spot == Collapse.RIGHT || spot == Collapse.LEFT)
                    TinyCollapse("Collapse player", ink, ink.copy(alpha = 0.12f), Modifier.align(if (spot == Collapse.RIGHT) Alignment.CenterEnd else Alignment.CenterStart), click = dismiss)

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
fun Transport(m: MediaController?, playing: Boolean, id: Long, size: Int, tint: Color = LocalContentColor.current, folder: Boolean = false) {
    val back by App.it.prefs.skipBack.flow.collectAsState()
    val fwd by App.it.prefs.skipForward.flow.collectAsState()
    // A folder always has a file before (or a start to go back to); a podcast only when another was left unfinished.
    val earlier by remember(id) { App.it.repo.episodes.before(id) }.collectAsState(null)
    TransportKeys(playing, folder || earlier != null, back, fwd, size, tint, folder,
        prev = { m?.sendCustomCommand(PlaybackService.PREVIOUS, android.os.Bundle.EMPTY) }, rewind = { m?.seekBack() },
        toggle = { App.it.link.toggle(id) }, forward = { m?.seekForward() }, next = { m?.sendCustomCommand(PlaybackService.NEXT, android.os.Bundle.EMPTY) })
}

/** The player's row of buttons, for whichever player they work: this phone's, or a television's. */
@Composable
fun TransportKeys(playing: Boolean, canBack: Boolean, back: Int, fwd: Int, size: Int, tint: Color, folder: Boolean,
                  prev: () -> Unit, rewind: () -> Unit, toggle: () -> Unit, forward: () -> Unit, next: () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(prev, Modifier.size(56.dp), enabled = canBack) {
                Icon(Icons.Default.SkipPrevious, if (folder) "Previous" else "Previous episode", Modifier.size(34.dp), if (canBack) tint else tint.copy(alpha = 0.38f))
            }
            Text("Previous", style = MaterialTheme.typography.labelSmall, color = if (canBack) tint else tint.copy(alpha = 0.38f))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { IconButton(rewind, Modifier.size(56.dp)) { Icon(Icons.Default.FastRewind, "Back $back seconds", Modifier.size(34.dp), tint) }; Text("${back}s", style = MaterialTheme.typography.labelSmall, color = tint) }
        FilledIconButton(toggle, Modifier.size(size.dp)) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(36.dp)) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { IconButton(forward, Modifier.size(56.dp)) { Icon(Icons.Default.FastForward, "Forward $fwd seconds", Modifier.size(34.dp), tint) }; Text("${fwd}s", style = MaterialTheme.typography.labelSmall, color = tint) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { IconButton(next, Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, if (folder) "Next" else "Next in queue", Modifier.size(34.dp), tint) }; Text("Next", style = MaterialTheme.typography.labelSmall, color = tint) }
    }
}

@Composable
fun SpeedRow(m: MediaController?) {
    val all by App.it.prefs.speed.flow.collectAsState()
    val own by Now.speed.collectAsState()
    SpeedChips(if (own > 0) own else all) { m?.playbackParameters = PlaybackParameters(it) }
}

@Composable
fun SpeedChips(speed: Float, pick: (Float) -> Unit) {
    val scroll = rememberScrollState()
    val i = PlaybackService.SPEEDS.indexOfFirst { abs(it - speed) < 0.01f }
    // Keep the chosen speed in view.
    LaunchedEffect(scroll.maxValue) { if (i >= 0) scroll.scrollTo(scroll.maxValue * i / (PlaybackService.SPEEDS.size - 1)) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), Arrangement.spacedBy(8.dp)) {
        PlaybackService.SPEEDS.forEach { v ->
            FilterChip(abs(v - speed) < 0.01f, { pick(v) }, { Text(PlayerWidget.speedText(v)) },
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
 * Whether video fills the screen. [AUTO] fills it when the phone is sideways. A double-tap fills it
 * in any orientation ([FULL]) or leaves it ([WINDOW]); the app never turns the screen by itself.
 */
private enum class ScreenMode { AUTO, FULL, WINDOW }

private class ScreenState {
    var mode by mutableStateOf(ScreenMode.AUTO)
    fun enter() { mode = ScreenMode.FULL }
    /** Sideways, stay windowed until the phone is upright again; upright, simply follow rotation. */
    fun leave(land: Boolean) { mode = if (land) ScreenMode.WINDOW else ScreenMode.AUTO }
}

@Composable
private fun rememberScreenMode(land: Boolean): ScreenState {
    val s = remember { ScreenState() }
    LaunchedEffect(land) { if (!land && s.mode == ScreenMode.WINDOW) s.mode = ScreenMode.AUTO }
    return s
}

/** A very small collapse arrow with a full-size touch area. */
@Composable
fun TinyCollapse(label: String, tint: Color, back: Color, modifier: Modifier = Modifier, click: () -> Unit) =
    Box(modifier.size(40.dp).clickable(remember { MutableInteractionSource() }, null, onClickLabel = label, onClick = click).semantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.size(18.dp).background(back, CircleShape), Alignment.Center) { Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(14.dp), tint) }
    }

/**
 * Video goes to a TextureView. A SurfaceView lost its picture now and then when the layout switched or
 * the phone turned, and stayed black until the screen went off and on. A texture survives resizing,
 * and each view still takes the player again once it has settled, so the last view shown wins. Keyed
 * on the controller: a new one after the app comes back must be given the view, or it shows nothing.
 */
@Composable
private fun VideoSurface(m: MediaController, modifier: Modifier) = key(m) { AndroidView({ c ->
    TextureView(c).apply {
        val claim = Runnable { if (isAvailable) { m.clearVideoSurface(); m.setVideoTextureView(this) } }
        m.setVideoTextureView(this)
        addOnLayoutChangeListener { v, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) { v.removeCallbacks(claim); v.postDelayed(claim, 300) } }
        post { postDelayed(claim, 300) }
    }
}, modifier, onRelease = { m.clearVideoTextureView(it) }) }

@Composable
private fun darkScheme(): ColorScheme {
    val c = LocalContext.current
    val p = App.it.prefs
    return remember { Themes.scheme(c, p.theme.value, true, p.black.value) }
}

@Composable
private fun Video(m: MediaController, modifier: Modifier, onTap: (() -> Unit)? = null, collapse: (() -> Unit)? = null, onDouble: () -> Unit) {
    var ratio by remember { mutableFloatStateOf(ratio(m.videoSize)) }
    DisposableEffect(m) {
        val l = object : Player.Listener { override fun onVideoSizeChanged(v: VideoSize) { ratio = ratio(v) } }
        m.addListener(l)
        onDispose { m.removeListener(l) }
    }
    val tap by rememberUpdatedState(onTap)
    val double by rememberUpdatedState(onDouble)
    Box(modifier, Alignment.Center) {
        Box(Modifier.aspectRatio(ratio)) {
        VideoSurface(m, Modifier.fillMaxSize().background(Color.Black).semantics { contentDescription = "Video" }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { double() }, onTap = { tap?.invoke() }) })
        if (collapse != null) TinyCollapse("Collapse video", Color.White, Color(0x88000000), Modifier.align(Alignment.BottomEnd), collapse)
        }
    }
}

private fun ratio(v: VideoSize) = if (v.width > 0 && v.height > 0) v.width * v.pixelWidthHeightRatio / v.height else 16 / 9f

@Composable
private fun FullVideo(m: MediaController, pos: Long, dur: Long, playing: Boolean, id: Long, nav: Nav, controls: MutableState<Boolean>, video: @Composable () -> Unit, leave: () -> Unit) {
    val dismiss = LocalDismiss.current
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
        // Always there, so one tap collapses even while the other controls are hidden.
        val spot by App.it.prefs.collapse.flow.collectAsState()
        if (spot != Collapse.OFF) TinyCollapse("Collapse player", Color.White, Color(0x66000000), Modifier.align(if (spot == Collapse.LEFT) Alignment.BottomStart else Alignment.BottomEnd).navigationBarsPadding().padding(4.dp), dismiss)
        // Over video the controls use the dark version of the theme.
        if (show) MaterialTheme(darkScheme()) {
            Box(Modifier.fillMaxSize().background(Color(0x77000000)))
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                IconButton(dismiss, Modifier.align(Alignment.TopStart).padding(16.dp)) { Icon(Icons.Default.KeyboardArrowDown, "Close player") }
                Box(Modifier.width(360.dp)) { Transport(m, playing, id, 64, Color.White) }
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
            if (!r.e.local) IconButton({ share(c, r) }) { Icon(Icons.Default.Share, "Share") } })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.clickable { nav.go("feed/${r.e.feedId}") }, verticalAlignment = Alignment.CenterVertically) {
                FeedArt(r.e.feedId, r.artVersion, Modifier.size(64.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(r.feedTitle, color = MaterialTheme.colorScheme.primary)
                    Text(listOfNotNull(if (r.e.local) null else day(r.e.pubDate), length(r.e.durationMs).takeIf { r.e.durationMs > 0 }, r.e.author.takeIf { it.isNotEmpty() }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(r.e.title, style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button({ App.it.link.toggle(id) }) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(if (playing) "Pause" else if (r.e.ready) "Play" else "Stream") }
                if (!r.e.ready) RowButton(r, false)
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
