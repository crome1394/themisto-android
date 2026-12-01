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
    fun decode(bytes: ByteArray): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width; val h = info.size.height
            val scale = (SIZE.toFloat() / minOf(w, h)).coerceAtMost(1f)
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

    fun small(c: Context, feedId: Long, px: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file(c, feedId))) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSize(px, px) }
    }.getOrNull()
}

/** Read-only icons by feed id. Android Auto can only load artwork through a content address. */
class ArtProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val id = uri.lastPathSegment?.toLongOrNull() ?: throw FileNotFoundException()
        return ParcelFileDescriptor.open(Art.file(context!!, id), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
