package app.crome1394.themisto.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import app.crome1394.themisto.BuildConfig
import java.io.File
import java.io.FileNotFoundException

/**
 * Every feed has exactly one icon file on the phone, whether it came from the feed, the user or a
 * generated letter. The grid, notification, widget and Android Auto all read that file, so nothing
 * is fetched to show an icon.
 */
object Art {
    private const val SIZE = 512
    val COLORS = listOf(0xFF1F4E79, 0xFF0B7A75, 0xFF2E7D32, 0xFF7A8B1F, 0xFFC77700, 0xFFC1440E, 0xFFB3261E, 0xFFAD1457, 0xFF6A3FA0, 0xFF37474F).map { it.toInt() }

    fun file(c: Context, feedId: Long) = File(File(c.filesDir, "art").apply { mkdirs() }, "$feedId.png")
    fun uri(feedId: Long, version: Long): Uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.art/$feedId?v=$version")

    /** [Episode.art] for a file without a cover of its own. */
    const val NONE = "-"
    private const val TRACK = 300

    /** A file's own cover, cached under a hash of the picture so an album's songs share one file. */
    fun track(c: Context, name: String) = File(File(c.filesDir, "covers").apply { mkdirs() }, "$name.jpg")
    fun trackUri(name: String): Uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.art/a$name")
    fun has(e: Episode) = e.art.isNotEmpty() && e.art != NONE

    /** The picture for an episode: its own cover when it has one, else its feed's icon. */
    fun uri(r: Row): Uri = if (has(r.e)) trackUri(r.e.art) else uri(r.e.feedId, r.artVersion)

    /** Caches an embedded cover; its name, or null when the bytes aren't a picture. */
    fun saveTrack(c: Context, bytes: ByteArray): String? {
        val name = java.security.MessageDigest.getInstance("SHA-1").digest(bytes).take(10).joinToString("") { "%02x".format(it) }
        val out = track(c, name)
        if (out.exists()) return name
        val b = decode(bytes, TRACK) ?: return null
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return name.takeIf { tmp.renameTo(out) }
    }

    /** Deletes cached covers no episode uses any more. */
    fun prune(c: Context, used: Set<String>) {
        File(c.filesDir, "covers").listFiles()?.forEach { if (it.nameWithoutExtension !in used) it.delete() }
    }

    /** A folder's icon: a record on a gradient, its label lettered with the folder's initial. */
    fun folder(title: String): Bitmap {
        val h = title.hashCode() and 0x7fffffff
        val a = COLORS[h % COLORS.size]; val b = COLORS[(h / COLORS.size + 3) % COLORS.size].let { if (it == a) COLORS[(h + 5) % COLORS.size] else it }
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val s = SIZE.toFloat(); val cx = s / 2; val cy = s / 2
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, s, s, a, b, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, s, s, p); p.shader = null
        // The disc, with a soft shadow below it.
        p.color = 0x55000000; cv.drawCircle(cx + s * 0.012f, cy + s * 0.022f, s * 0.41f, p)
        p.color = 0xFF16161A.toInt(); cv.drawCircle(cx, cy, s * 0.40f, p)
        // Light sweeping across it, soft at the edges.
        val clear = 0x00FFFFFF; val lit = 0x22FFFFFF
        p.shader = SweepGradient(cx, cy, intArrayOf(clear, lit, clear, clear, lit, clear, clear), floatArrayOf(0f, 0.08f, 0.18f, 0.5f, 0.58f, 0.68f, 1f))
        p.color = Color.BLACK
        cv.drawCircle(cx, cy, s * 0.40f, p); p.shader = null
        // A few grooves, far enough apart to stay lines when the icon is small.
        p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.006f; p.color = 0x24FFFFFF
        for (k in 0 until 5) cv.drawCircle(cx, cy, s * (0.215f + k * 0.04f), p)
        p.style = Paint.Style.FILL
        // The label, in the background's colors.
        p.color = Color.BLACK
        p.shader = LinearGradient(cx - s * 0.17f, cy - s * 0.17f, cx + s * 0.17f, cy + s * 0.17f, a, b, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, s * 0.17f, p); p.shader = null
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = s * 0.16f; p.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        val ch = title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪"
        cv.drawText(ch, cx, cy - (p.ascent() + p.descent()) / 2, p)
        return bmp
    }

    fun letter(title: String): Bitmap = tile(COLORS[(title.hashCode() and 0x7fffffff) % COLORS.size]) { canvas ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = SIZE * 0.5f; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val ch = title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        canvas.drawText(ch, SIZE / 2f, SIZE / 2f - (p.ascent() + p.descent()) / 2, p)
    }

    fun symbol(icon: ImageVector, color: Int): Bitmap = tile(color) { canvas ->
        val scale = SIZE * 0.56f / icon.viewportWidth
        canvas.translate(SIZE * 0.22f, SIZE * 0.22f)
        canvas.scale(scale, scale)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE }
        fun draw(g: VectorGroup) {
            for (n in g) when (n) {
                is VectorPath -> canvas.drawPath(PathParser().addPathNodes(n.pathData).toPath().asAndroidPath(), p)
                is VectorGroup -> draw(n)
            }
        }
        draw(icon.root)
    }

    private fun tile(color: Int, draw: (Canvas) -> Unit): Bitmap =
        Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(color) }.let(draw) }

    /** Decodes at a sane size and crops to a square; null when the bytes aren't an image. */
    fun decode(bytes: ByteArray, size: Int = SIZE): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width; val h = info.size.height
            val scale = (size.toFloat() / minOf(w, h)).coerceAtMost(1f)
            val tw = (w * scale).toInt().coerceAtLeast(1); val th = (h * scale).toInt().coerceAtLeast(1)
            d.setTargetSize(tw, th)
            val side = minOf(tw, th)
            val l = (tw - side) / 2; val t = (th - side) / 2
            d.crop = Rect(l, t, l + side, t + side)
        }
    }.getOrNull()

    fun save(c: Context, feedId: Long, b: Bitmap) {
        val out = file(c, feedId); val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(out)
    }

    fun small(c: Context, feedId: Long, px: Int, e: Episode? = null): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(if (e != null && has(e)) track(c, e.art) else file(c, feedId))) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSize(px, px) }
    }.getOrNull()
}

/** Read-only icons by feed id. Android Auto can only load artwork through a content address. */
class ArtProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = if (uri.lastPathSegment?.startsWith("a") == true) "image/jpeg" else "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val seg = uri.lastPathSegment ?: throw FileNotFoundException()
        // A file's own cover: "a" and the cached picture's name, which is only hex.
        if (seg.startsWith("a") && seg.drop(1).all { it in '0'..'9' || it in 'a'..'f' })
            return ParcelFileDescriptor.open(Art.track(context!!, seg.drop(1)), ParcelFileDescriptor.MODE_READ_ONLY)
        val id = seg.toLongOrNull() ?: throw FileNotFoundException()
        return ParcelFileDescriptor.open(Art.file(context!!, id), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
