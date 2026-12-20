package app.crome1394.themisto.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Where a feed's icon came from. */
object ArtKind { const val LETTER = 0; const val FEED = 1; const val CUSTOM = 2 }

/** Where a feed's new episodes go. */
object Dest { const val INBOX = 0; const val QUEUE = 1; const val NOWHERE = 2 }

/** What a [Feed] is: a podcast feed on the web, or a folder of files on the phone. */
object Kind { const val FEED = 0; const val FOLDER = 1 }

object Dl { const val NONE = 0; const val WAITING = 1; const val RUNNING = 2; const val DONE = 3; const val FAILED = 4; const val CANCELED = 5 }

@Entity(indices = [Index("url", unique = true)])
data class Feed(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val link: String = "",
    val imageUrl: String = "",
    val artKind: Int = ArtKind.LETTER,
    /** Bumped whenever the icon file changes, so caches reload it. */
    val artVersion: Long = 0,
    val etag: String = "",
    val lastModified: String = "",
    val lastRefresh: Long = 0,
    val error: String = "",
    val sort: Int = 0,
    val customTitle: String = "",
    val user: String = "",
    val pass: String = "",
    val updates: Boolean = true,
    val notify: Boolean = true,
    val dest: Int = Dest.INBOX,
    /** Most downloads to keep, as a number of episodes or, with [keepDays], of days back; 0 keeps all. */
    val keep: Int = 0,
    @ColumnInfo(defaultValue = "0") val keepDays: Boolean = false,
    /** 0 uses the speed shared by all podcasts. */
    val speed: Float = 0f,
    val introSec: Int = 0,
    val outroSec: Int = 0,
    @ColumnInfo(defaultValue = "0") val pinInbox: Boolean = false,
    @ColumnInfo(defaultValue = "0") val pinQueue: Boolean = false,
    val autoMode: Int = Auto.OFF,
    val autoInclude: String = "",
    val autoExclude: String = "",
    val autoWhere: Int = AutoRule.TITLE or AutoRule.HOST or AutoRule.NOTES,
    @ColumnInfo(defaultValue = "0") val kind: Int = Kind.FEED,
    /** A folder starts over after its last file. */
    @ColumnInfo(defaultValue = "1") val loop: Boolean = true,
    /** A folder's collapsed subfolders, one relative path per line; playing through skips them. */
    @ColumnInfo(defaultValue = "") val collapsed: String = "",
) {
    val folder get() = kind == Kind.FOLDER
}

@Entity(
    indices = [Index("feedId", "guid", unique = true), Index("inbox"), Index("pubDate"), Index("dlState")],
    foreignKeys = [ForeignKey(Feed::class, ["id"], ["feedId"], onDelete = ForeignKey.CASCADE)],
)
data class Episode(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedId: Long,
    val guid: String,
    val title: String,
    val pubDate: Long,
    val mediaUrl: String,
    val mime: String,
    val video: Boolean,
    val link: String = "",
    /** Who the feed credits for this one episode, which on a shared feed is the host. */
    val author: String = "",
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val played: Boolean = false,
    val inbox: Boolean = false,
    val lastPlayed: Long = 0,
    /** Kept on purpose: playing it never deletes its file. */
    val saved: Boolean = false,
    val dlState: Int = Dl.NONE,
    val dlBytes: Long = 0,
    val dlTotal: Long = 0,
    val dlFile: String = "",
    /** A file's track number from its tags, for a folder's order; 0 when it has none. */
    @ColumnInfo(defaultValue = "0") val track: Int = 0,
    /** A file's own cover: [Art.NONE] when it has none, "" when not looked at yet, else the cached picture's name. */
    @ColumnInfo(defaultValue = "") val art: String = "",
) {
    /** A file in one of the user's folders: never downloaded, and never deleted by Themisto. */
    val local get() = mediaUrl.startsWith("file:")
    /** Plays without the network. */
    val ready get() = local || dlState == Dl.DONE
}

/** Show notes live apart from [Episode] so lists never load them. */
@Entity(foreignKeys = [ForeignKey(Episode::class, ["id"], ["episodeId"], onDelete = ForeignKey.CASCADE)])
data class Notes(@PrimaryKey val episodeId: Long, val html: String)

@Entity(foreignKeys = [ForeignKey(Episode::class, ["id"], ["episodeId"], onDelete = ForeignKey.CASCADE)])
data class QueueItem(@PrimaryKey val episodeId: Long, val pos: Int)

data class Row(
    @Embedded val e: Episode,
    val feedTitle: String,
    val artVersion: Long,
    val queued: Boolean,
    val pinInbox: Boolean = false,
    val pinQueue: Boolean = false,
)

