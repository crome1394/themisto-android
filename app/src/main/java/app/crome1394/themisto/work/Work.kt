package app.crome1394.themisto.work

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import app.crome1394.themisto.App
import app.crome1394.themisto.MainActivity
import app.crome1394.themisto.R
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object Work {
    private const val ID = "episode"

    fun startDownload(c: Context, id: Long, mobile: Boolean) {
        val w = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(ID to id))
            .setConstraints(Constraints.Builder()
                .setRequiredNetworkType(if (mobile) NetworkType.CONNECTED else NetworkType.UNMETERED)
                .setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork("dl-$id", ExistingWorkPolicy.REPLACE, w)
    }

    fun stopDownload(c: Context, id: Long) { WorkManager.getInstance(c).cancelUniqueWork("dl-$id") }

    /** Re-queues waiting downloads, e.g. after the Wi-Fi-only setting changes. */
    suspend fun requeue(c: Context) {
        val a = App.it
        for (id in a.repo.episodes.waiting()) startDownload(c, id, a.prefs.mobileDownloads.value)
    }

    fun scheduleRefresh(c: Context, hours: Int, replace: Boolean) {
        val wm = WorkManager.getInstance(c)
        if (hours == 0) { wm.cancelUniqueWork("refresh"); return }
        val w = PeriodicWorkRequestBuilder<RefreshWorker>(hours.toLong(), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (App.it.prefs.refreshWifi.value) NetworkType.UNMETERED else NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork("refresh", if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP, w)
    }

    fun episode(d: Data) = d.getLong(ID, 0)
}

class RefreshWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val fresh = App.it.repo.refreshAll()
        App.it.repo.trimAll()
        if (fresh.isNotEmpty() && App.it.prefs.notifyNew.value) {
            val open = PendingIntent.getActivity(applicationContext, 1, MainActivity.intent(applicationContext, "inbox"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(applicationContext, App.CH_NEW)
                .setSmallIcon(R.drawable.ic_themisto)
                .setContentTitle(if (fresh.size == 1) "New episode" else "${fresh.size} new episodes")
                .setContentText(fresh.joinToString(", "))
                .setStyle(NotificationCompat.BigTextStyle().bigText(fresh.take(6).joinToString("\n")))
                .setContentIntent(open).setAutoCancel(true).build()
            val nm = NotificationManagerCompat.from(applicationContext)
            if (nm.areNotificationsEnabled()) try { nm.notify(2, n) } catch (_: SecurityException) {}
        }
        return Result.success()
    }
}

class DownloadWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    private val id = Work.episode(inputData)
    private val repo = App.it.repo

    // One worker per episode at a time: after a cancel and quick restart, the new one waits for the
    // old one to finish writing its state.
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try { locks.getOrPut(id) { Mutex() }.withLock { run() } }
        finally { NotificationManagerCompat.from(applicationContext).cancel(noteId) }
    }

    private suspend fun run(): Result = withContext(Dispatchers.IO) {
        val row = repo.episodes.row(id) ?: return@withContext Result.success()
        // Started from the background, Android may refuse a foreground notice; the download then
        // runs in shorter stretches and picks up where it stopped.
        try { setForeground(info(row.e.title, 0, 0)) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        try {
            gate.withPermit {
                if (repo.episodes.dlRun(id) == 0) return@withPermit Result.success()
                fetch(row.e.mediaUrl, row.e.mime, row.e.title)
                Result.success()
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { repo.episodes.dlPause(id) }
            throw e
        } catch (e: Exception) {
            if (e is IOException && e !is Fatal && runAttemptCount < 3) { repo.episodes.dlPause(id); Result.retry() }
            else { repo.episodes.dlFail(id); Result.failure() }
        }
    }

    private class Fatal(m: String) : IOException(m)

    private suspend fun fetch(url: String, mime: String, title: String) {
        val part = repo.partFile(id)
        var have = part.length()
        val req = Request.Builder().url(url).header("Accept-Encoding", "identity")
        if (have > 0) req.header("Range", "bytes=$have-")
        val call = repo.http.newCall(req.build())
        // A blocking read doesn't notice cancellation; closing the call from outside ends it at once.
        val watcher = CoroutineScope(currentCoroutineContext()).launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { r ->
                if (r.code == 416) { part.delete(); throw IOException("Restarting") }
                if (!r.isSuccessful) { val m = "The server answered ${r.code}"; throw if (r.code in 400..499 && r.code != 429) Fatal(m) else IOException(m) }
                if (r.code != 206) have = 0
                val len = r.body.contentLength()
                val total = if (len > 0) have + len else 0
                RandomAccessFile(part, "rw").use { out ->
                    out.setLength(have); out.seek(have)
                    val buf = ByteArray(64 * 1024)
                    var last = 0L
                    val src = r.body.byteStream()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = src.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); have += n
                        val t = System.currentTimeMillis()
                        if (t - last > 1000) {
                            last = t
                            if (repo.episodes.dlProgress(id, have, total) == 0) throw CancellationException("Canceled")
                            notifyProgress(title, have, total)
                        }
                    }
                }
                if (total > 0 && have < total) throw IOException("Connection closed early")
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                    ?: url.substringBefore('?').substringAfterLast('.', "").takeIf { it.length in 2..4 } ?: "mp3"
                currentCoroutineContext().ensureActive()
                val row = repo.episodes.row(id) ?: throw CancellationException("Gone")
                val out = repo.finish(part, row, ext) ?: throw IOException("Couldn't save the file")
                if (repo.episodes.dlDone(id, out.path, have) == 0) out.delete()
                else {
                    if (App.it.prefs.queueDownloads.value) repo.enqueue(id)
                    repo.episodes.row(id)?.let { repo.trim(it.e.feedId) }
                }
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally { watcher.cancel() }
    }

    private fun notifyProgress(title: String, have: Long, total: Long) {
        val nm = NotificationManagerCompat.from(applicationContext)
        if (nm.areNotificationsEnabled()) try { nm.notify(noteId, note(title, have, total)) } catch (_: SecurityException) {}
    }

    private val noteId get() = 1000 + (id % 100000).toInt()

    private fun note(title: String, have: Long, total: Long) = NotificationCompat.Builder(applicationContext, App.CH_DOWNLOAD)
        .setSmallIcon(R.drawable.ic_themisto).setContentTitle(title).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
        .setProgress(100, if (total > 0) (have * 100 / total).toInt() else 0, total <= 0)
        .addAction(0, "Cancel", PendingIntent.getBroadcast(applicationContext, noteId,
            Intent(applicationContext, CancelReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .setContentIntent(PendingIntent.getActivity(applicationContext, 3, MainActivity.intent(applicationContext, "downloads"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .build()

    private fun info(title: String, have: Long, total: Long) = ForegroundInfo(noteId, note(title, have, total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    companion object {
        private val gate = Semaphore(2)
        private val locks = ConcurrentHashMap<Long, Mutex>()
    }
}

class CancelReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val done = goAsync()
        App.it.scope.launch { try { App.it.repo.cancelDownload(i.getLongExtra("id", 0)) } finally { done.finish() } }
    }
}
