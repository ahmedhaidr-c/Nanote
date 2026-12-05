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
enum class LibrarySort { RECENT, CREATED, TITLE, OPENED, OLDEST, TYPE, FAVORITES }

/** Multi-selection actions on notebooks. */
enum class NotebookAction { MOVE, FAVORITE, DELETE, EXPORT }

/** Navigation destinations of the library (rail on tablets, bottom bar on phones). */
enum class LibraryTab { HOME, FAVORITES, RECENT, FOLDERS, PDFS, BIN }

/** Kind filter applied to lists / search. */
enum class LibraryKind { ALL, NOTE, PDF }

data class LibraryUiState(
    val notebooks: List<NotebookEntity> = emptyList(),
    /** Notebooks sitting in the bin (soft-deleted, recoverable). */
    val deleted: List<NotebookEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    /** number of notebooks per folder id */
    val folderCounts: Map<String, Int> = emptyMap(),
    val query: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val kind: LibraryKind = LibraryKind.ALL,
    /** Last searches of this session (most recent first). */
    val recentSearches: List<String> = emptyList(),
    val folderId: String? = null,
    val sort: LibrarySort = LibrarySort.RECENT,
    val loading: Boolean = true,
    val importing: Boolean = false,
    val exporting: Boolean = false,
    /** Persisted gallery preferences (grid/list, density, sort, direction). */
    val prefs: com.nanote.app.data.LibraryPrefs = com.nanote.app.data.LibraryPrefs()
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repo: LibraryRepository,
    private val noteStore: com.nanote.app.data.NoteStore,
    private val pdfOps: PdfOps,
    val thumbs: ThumbnailRenderer
) : ViewModel() {

    init {
        restorePrefs()
    }

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(LibraryFilter.ALL)
    private val kind = MutableStateFlow(LibraryKind.ALL)
    private val recentSearches = MutableStateFlow<List<String>>(emptyList())
    private val folderId = MutableStateFlow<String?>(null)
    private val sort = MutableStateFlow(LibrarySort.RECENT)
    private val ascending = MutableStateFlow(false)
    private val viewMode = MutableStateFlow("GRID")
    private val density = MutableStateFlow(com.nanote.app.data.GridDensity.COMFORTABLE)
    private val importing = MutableStateFlow(false)
    private val exporting = MutableStateFlow(false)

    private data class Quad(val q: String, val f: LibraryFilter, val fid: String?, val s: LibrarySort)

    private data class Filters(
        val query: String,
        val filter: LibraryFilter,
        val folderId: String?,
        val sort: LibrarySort,
        val kind: LibraryKind,
        val ascending: Boolean
    )

    val state: StateFlow<LibraryUiState> = combine(
        repo.observeNotebooks(),
        repo.observeDeleted(),
        repo.observeFolders(),
        combine(query, filter, folderId, sort) { q, f, fid, s -> Quad(q, f, fid, s) }.combine(kind) { q4, k -> q4 to k }.combine(ascending) { qk, asc -> Filters(qk.first.q, qk.first.f, qk.first.fid, qk.first.s, qk.second, asc) },
        combine(importing, exporting) { i, e -> i to e }
    ) { notebooks, deleted, folders, f, (imp, exp) ->
        var list = notebooks.asSequence()
        if (f.filter == LibraryFilter.FAVORITES) list = list.filter { it.favorite }
        if (f.folderId != null) list = list.filter { it.folderId == f.folderId }
        if (f.kind == LibraryKind.NOTE) list = list.filter { it.kind == "NOTE" }
        if (f.kind == LibraryKind.PDF) list = list.filter { it.kind == "PDF" }
        if (f.query.isNotBlank()) {
            list = list.filter { it.title.contains(f.query, ignoreCase = true) }
        }
        // "Recent" = last modified or opened, whichever is newer.
        fun recentTs(nb: NotebookEntity) = maxOf(nb.updatedAt, nb.openedAt)
        val sorted = when (f.sort) {
            LibrarySort.RECENT -> if (f.ascending) list.sortedBy { recentTs(it) } else list.sortedByDescending { recentTs(it) }
            LibrarySort.OLDEST -> list.sortedBy { recentTs(it) }
            LibrarySort.CREATED -> if (f.ascending) list.sortedBy { it.createdAt } else list.sortedByDescending { it.createdAt }
            LibrarySort.OPENED -> if (f.ascending) list.sortedBy { it.openedAt } else list.sortedByDescending { it.openedAt }
            LibrarySort.TITLE -> if (f.ascending) list.sortedBy { it.title.lowercase() } else list.sortedByDescending { it.title.lowercase() }
            LibrarySort.TYPE -> if (f.ascending) list.sortedBy { it.kind } else list.sortedByDescending { it.kind }
            LibrarySort.FAVORITES -> list.sortedWith(compareByDescending<NotebookEntity> { it.favorite }.thenByDescending { recentTs(it) })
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
            kind = f.kind,
            recentSearches = recentSearches.value,
            folderId = f.folderId,
            sort = f.sort,
            loading = false,
            importing = imp,
            exporting = exp,
            prefs = com.nanote.app.data.LibraryPrefs(
                viewMode = viewMode.value,
                density = density.value.name,
                sort = sort.value.name,
                ascending = ascending.value,
                lastFolderId = folderId.value
            )
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState())

    fun setQuery(q: String) {
        query.value = q
        if (q.isNotBlank()) {
            recentSearches.value = (listOf(q.trim()) + recentSearches.value.filter { it != q.trim() }).take(6)
        }
    }
    fun setFilter(f: LibraryFilter) { filter.value = f }
    fun setKind(k: LibraryKind) { kind.value = k }
    fun setFolder(id: String?) { folderId.value = id; persistPrefs() }
    fun setSort(s: LibrarySort) { sort.value = s; persistPrefs() }
    fun setAscending(a: Boolean) { ascending.value = a; persistPrefs() }
    fun setViewMode(grid: Boolean) { viewMode.value = if (grid) "GRID" else "LIST"; persistPrefs() }
    fun setDensity(d: com.nanote.app.data.GridDensity) { density.value = d; persistPrefs() }

    private fun persistPrefs() {
        viewModelScope.launch {
            repo.setLibraryPrefs(
                com.nanote.app.data.LibraryPrefs(viewMode.value, density.value.name, sort.value.name, ascending.value, folderId.value)
            )
        }
    }

    /** Restores the persisted display preferences (called once at start). */
    fun restorePrefs() {
        viewModelScope.launch {
            repo.libraryPrefs.collect { p ->
                val first = !prefsRestored
                if (first) {
                    prefsRestored = true
                    sort.value = runCatching { LibrarySort.valueOf(p.sort) }.getOrDefault(LibrarySort.RECENT)
                    ascending.value = p.ascending
                    viewMode.value = p.viewMode
                    density.value = p.gridDensity
                    // Re-open the folder the user was browsing last time.
                    val last = p.lastFolderId
                    if (last != null && folderId.value == null && repo.folderExists(last)) folderId.value = last
                } else {
                    // Keep in sync if changed elsewhere (e.g. another screen).
                    if (p.viewMode != viewMode.value) viewMode.value = p.viewMode
                    if (p.gridDensity != density.value) density.value = p.gridDensity
                }
            }
        }
    }
    private var prefsRestored = false

    /** Creates a folder inside the folder being browsed (null = top level). */
    fun createFolder(name: String) = viewModelScope.launch { repo.createFolder(name, folderId.value) }
    fun renameFolder(id: String, name: String) = viewModelScope.launch { repo.renameFolder(id, name) }
    fun setFolderColor(id: String, colorIndex: Int) = viewModelScope.launch { repo.setFolderColor(id, colorIndex) }
    fun deleteFolder(id: String) = viewModelScope.launch { repo.deleteFolder(id) }

    /** Creates a notebook; a null folder means "the folder being browsed". */
    fun createNotebook(
        title: String,
        template: PageTemplate,
        folderId: String?,
        width: Float = 595f,
        height: Float = 842f,
        bgColor: Long = -1L,
        onCreated: (String) -> Unit
    ) = viewModelScope.launch {
        val nb = repo.createNotebook(title, folderId, template, (0..7).random(), width, height, bgColor)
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