/** The part of [Feed] its settings screen owns, so saving it never undoes a refresh. */
data class FeedSettings(
    val id: Long, val customTitle: String, val user: String, val pass: String, val updates: Boolean, val notify: Boolean,
    val dest: Int, val keep: Int, val keepDays: Boolean, val speed: Float, val introSec: Int, val outroSec: Int,
)

data class Media(val id: Long, val mediaUrl: String)

data class Sample(val title: String, val author: String, val html: String)

/** An episode the auto-download rule may want: [Sample] plus its id. */
data class Candidate(val id: Long, val title: String, val author: String, val html: String)

data class FeedTile(@Embedded val f: Feed, val fresh: Int)

private const val ROW = """SELECT e.*, f.title AS feedTitle, f.artVersion AS artVersion, (q.episodeId IS NOT NULL) AS queued, f.pinInbox AS pinInbox, f.pinQueue AS pinQueue
    FROM Episode e JOIN Feed f ON f.id = e.feedId LEFT JOIN QueueItem q ON q.episodeId = e.id """

@Dao
interface FeedDao {
    @Query("SELECT f.*, (SELECT COUNT(*) FROM Episode e WHERE e.feedId = f.id AND e.inbox = 1) AS fresh FROM Feed f ORDER BY CASE WHEN :byName THEN 0 ELSE f.sort END, f.title COLLATE NOCASE")
    fun tiles(byName: Boolean): Flow<List<FeedTile>>
    @Query("SELECT * FROM Feed ORDER BY CASE WHEN :byName THEN 0 ELSE sort END, title COLLATE NOCASE") suspend fun all(byName: Boolean): List<Feed>
    @Query("SELECT * FROM Feed WHERE id = :id") fun watch(id: Long): Flow<Feed?>
    @Query("SELECT * FROM Feed WHERE id = :id") suspend fun get(id: Long): Feed?
    @Query("SELECT * FROM Feed WHERE url = :url") suspend fun byUrl(url: String): Feed?
    @Query("SELECT COALESCE(MAX(sort), 0) FROM Feed") suspend fun lastSort(): Int
    @Query("UPDATE Feed SET sort = :sort WHERE id = :id") suspend fun sort(id: Long, sort: Int)
    @Transaction
    suspend fun reorder(ids: List<Long>) = ids.forEachIndexed { i, id -> sort(id, i + 1) }
    @Update(entity = Feed::class) suspend fun settings(s: FeedSettings)
    @Query("UPDATE Feed SET pinInbox=:on WHERE id=:id") suspend fun pinInbox(id: Long, on: Boolean)
    @Query("UPDATE Feed SET pinQueue=:on WHERE id=:id") suspend fun pinQueue(id: Long, on: Boolean)
    @Query("UPDATE Feed SET title=:title WHERE id=:id") suspend fun title(id: Long, title: String)
    @Query("UPDATE Feed SET url=:url, etag='', lastModified='' WHERE id=:id") suspend fun url(id: Long, url: String)
    @Query("UPDATE Feed SET speed=:speed WHERE id=:id") suspend fun speed(id: Long, speed: Float)
    @Query("UPDATE Feed SET loop=:on WHERE id=:id") suspend fun loop(id: Long, on: Boolean)
    @Query("UPDATE Feed SET collapsed=:paths WHERE id=:id") suspend fun collapsed(id: Long, paths: String)
    @Query("SELECT * FROM Feed WHERE user <> ''") fun withLogin(): Flow<List<Feed>>
    @Insert suspend fun insert(f: Feed): Long
    @Query("DELETE FROM Feed WHERE id = :id") suspend fun delete(id: Long)
    @Query("UPDATE Feed SET title=:title, author=:author, description=:description, link=:link, imageUrl=:image, etag=:etag, lastModified=:lm, lastRefresh=:now, error='' WHERE id=:id")
    suspend fun refreshed(id: Long, title: String, author: String, description: String, link: String, image: String, etag: String, lm: String, now: Long)
    @Query("UPDATE Feed SET lastRefresh=:now, error=:error WHERE id=:id") suspend fun checked(id: Long, now: Long, error: String)
    @Query("UPDATE Feed SET artKind=:kind, artVersion=:version WHERE id=:id") suspend fun art(id: Long, kind: Int, version: Long)
    @Query("UPDATE Feed SET autoMode=:mode, autoInclude=:include, autoExclude=:exclude, autoWhere=:where WHERE id=:id")
    suspend fun auto(id: Long, mode: Int, include: String, exclude: String, where: Int)
}

