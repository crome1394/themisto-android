package app.crome1394.foghorn

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.room.Room
import app.crome1394.foghorn.data.*
import app.crome1394.foghorn.play.PlayerLink
import app.crome1394.foghorn.work.Work
import kotlinx.coroutines.*

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var prefs: Prefs; private set
    lateinit var repo: Repo; private set
    val link by lazy { PlayerLink(this) }

    override fun onCreate() {
        super.onCreate()
        it = this
        prefs = Prefs(this)
        repo = Repo(this, Room.databaseBuilder(this, Db::class.java, "foghorn.db").build(), prefs)
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CH_DOWNLOAD, "Downloads", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_NEW, "New episodes", NotificationManager.IMPORTANCE_DEFAULT),
        ))
        Work.scheduleRefresh(this, prefs.refreshHours.value, replace = false)
    }

    companion object {
        const val CH_DOWNLOAD = "downloads"
        const val CH_NEW = "new"
        lateinit var it: App; private set
    }
}
