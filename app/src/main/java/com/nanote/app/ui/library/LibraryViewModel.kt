package com.nanote.app.ui.library

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanote.app.data.LibraryRepository
import com.nanote.app.data.db.FolderEntity
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.domain.PageTemplate
import com.nanote.app.pdf.PdfOps
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class LibraryFilter { ALL, FAVORITES }
enum class LibrarySort { RECENT, CREATED, TITLE }

/** Bottom navigation destinations of the library. */
enum class LibraryTab { HOME, FAVORITES, RECENT, BIN }

data class LibraryUiState(
    val notebooks: List<NotebookEntity> = emptyList(),
    /** Notebooks sitting in the bin (soft-deleted, recoverable). */
    val deleted: List<NotebookEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    /** number of notebooks per folder id */
    val folderCounts: Map<String, Int> = emptyMap(),
    val query: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val folderId: String? = null,
    val sort: LibrarySort = LibrarySort.RECENT,
    val loading: Boolean = true,
    val importing: Boolean = false,
    val exporting: Boolean = false
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repo: LibraryRepository,
    private val noteStore: com.nanote.app.data.NoteStore,
    private val pdfOps: PdfOps,
    val thumbs: ThumbnailRenderer
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(LibraryFilter.ALL)
    private val folderId = MutableStateFlow<String?>(null)
    private val sort = MutableStateFlow(LibrarySort.RECENT)
    private val importing = MutableStateFlow(false)
    private val exporting = MutableStateFlow(false)

    private data class Filters(
        val query: String,
        val filter: LibraryFilter,
        val folderId: String?,
        val sort: LibrarySort
    )

    val state: StateFlow<LibraryUiState> = combine(
        repo.observeNotebooks(),
        repo.observeDeleted(),
        repo.observeFolders(),
        combine(query, filter, folderId, sort) { q, f, fid, s -> Filters(q, f, fid, s) },
        combine(importing, exporting) { i, e -> i to e }
    ) { notebooks, deleted, folders, f, (imp, exp) ->
        var list = notebooks.asSequence()
        if (f.filter == LibraryFilter.FAVORITES) list = list.filter { it.favorite }
        if (f.folderId != null) list = list.filter { it.folderId == f.folderId }
        if (f.query.isNotBlank()) {
            list = list.filter { it.title.contains(f.query, ignoreCase = true) }
        }
        val sorted = when (f.sort) {
            LibrarySort.RECENT -> list.sortedByDescending { it.updatedAt }
            LibrarySort.CREATED -> list.sortedByDescending { it.createdAt }
            LibrarySort.TITLE -> list.sortedBy { it.title.lowercase() }
        }.toList()
        LibraryUiState(
            notebooks = sorted,
            deleted = deleted,
            folders = folders,
            folderCounts = notebooks
                .filter { it.folderId != null }
                .groupBy { it.folderId!! }
                .mapValues { (_, v) -> v.size },
            query = f.query,
            filter = f.filter,
            folderId = f.folderId,
            sort = f.sort,
            loading = false,
            importing = imp,
            exporting = exp
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState())

    fun setQuery(q: String) { query.value = q }
    fun setFilter(f: LibraryFilter) { filter.value = f }
    fun setFolder(id: String?) { folderId.value = id }
    fun setSort(s: LibrarySort) { sort.value = s }

    /** Creates a folder inside the folder being browsed (null = top level). */
    fun createFolder(name: String) = viewModelScope.launch { repo.createFolder(name, folderId.value) }
    fun renameFolder(id: String, name: String) = viewModelScope.launch { repo.renameFolder(id, name) }
    fun deleteFolder(id: String) = viewModelScope.launch { repo.deleteFolder(id) }

    /** Creates a notebook; a null folder means "the folder being browsed". */
    fun createNotebook(
        title: String,
        template: PageTemplate,
        folderId: String?,
        onCreated: (String) -> Unit
    ) = viewModelScope.launch {
        val nb = repo.createNotebook(title, folderId, template, (0..7).random())
        onCreated(nb.id)
    }

    /** Imports a PDF; when [folderId] is given the notebook is filed into it. */
    fun importPdf(uri: Uri, targetFolderId: String? = folderId.value, onImported: (String) -> Unit, onError: () -> Unit) =
        viewModelScope.launch {
            importing.value = true
            try {
                val nb = repo.importPdf(uri, targetFolderId)
                if (nb != null) onImported(nb.id) else onError()
            } catch (e: Exception) {
                onError()
            } finally {
                importing.value = false
            }
        }

    /** Moves the notebook to the bin (recoverable). */
    fun deleteNotebook(id: String) = viewModelScope.launch { repo.deleteNotebook(id) }

    fun restoreNotebook(id: String) = viewModelScope.launch { repo.restoreNotebook(id) }

    fun purgeNotebook(id: String) = viewModelScope.launch { repo.purgeNotebook(id) }

    fun emptyBin() = viewModelScope.launch { repo.emptyBin() }
    fun renameNotebook(id: String, title: String) = viewModelScope.launch {
        repo.renameNotebook(id, title)
    }

    fun setFavorite(id: String, fav: Boolean) = viewModelScope.launch {
        repo.setFavorite(id, fav)
    }

    fun moveToFolder(id: String, folderId: String?) = viewModelScope.launch {
        repo.moveToFolder(id, folderId)
    }

    fun duplicate(id: String) = viewModelScope.launch { repo.duplicateNotebook(id) }

    /** Exports the notebook as a real PDF (pages + ink) for sharing. */
    fun exportPdf(nb: NotebookEntity, outDir: File, onReady: (File?) -> Unit) =
        viewModelScope.launch {
            exporting.value = true
            try {
                val pages = repo.pages(nb.id)
                val contents = noteStore.loadAll(nb.id, pages.map { it.id })
                val file = pdfOps.exportNotebookPdf(
                    nb.id,
                    nb.title,
                    pages,
                    contents,
                    repo.pdfFileFor(nb),
                    outDir
                )
                onReady(file)
            } catch (e: Exception) {
                onReady(null)
            } finally {
                exporting.value = false
            }
        }
}