@Dao
interface EpisodeDao {
    @Query("$ROW WHERE e.feedId = :feed ORDER BY e.pubDate DESC") fun forFeed(feed: Long): Flow<List<Row>>
    @Query("$ROW WHERE e.inbox = 1 ORDER BY e.pubDate DESC") fun inbox(): Flow<List<Row>>
    @Query("$ROW WHERE q.episodeId IS NOT NULL ORDER BY q.pos") fun queue(): Flow<List<Row>>
    @Query("$ROW WHERE e.dlState IN (1,2,3) ORDER BY (e.dlState = 3), e.pubDate DESC") fun downloads(): Flow<List<Row>>
    @Query("$ROW WHERE e.saved = 1 ORDER BY e.pubDate DESC") fun saved(): Flow<List<Row>>
    @Query("UPDATE Episode SET saved=:on WHERE id=:id") suspend fun setSaved(id: Long, on: Boolean)
    @Query("$ROW WHERE e.id = :id") fun watch(id: Long): Flow<Row?>
    @Query("$ROW WHERE e.id = :id") suspend fun row(id: Long): Row?
    @Query("$ROW WHERE e.title LIKE '%' || :q || '%' OR f.title LIKE '%' || :q || '%' ORDER BY e.pubDate DESC LIMIT 50") suspend fun search(q: String): List<Row>
    @Query("$ROW WHERE e.lastPlayed > 0 AND e.played = 0 ORDER BY e.lastPlayed DESC LIMIT 1") suspend fun lastPlayed(): Row?
    /** The unfinished podcast episode played most recently before [id]. */
    @Query("SELECT id FROM Episode WHERE lastPlayed > 0 AND played = 0 AND id <> :id AND mediaUrl NOT LIKE 'file:%' ORDER BY lastPlayed DESC LIMIT 1")
    fun before(id: Long): Flow<Long?>
    @Query("$ROW LEFT JOIN Notes n ON n.episodeId = e.id WHERE e.title LIKE :like ESCAPE '\\' OR e.author LIKE :like ESCAPE '\\' OR n.html LIKE :like ESCAPE '\\' ORDER BY (e.title LIKE :like ESCAPE '\\') DESC, e.pubDate DESC LIMIT 100")
    fun find(like: String): Flow<List<Row>>
    @Query("SELECT COUNT(*) FROM Episode WHERE inbox = 1") fun inboxCount(): Flow<Int>
    @Query("SELECT e.title, e.author, COALESCE(n.html, '') AS html FROM Episode e LEFT JOIN Notes n ON n.episodeId = e.id WHERE e.feedId = :feed ORDER BY e.pubDate DESC LIMIT 100")
    suspend fun samples(feed: Long): List<Sample>
    @Query("SELECT html FROM Notes WHERE episodeId = :id") suspend fun notes(id: Long): String?

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(e: Episode): Long
    @Upsert suspend fun notes(n: Notes)
    @Query("SELECT guid FROM Episode WHERE feedId = :feed") suspend fun guids(feed: Long): List<String>
    /** Publishers move files and fix titles; a downloaded copy keeps working either way. */
    @Query("UPDATE Episode SET title=:title, mediaUrl=:url WHERE feedId=:feed AND guid=:guid AND (title<>:title OR mediaUrl<>:url)")
    suspend fun touch(feed: Long, guid: String, title: String, url: String)

    @Query("UPDATE Episode SET inbox=:on WHERE id=:id") suspend fun setInbox(id: Long, on: Boolean)
    @Query("UPDATE Episode SET inbox=0") suspend fun clearInbox()
    @Query("UPDATE Episode SET positionMs=:pos WHERE id=:id") suspend fun position(id: Long, pos: Long)
    @Query("UPDATE Episode SET durationMs=:d WHERE id=:id") suspend fun duration(id: Long, d: Long)
    @Query("UPDATE Episode SET lastPlayed=:now, inbox=0, played=0 WHERE id=:id") suspend fun started(id: Long, now: Long)
    @Query("UPDATE Episode SET played=:on, positionMs=0, inbox=0 WHERE id=:id") suspend fun played(id: Long, on: Boolean)

