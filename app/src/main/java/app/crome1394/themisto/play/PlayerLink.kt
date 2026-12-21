package app.crome1394.themisto.play

import android.content.ComponentName
import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.crome1394.themisto.widget.PlayerWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.guava.await

/** What's playing, kept on disk so the widget and mini player know it before the service starts. */
object Now {
    data class State(val id: Long = 0, val playing: Boolean = false, val pos: Long = 0, val dur: Long = 0)
    val state = MutableStateFlow(State())
    /** The speed in use, which a podcast's own setting may have changed. */
    val speed = MutableStateFlow(0f)
    private var loaded = false

    private fun sp(c: Context) = c.getSharedPreferences("now", Context.MODE_PRIVATE)

    fun load(c: Context): State {
        if (!loaded) {
            loaded = true
            val s = sp(c)
            state.value = State(s.getLong("id", 0), false, s.getLong("pos", 0), s.getLong("dur", 0))
        }
        return state.value
    }

    fun update(c: Context, id: Long?, playing: Boolean, pos: Long, dur: Long) {
        load(c)
        val s = State(id ?: 0, playing, if (id == null) 0 else pos, if (id == null) 0 else dur)
        if (s == state.value) return
        state.value = s
        sp(c).edit { putLong("id", s.id); putLong("pos", s.pos); putLong("dur", s.dur) }
        PlayerWidget.refresh(c)
    }
}

/**
 * How many of the app's screens are visible. With none, the service stops decoding the picture and
 * plays on as audio. Counted per screen rather than per video view: turning the picture back on
 * reloads from the current position, a pause of most of a second, so it mustn't happen on every
 * expand of the mini player.
 */
val appShown = MutableStateFlow(0)

/** The screens' connection to the playback service; open only while a screen is showing. */
class PlayerLink(private val c: Context) {
    val controller = MutableStateFlow<MediaController?>(null)
    val error = MutableStateFlow<String?>(null)
    /**
     * How many screens hold the link. The app and the widget's pop-up player share it, and opening
     * the app from the pop-up stops the pop-up after the app has started: the pop-up's close must
     * not hang up on the app.
     */
    private var users = 0

    suspend fun open() {
        users++
        if (controller.value != null) return
        val m = connect(c)
        if (users == 0 || controller.value != null) { m.release(); return }
        m.addListener(object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) { error.value = "Can't play this episode: ${e.cause?.message ?: e.errorCodeName}" }
        })
        controller.value = m
    }

    fun close() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        // Hand back the video surface first: once released, this controller can't tell the service
        // that its TextureView went away, and the service would keep feeding the decoder a dead
        // surface ("Decoder init failed" on the next video episode).
        controller.value?.run { clearVideoSurface(); release() }
        controller.value = null
    }

    fun play(id: Long) = controller.value?.run {
        if (currentMediaItem?.mediaId != "ep:$id") setMediaItem(MediaItem.Builder().setMediaId("ep:$id").build())
        prepare(); play()
    }

    /** "Play something about…" by voice; an empty query carries on with the last episode. */
    fun playSearch(q: String) = controller.value?.run {
        setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(q).build()).build())
        prepare(); play()
    }

    fun toggle(id: Long) {
        val m = controller.value ?: return
        if (m.currentMediaItem?.mediaId == "ep:$id" && m.playWhenReady && m.playbackState != Player.STATE_IDLE) m.pause() else play(id)
    }

    companion object {
        suspend fun connect(c: Context): MediaController =
            MediaController.Builder(c.applicationContext, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync().await()
    }
}
