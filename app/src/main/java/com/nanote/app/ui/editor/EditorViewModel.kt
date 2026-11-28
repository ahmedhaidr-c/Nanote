package com.nanote.app.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanote.app.data.LibraryRepository
import com.nanote.app.data.NoteStore
import com.nanote.app.data.SettingsRepository
import com.nanote.app.data.ToolSettings
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.EraserMode
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.PageContentDto
import com.nanote.app.domain.PageTemplate
import com.nanote.app.domain.PenConfig
import com.nanote.app.domain.PenPresetDto
import com.nanote.app.domain.PenType
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.TextDto
import com.nanote.app.domain.Tool
import com.nanote.app.ink.InkGeometry
import com.nanote.app.ink.PagePainter
import com.nanote.app.pdf.PdfOps
import com.nanote.app.pdf.PdfRenderManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class EditorUiState(
    val notebook: NotebookEntity? = null,
    val pages: List<PageEntity> = emptyList(),
    val contents: Map<String, PageContentDto> = emptyMap(),
    val versions: Map<String, Long> = emptyMap(),
    val bitmaps: Map<String, Bitmap> = emptyMap(),
    val tool: Tool = Tool.PEN,
    val penConfigs: Map<Tool, PenConfig> = mapOf(
        Tool.PEN to PenConfig(0xFF2563EB, 2.4f, PenType.BALLPOINT),
        Tool.HIGHLIGHTER to PenConfig(0xFFFFE066, 16f, PenType.BALLPOINT, 0.42f),
        Tool.ERASER to PenConfig(0xFF000000, 14f, PenType.BALLPOINT, 0.42f, EraserMode.STROKE)
    ),
    /** User-customized order of tools shown in the floating toolbar. */
    val toolbarTools: List<String> = ToolSettings.DEFAULT_TOOLBAR,
    /** Saved pen presets. */
    val penPresets: List<PenPresetDto> = emptyList(),
    /** User-saved favorite colors. */
    val favoriteColors: List<Long> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val selection: Set<String> = emptySet(),
    val selectedPageId: String? = null,
    val exporting: Boolean = false,
    val currentPage: Int = 0,
    /** True once persisted tool settings have been applied. */
    val settingsLoaded: Boolean = false
)

/** Undoable editor operations. */
sealed interface UndoOp {
    data class ContentAdded(
        val pageId: String,
        val strokes: List<StrokeDto> = emptyList(),
        val texts: List<TextDto> = emptyList(),
        val images: List<com.nanote.app.domain.ImageDto> = emptyList()
    ) : UndoOp

    data class ContentRemoved(
        val pageId: String,
        val strokes: List<StrokeDto> = emptyList(),
        val texts: List<TextDto> = emptyList(),
        val images: List<com.nanote.app.domain.ImageDto> = emptyList()
    ) : UndoOp

    data class ContentMoved(
        val pageId: String,
        val ids: List<String>,
        val dx: Float,
        val dy: Float
    ) : UndoOp

    data class TextEdited(val pageId: String, val old: TextDto, val new: TextDto) : UndoOp

    /** Precise eraser drag: originals removed + pieces that remain in their place. */
    data class CompositeRemoved(
        val pageId: String,
        val removed: List<StrokeDto>,
        val added: List<StrokeDto>
    ) : UndoOp

    data class PageAdded(val page: PageEntity) : UndoOp

    data class PageRemoved(val page: PageEntity, val index: Int) : UndoOp

    data class TemplateChanged(val pageId: String, val old: String, val new: String) : UndoOp
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    private val repo: LibraryRepository,
    private val noteStore: NoteStore,
    private val pdfOps: PdfOps,
    private val pdfRender: PdfRenderManager,
    private val settingsRepo: SettingsRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val notebookId: String = checkNotNull(savedStateHandle["notebookId"])

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    /** Live stroke being drawn right now (pen/highlighter). */
    val liveStroke = MutableStateFlow<StrokeDto?>(null)
    /** Live lasso polygon while lassoing. */
    val liveLasso = MutableStateFlow<List<InkPoint>?>(null)

