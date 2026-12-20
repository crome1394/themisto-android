package app.crome1394.themisto

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.room.Room
import app.crome1394.themisto.data.*
import app.crome1394.themisto.play.PlayerLink
import app.crome1394.themisto.work.Work
import kotlinx.coroutines.*

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var prefs: Prefs; private set
    lateinit var repo: Repo; private set
    val link by lazy { PlayerLink(this) }
    /** The phone as a remote for Themisto on a television. */
    val remote by lazy { app.crome1394.themisto.remote.TvRemote(this) }

    override fun onCreate() {
        super.onCreate()
        it = this
        prefs = Prefs(this)
        repo = Repo(this, Room.databaseBuilder(this, Db::class.java, "themisto.db").build(), prefs)
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CH_DOWNLOAD, "Downloads", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_NEW, "New episodes", NotificationManager.IMPORTANCE_DEFAULT),
        ))
        Work.scheduleRefresh(this, prefs.refreshHours.value, replace = false)
        scope.launch { repo.moveDownloads() }
    }

    companion object {
        const val CH_DOWNLOAD = "downloads"
        const val CH_NEW = "new"
        lateinit var it: App; private set
    }
}
