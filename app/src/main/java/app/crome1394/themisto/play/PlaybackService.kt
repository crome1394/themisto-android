package app.crome1394.themisto.play

import android.app.PendingIntent
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.*
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.*
import app.crome1394.themisto.App
import app.crome1394.themisto.MainActivity
import app.crome1394.themisto.R
import app.crome1394.themisto.data.Art
import app.crome1394.themisto.data.Dl
import app.crome1394.themisto.data.Feed
import app.crome1394.themisto.data.Row
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import java.io.File

/** Sleep timer shared between the player screen and the service, which run in one process. */
object Sleep {
    const val OFF = 0L
    const val END_OF_EPISODE = -1L
    /** A wall-clock time, [END_OF_EPISODE] or [OFF]. */
    val at = kotlinx.coroutines.flow.MutableStateFlow(OFF)
}

/**
 * The player holds one episode at a time. The queue lives in the database and is read when an
 * episode ends, so reordering it never has to be mirrored into the player.
 */
class PlaybackService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repo get() = App.it.repo
    private val prefs get() = App.it.prefs
    private lateinit var exo: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private var ticker: Job? = null

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpDataSource.Factory(repo.http)
        exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(prefs.skipBack.value * 1000L)
            .setSeekForwardIncrementMs(prefs.skipForward.value * 1000L)
            .build()
        exo.setPlaybackSpeed(prefs.speed.value)
        offload(true)
        exo.addListener(listener)
        session = MediaLibrarySession.Builder(this, SkipPlayer(exo), Library())
            .setSessionActivity(PendingIntent.getActivity(this, 0, MainActivity.intent(this, "player"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setMediaButtonPreferences(buttons())
            .build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_themisto) })
        // After this long paused the service leaves the foreground and Android soon stops it, taking
        // the controls out of the notification shade. Media3's 10 minutes is short for a podcast break;
        // a paused player holds no wake lock, so waiting costs nothing.
        setForegroundServiceTimeoutMs(PAUSED_CONTROLS_MS)
        scope.launch {
            appShown.collectLatest { n ->
                // A rotation swaps surfaces; don't drop the picture for that moment.
                if (n == 0) delay(700)
                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, n == 0).build()
            }
        }
        scope.launch { prefs.skipBack.flow.collect { exo.setSeekBackIncrementMs(it * 1000L) } }
        scope.launch { prefs.skipForward.flow.collect { exo.setSeekForwardIncrementMs(it * 1000L) } }
        scope.launch {
            Sleep.at.collect { at ->
                sleepJob?.cancel()
                if (at > 0) sleepJob = scope.launch {
                    // Wall clock, so a paused phone doesn't stretch the timer.
                    while (System.currentTimeMillis() < at) delay((at - System.currentTimeMillis()).coerceIn(50, 5000))
                    exo.pause(); Sleep.at.value = Sleep.OFF
                }
            }
        }
    }

    private var sleepJob: Job? = null

    /**
     * Lets the audio chip decode while the main processor sleeps, where the phone supports it. Not
     * for video episodes: showing the picture forces audio off the chip and hiding it moves it back,
     * and each move rebuilds the audio output with a gap of most of a second.
     */
    private fun offload(on: Boolean) {
        val mode = if (on) TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        if (exo.trackSelectionParameters.audioOffloadPreferences.audioOffloadMode == mode) return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setAudioOffloadPreferences(
            TrackSelectionParameters.AudioOffloadPreferences.Builder().setAudioOffloadMode(mode).setIsSpeedChangeSupportRequired(true).build()).build()
    }

    override fun onGetSession(info: MediaSession.ControllerInfo) = session

    /**
     * Swiping the app out of Recents stops a paused player by default, which takes the controls
     * out of the notification shade. Keep them while an episode is loaded.
     */
    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        if (exo.currentMediaItem == null) super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        save()
        Sleep.at.value = Sleep.OFF
        publish(playing = false)
        scope.cancel()
        session.release()
        exo.release()
        super.onDestroy()
    }

    private fun buttons(): ImmutableList<CommandButton> = ImmutableList.of(
        CommandButton.Builder(CommandButton.ICON_SKIP_BACK).setDisplayName("Skip back").setPlayerCommand(Player.COMMAND_SEEK_BACK).setSlots(CommandButton.SLOT_BACK).build(),
        CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD).setDisplayName("Skip forward").setPlayerCommand(Player.COMMAND_SEEK_FORWARD).setSlots(CommandButton.SLOT_FORWARD).build(),
        CommandButton.Builder(CommandButton.ICON_NEXT).setDisplayName("Next in queue").setSessionCommand(NEXT).setSlots(CommandButton.SLOT_OVERFLOW).build(),
        CommandButton.Builder(CommandButton.ICON_PLAYBACK_SPEED).setDisplayName("Speed").setSessionCommand(SPEED).setSlots(CommandButton.SLOT_OVERFLOW).build(),
    )

    // ---- Position, queue and state

    private fun currentId() = exo.currentMediaItem?.mediaId?.let(::episodeId)

    private fun save() {
        val id = currentId() ?: return
        val pos = exo.currentPosition
        if (exo.playbackState == Player.STATE_READY || exo.playbackState == Player.STATE_BUFFERING) App.it.scope.launch { repo.episodes.position(id, pos) }
    }

    /**
     * Tells the mini player and widget what's loaded. An empty player (a fresh service that never
     * got an episode) keeps the remembered one paused; only [clear] forgets it, after the last episode ends.
     */
    private fun publish(playing: Boolean = exo.isPlaying || (exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING), clear: Boolean = false) {
        val id = currentId()
        if (id == null && !clear) {
            val s = Now.load(this)
            if (s.playing) Now.update(this, s.id.takeIf { it != 0L }, false, s.pos, s.dur)
            return
        }
        Now.update(this, id, playing, exo.currentPosition, exo.duration.coerceAtLeast(0))
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            val id = item?.mediaId?.let(::episodeId)
            if (id != null) App.it.scope.launch { repo.started(id) }
            publish()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            val id = old.mediaItem?.mediaId?.let(::episodeId) ?: return
            if (old.mediaItem?.mediaId != new.mediaItem?.mediaId) {
                // Skipped away before the end: keep the place. After the end the position was reset already.
                if (id != finished) { val p = old.positionMs; App.it.scope.launch { repo.episodes.position(id, p) } }
            } else save()
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            ticker?.cancel()
            if (playing) {
                finished = null
                ticker = scope.launch { while (true) { delay(15_000); save(); publish() } }
            } else save()
            publish()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) {
                val id = currentId(); val d = exo.duration
                if (id != null && d > 0) App.it.scope.launch { repo.episodes.duration(id, d) }
                if (id != null && d > 0) armOutro(id, d)
            }
            if (state == Player.STATE_ENDED && currentId() != null) ended()
            publish()
        }

        override fun onPlaybackParametersChanged(p: PlaybackParameters) {
            Now.speed.value = p.speed
            val f = feed
            if (f != null && f.speed > 0) { feed = f.copy(speed = p.speed); App.it.scope.launch { repo.feeds.speed(f.id, p.speed) } }
            else prefs.speed.value = p.speed
            publish()
        }
    }

    private var finished: Long? = null

    /** The playing episode's feed, for its speed and what to skip. */
    private var feed: Feed? = null
    private var outroFor: Long? = null

    private suspend fun adopt(r: Row) {
        val f = repo.feeds.get(r.e.feedId)
        feed = f
        outroFor = null
        offload(!r.e.video)
        exo.setPlaybackSpeed(f?.speed?.takeIf { it > 0 } ?: prefs.speed.value)
    }

    private fun armOutro(id: Long, duration: Long) {
        val cut = (feed?.outroSec ?: 0) * 1000L
        if (cut <= 0 || outroFor == id || duration < cut * 2) return
        outroFor = id
        exo.createMessage { _, _ -> if (currentId() == id) ended() }.setPosition(duration - cut).setLooper(mainLooper).setDeleteAfterDelivery(true).send()
    }

    private fun ended() {
        val id = currentId() ?: return
        if (id == finished) return
        finished = id
        val sleep = Sleep.at.value == Sleep.END_OF_EPISODE
        if (sleep) Sleep.at.value = Sleep.OFF
        scope.launch {
            val next = if (!sleep) repo.nextAfter(id, queue = prefs.playNext.value) else null
            repo.markPlayed(id, true)
            if (next != null) play(next) else { exo.stop(); exo.clearMediaItems(); publish(clear = true) }
        }
    }

    private suspend fun play(id: Long) {
        val row = repo.episodes.row(id) ?: return
        adopt(row)
        exo.setMediaItem(item(row), start(row))
        exo.prepare()
        exo.play()
    }

    private fun skipToNext() { scope.launch { repo.nextAfter(currentId())?.let { save(); play(it) } } }

    /**
     * In a folder: a few seconds in, back to the start, otherwise the file before. A podcast goes back
     * to the unfinished episode played before it, where it was left; it never loses its own place.
     */
    private fun skipToPrevious() {
        val id = currentId()
        scope.launch {
            if (repo.inFolder(id)) {
                if (exo.currentPosition > 3000) exo.seekTo(0)
                else repo.previousBefore(id)?.let { save(); play(it) } ?: exo.seekTo(0)
            } else repo.episodes.before(id ?: 0).first()?.let { save(); play(it) }
        }
    }

    /**
     * Headset and steering-wheel "next" and "previous" skip within the episode, so a stray press
     * never drops an episode. Moving on in the queue is its own button.
     */
    private class SkipPlayer(private val p: Player) : ForwardingSimpleBasePlayer(p) {
        override fun getState(): State {
            val s = super.getState()
            val cmds = s.availableCommands.buildUpon().addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS).build()
            return s.buildUpon().setAvailableCommands(cmds).build()
        }

        override fun handleSeek(index: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            when (seekCommand) {
                COMMAND_SEEK_TO_NEXT -> p.seekForward()
                COMMAND_SEEK_TO_PREVIOUS -> p.seekBack()
                else -> return super.handleSeek(index, positionMs, seekCommand)
            }
            return Futures.immediateVoidFuture()
        }
    }

    // ---- Media items

    private fun item(r: Row): MediaItem {
        val file = r.e.dlFile.takeIf { r.e.dlState == Dl.DONE }?.let(::File)?.takeIf { it.exists() }
        return MediaItem.Builder().setMediaId("ep:${r.e.id}")
            .setUri(if (file != null) Uri.fromFile(file) else r.e.mediaUrl.toUri())
            .setMediaMetadata(meta(r)).build()
    }

    private fun meta(r: Row) = MediaMetadata.Builder().setTitle(r.e.title).setArtist(r.feedTitle)
        .setArtworkUri(Art.uri(r)).setIsBrowsable(false).setIsPlayable(true)
        .setMediaType(if (r.e.video) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
        .apply { if (r.e.durationMs > 0) setDurationMs(r.e.durationMs) }.build()

    private fun start(r: Row) = if (r.e.durationMs > 0 && r.e.positionMs > r.e.durationMs - 5000) intro() else r.e.positionMs.takeIf { it > 0 } ?: intro()
    private fun intro() = (feed?.introSec ?: 0) * 1000L

    private suspend fun single(id: Long?): MediaSession.MediaItemsWithStartPosition {
        val r = id?.let { repo.episodes.row(it) } ?: throw UnsupportedOperationException("Nothing to play")
        adopt(r)
        return MediaSession.MediaItemsWithStartPosition(listOf(item(r)), 0, start(r))
    }

    private inner class Library : MediaLibrarySession.Callback {
        override fun onConnect(s: MediaSession, c: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val d = super.onConnect(s, c)
            return MediaSession.ConnectionResult.accept(d.availableSessionCommands.buildUpon().add(NEXT).add(PREVIOUS).add(SPEED).build(), d.availablePlayerCommands)
        }

        override fun onCustomCommand(s: MediaSession, c: MediaSession.ControllerInfo, cmd: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            when (cmd.customAction) {
                NEXT.customAction -> skipToNext()
                PREVIOUS.customAction -> skipToPrevious()
                SPEED.customAction -> exo.setPlaybackSpeed(SPEEDS.firstOrNull { it > exo.playbackParameters.speed + 0.01f && it <= 2f } ?: 1f)
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onSetMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>, index: Int, pos: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val m = items.firstOrNull()
            val q = m?.requestMetadata?.searchQuery
            val id = m?.mediaId?.let(::episodeId)
                ?: q?.takeIf { it.isNotBlank() }?.let { repo.episodes.search(it).let { l -> l.firstOrNull { r -> !r.e.played } ?: l.firstOrNull() }?.e?.id }
                ?: resumeId()
            single(id)
        }

        override fun onPlaybackResumption(s: MediaSession, c: MediaSession.ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future { single(resumeId()) }

        private suspend fun resumeId() = repo.episodes.lastPlayed()?.e?.id ?: repo.queueRows().first().firstOrNull()?.e?.id

        override fun onGetLibraryRoot(s: MediaLibrarySession, c: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder("root", "Themisto"), params))

        override fun onGetChildren(s: MediaLibrarySession, c: MediaSession.ControllerInfo, parent: String, page: Int, size: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val all = when {
                parent == "root" -> listOf(folder("queue", "Queue", R.drawable.ic_queue), folder("inbox", "Inbox", R.drawable.ic_inbox), folder("feeds", "Podcasts", R.drawable.ic_grid), folder("downloads", "Downloads", R.drawable.ic_download))
                parent == "queue" -> repo.queueRows().first().map(::playable)
                parent == "inbox" -> repo.inboxRows().first().map(::playable)
                parent == "downloads" -> repo.episodes.downloads().first().filter { it.e.dlState == Dl.DONE }.map(::playable)
                parent == "feeds" -> repo.feeds.all(prefs.gridByName.value).map { f -> folder("feed:${f.id}", f.title, art = Art.uri(f.id, f.artVersion)) }
                parent.startsWith("feed:") -> repo.episodes.forFeed(parent.substringAfter(':').toLong()).first().take(100).map(::playable)
                else -> emptyList()
            }
            LibraryResult.ofItemList(ImmutableList.copyOf(page(all, page, size)), params)
        }

        override fun onGetItem(s: MediaLibrarySession, c: MediaSession.ControllerInfo, id: String): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            episodeId(id)?.let { repo.episodes.row(it) }?.let { LibraryResult.ofItem(playable(it), null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(s: MediaLibrarySession, c: MediaSession.ControllerInfo, q: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> = scope.future {
            s.notifySearchResultChanged(c, q, repo.episodes.search(q).size, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(s: MediaLibrarySession, c: MediaSession.ControllerInfo, q: String, page: Int, size: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            LibraryResult.ofItemList(ImmutableList.copyOf(page(repo.episodes.search(q).map(::playable), page, size)), params)
        }

        private fun page(l: List<MediaItem>, page: Int, size: Int) = l.drop((page.toLong() * size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).take(size)
        private fun playable(r: Row) = MediaItem.Builder().setMediaId("ep:${r.e.id}").setMediaMetadata(meta(r)).build()
        private fun folder(id: String, title: String, icon: Int? = null, art: Uri? = null) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS)
                .setArtworkUri(art ?: icon?.let { "android.resource://$packageName/$it".toUri() }).build()).build()
    }

    companion object {
        val NEXT = SessionCommand("themisto.NEXT", Bundle.EMPTY)
        val PREVIOUS = SessionCommand("themisto.PREVIOUS", Bundle.EMPTY)
        val SPEED = SessionCommand("themisto.SPEED", Bundle.EMPTY)
        const val PAUSED_CONTROLS_MS = 60 * 60_000L
        val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
        fun episodeId(mediaId: String) = mediaId.takeIf { it.startsWith("ep:") }?.substring(3)?.toLongOrNull()
    }
}
