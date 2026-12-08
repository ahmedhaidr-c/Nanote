package com.nanote.app.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /** Parent folder id (null = top level). Folders can be nested. */
    val parentId: String? = null
)

@Entity(
    tableName = "notebooks",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("folderId")]
)
data class NotebookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val folderId: String? = null,
    val coverIndex: Int = 0,
    val kind: String = "NOTE",
    val pdfPath: String? = null,
    val pageCount: Int = 0,
    val favorite: Boolean = false,
    /** Non-zero when the notebook sits in the bin (soft delete). */
    val deletedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val currentPageIndex: Int = 0,
    /** Last time the notebook was opened (0 = never); drives "Recent". */
    val openedAt: Long = 0L
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("notebookId"), Index("pageIndex")]
)
data class PageEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val pageIndex: Int,
    val template: String = "LINED",
    val width: Float = 595f,
    val height: Float = 842f,
    val pdfPageIndex: Int = -1,
    /** Paper background color (ARGB). -1 = white/unset. */
    val bgColor: Long = -1L
) {
    val hasBgColor: Boolean get() = bgColor >= 0
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun byId(id: String): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: FolderEntity)

    // Targeted updates: INSERT OR REPLACE on an existing row deletes it first,
    // which fires the notebooks.folderId ON DELETE SET NULL action and silently
    // unfiles every notebook inside the folder. UPDATE never triggers that.
    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("UPDATE folders SET colorIndex = :colorIndex WHERE id = :id")
    suspend fun setColor(id: String, colorIndex: Int)

    @Query("UPDATE folders SET parentId = :parentId WHERE id = :id")
    suspend fun setParent(id: String, parentId: String?)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM notebooks WHERE folderId = :id")
    suspend fun notebooksInFolder(id: String): List<NotebookEntity>
}

@Dao
interface NotebookDao {
    @Query("SELECT * FROM notebooks WHERE deletedAt = 0 ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE deletedAt > 0 ORDER BY deletedAt DESC")
    fun observeDeleted(): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE favorite = 1 AND deletedAt = 0 ORDER BY updatedAt DESC")
    fun observeFavorites(): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE title LIKE '%' || :query || '%' AND deletedAt = 0 ORDER BY updatedAt DESC")
    fun search(query: String): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE deletedAt = 0")
    suspend fun allActive(): List<NotebookEntity>

    @Query("SELECT * FROM notebooks WHERE deletedAt > 0")
    suspend fun allDeleted(): List<NotebookEntity>

    @Query("SELECT * FROM notebooks WHERE id = :id")
    suspend fun byId(id: String): NotebookEntity?

    @Query("SELECT * FROM notebooks WHERE id = :id")
    fun observe(id: String): Flow<NotebookEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(notebook: NotebookEntity)

    // Targeted page-count updates: INSERT OR REPLACE on an existing notebook
    // row deletes it first, and the pages.notebookId ON DELETE CASCADE action
    // wipes EVERY page of the notebook. Plain UPDATE statements are safe.
    @Query("UPDATE notebooks SET pageCount = pageCount + 1, updatedAt = :at WHERE id = :id")
    suspend fun incrementPageCount(id: String, at: Long)

    @Query("UPDATE notebooks SET pageCount = MAX(pageCount - 1, 0), updatedAt = :at WHERE id = :id")
    suspend fun decrementPageCount(id: String, at: Long)

    /** Number of notebooks still referencing a stored PDF file (shared duplicates). */
    @Query("SELECT COUNT(*) FROM notebooks WHERE pdfPath = :pdfPath")
    suspend fun countByPdfPath(pdfPath: String): Int

    @Query("UPDATE notebooks SET favorite = :favorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean, updatedAt: Long)

    @Query("UPDATE notebooks SET openedAt = :time WHERE id = :id")
    suspend fun touchOpened(id: String, time: Long)

    @Query("UPDATE notebooks SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, title: String, updatedAt: Long)

    @Query("UPDATE notebooks SET updatedAt = :updatedAt, currentPageIndex = :page WHERE id = :id")
    suspend fun touch(id: String, updatedAt: Long, page: Int)

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM notebooks WHERE deletedAt > 0")
    suspend fun purgeDeleted()

    @Query("UPDATE notebooks SET deletedAt = :at WHERE id = :id")
    suspend fun setDeletedAt(id: String, at: Long)

    @Query("UPDATE notebooks SET folderId = :folderId WHERE id = :id")
    suspend fun moveToFolder(id: String, folderId: String?)
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY pageIndex ASC")
    suspend fun pagesFor(notebookId: String): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun byId(id: String): PageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(page: PageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(pages: List<PageEntity>)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE pages SET pageIndex = pageIndex + 1 WHERE notebookId = :notebookId AND pageIndex >= :from")
    suspend fun shiftUp(notebookId: String, from: Int)

    @Query("UPDATE pages SET pageIndex = pageIndex - 1 WHERE notebookId = :notebookId AND pageIndex > :from")
    suspend fun shiftDown(notebookId: String, from: Int)

    @Transaction
    suspend fun insertAt(page: PageEntity) {
        shiftUp(page.notebookId, page.pageIndex)
        upsert(page)
    }

    @Transaction
    suspend fun deleteAt(page: PageEntity) {
        delete(page.id)
        shiftDown(page.notebookId, page.pageIndex)
    }

    /** Atomically rewrites the pageIndex of every page (drag & drop reorder). */
    @Transaction
    suspend fun reorderAll(pages: List<PageEntity>) {
        upsertAll(pages)
    }

    @Query("UPDATE pages SET width = :w, height = :h WHERE id = :id")
    suspend fun resize(id: String, w: Float, h: Float)

    @Query("UPDATE pages SET bgColor = :color WHERE id = :id")
    suspend fun setBgColor(id: String, color: Long)
}

/** Adds pages.bgColor (paper background color) without touching existing data. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pages ADD COLUMN bgColor INTEGER NOT NULL DEFAULT -1")
    }
}

/** Adds notebooks.deletedAt (bin / soft delete) without touching existing data. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notebooks ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
    }
}

/** Adds folders.parentId (nested folders) without touching existing data. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE folders ADD COLUMN parentId TEXT")
    }
}

/** Adds notebooks.openedAt (recently opened) without touching existing data. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notebooks ADD COLUMN openedAt INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(
    entities = [FolderEntity::class, NotebookEntity::class, PageEntity::class,
        StudyDeckEntity::class, StudyCardEntity::class, StudyAttemptEntity::class],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun notebookDao(): NotebookDao
    abstract fun pageDao(): PageDao
    abstract fun studyDeckDao(): StudyDeckDao
    abstract fun studyCardDao(): StudyCardDao
    abstract fun studyAttemptDao(): StudyAttemptDao
}