    private var notebook: NotebookEntity? = null
    private var loaded = false

    private val dirtyPages = LinkedHashSet<String>()
    private val undoStack = ArrayDeque<UndoOp>()
    private val redoStack = ArrayDeque<UndoOp>()

    // accumulated ops during a drag
    private var eraseOp: UndoOp.ContentRemoved? = null
    private var erasePageId: String? = null
    private var moveAcc: UndoOp.ContentMoved? = null

    init {
        viewModelScope.launch {
            // Restore persisted tool settings (pen types, colors, presets, toolbar order).
            settingsRepo.toolSettings.collect { ts ->
                if (!_state.value.settingsLoaded) {
                    _state.update { s ->
                        s.copy(
                            penConfigs = mapOf(
                                Tool.PEN to PenConfig(
                                    ts.penColor, ts.penSize,
                                    runCatching { PenType.valueOf(ts.penType) }.getOrDefault(PenType.BALLPOINT)
                                ),
                                Tool.HIGHLIGHTER to PenConfig(
                                    ts.hlColor, ts.hlSize, PenType.BALLPOINT, ts.hlOpacity
                                ),
                                Tool.ERASER to PenConfig(
                                    0xFF000000, ts.eraserSize, PenType.BALLPOINT, 0.42f,
                                    if (ts.eraserPrecise) EraserMode.PRECISE else EraserMode.STROKE
                                )
                            ),
                            toolbarTools = ts.toolbarTools,
                            penPresets = ts.penPresets,
                            favoriteColors = ts.favoriteColors,
                            settingsLoaded = true
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            repo.observeNotebook(notebookId).collect { nb ->
                if (nb == null) return@collect
                val first = notebook == null
                notebook = nb
                _state.update { it.copy(notebook = nb) }
                if (first && !loaded) {
                    loaded = true
                    loadAll()
                } else {
                    _state.update { it.copy(notebook = nb) }
                }
            }
        }
        // autosave loop
        viewModelScope.launch {
            while (true) {
                delay(700)
                flushDirty()
            }
        }
    }

    private suspend fun loadAll() {
        val nb = notebook ?: return
        val pages = repo.pages(notebookId)
        val contents = noteStore.loadAll(notebookId, pages.map { it.id })
        _state.update {
            it.copy(
                pages = pages,
                contents = contents,
                versions = pages.associate { p -> p.id to 1L }
            )
        }
        if (nb.kind == "PDF") {
            val file = repo.pdfFileFor(nb)
            if (file != null) {
                pdfRender.open(file)
                val visible = pages.take(3).map { it.id }.toSet()
                onVisiblePagesChanged(visible)
            }
        }
    }

    // ---------------- visible pages / current page ----------------

    fun onVisiblePagesChanged(visibleIds: Set<String>) {
        viewModelScope.launch {
            val nb = notebook ?: return@launch
            if (nb.kind != "PDF") return@launch
            val file = repo.pdfFileFor(nb) ?: return@launch
            _state.value.pages
                .filter { it.id in visibleIds && it.pdfPageIndex >= 0 }
                .take(4)
                .forEach { page ->
                    if (_state.value.bitmaps.containsKey(page.id)) return@forEach
                    val w = (page.width * 1.7f).toInt().coerceAtMost(1700)
                    val bmp = pdfRender.renderPage(file, page.pdfPageIndex, w)
                    if (bmp != null) {
                        _state.update { s ->
                            s.copy(
                                bitmaps = s.bitmaps + (page.id to bmp),
                                versions = s.versions + (page.id to (s.versions[page.id] ?: 0L) + 1L)
                            )
                        }
                    }
                }
        }
    }

    fun setCurrentPage(index: Int) {
        val clamped = index.coerceIn(0, (_state.value.pages.size - 1).coerceAtLeast(0))
        if (_state.value.currentPage != clamped) {
            _state.update { it.copy(currentPage = clamped) }
        }
    }

    // ---------------- tools ----------------

    fun setTool(tool: Tool) {
        _state.update {
            it.copy(
                tool = tool,
                selection = emptySet(),
                selectedPageId = null
            )
        }
    }

    fun setToolConfig(tool: Tool, config: PenConfig) {
        _state.update { it.copy(penConfigs = it.penConfigs + (tool to config)) }
        persistToolSettings()
    }

    fun setToolbarTools(tools: List<String>) {
        _state.update { it.copy(toolbarTools = tools) }
        persistToolSettings()
    }

    fun savePenPreset(name: String) {
        val s = _state.value
        val cfg = s.penConfigs[Tool.PEN] ?: return
        val preset = PenPresetDto(name.ifBlank { "Preset" }, cfg.penType.name, cfg.color, cfg.size)
        _state.update {
            it.copy(penPresets = (listOf(preset) + it.penPresets.filter { p ->
                !(p.penType == preset.penType && p.color == preset.color && p.size == preset.size)
            }).take(12))
        }
        persistToolSettings()
    }

    fun applyPenPreset(preset: PenPresetDto) {
        val type = runCatching { PenType.valueOf(preset.penType) }.getOrDefault(PenType.BALLPOINT)
        setToolConfig(Tool.PEN, PenConfig(preset.color, preset.size, type))
    }

    fun deletePenPreset(name: String) {
        _state.update { it.copy(penPresets = it.penPresets.filterNot { p -> p.name == name }) }
        persistToolSettings()
    }

    fun toggleFavoriteColor(color: Long) {
        _state.update { s ->
            val favs = if (color in s.favoriteColors) s.favoriteColors - color
            else (listOf(color) + s.favoriteColors).take(10)
            s.copy(favoriteColors = favs)
        }
        persistToolSettings()
    }

    private fun currentToolSettings(): ToolSettings {
        val s = _state.value
        val pen = s.penConfigs[Tool.PEN] ?: PenConfig()
        val hl = s.penConfigs[Tool.HIGHLIGHTER] ?: PenConfig(0xFFFFE066, 16f)
        val er = s.penConfigs[Tool.ERASER] ?: PenConfig(0xFF000000, 14f)
        return ToolSettings(
            penColor = pen.color,
            penSize = pen.size,
            penType = pen.penType.name,
            hlColor = hl.color,
            hlSize = hl.size,
            hlOpacity = hl.opacity,
            eraserSize = er.size,
            eraserPrecise = er.eraserMode == EraserMode.PRECISE,
            penPresets = s.penPresets,
            favoriteColors = s.favoriteColors,
            toolbarTools = s.toolbarTools
        )
    }

    private fun persistToolSettings() {
        val snapshot = currentToolSettings()
        viewModelScope.launch { settingsRepo.setToolSettings(snapshot) }
    }

    // ---------------- strokes ----------------

    private var currentStrokePageId: String? = null

    fun strokeBegin(pageId: String, point: InkPoint) {
        val s = _state.value
        val isHighlighter = s.tool == Tool.HIGHLIGHTER
        val config = s.penConfigs[s.tool] ?: PenConfig()
        currentStrokePageId = pageId
        val toolName = when {
            isHighlighter -> "HIGHLIGHTER"
            else -> when (config.penType) {
                PenType.BALLPOINT -> "PEN"
                PenType.FOUNTAIN -> "PEN_FOUNTAIN"
                PenType.PENCIL -> "PEN_PENCIL"
                PenType.BRUSH -> "PEN_BRUSH"
            }
        }
        liveStroke.value = StrokeDto(
            id = noteStore.newId(),
            tool = toolName,
            color = config.color,
            size = config.size,
            alpha = if (isHighlighter) (config.opacity * 255).toInt().coerceIn(20, 250) else 255,
            points = listOf(point)
        )
    }

    fun strokeMove(point: InkPoint) {
        val cur = liveStroke.value ?: return
        val last = cur.points.lastOrNull()
        if (last != null) {
            val dx = point.x - last.x
            val dy = point.y - last.y
            if (dx * dx + dy * dy < 0.04f) return
        }
        liveStroke.value = cur.copy(points = cur.points + point)
    }

    fun strokeEnd() {
        val stroke = liveStroke.value
        val pageId = currentStrokePageId
        liveStroke.value = null
        currentStrokePageId = null
        if (stroke == null || pageId == null || stroke.points.isEmpty()) return
        commit(UndoOp.ContentAdded(pageId, strokes = listOf(stroke)))
    }

    fun strokeCancel() {
        liveStroke.value = null
        currentStrokePageId = null
    }

    /** Commits a shape as one or more strokes in a single undo step. */
    fun strokeCommitParts(pageId: String, parts: List<List<InkPoint>>) {
        if (parts.isEmpty()) return
        val s = _state.value
        val config = s.penConfigs[Tool.PEN] ?: PenConfig()
        val toolName = when (config.penType) {
            PenType.BALLPOINT -> "PEN"
            PenType.FOUNTAIN -> "PEN_FOUNTAIN"
            PenType.PENCIL -> "PEN_PENCIL"
            PenType.BRUSH -> "PEN_BRUSH"
        }
        val strokes = parts.map { pts ->
            StrokeDto(
                id = noteStore.newId(),
                tool = toolName,
                color = config.color,
                size = config.size,
                alpha = 255,
                points = pts
            )
        }
        commit(UndoOp.ContentAdded(pageId, strokes = strokes))
    }

    // ---------------- eraser ----------------

    fun eraseAt(pageId: String, x: Float, y: Float) {
        val s = _state.value
        val content = s.contents[pageId] ?: return
        val eraser = s.penConfigs[Tool.ERASER]
        val radius = (eraser?.size ?: 14f) * 0.6f
        val precise = eraser?.eraserMode == EraserMode.PRECISE
        if (erasePageId != null && erasePageId != pageId) endErase()
        if (precisePageId != null && precisePageId != pageId) endErase()
        if (precise) {
            // Precise eraser: cut every hit stroke into its remaining pieces.
            val hit = content.strokes.filter { InkGeometry.distanceToStroke(x, y, it) <= radius }
            if (hit.isEmpty()) return
            val createdIds = preciseCreated.map { it.id }.toHashSet()
            hit.forEach { stroke ->
                val pieces = splitStrokeAt(stroke, x, y, radius)
                applyRemove(pageId, listOf(stroke))
                preciseRemovedIds.add(stroke.id)
                if (stroke.id !in createdIds) preciseOriginals.add(stroke)
                if (pieces.isNotEmpty()) {
                    applyAdd(pageId, strokes = pieces)
                    preciseCreated.addAll(pieces)
                }
            }
            precisePageId = pageId
        } else {
            // Stroke eraser: removes whole strokes it touches.
            val hit = content.strokes.filter { InkGeometry.distanceToStroke(x, y, it) <= radius }
            if (hit.isEmpty()) return
            applyRemove(pageId, hit)
            val existing = eraseOp
            eraseOp = if (existing != null) {
                existing.copy(strokes = existing.strokes + hit)
            } else {
                erasePageId = pageId
                UndoOp.ContentRemoved(pageId, strokes = hit)
            }
        }
    }

    /** Pieces left after removing points within the erase circle. */
    private fun splitStrokeAt(stroke: StrokeDto, x: Float, y: Float, radius: Float): List<StrokeDto> {
        val pieces = ArrayList<StrokeDto>()
        var current = ArrayList<InkPoint>()
        for (pt in stroke.points) {
            if (InkGeometry.distance(x, y, pt.x, pt.y) <= radius) {
                if (current.size >= 2) {
                    pieces.add(stroke.copy(id = noteStore.newId(), points = current))
                }
                current = ArrayList()
            } else {
                current.add(pt)
            }
        }
        if (current.size >= 2) pieces.add(stroke.copy(id = noteStore.newId(), points = current))
        return pieces
    }

    // precise-eraser drag accumulators (one composite undo step per drag)
    private var precisePageId: String? = null
    private val preciseOriginals = ArrayList<StrokeDto>() // strokes that existed before the drag
    private val preciseCreated = ArrayList<StrokeDto>()   // pieces created during the drag
    private val preciseRemovedIds = HashSet<String>()     // every id removed during the drag

    fun endErase() {
        val op = eraseOp
        eraseOp = null
        erasePageId = null
        if (op != null) pushUndo(op)
        val pPage = precisePageId
        if (pPage != null) {
            val finalPieces = preciseCreated.filter { it.id !in preciseRemovedIds }
            if (preciseOriginals.isNotEmpty() || finalPieces.isNotEmpty()) {
                pushUndo(UndoOp.CompositeRemoved(pPage, preciseOriginals.toList(), finalPieces))
            }
            precisePageId = null
            preciseOriginals.clear()
            preciseCreated.clear()
            preciseRemovedIds.clear()
        }
    }

    // ---------------- lasso & selection ----------------

    fun lassoBegin(pageId: String, p: InkPoint) {
        clearSelection()
        liveLasso.value = listOf(p)
        currentStrokePageId = pageId
    }

    fun lassoMove(p: InkPoint) {
        val cur = liveLasso.value ?: return
        val last = cur.lastOrNull()
        if (last != null) {
            val dx = p.x - last.x
            val dy = p.y - last.y
            if (dx * dx + dy * dy < 1.5f) return
        }
        liveLasso.value = cur + p
    }

    fun lassoEnd() {
        val poly = liveLasso.value
        liveLasso.value = null
        val pageId = currentStrokePageId
        currentStrokePageId = null
        if (poly == null || pageId == null || poly.size < 5) {
            clearSelection()
            return
        }
        val content = _state.value.contents[pageId] ?: return
        val selStrokes = content.strokes.filter { InkGeometry.strokeInLasso(it, poly) }.map { it.id }
        val selTexts = content.texts.filter { t ->
            val m = PagePainter.measureText(t)
            InkGeometry.polygonContains(poly, t.x + m[0] / 2f, t.y + m[1] / 2f) ||
                InkGeometry.polygonContains(poly, t.x, t.y)
        }.map { it.id }
        val selImages = content.images.filter { img ->
            InkGeometry.polygonContains(poly, img.x + img.w / 2f, img.y + img.h / 2f)
        }.map { it.id }
        val sel = (selStrokes + selTexts + selImages).toSet()
        if (sel.isEmpty()) return
        _state.update { it.copy(selection = sel, selectedPageId = pageId) }
    }

    fun clearSelection() {
        if (_state.value.selection.isNotEmpty()) {
            _state.update { it.copy(selection = emptySet(), selectedPageId = null) }
        }
    }

    fun selectionMoveBy(dx: Float, dy: Float) {
        val pageId = _state.value.selectedPageId ?: return
        val sel = _state.value.selection.toList()
        if (sel.isEmpty() || (dx == 0f && dy == 0f)) return
        applyMove(pageId, sel, dx, dy)
        moveAcc = if (moveAcc != null) {
            moveAcc!!.copy(dx = moveAcc!!.dx + dx, dy = moveAcc!!.dy + dy)
        } else {
            UndoOp.ContentMoved(pageId, sel, dx, dy)
        }
    }

    fun endSelectionMove() {
        val op = moveAcc
        moveAcc = null
        if (op != null) pushUndo(op)
    }

    fun deleteSelection() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val sel = s.selection
        val content = s.contents[pageId] ?: return
        val strokes = content.strokes.filter { it.id in sel }
        val texts = content.texts.filter { it.id in sel }
        val images = content.images.filter { it.id in sel }
        if (strokes.isEmpty() && texts.isEmpty() && images.isEmpty()) return
        commit(UndoOp.ContentRemoved(pageId, strokes, texts, images))
        clearSelection()
    }

    // ---------------- text & images ----------------

    fun addText(pageId: String, x: Float, y: Float, text: String, color: Long, size: Float, width: Float) {
        val t = TextDto(noteStore.newId(), x, y, text, color, size, width)
        commit(UndoOp.ContentAdded(pageId, texts = listOf(t)))
    }

    fun editText(pageId: String, old: TextDto, newText: String, color: Long, size: Float) {
        val new = old.copy(text = newText, color = color, size = size)
        commit(UndoOp.TextEdited(pageId, old, new))
    }

    fun addImage(uri: Uri) {
        viewModelScope.launch {
            val s = _state.value
            val page = s.pages.getOrNull(s.currentPage) ?: return@launch
            val res = noteStore.importImage(notebookId, uri) ?: return@launch
            val (path, dims) = res
            val maxW = page.width * 0.7f
            val w = maxW
            val h = w * dims[1] / dims[0].coerceAtLeast(1)
            val img = com.nanote.app.domain.ImageDto(
                id = noteStore.newId(),
                x = (page.width - w) / 2f,
                y = (page.height - h) / 2f,
                w = w,
                h = h,
                path = path
            )
            commit(UndoOp.ContentAdded(page.id, images = listOf(img)))
        }
    }

    fun decodeImage(rel: String): Bitmap? = noteStore.decodeImage(notebookId, rel)

    // ---------------- notebook ----------------

    fun renameNotebook(title: String) {
        viewModelScope.launch {
            repo.renameNotebook(notebookId, title)
        }
    }

    // ---------------- pages ----------------

    fun addPage(afterIndex: Int) {
        viewModelScope.launch {
            val pages = _state.value.pages
            val ref = pages.getOrNull(afterIndex)
            val template = ref?.template ?: PageTemplate.LINED.name
            val w = ref?.width ?: 595f
            val h = ref?.height ?: 842f
            val page = repo.addPage(notebookId, afterIndex + 1, template, w, h)
            _state.update { s ->
                s.copy(
                    pages = (s.pages + page).sortedBy { it.pageIndex },
                    contents = s.contents + (page.id to PageContentDto.EMPTY),
                    versions = s.versions + (page.id to 1L)
                )
            }
            pushUndo(UndoOp.PageAdded(page))
        }
    }

    fun deletePage(index: Int) {
        viewModelScope.launch {
            val pages = _state.value.pages
            val page = pages.getOrNull(index) ?: return@launch
            repo.deletePageEntity(page)
            _state.update { s ->
                s.copy(
                    pages = s.pages.filter { it.id != page.id },
                    currentPage = s.currentPage.coerceAtMost(
                        (s.pages.size - 2).coerceAtLeast(0)
                    )
                )
            }
            pushUndo(UndoOp.PageRemoved(page, index))
        }
    }

    fun setTemplate(pageId: String, template: String) {
        viewModelScope.launch {
            val old = _state.value.pages.firstOrNull { it.id == pageId }?.template ?: return@launch
            repo.setTemplate(pageId, template)
            _state.update { s ->
                s.copy(
                    pages = s.pages.map { if (it.id == pageId) it.copy(template = template) else it },
                    versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
                )
            }
            pushUndo(UndoOp.TemplateChanged(pageId, old, template))
        }
    }

    // ---------------- undo / redo ----------------

    private fun commit(op: UndoOp) {
        pushUndo(op)
        apply(op)
    }

    private fun pushUndo(op: UndoOp) {
        undoStack.addLast(op)
        if (undoStack.size > 100) undoStack.removeFirst()
        redoStack.clear()
        refreshUndoFlags()
    }

    fun undo() {
        val op = undoStack.removeLastOrNull() ?: return
        applyInverse(op)
        redoStack.addLast(op)
        refreshUndoFlags()
    }

    fun redo() {
        val op = redoStack.removeLastOrNull() ?: return
        apply(op)
        undoStack.addLast(op)
        refreshUndoFlags()
    }

    private fun refreshUndoFlags() {
        _state.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }
    }

    private fun apply(op: UndoOp) {
        when (op) {
            is UndoOp.ContentAdded -> applyAdd(op.pageId, op.strokes, op.texts, op.images)
            is UndoOp.ContentRemoved -> applyRemove(op.pageId, op.strokes, op.texts, op.images)
            is UndoOp.ContentMoved -> applyMove(op.pageId, op.ids, op.dx, op.dy)
            is UndoOp.TextEdited -> applyText(op.pageId, op.old, op.new)
            is UndoOp.CompositeRemoved -> {
                applyRemove(op.pageId, op.removed)
                if (op.added.isNotEmpty()) applyAdd(op.pageId, strokes = op.added)
            }
            is UndoOp.PageAdded -> viewModelScope.launch {
                repo.insertPageEntity(op.page)
                _state.update { s ->
                    s.copy(
                        pages = (s.pages + op.page).sortedBy { it.pageIndex },
                        contents = s.contents +
                            (op.page.id to (s.contents[op.page.id] ?: PageContentDto.EMPTY)),
                        versions = s.versions + (op.page.id to (s.versions[op.page.id] ?: 0L) + 1L)
                    )
                }
            }
            is UndoOp.PageRemoved -> viewModelScope.launch {
                repo.deletePageEntity(op.page)
                _state.update { s -> s.copy(pages = s.pages.filter { it.id != op.page.id }) }
            }
            is UndoOp.TemplateChanged -> applyTemplate(op.pageId, op.new)
        }
    }

    private fun applyInverse(op: UndoOp) {
        when (op) {
            is UndoOp.ContentAdded -> applyRemove(op.pageId, op.strokes, op.texts, op.images)
            is UndoOp.ContentRemoved -> applyAdd(op.pageId, op.strokes, op.texts, op.images)
            is UndoOp.ContentMoved -> applyMove(op.pageId, op.ids, -op.dx, -op.dy)
            is UndoOp.TextEdited -> applyText(op.pageId, op.new, op.old)
            is UndoOp.CompositeRemoved -> {
                applyRemove(op.pageId, op.added)
                applyAdd(op.pageId, strokes = op.removed)
            }
            is UndoOp.PageAdded -> viewModelScope.launch {
                repo.deletePageEntity(op.page)
                _state.update { s -> s.copy(pages = s.pages.filter { it.id != op.page.id }) }
            }
            is UndoOp.PageRemoved -> viewModelScope.launch {
                repo.insertPageEntity(op.page)
                _state.update { s ->
                    s.copy(
                        pages = (s.pages + op.page).sortedBy { it.pageIndex },
                        versions = s.versions + (op.page.id to (s.versions[op.page.id] ?: 0L) + 1L)
                    )
                }
            }
            is UndoOp.TemplateChanged -> applyTemplate(op.pageId, op.old)
        }
    }

    // ---------------- content mutations ----------------

    private fun applyAdd(
        pageId: String,
        strokes: List<StrokeDto> = emptyList(),
        texts: List<TextDto> = emptyList(),
        images: List<com.nanote.app.domain.ImageDto> = emptyList()
    ) {
        if (strokes.isEmpty() && texts.isEmpty() && images.isEmpty()) return
        _state.update { s ->
            val old = s.contents[pageId] ?: PageContentDto.EMPTY
            s.copy(
                contents = s.contents + (pageId to old.copy(
                    strokes = old.strokes + strokes,
                    texts = old.texts + texts,
                    images = old.images + images
                )),
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    private fun applyRemove(
        pageId: String,
        strokes: List<StrokeDto> = emptyList(),
        texts: List<TextDto> = emptyList(),
        images: List<com.nanote.app.domain.ImageDto> = emptyList()
    ) {
        if (strokes.isEmpty() && texts.isEmpty() && images.isEmpty()) return
        _state.update { s ->
            val old = s.contents[pageId] ?: return@update s
            val idsS = strokes.map { it.id }.toSet()
            val idsT = texts.map { it.id }.toSet()
            val idsI = images.map { it.id }.toSet()
            s.copy(
                contents = s.contents + (pageId to old.copy(
                    strokes = old.strokes.filter { it.id !in idsS },
                    texts = old.texts.filter { it.id !in idsT },
                    images = old.images.filter { it.id !in idsI }
                )),
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    private fun applyMove(pageId: String, ids: List<String>, dx: Float, dy: Float) {
        if (ids.isEmpty() || (dx == 0f && dy == 0f)) return
        _state.update { s ->
            val old = s.contents[pageId] ?: return@update s
            val idSet = ids.toHashSet()
            s.copy(
                contents = s.contents + (pageId to old.copy(
                    strokes = old.strokes.map { st ->
                        if (st.id in idSet) st.copy(
                            points = st.points.map { it.copy(x = it.x + dx, y = it.y + dy) }
                        ) else st
                    },
                    texts = old.texts.map {
                        if (it.id in idSet) it.copy(x = it.x + dx, y = it.y + dy) else it
                    },
                    images = old.images.map {
                        if (it.id in idSet) it.copy(x = it.x + dx, y = it.y + dy) else it
                    }
                )),
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    private fun applyText(pageId: String, old: TextDto, new: TextDto) {
        _state.update { s ->
            val content = s.contents[pageId] ?: return@update s
            s.copy(
                contents = s.contents + (pageId to content.copy(
                    texts = content.texts.map { if (it.id == new.id) new else it }
                )),
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    private fun applyTemplate(pageId: String, template: String) {
        viewModelScope.launch { repo.setTemplate(pageId, template) }
        _state.update { s ->
            s.copy(
                pages = s.pages.map { if (it.id == pageId) it.copy(template = template) else it },
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
    }

    private fun markDirty(pageId: String) {
        synchronized(dirtyPages) { dirtyPages.add(pageId) }
    }

    // ---------------- export ----------------

    fun exportPdf(outDir: File, onDone: (File?) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(exporting = true) }
            try {
                flushDirty()
                val nb = notebook ?: return@launch onDone(null)
                val file = pdfOps.exportNotebookPdf(
                    notebookId,
                    nb.title,
                    _state.value.pages,
                    _state.value.contents,
                    repo.pdfFileFor(nb),
                    outDir
                )
                onDone(file)
            } catch (e: Exception) {
                onDone(null)
            } finally {
                _state.update { it.copy(exporting = false) }
            }
        }
    }

    fun exportPng(outDir: File, onDone: (File?) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(exporting = true) }
            try {
                val nb = notebook ?: return@launch onDone(null)
                val index = _state.value.currentPage
                val page = _state.value.pages.getOrNull(index) ?: return@launch onDone(null)
                flushDirty()
                val file = pdfOps.exportPagePng(
                    notebookId,
                    page,
                    _state.value.contents[page.id] ?: PageContentDto.EMPTY,
                    repo.pdfFileFor(nb),
                    outDir,
                    index + 1
                )
                onDone(file)
            } catch (e: Exception) {
                onDone(null)
            } finally {
                _state.update { it.copy(exporting = false) }
            }
        }
    }

    fun savePdfTo(uri: Uri, outDir: File, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val nb = notebook ?: return@launch onDone(false)
            val temp = File(outDir, "tmp_${System.currentTimeMillis()}.pdf")
            try {
                flushDirty()
                val file = pdfOps.exportNotebookPdf(
                    notebookId,
                    nb.title,
                    _state.value.pages,
                    _state.value.contents,
                    repo.pdfFileFor(nb),
                    temp.parentFile!!
                )
                val ok = noteStore.copyFileToUri(file, uri)
                file.delete()
                onDone(ok)
            } catch (e: Exception) {
                temp.delete()
                onDone(false)
            }
        }
    }

    // ---------------- persistence ----------------

    fun flushDirty() {
        val toSave: Map<String, PageContentDto>
        synchronized(dirtyPages) {
            if (dirtyPages.isEmpty()) return
            val s = _state.value
            toSave = dirtyPages.mapNotNull { id ->
                s.contents[id]?.let { id to it }
            }.toMap()
            dirtyPages.clear()
        }
        if (toSave.isEmpty()) return
        viewModelScope.launch {
            noteStore.saveAll(notebookId, toSave)
            notebook?.let { repo.touchNotebook(it.id, _state.value.currentPage) }
        }
    }

    fun flushNow() {
        flushDirty()
    }

    override fun onCleared() {
        // synchronous last-resort save of pending pages
        val s = _state.value
        val toSave: Map<String, PageContentDto>
        synchronized(dirtyPages) {
            toSave = dirtyPages.mapNotNull { id ->
                s.contents[id]?.let { id to it }
            }.toMap()
            dirtyPages.clear()
        }
        if (toSave.isNotEmpty()) {
            kotlinx.coroutines.runBlocking {
                noteStore.saveAll(notebookId, toSave)
            }
        }
        kotlinx.coroutines.runBlocking { pdfRender.close() }
        super.onCleared()
    }
}
