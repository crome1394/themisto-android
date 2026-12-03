package app.crome1394.themisto.data

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import java.io.File

/**
 * Folders of the user's own files shown as podcasts. Each file is an episode whose guid is its path
 * inside the folder, so a file moved within the folder counts as a new one and a vanished file goes.
 */
object Folders {
    private val AUDIO = setOf("mp3", "flac", "m4a", "m4b", "aac", "ogg", "oga", "opus", "wav")
    private val VIDEO = setOf("mp4", "m4v", "webm", "mkv", "3gp")
    private val COVERS = listOf("cover", "folder", "front", "album")

    fun url(dir: File): String = Uri.fromFile(dir).toString()
    fun dir(f: Feed) = File(Uri.parse(f.url).path.orEmpty())

    /** The path of a folder picked in Android's folder picker, on the phone or a memory card. */
    fun path(tree: Uri): File? = runCatching {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val vol = id.substringBefore(':'); val rel = id.substringAfter(':', "")
        File(if (vol.equals("primary", true)) Environment.getExternalStorageDirectory() else File("/storage", vol), rel)
    }.getOrNull()

    class Found(val rel: String, val file: File) { val video get() = file.extension.lowercase() in VIDEO }

    /** Playable files under [root], skipping hidden files and folders. */
    fun list(root: File): List<Found> = root.walkTopDown()
        .onEnter { it == root || !it.name.startsWith(".") }
        .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase().let { x -> x in AUDIO || x in VIDEO } }
        .map { Found(it.relativeTo(root).invariantSeparatorsPath, it) }.toList()

    /** The subfolder a file is in, relative to the folder; "" for files at the top. */
    fun section(rel: String) = rel.substringBeforeLast('/', "")

    fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase())
        ?: if (f.extension.lowercase() in VIDEO) "video/*" else "audio/*"

    class Tags(val title: String, val artist: String, val track: Int, val durationMs: Long)

    /** What the file says about itself; the file name stands in for a missing title. */
    fun tags(f: File): Tags {
        val m = MediaMetadataRetriever()
        return try {
            m.setDataSource(f.path)
            fun k(key: Int) = m.extractMetadata(key)?.trim().orEmpty()
            Tags(k(MediaMetadataRetriever.METADATA_KEY_TITLE).ifEmpty { f.nameWithoutExtension },
                k(MediaMetadataRetriever.METADATA_KEY_ARTIST).ifEmpty { k(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) },
                // "3/12" or "3".
                k(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).substringBefore('/').toIntOrNull() ?: 0,
                k(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0)
        } catch (e: Exception) {
            Tags(f.nameWithoutExtension, "", 0, 0)
        } finally { runCatching { m.release() } }
    }

    /** A cover.jpg, folder.png or the like at the top of the folder: the folder's own picture. */
    fun cover(root: File): ByteArray? = root.listFiles()
        ?.filter { f -> f.isFile && f.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp") && COVERS.any { f.nameWithoutExtension.equals(it, true) } }
        ?.minByOrNull { f -> COVERS.indexOfFirst { f.nameWithoutExtension.equals(it, true) } }
        ?.let { runCatching { it.readBytes() }.getOrNull() }

    /** The picture embedded in a file, if any. */
    fun picture(f: File): ByteArray? {
        val m = MediaMetadataRetriever()
        return try { m.setDataSource(f.path); m.embeddedPicture } catch (_: Exception) { null } finally { runCatching { m.release() } }
    }

    /** Folder order: files at the top first, then each subfolder; by track number, then by name with numbers as numbers. */
    fun order(rows: List<Row>): List<Row> = rows.sortedWith(
        compareBy<Row, String>(Sort.Natural) { section(it.e.guid) }
            .thenBy { if (it.e.track > 0) it.e.track else Int.MAX_VALUE }
            .thenBy(Sort.Natural) { it.e.guid.substringAfterLast('/') })

    fun collapsed(f: Feed): Set<String> = f.collapsed.split('\n').filter { it.isNotEmpty() }.toSet()

    /**
     * What plays after [id] in its folder: the next file not in a collapsed subfolder, or the first
     * again when the folder repeats. The one playing may itself be in a collapsed subfolder.
     */
    fun next(rows: List<Row>, id: Long, f: Feed): Long? = step(order(rows), id, f)

    /** What plays before [id]: the same rules backwards, so repeat goes round to the last file. */
    fun previous(rows: List<Row>, id: Long, f: Feed): Long? = step(order(rows).reversed(), id, f)

    private fun step(all: List<Row>, id: Long, f: Feed): Long? {
        val hidden = collapsed(f)
        val i = all.indexOfFirst { it.e.id == id }
        val after = all.drop(i + 1).firstOrNull { section(it.e.guid) !in hidden }
        return after?.e?.id ?: if (f.loop) all.firstOrNull { section(it.e.guid) !in hidden }?.e?.id else null
    }
}
