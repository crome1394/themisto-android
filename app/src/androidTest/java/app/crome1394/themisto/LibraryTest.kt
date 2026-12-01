package app.crome1394.themisto

import android.content.ComponentName
import android.support.v4.media.MediaBrowserCompat
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.crome1394.themisto.data.Episode
import app.crome1394.themisto.data.Feed
import app.crome1394.themisto.play.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Browses the library the way a car does. Run on an emulator: it adds and removes a feed. */
@RunWith(AndroidJUnit4::class)
class LibraryTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun browse() = runBlocking {
        val repo = App.it.repo
        val feed = repo.feeds.insert(Feed(url = "http://test.invalid/" + System.nanoTime(), title = "Test feed"))
        repo.setArt(feed, app.crome1394.themisto.data.Art.letter("T"), 0)
        val ep = repo.episodes.insert(Episode(feedId = feed, guid = "g", title = "Zebra crossing", pubDate = 1, mediaUrl = "http://test.invalid/a.mp3", mime = "audio/mpeg", video = false))
        repo.enqueue(ep)
        try {
            withContext(Dispatchers.Main) {
                val b = MediaBrowser.Builder(c, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync().await()
                val root = b.getLibraryRoot(null).await().value!!
                val tabs = b.getChildren(root.mediaId, 0, 50, null).await().value!!
                assertEquals(listOf("Queue", "Inbox", "Podcasts", "Downloads"), tabs.map { it.mediaMetadata.title.toString() })
                assertTrue(b.getChildren("queue", 0, 50, null).await().value!!.any { it.mediaId == "ep:$ep" && it.mediaMetadata.isPlayable == true })
                val tile = b.getChildren("feeds", 0, 50, null).await().value!!.single { it.mediaId == "feed:$feed" }
                c.contentResolver.openInputStream(tile.mediaMetadata.artworkUri!!)!!.use { assertEquals(0x89, it.read()) }
                assertEquals("ep:$ep", b.getChildren("feed:$feed", 0, 50, null).await().value!!.single().mediaId)
                assertTrue(b.getSearchResult("zebra", 0, 10, null).await().value!!.any { it.mediaId == "ep:$ep" })
                b.release()
            }
            // Android Auto still connects through the older browser protocol.
            val done = java.util.concurrent.CompletableFuture<List<String>>()
            withContext(Dispatchers.Main) {
                lateinit var old: MediaBrowserCompat
                old = MediaBrowserCompat(c, ComponentName(c, PlaybackService::class.java), object : MediaBrowserCompat.ConnectionCallback() {
                    override fun onConnected() {
                        old.subscribe(old.root, object : MediaBrowserCompat.SubscriptionCallback() {
                            override fun onChildrenLoaded(p: String, l: MutableList<MediaBrowserCompat.MediaItem>) { done.complete(l.map { it.description.title.toString() }); old.disconnect() }
                        })
                    }
                    override fun onConnectionFailed() { done.completeExceptionally(AssertionError("refused")) }
                }, null)
                old.connect()
            }
            assertEquals(listOf("Queue", "Inbox", "Podcasts", "Downloads"), withContext(Dispatchers.IO) { done.get(10, java.util.concurrent.TimeUnit.SECONDS) })
        } finally { repo.unsubscribe(feed) }
    }
}
