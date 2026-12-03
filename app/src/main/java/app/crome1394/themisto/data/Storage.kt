package app.crome1394.themisto.data

import android.os.Build
import android.os.Environment
import java.io.File
import java.time.Instant
import java.time.ZoneId

/** The Themisto folder beside Download and Documents, which Files and other apps can see. */
object Storage {
    fun root() = File(Environment.getExternalStorageDirectory(), "Themisto")

    /** Android 11 and later let an app make its own top-level folder only with All files access. */
    fun shared() = Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    /** Makes the folder, with a .nomedia file so music and gallery apps leave the episodes out of their libraries. */
    fun prepare() {
        val r = root()
        r.mkdirs()
        File(r, ".nomedia").let { if (!it.exists()) runCatching { it.createNewFile() } }
    }

    /** A name that's safe on any file system: no slashes, colons and the like, no leading or trailing dots. */
    fun clean(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trim('.').trim().take(80)

    fun day(t: Long) = if (t > 0) Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate().toString() else ""
}