    // Downloads. Each step is conditional on the state before it, so a cancel always wins over a
    // worker that is still winding down.
    @Query("UPDATE Episode SET dlState=1 WHERE id=:id AND dlState IN (0,4,5)") suspend fun dlWait(id: Long): Int
    @Query("UPDATE Episode SET dlState=2 WHERE id=:id AND dlState IN (1,2)") suspend fun dlRun(id: Long): Int
    @Query("UPDATE Episode SET dlBytes=:bytes, dlTotal=:total WHERE id=:id AND dlState=2") suspend fun dlProgress(id: Long, bytes: Long, total: Long): Int
    @Query("UPDATE Episode SET dlState=3, dlFile=:file, dlBytes=:bytes, dlTotal=:bytes, inbox=0 WHERE id=:id AND dlState=2") suspend fun dlDone(id: Long, file: String, bytes: Long): Int
    @Query("UPDATE Episode SET dlState=1 WHERE id=:id AND dlState=2") suspend fun dlPause(id: Long)
    @Query("UPDATE Episode SET dlState=4, inbox=(played=0) WHERE id=:id AND dlState IN (1,2)") suspend fun dlFail(id: Long): Int
    @Query("UPDATE Episode SET dlState=5, inbox=(played=0) WHERE id=:id AND dlState IN (1,2)") suspend fun dlCancel(id: Long): Int
    @Query("UPDATE Episode SET dlState=0, dlFile='', dlBytes=0, dlTotal=0 WHERE id=:id") suspend fun dlClear(id: Long)
    @Query("UPDATE Episode SET dlFile=:file WHERE id=:id AND dlState=3") suspend fun dlMoved(id: Long, file: String): Int
    @Query("SELECT id FROM Episode WHERE feedId=:feed AND dlState=3 AND saved=0 AND positionMs=0 AND id<>:playing ORDER BY pubDate DESC LIMIT -1 OFFSET :keep")
    suspend fun surplus(feed: Long, keep: Int, playing: Long): List<Long>
    @Query("SELECT id FROM Episode WHERE feedId=:feed AND dlState=3 AND saved=0 AND positionMs=0 AND id<>:playing AND pubDate < :before")
    suspend fun olderThan(feed: Long, before: Long, playing: Long): List<Long>
    /** Queued episodes published before [before], downloaded or not; saved and started ones stay. */
    @Query("SELECT e.id FROM Episode e JOIN QueueItem q ON q.episodeId = e.id WHERE e.feedId=:feed AND e.saved=0 AND e.positionMs=0 AND e.id<>:playing AND e.pubDate < :before")
    suspend fun queuedOlderThan(feed: Long, before: Long, playing: Long): List<Long>
    /**
     * Unplayed episodes from [after] on that were never downloaded and are still in the inbox or queue,
     * so one the user cleared or finished is not fetched again.
     */
    @Query("SELECT e.id, e.title, e.author, COALESCE(n.html, '') AS html FROM Episode e LEFT JOIN Notes n ON n.episodeId = e.id WHERE e.feedId=:feed AND e.dlState=0 AND e.played=0 AND e.pubDate >= :after AND (e.inbox=1 OR e.id IN (SELECT episodeId FROM QueueItem)) ORDER BY e.pubDate DESC")
    suspend fun undownloadedSince(feed: Long, after: Long): List<Candidate>
    @Query("UPDATE Episode SET played=1, positionMs=0, inbox=0 WHERE feedId=:feed") suspend fun allPlayed(feed: Long)
    @Query("SELECT id FROM Episode WHERE feedId=:feed") suspend fun ids(feed: Long): List<Long>
    @Query("SELECT id FROM Episode WHERE dlState = 1") suspend fun waiting(): List<Long>
    @Query("DELETE FROM Episode WHERE feedId=:feed AND guid IN (:guids)") suspend fun gone(feed: Long, guids: List<String>)
    @Query("SELECT id, mediaUrl FROM Episode WHERE feedId=:feed AND art='' AND mediaUrl LIKE 'file:%'") suspend fun noArt(feed: Long): List<Media>
    @Query("UPDATE Episode SET art=:art WHERE id=:id") suspend fun art(id: Long, art: String)
    @Query("SELECT DISTINCT art FROM Episode WHERE art<>''") suspend fun arts(): List<String>
}

@Dao
interface QueueDao {
    @Query("SELECT episodeId FROM QueueItem ORDER BY pos") suspend fun ids(): List<Long>
    @Query("DELETE FROM QueueItem") suspend fun clear()
    @Insert suspend fun insert(items: List<QueueItem>)
    @Transaction
    suspend fun replace(ids: List<Long>) {
        clear()
        insert(ids.distinct().mapIndexed { i, id -> QueueItem(id, i) })
    }
    @Transaction
    suspend fun edit(change: (List<Long>) -> List<Long>) = replace(change(ids()))
}

@Database(entities = [Feed::class, Episode::class, Notes::class, QueueItem::class], version = 5, autoMigrations = [AutoMigration(1, 2), AutoMigration(2, 3), AutoMigration(3, 4), AutoMigration(4, 5)])
abstract class Db : RoomDatabase() {
    abstract fun feeds(): FeedDao
    abstract fun episodes(): EpisodeDao
    abstract fun queue(): QueueDao
}
