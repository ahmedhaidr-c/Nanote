package com.nanote.app.data

import android.net.Uri
import com.nanote.app.data.db.FolderDao
import com.nanote.app.data.db.FolderEntity
import com.nanote.app.data.db.NotebookDao
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.util.CoverPalette
import com.nanote.app.data.db.PageDao
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.NotebookKind
import com.nanote.app.domain.PageTemplate
import com.nanote.app.pdf.PdfOps
import com.nanote.app.pdf.PdfRenderManager
import kotlinx.coroutines.flow.Flow
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepository @Inject constructor(
    private val db: com.nanote.app.data.db.AppDatabase,
    private val folderDao: FolderDao,
    private val notebookDao: NotebookDao,
    private val pageDao: PageDao,
    private val noteStore: NoteStore,
    private val pdfOps: PdfOps,
    private val renderManager: PdfRenderManager,
    private val settingsRepo: com.nanote.app.data.SettingsRepository
) {
    // v2.3.8: every multi-statement write below is wrapped in
    // db.withTransaction — if the second statement failed (disk full, SQLite
    // error) the notebook row survived with pageCount = N but zero pages, and
    // the editor opened a blank notebook. Room's withTransaction rolls back
    // the whole group on failure.
    fun observeNotebooks(): Flow<List<NotebookEntity>> = notebookDao.observeAll()

    val libraryPrefs: Flow<com.nanote.app.data.LibraryPrefs> = settingsRepo.libraryPrefs
    suspend fun setLibraryPrefs(value: com.nanote.app.data.LibraryPrefs) = settingsRepo.setLibraryPrefs(value)
    suspend fun folderExists(id: String): Boolean = folderDao.byId(id) != null
    fun observeFavorites(): Flow<List<NotebookEntity>> = notebookDao.observeFavorites()
    fun observeDeleted(): Flow<List<NotebookEntity>> = notebookDao.observeDeleted()
    fun observeFolders(): Flow<List<FolderEntity>> = folderDao.observeAll()
    fun observeNotebook(id: String): Flow<NotebookEntity?> = notebookDao.observe(id)
    fun searchNotebooks(q: String): Flow<List<NotebookEntity>> = notebookDao.search(q)

    /**
     * Never throws: a Room/SQLite failure (corrupt DB, disk error) returns an
     * empty list instead of killing the process — this is called unguarded on
     * the editor open path (EditorViewModel.loadAll) and an escaping
     * SQLiteException there killed the whole app the moment a notebook was
     * opened. An empty page list degrades to a blank notebook, which the
     * CrashReporter breadcrumbs make diagnosable.
     */
    suspend fun pages(notebookId: String): List<PageEntity> =
        runCatching { pageDao.pagesFor(notebookId) }.getOrDefault(emptyList())
    suspend fun pageById(pageId: String): PageEntity? =
        runCatching { pageDao.byId(pageId) }.getOrNull()

    // ---- folders ----

    /** Creates a folder inside [parentId] (null = top level). */
    suspend fun createFolder(name: String, parentId: String? = null): FolderEntity {
        val f = FolderEntity(
            id = noteStore.newId(),
            name = name.ifBlank { "Folder" },
            colorIndex = (0..7).random(),
            parentId = parentId
        )
        folderDao.upsert(f)
        return f
    }

    suspend fun renameFolder(id: String, name: String) {
        folderDao.rename(id, name.ifBlank { "Folder" })
    }

    suspend fun setFolderColor(id: String, colorIndex: Int) {
        folderDao.setColor(id, ((colorIndex % CoverPalette.SIZE) + CoverPalette.SIZE) % CoverPalette.SIZE)
    }

    suspend fun deleteFolder(id: String) {
        val folder = folderDao.byId(id)
        folderDao.notebooksInFolder(id).forEach { notebookDao.moveToFolder(it.id, null) }
        // Sub-folders move up to the deleted folder's parent (never lost).
        folderDao.observeAll().first().filter { it.parentId == id }.forEach { child ->
            folderDao.setParent(child.id, folder?.parentId)
        }
        folderDao.delete(id)
    }

    // ---- notebooks ----

    suspend fun createNotebook(
        title: String,
        folderId: String?,
        template: PageTemplate,
        coverIndex: Int,
        width: Float = 595f,
        height: Float = 842f,
        bgColor: Long = -1L
    ): NotebookEntity {
        val id = noteStore.newId()
        val notebook = NotebookEntity(
            id = id,
            title = title.ifBlank { "Untitled" },
            folderId = folderId,
            coverIndex = coverIndex,
            kind = NotebookKind.NOTE.name,
            pageCount = 1
        )
        val page = PageEntity(
            id = noteStore.newId(),
            notebookId = id,
            pageIndex = 0,
            template = template.name,
            width = width,
            height = height,
            bgColor = bgColor
        )
        db.withTransaction {
            notebookDao.upsert(notebook)
            pageDao.upsert(page)
        }
        return notebook
    }

    suspend fun importPdf(uri: Uri, folderId: String? = null): NotebookEntity? {
        val title = noteStore.queryDisplayName(uri)?.let { n -> if (n.endsWith(".pdf", true)) n.dropLast(4) else n } ?: "PDF"
        val pdfName = "pdfs/${noteStore.newId()}.pdf"
        val file = noteStore.pdfFile(pdfName)
        if (!noteStore.copyUriToFile(uri, file)) {
            file.delete()
            return null
        }
        val (count, sizes) = pdfOps.inspectPdf(file)
        if (count <= 0) {
            file.delete()
            return null
        }
        val id = noteStore.newId()
        val notebook = NotebookEntity(
            id = id,
            title = title.ifBlank { "PDF" },
            folderId = folderId,
            coverIndex = 1,
            kind = NotebookKind.PDF.name,
            pdfPath = pdfName,
            pageCount = count
        )
        val pages = (0 until count).map { i ->
            PageEntity(
                id = noteStore.newId(),
                notebookId = id,
                pageIndex = i,
                template = "PDF",
                width = sizes[i].first,
                height = sizes[i].second,
                pdfPageIndex = i
            )
        }
        db.withTransaction {
            notebookDao.upsert(notebook)
            pageDao.upsertAll(pages)
        }
        return notebook
    }

    /** Moves a notebook to the bin (recoverable until the bin is emptied). */
    suspend fun deleteNotebook(id: String) {
        notebookDao.setDeletedAt(id, System.currentTimeMillis())
    }

    suspend fun restoreNotebook(id: String) {
        notebookDao.setDeletedAt(id, 0L)
    }

    /** Permanently removes every binned notebook together with its files. */
    suspend fun emptyBin() {
        notebookDao.allDeleted().forEach { nb ->
            notebookDao.delete(nb.id)
            noteStore.deleteNotebook(nb.id)
            deletePdfFileIfUnreferenced(nb)
        }
    }

    /** Permanently removes one binned notebook. */
    suspend fun purgeNotebook(id: String) {
        notebookDao.byId(id)?.takeIf { it.deletedAt > 0 }?.let {
            notebookDao.delete(id)
            noteStore.deleteNotebook(id)
            deletePdfFileIfUnreferenced(it)
        }
    }

    /** Imported PDFs live in files/pdfs/ — remove one only when nothing references it. */
    private suspend fun deletePdfFileIfUnreferenced(nb: NotebookEntity) {
        val path = nb.pdfPath ?: return
        if (notebookDao.countByPdfPath(path) == 0) {
            noteStore.pdfFile(path).delete()
        }
    }

    suspend fun renameNotebook(id: String, title: String) =
        notebookDao.rename(id, title, System.currentTimeMillis())

    /** Marks the notebook as just opened (drives the "Recent" ordering). */
    suspend fun touchOpened(id: String) = notebookDao.touchOpened(id, System.currentTimeMillis())

    suspend fun setFavorite(id: String, fav: Boolean) =
        notebookDao.setFavorite(id, fav, System.currentTimeMillis())

    suspend fun moveToFolder(id: String, folderId: String?) =
        notebookDao.moveToFolder(id, folderId)

    suspend fun duplicateNotebook(id: String) {
        val nb = notebookDao.byId(id) ?: return
        val pages = pageDao.pagesFor(id)
        val newNbId = noteStore.newId()
        val pageMap = pages.associate { it.id to noteStore.newId() }
        noteStore.copyNotebook(id, newNbId, pageMap)
        val now = System.currentTimeMillis()
        db.withTransaction {
            notebookDao.upsert(
                nb.copy(
                    id = newNbId,
                    title = nb.title + " 2",
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = 0L,
                    openedAt = 0L,
                    pageCount = pages.size
                )
            )
            pageDao.upsertAll(pages.map { it.copy(id = pageMap[it.id]!!, notebookId = newNbId) })
        }
    }

    suspend fun touchNotebook(id: String, page: Int) =
        notebookDao.touch(id, System.currentTimeMillis(), page)

    fun pdfFileFor(nb: NotebookEntity): File? = nb.pdfPath?.let { noteStore.pdfFile(it) }

    // ---- pages ----

    suspend fun addPage(
        notebookId: String,
        index: Int,
        template: String,
        width: Float,
        height: Float
    ): PageEntity {
        val page = PageEntity(
            id = noteStore.newId(),
            notebookId = notebookId,
            pageIndex = index,
            template = template,
            width = width,
            height = height
        )
        db.withTransaction {
            pageDao.insertAt(page)
            notebookDao.incrementPageCount(notebookId, System.currentTimeMillis())
        }
        return page
    }

    suspend fun insertPageEntity(page: PageEntity) {
        db.withTransaction {
            pageDao.insertAt(page)
            notebookDao.incrementPageCount(page.notebookId, System.currentTimeMillis())
        }
    }

    suspend fun deletePageEntity(page: PageEntity) {
        db.withTransaction {
            pageDao.deleteAt(page)
            notebookDao.decrementPageCount(page.notebookId, System.currentTimeMillis())
        }
    }

    suspend fun setTemplate(pageId: String, template: String) {
        pageDao.byId(pageId)?.let { pageDao.upsert(it.copy(template = template)) }
    }

    suspend fun setPaperSize(pageId: String, w: Float, h: Float) {
        pageDao.resize(pageId, w, h)
    }

    suspend fun setBgColor(pageId: String, color: Long) {
        pageDao.setBgColor(pageId, color)
    }

    /** Inserts a copy of [page] (same template/size/background) right after it. */
    suspend fun duplicatePage(page: PageEntity): PageEntity {
        val copy = page.copy(id = noteStore.newId(), pageIndex = page.pageIndex + 1)
        db.withTransaction {
            pageDao.insertAt(copy)
            notebookDao.incrementPageCount(page.notebookId, System.currentTimeMillis())
        }
        return copy
    }

    /** Persists a full drag & drop page reorder (already reindexed). */
    suspend fun reorderPages(pages: List<PageEntity>) {
        pageDao.reorderAll(pages)
    }
}
