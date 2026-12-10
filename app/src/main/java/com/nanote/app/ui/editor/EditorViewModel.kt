package com.nanote.app.ui.editor

import android.graphics.Bitmap
import android.os.SystemClock
import kotlin.math.min
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.content.Context
import android.content.ClipboardManager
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
import com.nanote.app.domain.ImageDto
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.LaserStyle
import com.nanote.app.domain.LassoSettings
import com.nanote.app.domain.PageContentDto
import com.nanote.app.domain.PageTemplate
import com.nanote.app.domain.PenConfig
import com.nanote.app.domain.PenPresetDto
import com.nanote.app.domain.InkTool
import com.nanote.app.domain.PenType
import com.nanote.app.data.ShapePresetDto
import com.nanote.app.domain.ShapeConfig
import com.nanote.app.domain.ShapeType
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.TextDto
import com.nanote.app.domain.Tool
import com.nanote.app.ink.InkGeometry
import com.nanote.app.ink.PagePainter
import com.nanote.app.ink.SelectionGeometry
import kotlin.math.abs
import kotlin.math.max
import com.nanote.app.ink.ShapeGeometry
import com.nanote.app.pdf.OcrEngine
import com.nanote.app.pdf.OcrState
import com.nanote.app.pdf.PdfOps
import com.nanote.app.pdf.PdfRenderManager
import com.nanote.app.pdf.PdfTextExtractor
import com.nanote.app.pdf.WordBox
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

// ---------------------------------------------------------------- autosave
// The autosave pipeline (JSON encode of the dirty pages, the Room "touch"
// write, and the recomposition that write re-emits through observeNotebook)
// is heavy enough to steal main-thread frames on budget tablets. v2.3.5 and
// earlier fired it blindly on a 700 ms clock — DURING active writing — so
// on a loaded page the ink froze mid-stroke until the pen was lifted, the
// exact moment the cloud icon flipped to "saved". Saving now waits for a
// genuinely quiet moment (no canvas pointer events for AUTOSAVE_IDLE_MS).

/** How often the autosave loop wakes up to look for a quiet moment. */
private const val AUTOSAVE_TICK_MS = 400L

/** Minimum quiet time (no canvas pointer events) before a flush may run. */
private const val AUTOSAVE_IDLE_MS = 1200L

/** Continuous note-taking can go minutes without a single AUTOSAVE_IDLE_MS
 *  pause (pen lifts between words are shorter). Rather than risk losing a
 *  long burst to a crash, the first short pen-up pause (MIN_IDLE_MS) after
 *  this much unflushed dirtiness forces a flush — still never mid-stroke. */
private const val FORCE_FLUSH_MS = 10_000L

/** A flush after FORCE_FLUSH_MS only needs this much pen-up quiet. */
private const val MIN_IDLE_MS = 250L

/** Minimum gap between notebook "touch" DB writes — each one re-emits the
 *  observed notebook row and recomposes the entire editor screen. */
private const val TOUCH_THROTTLE_MS = 5000L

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
        Tool.LASER to PenConfig(0xFFFF453A, 6f, PenType.BALLPOINT),
        Tool.ERASER to PenConfig(0xFF000000, 14f, PenType.BALLPOINT, 0.42f, EraserMode.STROKE)
    ),
    /** Seconds the laser trail stays on screen after the pointer stops. */
    val laserDurationSec: Int = 3,
    /** Laser style: DOT / LINE / DELAY (see [LaserStyle]). */
    val laserStyle: String = LaserStyle.DELAY,
    /** Screen length (dp) of the comet tail in LINE style. */
    val laserTrailDp: Int = 220,
    /** Fade-out duration in milliseconds. */
    val laserFadeMs: Int = 450,
    /** Toolbar schema version of the persisted settings (see ToolSettings.toolbarVersion). */
    val toolbarVersion: Int = 0,
    /** Lasso / selection preferences. */
    val lassoSettings: LassoSettings = LassoSettings(),
    /** Highlighter: hold still to straighten the stroke. */
    val hlStraight: Boolean = false,
    /** True when the editor clipboard holds elements that can be pasted. */
    val hasClipboard: Boolean = false,
    /** User-customized order of tools shown in the floating toolbar. */
    val toolbarTools: List<String> = ToolSettings.DEFAULT_TOOLBAR,
    /** Saved pen presets. */
    val penPresets: List<PenPresetDto> = emptyList(),
    /** User-saved favorite colors. */
    val favoriteColors: List<Long> = emptyList(),
    /** Current shape-tool configuration (type, outline, fill). */
    val shapeConfig: ShapeConfig = ShapeConfig(),
    /** User-specified shape presets. */
    val shapePresets: List<ShapePresetDto> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val selection: Set<String> = emptySet(),
    val selectedPageId: String? = null,
    val exporting: Boolean = false,
    val currentPage: Int = 0,
    /** True once persisted tool settings have been applied. */
    val settingsLoaded: Boolean = false,
    /** Main floating toolbar docked at the top of the screen. */
    val toolbarAtTop: Boolean = false,
    /** Package of the AI assistant chosen by the user ("" = none). */
    val aiAppPackage: String = "",
    /** VERTICAL (continuous) or PAGED (side-by-side, horizontal flips). */
    val pageMode: String = "VERTICAL",
    /** Programmatic page transition style (INSTANT / SLIDE / FADE / FLIP). */
    val transition: String = "SLIDE",
    val transitionMs: Int = 240,
    val quickNav: Boolean = true,
    val flingEnabled: Boolean = true,
    /** Stylus & input preferences (buttons, pressure, finger behaviour). */
    val stylus: com.nanote.app.data.StylusSettings = com.nanote.app.data.StylusSettings(),
    /** Pending programmatic page navigation requested by buttons / keyboard / stylus. */
    val navRequest: PageNavRequest? = null
)

/** A page navigation request — [seq] makes every request unique so a repeat fires again. */
data class PageNavRequest(val target: Int, val seq: Long)

/** Alignment guide (page-local coordinate) displayed while moving a selection. */
data class SnapGuide(val vertical: Boolean, val pos: Float)

/**
 * High-frequency editor flows (live stroke, laser trail, placement…). They are
 * collected by the leaf composables that draw them — never by the editor
 * screen — so a moving pen or laser never recomposes the whole screen.
 */
class EditorLiveFlows(
    val liveStroke: StateFlow<StrokeDto?>,
    val liveLasso: StateFlow<List<InkPoint>?>,
    val laserTrail: StateFlow<List<InkPoint>?>,
    val laserDrawing: StateFlow<Boolean>,
    val snapGuides: StateFlow<List<SnapGuide>>,
    val transformAngle: StateFlow<Float?>,
    val pendingImages: StateFlow<List<EditorViewModel.PendingImage>>,
    val livePlaceRect: StateFlow<FloatArray?>,
    val livePlacePage: StateFlow<String?>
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

    /** Several pages removed together (pages popup multi-select). */
    data class PagesRemoved(val pages: List<PageEntity>) : UndoOp

    data class TemplateChanged(val pageId: String, val old: String, val new: String) : UndoOp

    /**
     * Whole-page content replacement (resize, rotate, group, ungroup, z-order):
     * the snapshot before the operation is restored on undo.
     */
    data class ContentReplaced(
        val pageId: String,
        val old: PageContentDto,
        val new: PageContentDto
    ) : UndoOp

    /** Recolor of selected strokes/texts (single undo step). */
    data class ItemsRecolored(
        val pageId: String,
        val oldStrokes: List<StrokeDto>,
        val newStrokes: List<StrokeDto>,
        val oldTexts: List<TextDto>,
        val newTexts: List<TextDto>
    ) : UndoOp
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    private val repo: LibraryRepository,
    private val noteStore: NoteStore,
    private val pdfOps: PdfOps,
    private val pdfRender: PdfRenderManager,
    private val textExtractor: PdfTextExtractor,
    private val ocrEngine: OcrEngine,
    private val settingsRepo: SettingsRepository,
    private val clipboard: EditorClipboard,
    val translation: com.nanote.app.translation.TranslationCoordinator,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val notebookId: String = checkNotNull(savedStateHandle["notebookId"])

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    /** Live stroke being drawn right now (pen/highlighter). */
    val liveStroke = MutableStateFlow<StrokeDto?>(null)
    /** Live laser pointer trail in content coordinates (null = nothing on screen). */
    val laserTrail = MutableStateFlow<List<InkPoint>?>(null)
    /** Bundle of the high-frequency flows for the canvas / laser layer. */
    val live: EditorLiveFlows by lazy {
        EditorLiveFlows(liveStroke, liveLasso, laserTrail, laserDrawing, snapGuides, transformAngle, pendingImages, livePlaceRect, livePlacePage)
    }
    /** True while the pointer is down with the laser tool. */
    val laserDrawing = MutableStateFlow(false)
    /** Live lasso polygon while lassoing. */
    val liveLasso = MutableStateFlow<List<InkPoint>?>(null)
    /** Active text selection (real words, draggable handles). */
    val textSelection = MutableStateFlow<TextSelection?>(null)
    /** State of the optional OCR pipeline for scanned PDF pages. */
    val ocrState = MutableStateFlow<OcrState>(OcrState.Idle)
    /** Page id for which the "run OCR" prompt should be shown (null = hidden). */
    val ocrPrompt = MutableStateFlow<String?>(null)
    /** Autosave indicator state for the top bar. */
    val saveState = MutableStateFlow(SaveState.SAVED)

    /** Elapsed-realtime of the last canvas pointer event (heartbeat from the
     *  canvas — see [onCanvasInput]). Autosave never runs while the user is
     *  actively interacting; see [AUTOSAVE_IDLE_MS]. */
    @Volatile private var lastInputAt = 0L

    /** Heartbeat from the canvas: called on pointer down and on every event
     *  while a gesture is in progress. A plain timestamp is deliberately
     *  used instead of a down/up gesture counter — a cancelled gesture
     *  coroutine can never leave a dangling counter behind and wedge the
     *  autosave forever. */
    fun onCanvasInput() {
        lastInputAt = SystemClock.elapsedRealtime()
    }
    /** Alignment guides shown while a selection is being moved (page-local). */
    val snapGuides = MutableStateFlow<List<SnapGuide>>(emptyList())
    /** Rotation angle (degrees) shown while rotating the selection. */
    val transformAngle = MutableStateFlow<Float?>(null)

    enum class SaveState { SAVED, PENDING }

    private var notebook: NotebookEntity? = null
    private var loaded = false

    private val dirtyPages = LinkedHashSet<String>()
    /** Elapsed-realtime of the FIRST still-unflushed dirty page (0 = clean). */
    private var dirtySince = 0L
    private val undoStack = ArrayDeque<UndoOp>()
    private val redoStack = ArrayDeque<UndoOp>()

    // accumulated ops during a drag
    private var eraseOp: UndoOp.ContentRemoved? = null
    private var erasePageId: String? = null
    private var moveAcc: UndoOp.ContentMoved? = null

    init {
        viewModelScope.launch {
            // Editor appearance prefs (toolbar position, AI assistant, navigation).
            settingsRepo.editorPrefs.collect { prefs ->
                _state.update {
                    it.copy(
                        toolbarAtTop = prefs.toolbarAtTop,
                        aiAppPackage = prefs.aiAppPackage,
                        pageMode = prefs.pageMode,
                        transition = prefs.transition,
                        transitionMs = prefs.transitionMs,
                        quickNav = prefs.quickNav,
                        flingEnabled = prefs.flingEnabled
                    )
                }
            }
        }
        viewModelScope.launch {
            settingsRepo.stylusSettings.collect { stylus ->
                _state.update { it.copy(stylus = stylus) }
            }
        }
        viewModelScope.launch {
            // Restore persisted tool settings (pen types, colors, presets, toolbar order).
            settingsRepo.migrateToolSettings()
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
                                Tool.LASER to PenConfig(ts.laserColor, ts.laserSize, PenType.BALLPOINT),
                                Tool.ERASER to PenConfig(
                                    0xFF000000, ts.eraserSize, PenType.BALLPOINT, 0.42f,
                                    if (ts.eraserPrecise) EraserMode.PRECISE else EraserMode.STROKE
                                )
                            ),
                            laserDurationSec = ts.laserDurationSec.coerceIn(1, 30),
                            laserStyle = ts.laserStyle.takeIf { it in LaserStyle.ALL } ?: LaserStyle.DELAY,
                            laserTrailDp = ts.laserTrailDp.coerceIn(60, 600),
                            laserFadeMs = ts.laserFadeMs.coerceIn(150, 1500),
                            lassoSettings = ts.lasso,
                            hlStraight = ts.hlStraight,
                            hasClipboard = !clipboard.content.isEmpty,
                            toolbarTools = ts.toolbarTools,
                            toolbarVersion = ts.toolbarVersion,
                            penPresets = ts.penPresets,
                            favoriteColors = ts.favoriteColors,
                            shapeConfig = ts.shape,
                            shapePresets = ts.shapePresets,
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
                if (first && !loaded) {
                    loaded = true
                    loadAll()
                } else if (_state.value.notebook != nb) {
                    // Identical rows (the flow re-query after an unrelated
                    // table write) must not recompose the editor mid-writing.
                    _state.update { it.copy(notebook = nb) }
                }
            }
        }
        // autosave loop — INPUT-AWARE: the flush normally waits for the canvas
        // to be quiet for AUTOSAVE_IDLE_MS (no pointer events at all — no
        // drawing, erasing, lassoing, panning or pinch-zooming). Data that
        // somehow stays dirty past FORCE_FLUSH_MS degrades to needing only a
        // brief pen-up pause. The flush is awaited inside the loop so two
        // saves can never overlap.
        viewModelScope.launch {
            while (true) {
                delay(AUTOSAVE_TICK_MS)
                val now = SystemClock.elapsedRealtime()
                val needed = if (dirtySince != 0L && now - dirtySince >= FORCE_FLUSH_MS)
                    MIN_IDLE_MS else AUTOSAVE_IDLE_MS
                if (now - lastInputAt >= needed) flushDirtySuspend()
            }
        }
    }

    private suspend fun loadAll() {
        val nb = notebook ?: return
        runCatching { repo.touchOpened(notebookId) }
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

    // ---- zoom-adaptive PDF rendering --------------------------------------
    // PDF pages are rasterised by the platform engine, so the only way to keep
    // text razor-sharp at every zoom level is to re-render the visible pages at
    // a resolution that matches the current zoom. The zoom is quantised into a
    // few quality tiers so the LRU cache stays small and pages are not
    // re-rendered on every pinch frame.

    /** Density multiplier applied on top of the on-screen size (oversampling). */
    private val pdfOversample = 2.0f
    /** Hard cap on a rendered bitmap width (keeps memory bounded). */
    private val pdfMaxWidth = 2400
    private var lastVisibleIds: Set<String> = emptySet()
    private var zoomRenderJob: kotlinx.coroutines.Job? = null

    /** Target pixel width for a page at the given zoom tier. */
    private fun pdfTargetWidth(page: PageEntity, zoom: Float): Int {
        val tier = pdfQualityTier(zoom)
        return (page.width * tier * pdfOversample).toInt().coerceIn(600, pdfMaxWidth)
    }

    /** Quantised zoom tiers (1x, 1.6x, 2.5x, 4x, 6x). */
    private fun pdfQualityTier(zoom: Float): Float = when {
        zoom < 1.3f -> 1f
        zoom < 2f -> 1.6f
        zoom < 3.2f -> 2.5f
        zoom < 5f -> 4f
        else -> 6f
    }

    fun onVisiblePagesChanged(visibleIds: Set<String>) {
        lastVisibleIds = visibleIds
        renderVisiblePages()
    }

    /** Called (debounced) by the canvas whenever the zoom level settles. */
    fun onZoomChanged(zoom: Float) {
        zoomRenderJob?.cancel()
        zoomRenderJob = viewModelScope.launch {
            kotlinx.coroutines.delay(280)
            renderVisiblePages()
        }
    }

    private fun renderVisiblePages() {
        val nb = notebook ?: return
        if (nb.kind != "PDF") return
        val file = repo.pdfFileFor(nb) ?: return
        viewModelScope.launch {
            val pages = _state.value.pages
                .filter { it.id in lastVisibleIds && it.pdfPageIndex >= 0 }
                .take(8)
            pages.forEach { page ->
                val target = pdfTargetWidth(page, currentZoom)
                val existing = _state.value.bitmaps[page.id]
                // Skip when a bitmap of the right tier is already there.
                if (existing != null && existing.width == target) return@forEach
                // Skip when a sharper bitmap than requested is cached (zooming out).
                if (existing != null && existing.width > target && existing.width <= pdfMaxWidth) return@forEach
                val bmp = pdfRender.renderPage(file, page.pdfPageIndex, target)
                if (bmp != null) {
                    _state.update { s ->
                        s.copy(
                            bitmaps = s.bitmaps + (page.id to bmp),
                            versions = s.versions + (page.id to (s.versions[page.id] ?: 0L) + 1L)
                        )
                    }
                }
            }
            // Keep only the visible pages' bitmaps in the UI state — otherwise the
            // map grows without bound while scrolling a long PDF (each high-tier
            // page is ~30MB) and the app runs out of memory. The renderer's LRU
            // still holds them, so scrolling back is cheap.
            _state.update { s ->
                if (s.bitmaps.size <= pages.size) s
                else s.copy(bitmaps = s.bitmaps.filterKeys { it in lastVisibleIds })
            }
        }
    }

    /** Current canvas zoom (kept in sync by the editor screen). */
    @Volatile var currentZoom: Float = 1f
        private set

    fun reportZoom(zoom: Float) {
        val changed = pdfQualityTier(zoom) != pdfQualityTier(currentZoom)
        currentZoom = zoom
        if (changed) onZoomChanged(zoom)
    }

    fun setCurrentPage(index: Int) {
        val clamped = index.coerceIn(0, (_state.value.pages.size - 1).coerceAtLeast(0))
        if (_state.value.currentPage != clamped) {
            _state.update { it.copy(currentPage = clamped) }
        }
    }

    // ---------------- tools ----------------

    fun setTool(tool: Tool) {
        if (tool != Tool.TEXT_SELECT) clearTextSelection()
        if (tool != Tool.LASER) laserClear()
        val old = _state.value.tool
        _state.update {
            it.copy(
                tool = tool,
                selection = emptySet(),
                selectedPageId = null
            )
        }
        // Remember the tool we just left so "previous tool" actions can
        // bounce back (also tracked for UI switches, not just stylus buttons).
        if (tool != old) previousTool = old
    }

    fun setToolConfig(tool: Tool, config: PenConfig) {
        _state.update { it.copy(penConfigs = it.penConfigs + (tool to config)) }
        persistToolSettings()
    }

    /**
     * The eraser radius is driven by the universal stylus setting, so the tool
     * dock's size slider routes through here and keeps both in sync (the
     * per-tool config is updated too so the slider reflects the value).
     */
    fun setEraserSize(sizePx: Float) {
        val size = sizePx.coerceIn(6f, 60f)
        _state.update { s ->
            val cfg = s.penConfigs[Tool.ERASER]
            s.copy(
                stylus = s.stylus.copy(eraserSize = size),
                penConfigs = if (cfg != null) s.penConfigs + (Tool.ERASER to cfg.copy(size = size)) else s.penConfigs
            )
        }
        viewModelScope.launch { settingsRepo.setStylusSettings(_state.value.stylus) }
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
        val laser = s.penConfigs[Tool.LASER] ?: PenConfig(0xFFFF453A, 6f)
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
            toolbarTools = s.toolbarTools,
            shape = s.shapeConfig,
            shapePresets = s.shapePresets,
            laserColor = laser.color,
            laserSize = laser.size,
            laserDurationSec = s.laserDurationSec,
            laserStyle = s.laserStyle,
            laserTrailDp = s.laserTrailDp,
            laserFadeMs = s.laserFadeMs,
            hlStraight = s.hlStraight,
            lasso = s.lassoSettings,
            toolbarVersion = ToolSettings.TOOLBAR_VERSION
        )
    }

    private fun persistToolSettings() {
        val snapshot = currentToolSettings()
        viewModelScope.launch { settingsRepo.setToolSettings(snapshot) }
    }

    // ---------------- shape tool ----------------

    fun setShapeConfig(config: ShapeConfig) {
        _state.update { it.copy(shapeConfig = config) }
        persistToolSettings()
    }

    fun saveShapePreset(name: String) {
        val c = _state.value.shapeConfig
        val preset = ShapePresetDto(
            name = name.ifBlank { c.shapeType.name.lowercase().replace('_', ' ') },
            type = c.type, color = c.color, strokeWidth = c.strokeWidth,
            filled = c.filled, fillColor = c.fillColor, fillOpacity = c.fillOpacity
        )
        _state.update {
            it.copy(
                shapePresets = (listOf(preset) + it.shapePresets.filterNot { p ->
                    p.type == preset.type && p.color == preset.color && p.filled == preset.filled &&
                        p.fillColor == preset.fillColor && (p.strokeWidth - preset.strokeWidth).let { d -> d > -0.05f && d < 0.05f }
                }).take(12)
            )
        }
        persistToolSettings()
    }

    fun applyShapePreset(preset: ShapePresetDto) {
        setShapeConfig(
            ShapeConfig(
                type = preset.type, color = preset.color, strokeWidth = preset.strokeWidth,
                filled = preset.filled, fillColor = preset.fillColor, fillOpacity = preset.fillOpacity
            )
        )
    }

    fun deleteShapePreset(name: String) {
        _state.update { it.copy(shapePresets = it.shapePresets.filterNot { p -> p.name == name }) }
        persistToolSettings()
    }

    /** All strokes belonging to the same shape group as [stroke]. */
    private fun List<StrokeDto>.withGroup(stroke: StrokeDto): List<StrokeDto> =
        if (stroke.groupId.isEmpty()) listOf(stroke)
        else filter { it.groupId == stroke.groupId }

    // ---------------- strokes ----------------

    private var currentStrokePageId: String? = null

    /** Set when the highlighter stroke has been straightened by holding still. */
    private var straightLive = false

    /** EMA state of the live stroke's mapped pressure (null = no stroke). */
    private var smoothedPressure: Float? = null

    fun strokeBegin(pageId: String, point: InkPoint) {
        val s = _state.value
        straightLive = false
        smoothedPressure = null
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
        val mapped = mapPressure(point.p)
        smoothedPressure = mapped
        liveStroke.value = StrokeDto(
            id = noteStore.newId(),
            tool = toolName,
            color = config.color,
            size = config.size,
            alpha = if (isHighlighter) (config.opacity * 255).toInt().coerceIn(20, 250) else 255,
            points = listOf(point.copy(p = mapped))
        )
    }

    fun strokeMove(point: InkPoint) {
        val cur = liveStroke.value ?: return
        if (straightLive) {
            // Straight marker: keep only the first point and the pointer.
            liveStroke.value = cur.copy(points = listOf(cur.points.first(), point))
            return
        }
        val last = cur.points.lastOrNull()
        if (last != null) {
            val dx = point.x - last.x
            val dy = point.y - last.y
            if (dx * dx + dy * dy < 0.04f) return
        }
        // Pressure Processing Engine: raw → normalize → threshold → curve →
        // strength → width response, then EMA-smoothed against the previous
        // point so cheap digitizers don't produce a jagged width.
        val mapped = mapPressure(point.p)
        val prev = smoothedPressure ?: mapped
        val smoothed = com.nanote.app.input.PressureEngine.smooth(prev, mapped, _state.value.stylus)
        smoothedPressure = smoothed
        // A fresh immutable instance per point: StateFlow is a value holder and
        // only emits on structural inequality, so mutating a shared list would
        // silently stop live drawing. The copy is a flat list of immutable
        // points and stays cheap for real stroke lengths.
        liveStroke.value = cur.copy(points = cur.points + point.copy(p = smoothed))
    }

    fun strokeEnd() {
        val stroke = liveStroke.value
        val pageId = currentStrokePageId
        liveStroke.value = null
        currentStrokePageId = null
        straightLive = false
        if (stroke == null || pageId == null || stroke.points.isEmpty()) return
        commit(UndoOp.ContentAdded(pageId, strokes = listOf(stroke)))
    }

    fun strokeCancel() {
        liveStroke.value = null
        currentStrokePageId = null
        straightLive = false
    }

    /**
     * Straightens the live highlighter stroke (Notewise-style): called when the
     * pen is held still for a moment while highlighting with the "straight
     * line" option enabled. Further movement keeps the stroke straight.
     */
    fun strokeStraighten() {
        val cur = liveStroke.value ?: return
        if (cur.points.size < 2) return
        straightLive = true
        liveStroke.value = cur.copy(points = listOf(cur.points.first(), cur.points.last()))
    }

    // ---------------- laser pointer (never persisted) ----------------

    private val laserPoints = ArrayList<InkPoint>(512)

    /** Starts a laser trail at [point] (content coordinates). */
    fun laserBegin(point: InkPoint) {
        laserPoints.clear()
        laserPoints.add(point)
        laserDrawing.value = true
        laserTrail.value = laserPoints.toList()
    }

    /** Extends the laser trail. The trail is published as an immutable copy so
     *  the canvas never reads a list the gesture handler is mutating. */
    fun laserMove(point: InkPoint) {
        if (!laserDrawing.value) return
        val last = laserPoints.lastOrNull()
        if (last != null) {
            val dx = point.x - last.x
            val dy = point.y - last.y
            if (dx * dx + dy * dy < 0.25f) return
        }
        laserPoints.add(point)
        // Keep very long presentations cheap: trim the oldest points of an
        // extremely long trail (the head of the trail is what matters).
        if (laserPoints.size > 3000) laserPoints.subList(0, 1000).clear()
        laserTrail.value = laserPoints.toList()
    }

    /** Pointer lifted: the trail stays for [EditorUiState.laserDurationSec] seconds, then fades. */
    fun laserEnd() {
        laserDrawing.value = false
        // Dot style leaves no trail: it vanishes the moment the pointer lifts.
        if (_state.value.laserStyle == LaserStyle.DOT) laserClear()
    }

    /** Removes the trail from the screen immediately. */
    fun laserClear() {
        laserPoints.clear()
        laserDrawing.value = false
        laserTrail.value = null
    }

    fun setLaserDuration(seconds: Int) {
        _state.update { it.copy(laserDurationSec = seconds.coerceIn(1, 30)) }
        persistToolSettings()
    }

    fun setLaserStyle(style: String) {
        if (style !in LaserStyle.ALL) return
        laserClear()
        _state.update { it.copy(laserStyle = style) }
        persistToolSettings()
    }

    fun setLaserTrailDp(dp: Int) {
        _state.update { it.copy(laserTrailDp = dp.coerceIn(60, 600)) }
        persistToolSettings()
    }

    fun setLaserFadeMs(ms: Int) {
        _state.update { it.copy(laserFadeMs = ms.coerceIn(150, 1500)) }
        persistToolSettings()
    }

    /**
     * Commits a geometric shape drawn from (x1,y1) to (x2,y2) as a group of
     * strokes: an optional translucent fill polygon plus one or more opaque
     * constant-width outlines. The whole group is one undo step and is treated
     * as a single object by the lasso, the eraser, move and recolor.
     */
    fun commitShape(pageId: String, type: ShapeType, x1: Float, y1: Float, x2: Float, y2: Float) {
        val cfg = _state.value.shapeConfig
        val parts = ShapeGeometry.build(type, x1, y1, x2, y2)
        val gid = noteStore.newId()
        val strokes = ArrayList<StrokeDto>()
        if (type.hasFill && cfg.filled) {
            parts.fill?.let { poly ->
                strokes += StrokeDto(
                    id = noteStore.newId(),
                    tool = InkTool.SHAPE_FILL,
                    color = cfg.fillColor,
                    size = 0f,
                    alpha = (cfg.fillOpacity * 255).toInt().coerceIn(8, 255),
                    points = poly,
                    groupId = gid
                )
            }
        }
        parts.outlines.forEach { poly ->
            strokes += StrokeDto(
                id = noteStore.newId(),
                tool = InkTool.SHAPE,
                color = cfg.color,
                size = cfg.strokeWidth,
                alpha = 255,
                points = poly,
                groupId = gid
            )
        }
        if (strokes.isNotEmpty()) commit(UndoOp.ContentAdded(pageId, strokes = strokes))
    }

    // ---------------- eraser ----------------

    fun eraseAt(pageId: String, x: Float, y: Float) {
        val s = _state.value
        val content = s.contents[pageId] ?: return
        val eraser = s.penConfigs[Tool.ERASER]
        // Universal eraser size from the stylus settings drives the radius;
        // the per-tool size stays as the fallback.
        val radius = (s.stylus.eraserSize.takeIf { it > 0f } ?: (eraser?.size ?: 14f) * 0.6f) * 0.6f
        val precise = eraser?.eraserMode == EraserMode.PRECISE
        if (erasePageId != null && erasePageId != pageId) endErase()
        if (precisePageId != null && precisePageId != pageId) endErase()
        if (precise) {
            // Precise eraser: cut every hit stroke into its remaining pieces.
            // Shapes (outline + fill group) are removed as a whole instead.
            val hitRaw = content.strokes.filter { InkGeometry.distanceToStroke(x, y, it) <= radius }
            if (hitRaw.isEmpty()) return
            val hit = expandGroups(hitRaw, content.strokes)
            val createdIds = preciseCreated.map { it.id }.toHashSet()
            hit.forEach { stroke ->
                val pieces = if (stroke.groupId.isNotEmpty()) emptyList() else splitStrokeAt(stroke, x, y, radius)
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
            // Stroke eraser: removes whole strokes it touches (shapes are atomic).
            val hit = expandGroups(
                content.strokes.filter { InkGeometry.distanceToStroke(x, y, it) <= radius },
                content.strokes
            )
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

    /** Expands hit strokes to their full shape groups (fill + outlines). */
    private fun expandGroups(hit: List<StrokeDto>, all: List<StrokeDto>): List<StrokeDto> {
        val groups = hit.map { it.groupId }.filter { it.isNotEmpty() }.toSet()
        if (groups.isEmpty()) return hit
        return all.filter { it in hit || (it.groupId.isNotEmpty() && it.groupId in groups) }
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

    private var lassoRectStart: InkPoint? = null

    fun lassoBegin(pageId: String, p: InkPoint) {
        if (!_state.value.lassoSettings.addMode && !_state.value.lassoSettings.subtractMode) clearSelection()
        lassoRectStart = p
        liveLasso.value = listOf(p)
        currentStrokePageId = pageId
    }

    /** Extends the live lasso. In rectangle mode the polygon is rebuilt as the
     *  rectangle from the start point to the current one. */
    fun lassoMove(p: InkPoint) {
        val cur = liveLasso.value ?: return
        val start = lassoRectStart
        if (_state.value.lassoSettings.rectangle && start != null) {
            liveLasso.value = listOf(start, InkPoint(p.x, start.y), p, InkPoint(start.x, p.y), start)
            return
        }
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
        val pageId = currentStrokePageId
        liveLasso.value = null
        lassoRectStart = null
        currentStrokePageId = null
        if (poly == null || pageId == null || poly.size < 3) {
            if (poly == null) clearSelection()
            return
        }
        selectWithPolygon(pageId, poly)
    }

    /**
     * Selects with an arbitrary closed polygon (used by the lasso tool and by
     * "circle to lasso", where a closed pen loop becomes a selection).
     */
    fun selectWithPolygon(pageId: String, poly: List<InkPoint>) {
        val settings = _state.value.lassoSettings
        val content = _state.value.contents[pageId] ?: return
        val hits = HashSet<String>()

        content.strokes.forEach { s ->
            if (!settings.accepts(s.kind)) return@forEach
            val inside = if (settings.fullOnly) strokeFullyInside(s, poly) else InkGeometry.strokeInLasso(s, poly)
            if (inside) hits += s.id
        }
        content.texts.forEach { t ->
            if (!settings.accepts(LassoSettings.KIND_TEXT) || t.locked) return@forEach
            if (elementInPolygon(SelectionGeometry.textBBox(t), poly, settings.fullOnly)) hits += t.id
        }
        content.images.forEach { img ->
            if (!settings.accepts(LassoSettings.KIND_IMAGE) || img.locked) return@forEach
            if (elementInPolygon(SelectionGeometry.imageBBox(img), poly, settings.fullOnly)) hits += img.id
        }
        if (hits.isEmpty()) {
            if (!settings.addMode && !settings.subtractMode) clearSelection()
            return
        }
        // Shapes (outline + fill) and user groups are atomic for the selection.
        val expanded = expandToGroups(hits, content)
        val current = _state.value.selection
        val next = when {
            settings.addMode -> current + expanded
            settings.subtractMode -> current - expanded
            else -> expanded
        }.filter { id -> content.strokes.any { it.id == id } || content.texts.any { it.id == id } || content.images.any { it.id == id } }.toSet()
        _state.update {
            it.copy(
                selection = next,
                selectedPageId = if (next.isEmpty()) null else pageId
            )
        }
    }

    /** True when every sampled point of the stroke lies inside the polygon. */
    private fun strokeFullyInside(s: StrokeDto, poly: List<InkPoint>): Boolean {
        if (s.points.isEmpty()) return false
        val step = if (s.points.size > 60) 3 else 1
        var i = 0
        while (i < s.points.size) {
            if (!InkGeometry.polygonContains(poly, s.points[i].x, s.points[i].y)) return false
            i += step
        }
        return true
    }

    /** Centre inside (partial) or all four corners inside (full) of the polygon. */
    private fun elementInPolygon(bb: FloatArray, poly: List<InkPoint>, fullOnly: Boolean): Boolean {
        val l = bb[0]; val t = bb[1]; val r = bb[2]; val b = bb[3]
        if (!fullOnly) {
            if (InkGeometry.polygonContains(poly, (l + r) / 2f, (t + b) / 2f)) return true
            // any corner inside counts as touched as well
            return InkGeometry.polygonContains(poly, l, t) || InkGeometry.polygonContains(poly, r, t) ||
                InkGeometry.polygonContains(poly, l, b) || InkGeometry.polygonContains(poly, r, b)
        }
        return InkGeometry.polygonContains(poly, l, t) && InkGeometry.polygonContains(poly, r, t) &&
            InkGeometry.polygonContains(poly, l, b) && InkGeometry.polygonContains(poly, r, b)
    }

    /** Adds the shape parts and the user-group members of every hit element. */
    private fun expandToGroups(ids: Set<String>, content: PageContentDto): Set<String> {
        val shapeGroups = content.strokes.filter { it.id in ids && it.groupId.isNotEmpty() }.map { it.groupId }.toSet()
        val bundles = HashSet<String>()
        content.strokes.forEach { if (it.id in ids && it.bundle.isNotEmpty()) bundles += it.bundle }
        content.texts.forEach { if (it.id in ids && it.bundle.isNotEmpty()) bundles += it.bundle }
        content.images.forEach { if (it.id in ids && it.bundle.isNotEmpty()) bundles += it.bundle }
        if (shapeGroups.isEmpty() && bundles.isEmpty()) return ids
        val out = HashSet<String>(ids)
        content.strokes.forEach { s ->
            if ((s.groupId.isNotEmpty() && s.groupId in shapeGroups) || (s.bundle.isNotEmpty() && s.bundle in bundles)) out += s.id
        }
        content.texts.forEach { t -> if (t.bundle.isNotEmpty() && t.bundle in bundles) out += t.id }
        content.images.forEach { i -> if (i.bundle.isNotEmpty() && i.bundle in bundles) out += i.id }
        return out
    }

    fun clearSelection() {
        snapGuides.value = emptyList()
        if (_state.value.selection.isNotEmpty()) {
            _state.update { it.copy(selection = emptySet(), selectedPageId = null) }
        }
    }

    // ---- move with snap-to-align ----

    fun selectionMoveBy(dx: Float, dy: Float) {
        val pageId = _state.value.selectedPageId ?: return
        val sel = _state.value.selection
        if (sel.isEmpty() || (dx == 0f && dy == 0f) || selectionHasLockedImage()) return
        var ndx = dx
        var ndy = dy
        if (_state.value.lassoSettings.snapToAlign) {
            val s = _state.value
            val content = s.contents[pageId]
            val page = s.pages.firstOrNull { it.id == pageId }
            if (content != null && page != null) {
                val bb = SelectionGeometry.selectionBBox(content, sel) ?: return
                val threshold = 7f / currentZoom.coerceAtLeast(0.2f)
                // Candidate lines are computed once per gesture (the other
                // elements do not move while the selection is dragged).
                val others = if (moveAcc == null || snapBoxes == null || snapBoxesPage != pageId) {
                    SelectionGeometry.allBBoxes(content, sel).also {
                        snapBoxes = it
                        snapBoxesPage = pageId
                    }
                } else snapBoxes!!
                // vertical candidates: x positions; horizontal candidates: y positions
                var bestX = Float.MAX_VALUE
                var guideX: Float? = null
                var bestY = Float.MAX_VALUE
                var guideY: Float? = null
                fun considerX(target: Float, moving: Float) {
                    val d = target - moving
                    if (abs(d) < threshold && abs(d) < abs(bestX)) { bestX = d; guideX = target }
                }
                fun considerY(target: Float, moving: Float) {
                    val d = target - moving
                    if (abs(d) < threshold && abs(d) < abs(bestY)) { bestY = d; guideY = target }
                }
                val ml = bb[0] + dx; val mr = bb[2] + dx; val mc = (ml + mr) / 2f
                val mt = bb[1] + dy; val mb = bb[3] + dy; val mcy = (mt + mb) / 2f
                considerX(page.width / 2f, mc)
                considerY(page.height / 2f, mcy)
                others.forEach { o ->
                    considerX(o[0], ml); considerX(o[0], mr); considerX(o[2], ml); considerX(o[2], mr)
                    considerX((o[0] + o[2]) / 2f, mc)
                    considerY(o[1], mt); considerY(o[1], mb); considerY(o[3], mt); considerY(o[3], mb)
                    considerY((o[1] + o[3]) / 2f, mcy)
                }
                if (bestX != Float.MAX_VALUE) ndx = dx + bestX
                if (bestY != Float.MAX_VALUE) ndy = dy + bestY
                val guides = ArrayList<SnapGuide>(2)
                guideX?.let { guides += SnapGuide(vertical = true, pos = it) }
                guideY?.let { guides += SnapGuide(vertical = false, pos = it) }
                snapGuides.value = guides
            }
        }
        applyMove(pageId, sel.toList(), ndx, ndy)
        moveAcc = if (moveAcc != null) {
            moveAcc!!.copy(dx = moveAcc!!.dx + ndx, dy = moveAcc!!.dy + ndy)
        } else {
            UndoOp.ContentMoved(pageId, sel.toList(), ndx, ndy)
        }
    }

    /** Snap candidates of the current move gesture (see [selectionMoveBy]). */
    private var snapBoxes: List<FloatArray>? = null
    private var snapBoxesPage: String? = null

    fun endSelectionMove() {
        snapGuides.value = emptyList()
        snapBoxes = null
        snapBoxesPage = null
        val op = moveAcc
        moveAcc = null
        if (op != null) pushUndo(op)
    }

    // ---- resize / rotate (handles of the selection box) ----

    /** Snapshot of the selected elements at the start of a transform gesture. */
    private var transformOrig: PageContentDto? = null
    private var transformPageId: String? = null
    private var transformBox: FloatArray? = null
    private var transformChanged = false
    private var rotateStartAngle = 0f

    fun beginSelectionTransform() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val content = s.contents[pageId] ?: return
        if (selectionHasLockedImage()) return
        transformPageId = pageId
        transformOrig = content
        transformBox = SelectionGeometry.selectionBBox(content, s.selection)
        transformChanged = false
    }

    /** Angle (degrees) of the pointer relative to the box centre. */
    fun beginSelectionRotation(px: Float, py: Float) {
        beginSelectionTransform()
        val bb = transformBox ?: return
        rotateStartAngle = Math.toDegrees(
            Math.atan2((py - (bb[1] + bb[3]) / 2f).toDouble(), (px - (bb[0] + bb[2]) / 2f).toDouble())
        ).toFloat()
    }

    /**
     * Resizes the selection from [handle] (0..3 = corners TL, TR, BR, BL;
     * 4..7 = edges top, right, bottom, left) to the page-local pointer.
     * Corners keep the aspect ratio, edges stretch one axis only.
     */
    fun selectionResize(handle: Int, px: Float, py: Float) {
        val bb = transformBox ?: return
        val l = bb[0]; val t = bb[1]; val r = bb[2]; val b = bb[3]
        val w = (r - l).coerceAtLeast(1f)
        val h = (b - t).coerceAtLeast(1f)
        var sx = 1f
        var sy = 1f
        var ax = l
        var ay = t
        when (handle) {
            0 -> { ax = r; ay = b; sx = (r - px) / w; sy = (b - py) / h }
            1 -> { ax = l; ay = b; sx = (px - l) / w; sy = (b - py) / h }
            2 -> { ax = l; ay = t; sx = (px - l) / w; sy = (py - t) / h }
            3 -> { ax = r; ay = t; sx = (r - px) / w; sy = (py - t) / h }
            4 -> { ax = l; ay = b; sy = (b - py) / h }
            5 -> { ax = l; ay = t; sx = (px - l) / w }
            6 -> { ax = l; ay = t; sy = (py - t) / h }
            7 -> { ax = r; ay = t; sx = (r - px) / w }
        }
        if (handle < 4) {
            // corners: uniform scale (dominant axis), never below 5 %
            val u = if (abs(sx) > abs(sy)) sx else sy
            val uniform = u.coerceAtLeast(0.05f)
            sx = uniform
            sy = uniform
        } else {
            sx = sx.coerceAtLeast(0.05f)
            sy = sy.coerceAtLeast(0.05f)
        }
        applyTransform { orig ->
            val sel = _state.value.selection
            orig.copy(
                strokes = orig.strokes.map { if (it.id in sel) SelectionGeometry.scaleStroke(it, sx, sy, ax, ay) else it },
                texts = orig.texts.map { if (it.id in sel) SelectionGeometry.scaleText(it, sx, sy, ax, ay) else it },
                images = orig.images.map { if (it.id in sel) SelectionGeometry.scaleImage(it, sx, sy, ax, ay) else it }
            )
        }
    }

    /** Rotates the selection so that the box "up" direction points at the pointer. */
    fun selectionRotate(px: Float, py: Float) {
        val bb = transformBox ?: return
        val cx = (bb[0] + bb[2]) / 2f
        val cy = (bb[1] + bb[3]) / 2f
        val pointer = Math.toDegrees(Math.atan2((py - cy).toDouble(), (px - cx).toDouble())).toFloat()
        var angle = pointer - rotateStartAngle
        // snap to 15° steps when close (Notewise-style)
        val snapped = Math.round(angle / 15f) * 15f
        if (abs(angle - snapped) < 4f) angle = snapped.toFloat()
        angle = ((angle % 360f) + 360f) % 360f
        transformAngle.value = angle
        applyTransform { orig ->
            val sel = _state.value.selection
            orig.copy(
                strokes = orig.strokes.map { if (it.id in sel) SelectionGeometry.rotateStroke(it, angle, cx, cy) else it },
                texts = orig.texts.map { if (it.id in sel) SelectionGeometry.rotateText(it, angle, cx, cy) else it },
                images = orig.images.map { if (it.id in sel) SelectionGeometry.rotateImage(it, angle, cx, cy) else it }
            )
        }
    }

    /** Applies [transform] to the gesture-start snapshot and shows the result. */
    private fun applyTransform(transform: (PageContentDto) -> PageContentDto) {
        val pageId = transformPageId ?: return
        val orig = transformOrig ?: return
        val next = transform(orig)
        if (next == orig) return
        transformChanged = true
        _state.update { s ->
            s.copy(
                contents = s.contents + (pageId to next),
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    /** Finishes a resize / rotation gesture: one undo step for the whole gesture. */
    fun endSelectionTransform() {
        val pageId = transformPageId
        val orig = transformOrig
        transformPageId = null
        transformOrig = null
        transformBox = null
        transformAngle.value = null
        if (pageId == null || orig == null) return
        if (transformChanged) {
            val now = _state.value.contents[pageId]
            if (now != null && now != orig) pushUndo(UndoOp.ContentReplaced(pageId, orig, now))
        }
        transformChanged = false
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

    /** Duplicates the lasso selection with a small offset and selects the copies. */
    fun duplicateSelection() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val content = s.contents[pageId] ?: return
        val sel = s.selection
        val (strokes, texts, images) = rebind(content, sel, 14f, 14f)
        if (strokes.isEmpty() && texts.isEmpty() && images.isEmpty()) return
        commit(UndoOp.ContentAdded(pageId, strokes, texts, images))
        _state.update {
            it.copy(
                selection = (strokes.map { s2 -> s2.id } + texts.map { t -> t.id } + images.map { i -> i.id }).toSet(),
                selectedPageId = pageId
            )
        }
    }

    /**
     * Copies of the selected elements with fresh ids, moved by (dx, dy). Shape
     * groups and user groups get new ids so the copies are independent objects
     * that keep the same internal structure.
     */
    private fun rebind(
        content: PageContentDto,
        ids: Set<String>,
        dx: Float,
        dy: Float
    ): Triple<List<StrokeDto>, List<TextDto>, List<ImageDto>> {
        val groupMap = HashMap<String, String>()
        val bundleMap = HashMap<String, String>()
        val strokes = content.strokes.filter { it.id in ids }.map {
            val gid = if (it.groupId.isEmpty()) "" else groupMap.getOrPut(it.groupId) { noteStore.newId() }
            val bid = if (it.bundle.isEmpty()) "" else bundleMap.getOrPut(it.bundle) { noteStore.newId() }
            it.copy(
                id = noteStore.newId(),
                points = SelectionGeometry.movePoints(it.points, dx, dy),
                groupId = gid,
                bundle = bid
            )
        }
        val texts = content.texts.filter { it.id in ids }.map {
            val bid = if (it.bundle.isEmpty()) "" else bundleMap.getOrPut(it.bundle) { noteStore.newId() }
            it.copy(id = noteStore.newId(), x = it.x + dx, y = it.y + dy, bundle = bid)
        }
        val images = content.images.filter { it.id in ids }.map {
            val bid = if (it.bundle.isEmpty()) "" else bundleMap.getOrPut(it.bundle) { noteStore.newId() }
            it.copy(id = noteStore.newId(), x = it.x + dx, y = it.y + dy, bundle = bid)
        }
        return Triple(strokes, texts, images)
    }

    /** Recolors the selected ink / texts (single undo step). */
    fun recolorSelection(color: Long) {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val content = s.contents[pageId] ?: return
        val oldStrokes = content.strokes.filter { it.id in s.selection }
        val oldTexts = content.texts.filter { it.id in s.selection }
        if (oldStrokes.isEmpty() && oldTexts.isEmpty()) return
        val newStrokes = oldStrokes.map { it.copy(color = color) }
        val newTexts = oldTexts.map { it.copy(color = color) }
        commit(UndoOp.ItemsRecolored(pageId, oldStrokes, newStrokes, oldTexts, newTexts))
    }

    // ---- clipboard ----

    fun copySelection(): Boolean {
        val s = _state.value
        val pageId = s.selectedPageId ?: return false
        val content = s.contents[pageId] ?: return false
        val sel = s.selection
        clipboard.set(
            ClipboardContent(
                strokes = content.strokes.filter { it.id in sel },
                texts = content.texts.filter { it.id in sel },
                images = content.images.filter { it.id in sel }
            )
        )
        _state.update { it.copy(hasClipboard = true) }
        return true
    }

    fun cutSelection() {
        if (!copySelection()) return
        deleteSelection()
    }

    /** Pastes the clipboard onto [pageId] (default: the page in view) slightly offset. */
    fun pasteClipboard(pageId: String? = null) {
        val clip = clipboard.content
        if (clip.isEmpty) return
        val target = pageId ?: _state.value.selectedPageId ?: pageInView() ?: return
        val sel = (clip.strokes.map { it.id } + clip.texts.map { it.id } + clip.images.map { it.id }).toSet()
        val (strokes, texts, images) = rebind(
            PageContentDto(strokes = clip.strokes, texts = clip.texts, images = clip.images),
            sel, 18f, 18f
        )
        commit(UndoOp.ContentAdded(target, strokes, texts, images))
        _state.update {
            it.copy(
                selection = (strokes.map { s -> s.id } + texts.map { t -> t.id } + images.map { i -> i.id }).toSet(),
                selectedPageId = target
            )
        }
    }

    /** Page whose area contains the centre of the viewport. */
    private fun pageInView(): String? = _state.value.pages.getOrNull(_state.value.currentPage)?.id

    // ---- groups & z-order ----

    /** True when every selected element belongs to the same user group. */
    fun selectionIsGrouped(): Boolean {
        val s = _state.value
        val pageId = s.selectedPageId ?: return false
        val content = s.contents[pageId] ?: return false
        val sel = s.selection
        val bundles = ArrayList<String>()
        content.strokes.forEach { if (it.id in sel) bundles += it.bundle }
        content.texts.forEach { if (it.id in sel) bundles += it.bundle }
        content.images.forEach { if (it.id in sel) bundles += it.bundle }
        return bundles.isNotEmpty() && bundles.all { it.isNotEmpty() && it == bundles[0] }
    }

    fun groupSelection() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val orig = s.contents[pageId] ?: return
        val sel = s.selection
        if (sel.size < 2) return
        val id = noteStore.newId()
        val next = orig.copy(
            strokes = orig.strokes.map { if (it.id in sel) it.copy(bundle = id) else it },
            texts = orig.texts.map { if (it.id in sel) it.copy(bundle = id) else it },
            images = orig.images.map { if (it.id in sel) it.copy(bundle = id) else it }
        )
        commit(UndoOp.ContentReplaced(pageId, orig, next))
    }

    fun ungroupSelection() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val orig = s.contents[pageId] ?: return
        val sel = s.selection
        val next = orig.copy(
            strokes = orig.strokes.map { if (it.id in sel) it.copy(bundle = "") else it },
            texts = orig.texts.map { if (it.id in sel) it.copy(bundle = "") else it },
            images = orig.images.map { if (it.id in sel) it.copy(bundle = "") else it }
        )
        commit(UndoOp.ContentReplaced(pageId, orig, next))
    }

    /** Moves the selected elements to the end (front) or the start (back) of their layers. */
    fun reorderSelection(toFront: Boolean) {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val orig = s.contents[pageId] ?: return
        val sel = s.selection
        fun <T> move(list: List<T>, id: (T) -> String): List<T> {
            val kept = list.filter { id(it) !in sel }
            val moved = list.filter { id(it) in sel }
            return if (toFront) kept + moved else moved + kept
        }
        val next = orig.copy(
            strokes = move(orig.strokes) { it.id },
            texts = move(orig.texts) { it.id },
            images = move(orig.images) { it.id }
        )
        if (next == orig) return
        commit(UndoOp.ContentReplaced(pageId, orig, next))
    }

    // ---- handwriting → text ----

    private val _handwritingBusy = MutableStateFlow(false)
    /** True while handwriting recognition is running. */
    val handwritingBusy: StateFlow<Boolean> = _handwritingBusy.asStateFlow()

    fun handwritingRecognitionAvailable(): Boolean = ocrEngine.isAvailable()

    /** True when the selection contains handwriting (pen) strokes. */
    fun selectionHasHandwriting(): Boolean {
        val s = _state.value
        val pageId = s.selectedPageId ?: return false
        val content = s.contents[pageId] ?: return false
        return content.strokes.any { it.id in s.selection && it.kind == LassoSettings.KIND_PEN }
    }

    /**
     * Renders the selected handwriting to a bitmap and recognizes it with the
     * on-device OCR engine. Returns the recognized text (null = nothing
     * recognised); the original strokes are never modified here.
     */
    suspend fun recognizeSelectionHandwriting(): String? {
        val s = _state.value
        val pageId = s.selectedPageId ?: return null
        val content = s.contents[pageId] ?: return null
        val sel = s.selection
        val strokes = content.strokes.filter { it.id in sel && it.kind == LassoSettings.KIND_PEN }
        if (strokes.isEmpty()) return null
        val bb = SelectionGeometry.selectionBBox(content, strokes.map { it.id }.toSet()) ?: return null
        _handwritingBusy.value = true
        return try {
            val pad = 12f
            val scale = 2.5f
            val w = ((bb[2] - bb[0] + pad * 2) * scale).toInt().coerceIn(32, 2400)
            val h = ((bb[3] - bb[1] + pad * 2) * scale).toInt().coerceIn(32, 2400)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(android.graphics.Color.WHITE)
            // Scale first, then translate: a point p must land at
            // pad + (p - bb) * scale, so the selection is fully inside the
            // bitmap no matter where it sits on the page.
            canvas.translate(pad - bb[0] * scale, pad - bb[1] * scale)
            canvas.scale(scale, scale)
            strokes.forEach { st ->
                PagePainter.drawPreviewStroke(
                    canvas, st.copy(color = 0xFF111111, size = max(st.size, 1.6f), alpha = 255)
                )
            }
            ocrEngine.recognizeText(bmp).also { bmp.recycle() }
        } finally {
            _handwritingBusy.value = false
        }
    }

    /** Bounds of the current selection (page-local) or null. */
    fun selectionBounds(): FloatArray? {
        val s = _state.value
        val pageId = s.selectedPageId ?: return null
        val content = s.contents[pageId] ?: return null
        return SelectionGeometry.selectionBBox(content, s.selection)
    }

    fun updateLassoSettings(settings: LassoSettings) {
        _state.update { it.copy(lassoSettings = settings) }
        persistToolSettings()
    }

    fun setHighlighterStraight(enabled: Boolean) {
        _state.update { it.copy(hlStraight = enabled) }
        persistToolSettings()
    }

    /** Renders a low-res PDF page for the thumbnails sidebar (LRU-cached). */
    suspend fun renderPdfThumb(pdfPageIndex: Int, widthPx: Int): android.graphics.Bitmap? {
        val nb = notebook ?: return null
        if (nb.kind != "PDF") return null
        val file = repo.pdfFileFor(nb) ?: return null
        return pdfRender.renderPage(file, pdfPageIndex, widthPx)
    }

    // ---------------- text selection ----------------

    private val pageWordsCache = HashMap<String, List<WordBox>>()
    private val ocrWords = HashMap<String, List<WordBox>>()
    private var lastTextTap: Triple<String, Float, Float>? = null

    /** Tap / long-press on a page: selects the word at page-local (x, y). */
    fun textSelectAt(pageId: String, x: Float, y: Float, longPress: Boolean) {
        lastTextTap = Triple(pageId, x, y)
        viewModelScope.launch {
            val s = _state.value
            ocrPrompt.value = null

            // 1) editable text elements (works in both TEXT and TEXT_SELECT tools)
            val content = s.contents[pageId]
            if (content != null) {
                for (t in content.texts) {
                    val words = TextSel.textElementWords(t)
                    val idx = TextSel.wordAt(words, x, y)
                    if (idx >= 0) {
                        textSelection.value = TextSelection(
                            pageId, SelectionSource.TEXT_ELEMENT, t.id, words, idx, idx
                        )
                        return@launch
                    }
                }
            }

            // Long-press with a finger selects text with any tool active
            // (Notewise-style); a plain tap needs the dedicated text tool.
            if (!longPress && s.tool != Tool.TEXT_SELECT) return@launch

            // 2) PDF text layer (real words with positions) / OCR results
            val page = s.pages.firstOrNull { it.id == pageId } ?: return@launch
            if (page.pdfPageIndex >= 0) {
                val file = notebook?.let { repo.pdfFileFor(it) }
                if (file != null) {
                    val words = ocrWords[pageId]
                        ?: pageWordsCache.getOrPut(pageId) {
                            textExtractor.pageWords(file, page.pdfPageIndex)
                        }
                    val idx = TextSel.wordAt(words, x, y)
                    if (idx >= 0) {
                        textSelection.value = TextSelection(
                            pageId,
                            if (ocrWords.containsKey(pageId)) SelectionSource.OCR
                            else SelectionSource.PDF_LAYER,
                            null, words, idx, idx
                        )
                        return@launch
                    }
                    if (words.isEmpty()) {
                        // scanned page without a text layer -> offer OCR
                        textSelection.value = null
                        ocrPrompt.value = pageId
                    } else {
                        textSelection.value = null
                    }
                    return@launch
                }
            }
            textSelection.value = null
        }
    }

    /** Drags one selection handle to (x, y) page-local. */
    fun moveSelectionHandle(isStart: Boolean, x: Float, y: Float) {
        val sel = textSelection.value ?: return
        val idx = TextSel.nearestWord(sel.words, x, y)
        if (idx < 0) return
        textSelection.value = if (isStart) sel.withStart(idx) else sel.withEnd(idx)
    }

    fun selectAllText() {
        val sel = textSelection.value ?: return
        if (sel.words.isEmpty()) return
        textSelection.value = sel.copy(startIndex = 0, endIndex = sel.words.size - 1)
    }

    fun clearTextSelection() {
        textSelection.value = null
        ocrPrompt.value = null
    }

    fun selectedText(): String = textSelection.value?.selectedText ?: ""

    /** Stamps translucent highlighter bands over the selected lines. */
    fun highlightSelection() {
        val sel = textSelection.value ?: return
        if (sel.selectedWords.isEmpty()) return
        val cfg = _state.value.penConfigs[Tool.HIGHLIGHTER]
            ?: PenConfig(0xFFFFE066, 16f, opacity = 0.42f)
        val alpha = (cfg.opacity * 255).toInt().coerceIn(20, 250)
        val strokes = sel.lineRects.map { r ->
            val midY = (r[1] + r[3]) / 2f
            StrokeDto(
                id = noteStore.newId(),
                tool = "HIGHLIGHTER",
                color = cfg.color,
                size = (r[3] - r[1]).coerceIn(6f, 34f),
                alpha = alpha,
                points = listOf(InkPoint(r[0], midY), InkPoint(r[2], midY))
            )
        }
        if (strokes.isNotEmpty()) {
            commit(UndoOp.ContentAdded(sel.pageId, strokes = strokes))
        }
    }

    /** If a whole text element is selected (lasso or text select), returns its text. */
    fun selectedElementsText(): String {
        val s = _state.value
        val pid = s.selectedPageId ?: return ""
        val content = s.contents[pid] ?: return ""
        return content.texts.filter { it.id in s.selection }.joinToString("\n") { it.text }
    }

    /** Text of the active selection (word-level or element-level). */
    fun anySelectedText(): String {
        textSelection.value?.let { return it.selectedText }
        return selectedElementsText()
    }

    /**
     * Opens the in-app translation popup for the current selection. Handwriting
     * (strokes without a text element) is first recognized with the on-device
     * OCR engine — the recognized text stays editable in the popup.
     */
    fun translateSelection() {
        viewModelScope.launch {
            val direct = anySelectedText()
            if (direct.isNotBlank()) {
                translation.request(direct)
                return@launch
            }
            // No text element: selection is handwriting → recognize it first.
            if (handwritingRecognitionAvailable()) {
                val recognized = recognizeSelectionHandwriting()
                if (recognized.isNullOrBlank()) {
                    translation.showError("No handwriting recognized in the selection — try selecting larger handwriting")
                } else {
                    translation.request(recognized)
                }
            } else {
                translation.showError("Handwriting recognition is not available on this device (no Google Play services)")
            }
        }
    }

    /**
     * Text of the current selection for the NaNote Learning Engine — text
     * boxes/word selection directly, handwriting via on-device OCR. Returns
     * null when nothing usable is selected.
     */
    suspend fun studySelectionText(): String? {
        val direct = anySelectedText()
        if (direct.isNotBlank()) return direct
        if (handwritingRecognitionAvailable()) {
            return recognizeSelectionHandwriting()?.takeIf { it.isNotBlank() }
        }
        return null
    }

    /**
     * Inserts a translation into the current page as a new editable text box
     * and (via the shared nav-request mechanism) scrolls the view to it so
     * the insertion is immediately visible.
     */
    fun insertTranslationIntoNote(text: String) {
        if (text.isBlank()) return
        val s = _state.value
        val pageId = s.selectedPageId ?: s.pages.firstOrNull()?.id ?: return
        val page = s.pages.firstOrNull { it.id == pageId }
        val size = 16f
        val width = ((page?.width ?: 595f) * 0.6f).coerceAtLeast(120f)
        addText(pageId, 24f, 24f, text, 0xFF1F2937, size, width)
        // Bring the inserted text into view (animated page jump like the quick bar).
        val index = s.pages.indexOfFirst { it.id == pageId }
        if (index >= 0) requestPage(index)
    }

    fun runOcr(pageId: String) {
        if (ocrState.value is OcrState.Running) return
        viewModelScope.launch {
            val s = _state.value
            val page = s.pages.firstOrNull { it.id == pageId } ?: return@launch
            val idx = page.pdfPageIndex
            if (idx < 0) return@launch
            val file = notebook?.let { repo.pdfFileFor(it) } ?: return@launch
            ocrState.value = OcrState.Running
            ocrPrompt.value = null
            try {
                val w = (page.width * 2f).toInt().coerceAtMost(2200)
                val bmp = pdfRender.renderPage(file, idx, w)
                    ?: throw IllegalStateException("page render failed")
                val words = ocrEngine.recognize(bmp, page.width, page.height)
                ocrWords[pageId] = words
                ocrState.value = OcrState.Done
                if (words.isNotEmpty()) {
                    // select the word closest to the last tap
                    val tap = lastTextTap
                    if (tap != null && tap.first == pageId) {
                        val i = TextSel.wordAt(words, tap.second, tap.third)
                        val idxSel = if (i >= 0) i else 0
                        textSelection.value = TextSelection(
                            pageId, SelectionSource.OCR, null, words, idxSel, idxSel
                        )
                    }
                }
            } catch (e: Exception) {
                ocrState.value = OcrState.Unavailable
            }
        }
    }

    fun dismissOcrPrompt() {
        ocrPrompt.value = null
    }

    // ---------------- document search ----------------

    data class SearchHit(
        val pageIndex: Int,
        val pageId: String,
        val snippet: String,
        val wordIndex: Int,
        val source: SelectionSource,
        val textElementId: String? = null
    )

    /** Generation guard: only the newest search may deliver results. */
    private val searchGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    /** Searches the real text of the document (PDF layer + OCR + text elements). */
    fun searchDocument(
        query: String,
        onResults: (List<SearchHit>, Boolean) -> Unit
    ) {
        val gen = searchGeneration.incrementAndGet()
        viewModelScope.launch {
            // Debounce: the sheet fires a search per keystroke; extracting PDF
            // words is expensive, so give fast typists a moment to finish.
            kotlinx.coroutines.delay(250)
            if (searchGeneration.get() != gen) return@launch
            val results = ArrayList<SearchHit>()
            val s = _state.value
            val q = query.trim()
            if (q.length < 2) {
                if (searchGeneration.get() == gen) onResults(emptyList(), true)
                return@launch
            }
            val file = notebook
                ?.takeIf { it.kind == "PDF" }
                ?.let { repo.pdfFileFor(it) }

            s.pages.forEachIndexed { pageIndex, page ->
                if (searchGeneration.get() != gen) return@launch // superseded — stop early
                if (results.size >= 120) return@forEachIndexed
                // PDF words (text layer or OCR)
                if (page.pdfPageIndex >= 0 && file != null) {
                    val words = ocrWords[page.id]
                        ?: pageWordsCache.getOrPut(page.id) {
                            textExtractor.pageWords(file, page.pdfPageIndex)
                        }
                    searchWords(words, q, pageIndex, page.id, null)?.let { results.addAll(it) }
                }
                // editable text elements
                val content = s.contents[page.id]
                content?.texts?.forEach { t ->
                    val words = TextSel.textElementWords(t)
                    searchWords(words, q, pageIndex, page.id, t.id)?.let { hits ->
                        results.addAll(hits.map { it.copy(textElementId = t.id) })
                    }
                }
                if (searchGeneration.get() == gen) onResults(results.toList(), false)
            }
            if (searchGeneration.get() == gen) onResults(results.toList(), true)
        }
    }

    /** Selects the exact word of a search hit (used by document search jumps). */
    fun selectSearchHit(hit: SearchHit) {
        viewModelScope.launch {
            if (hit.source == SelectionSource.TEXT_ELEMENT) {
                val t = _state.value.contents[hit.pageId]?.texts
                    ?.firstOrNull { it.id == hit.textElementId } ?: return@launch
                val words = TextSel.textElementWords(t)
                if (words.isNotEmpty()) {
                    val idx = hit.wordIndex.coerceIn(0, words.size - 1)
                    textSelection.value = TextSelection(
                        hit.pageId, SelectionSource.TEXT_ELEMENT, t.id, words, idx, idx
                    )
                }
            } else {
                val page = _state.value.pages.firstOrNull { it.id == hit.pageId }
                    ?: return@launch
                val file = notebook?.let { repo.pdfFileFor(it) } ?: return@launch
                val words = ocrWords[hit.pageId]
                    ?: pageWordsCache.getOrPut(hit.pageId) {
                        textExtractor.pageWords(file, page.pdfPageIndex)
                    }
                if (words.isNotEmpty()) {
                    val idx = hit.wordIndex.coerceIn(0, words.size - 1)
                    textSelection.value = TextSelection(
                        hit.pageId,
                        if (ocrWords.containsKey(hit.pageId)) SelectionSource.OCR
                        else SelectionSource.PDF_LAYER,
                        null, words, idx, idx
                    )
                }
            }
        }
    }

    private fun searchWords(
        words: List<WordBox>,
        query: String,
        pageIndex: Int,
        pageId: String,
        elementId: String?
    ): List<SearchHit>? {
        if (words.isEmpty()) return null
        val sb = StringBuilder()
        val map = ArrayList<Int>()
        words.forEachIndexed { i, w ->
            if (i > 0) {
                sb.append(' ')
                map.add(-1)
            }
            w.text.forEach { ch ->
                sb.append(ch)
                map.add(i)
            }
        }
        val hay = sb.toString().lowercase()
        val needle = query.lowercase()
        val out = ArrayList<SearchHit>()
        var from = 0
        while (out.size < 8) {
            val at = hay.indexOf(needle, from)
            if (at < 0) break
            val wordIdx = map.getOrNull(at).takeIf { it != null && it >= 0 }
                ?: map.getOrNull((at until map.size).firstOrNull { map[it] >= 0 } ?: at)
                ?: 0
            val snippetRange = (at - 34).coerceAtLeast(0)..(at + needle.length + 34).coerceAtMost(sb.length)
            val snippet = sb.substring(snippetRange.first, snippetRange.last).replace('\n', ' ').trim()
            out.add(
                SearchHit(
                    pageIndex = pageIndex,
                    pageId = pageId,
                    snippet = snippet,
                    wordIndex = wordIdx.coerceAtLeast(0),
                    source = if (elementId != null) SelectionSource.TEXT_ELEMENT else SelectionSource.PDF_LAYER,
                    textElementId = elementId
                )
            )
            from = at + needle.length
        }
        return out.ifEmpty { null }
    }

    // ---------------- pages (duplicate / reorder) ----------------

    fun duplicatePage(index: Int) {
        viewModelScope.launch {
            val page = _state.value.pages.getOrNull(index) ?: return@launch
            val content = _state.value.contents[page.id] ?: PageContentDto.EMPTY
            val copy = repo.duplicatePage(page)
            noteStore.saveAll(notebookId, mapOf(copy.id to content))
            // Rebuild the list from the LIVE state inside the update — the DB
            // suspension above may have raced with a concurrent delete/move and a
            // stale snapshot would resurrect deleted pages in the UI.
            var vanished = false
            _state.update { st ->
                val srcIdx = st.pages.indexOfFirst { it.id == page.id }
                if (srcIdx < 0) {
                    vanished = true
                    st
                } else {
                    val newList = ArrayList<PageEntity>(st.pages.size + 1)
                    newList.addAll(st.pages)
                    newList.add((srcIdx + 1).coerceAtMost(newList.size), copy)
                    st.copy(
                        pages = newList.mapIndexed { i, p -> p.copy(pageIndex = i) },
                        contents = st.contents + (copy.id to content),
                        versions = st.versions + (copy.id to 1L)
                    )
                }
            }
            if (vanished) {
                // Source was deleted while we were duplicating — drop the copy too.
                repo.deletePageEntity(copy)
            }
        }
    }

    /** Deletes several pages at once (single undo step, indices in current order). */
    fun deletePages(indices: List<Int>) {
        viewModelScope.launch {
            val pages = _state.value.pages
            val sorted = indices.distinct().sortedDescending().filter { it in pages.indices }
            if (sorted.isEmpty()) return@launch
            if (pages.size - sorted.size < 1) return@launch
            val removed = ArrayList<Pair<PageEntity, Int>>()
            val removedIds = sorted.mapNotNull { pages.getOrNull(it)?.id }.toSet()
            sorted.forEach { idx ->
                val page = pages[idx]
                repo.deletePageEntity(page)
                removed.add(page to idx)
            }
            _state.update { s ->
                val remaining = s.pages.filter { it.id !in removedIds }
                s.copy(
                    pages = remaining.reindexed(),
                    currentPage = s.currentPage.coerceIn(0, (remaining.size - 1).coerceAtLeast(0))
                )
            }
            pushUndo(UndoOp.PagesRemoved(removed.sortedBy { it.second }.map { it.first }))
        }
    }

    /** Duplicates the given pages (copies their content too), inserting after them. */
    fun duplicatePages(indices: List<Int>) {
        viewModelScope.launch {
            val sorted = indices.distinct().sorted()
            if (sorted.isEmpty()) return@launch
            val added = ArrayList<Pair<PageEntity, PageContentDto>>()
            // Duplicate in the DB first; the UI list is rebuilt from the live
            // state inside the update (races with deletes would otherwise show
            // ghost pages that vanish on reopen).
            for (idx in sorted) {
                val page = _state.value.pages.getOrNull(idx) ?: continue
                val content = _state.value.contents[page.id] ?: PageContentDto.EMPTY
                val copy = repo.duplicatePage(page)
                noteStore.saveAll(notebookId, mapOf(copy.id to content))
                added.add(copy to content)
            }
            _state.update { st ->
                val list = ArrayList<PageEntity>(st.pages)
                added.forEach { (src, _) ->
                    val at = list.indexOfFirst { it.id == src.id }
                    if (at >= 0) list.add(at + 1, src) else list.add(src)
                }
                st.copy(
                    pages = list.mapIndexed { i, p -> p.copy(pageIndex = i) },
                    contents = st.contents + added.associate { it.first.id to it.second },
                    versions = st.versions + added.associate { it.first.id to 1L }
                )
            }
            repo.reorderPages(_state.value.pages)
        }
    }

    fun movePage(from: Int, to: Int) {
        viewModelScope.launch {
            var moved: List<PageEntity>? = null
            _state.update { st ->
                if (from == to || from !in st.pages.indices || to !in st.pages.indices) st
                else {
                    val pages = st.pages.toMutableList()
                    val page = pages.removeAt(from)
                    pages.add(to, page)
                    val list = pages.mapIndexed { i, p -> p.copy(pageIndex = i) }
                    moved = list
                    st.copy(pages = list)
                }
            }
            moved?.let { repo.reorderPages(it) }
        }
    }

    fun setToolbarAtTop(top: Boolean) {
        _state.update { it.copy(toolbarAtTop = top) }
        viewModelScope.launch { settingsRepo.setToolbarAtTop(top) }
    }

    // ---------------- navigation preferences ----------------

    fun setPageMode(mode: String) {
        _state.update { it.copy(pageMode = mode) }
        viewModelScope.launch { settingsRepo.setEditorPrefsValue(currentEditorPrefs()) }
    }

    fun setTransition(style: String) {
        _state.update { it.copy(transition = style) }
        viewModelScope.launch { settingsRepo.setEditorPrefsValue(currentEditorPrefs()) }
    }

    fun setTransitionMs(ms: Int) {
        _state.update { it.copy(transitionMs = ms.coerceIn(90, 800)) }
        viewModelScope.launch { settingsRepo.setEditorPrefsValue(currentEditorPrefs()) }
    }

    fun setQuickNav(visible: Boolean) {
        _state.update { it.copy(quickNav = visible) }
        viewModelScope.launch { settingsRepo.setEditorPrefsValue(currentEditorPrefs()) }
    }

    fun setFlingEnabled(enabled: Boolean) {
        _state.update { it.copy(flingEnabled = enabled) }
        viewModelScope.launch { settingsRepo.setEditorPrefsValue(currentEditorPrefs()) }
    }

    private fun currentEditorPrefs(): com.nanote.app.data.EditorPrefs {
        val s = _state.value
        return com.nanote.app.data.EditorPrefs(
            toolbarAtTop = s.toolbarAtTop,
            aiAppPackage = s.aiAppPackage,
            pageMode = s.pageMode,
            transition = s.transition,
            transitionMs = s.transitionMs,
            quickNav = s.quickNav,
            flingEnabled = s.flingEnabled
        )
    }

    /**
     * Page turn used by the quick bar, the keyboard and the stylus buttons.
     * Emits a [PageNavRequest] that the screen turns into the configured
     * animated transition (and scrolls the canvas to the page).
     */
    fun turnPage(delta: Int) {
        val s = _state.value
        if (s.pages.isEmpty()) return
        val target = when {
            delta >= Int.MAX_VALUE / 2 -> s.pages.lastIndex
            delta <= Int.MIN_VALUE / 2 -> 0
            else -> (s.currentPage + delta).coerceIn(0, s.pages.lastIndex)
        }
        requestPage(target)
    }

    /** Requests an animated jump to [target] (used by turnPage and page-delete). */
    fun requestPage(target: Int) {
        val clamped = target.coerceIn(0, (_state.value.pages.size - 1).coerceAtLeast(0))
        _state.update { it.copy(navRequest = PageNavRequest(clamped, System.nanoTime())) }
    }

    /** Clears a consumed navigation request (called by the screen after animating). */
    fun clearNavRequest() {
        if (_state.value.navRequest != null) _state.update { it.copy(navRequest = null) }
    }

    // ---------------- stylus actions ----------------

    private var lastToolBeforeEraser: Tool = Tool.PEN
    /** Tool active before the current one (updated on every real tool switch). */
    private var previousTool: Tool = Tool.PEN

    /** One-shot requests from stylus button actions (e.g. open tool settings). */
    private val _stylusActionTrigger = MutableStateFlow<String?>(null)
    val stylusActionTrigger: StateFlow<String?> = _stylusActionTrigger.asStateFlow()
    fun consumeStylusActionTrigger() { _stylusActionTrigger.value = null }

    /** Executes a stylus button action (see [com.nanote.app.data.StylusAction]). */
    fun executeStylusAction(action: String) {
        val s = _state.value
        when (action) {
            com.nanote.app.data.StylusAction.NONE -> Unit
            com.nanote.app.data.StylusAction.TOGGLE_ERASER -> {
                if (s.tool == Tool.ERASER) {
                    setTool(lastToolBeforeEraser.takeIf { it != Tool.ERASER } ?: Tool.PEN)
                } else {
                    lastToolBeforeEraser = s.tool
                    setTool(Tool.ERASER)
                }
            }
            com.nanote.app.data.StylusAction.TOGGLE_PEN -> setTool(Tool.PEN)
            com.nanote.app.data.StylusAction.PREVIOUS_TOOL -> setTool(previousTool.takeIf { it != s.tool } ?: Tool.PEN)
            com.nanote.app.data.StylusAction.LASER -> setTool(Tool.LASER)
            com.nanote.app.data.StylusAction.LASSO -> setTool(Tool.LASSO)
            com.nanote.app.data.StylusAction.UNDO -> undo()
            com.nanote.app.data.StylusAction.REDO -> redo()
            com.nanote.app.data.StylusAction.NEXT_PAGE -> turnPage(1)
            com.nanote.app.data.StylusAction.PREVIOUS_PAGE -> turnPage(-1)
            // Universal Stylus System: direct tool + navigation actions.
            com.nanote.app.data.StylusAction.TOOL_PEN -> setTool(Tool.PEN)
            com.nanote.app.data.StylusAction.TOOL_PENCIL -> {
                setPenType(PenType.PENCIL); setTool(Tool.PEN)
            }
            com.nanote.app.data.StylusAction.TOOL_FOUNTAIN -> {
                setPenType(PenType.FOUNTAIN); setTool(Tool.PEN)
            }
            com.nanote.app.data.StylusAction.TOOL_BRUSH -> {
                setPenType(PenType.BRUSH); setTool(Tool.PEN)
            }
            com.nanote.app.data.StylusAction.TOOL_HIGHLIGHTER -> setTool(Tool.HIGHLIGHTER)
            com.nanote.app.data.StylusAction.TOOL_ERASER -> {
                lastToolBeforeEraser = s.tool
                setTool(Tool.ERASER)
            }
            com.nanote.app.data.StylusAction.TOOL_TEXT -> setTool(Tool.TEXT)
            com.nanote.app.data.StylusAction.TOOL_SHAPES -> setTool(Tool.SHAPE)
            com.nanote.app.data.StylusAction.ZOOM_IN -> zoomRequest(1.25f)
            com.nanote.app.data.StylusAction.ZOOM_OUT -> zoomRequest(0.8f)
            com.nanote.app.data.StylusAction.TOOL_SETTINGS -> _stylusActionTrigger.value = "TOOL_SETTINGS"
        }
    }

    /** Requests a relative zoom change from the screen's zoom state. */
    private fun zoomRequest(factor: Float) {
        _stylusActionTrigger.value = "ZOOM:$factor"
    }

    /** Switches the ballpoint/fountain/pencil/brush tip of the PEN tool. */
    private fun setPenType(type: PenType) {
        val s = _state.value
        val config = s.penConfigs[Tool.PEN] ?: PenConfig()
        setToolConfig(Tool.PEN, config.copy(penType = type))
    }

    /** Updates the persisted stylus settings (finger mode, actions…). */
    fun updateStylus(transform: (com.nanote.app.data.StylusSettings) -> com.nanote.app.data.StylusSettings) {
        val next = transform(_state.value.stylus)
        _state.update { it.copy(stylus = next) }
        viewModelScope.launch { settingsRepo.setStylusSettings(next) }
    }

    /**
     * Pressure mapping used for every new ink point: normalize (pen's real
     * range) → threshold → curve → strength → width response, with the live
     * tilt widening the stroke when that profile option is on.
     */
    fun mapPressure(raw: Float): Float {
        val stylus = _state.value.stylus
        val mapped = com.nanote.app.input.PressureEngine.mapPoint(raw, stylus)
        val tilt = com.nanote.app.input.StylusInputMonitor.liveState.value.tilt
        return com.nanote.app.input.PressureEngine.tiltBoost(mapped, tilt, stylus)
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

    /**
     * Commits an inline text-editing session as one undo step: a new element
     * ([original] == null) or an edited one. Empty text removes the element.
     */
    fun commitText(pageId: String, original: TextDto?, edited: TextDto) {
        val text = edited.text
        if (original == null) {
            if (text.isBlank()) return
            commit(UndoOp.ContentAdded(pageId, texts = listOf(edited)))
            _state.update { it.copy(selection = setOf(edited.id), selectedPageId = pageId) }
        } else if (text != original.text || edited != original) {
            if (text.isBlank()) {
                commit(UndoOp.ContentRemoved(pageId, texts = listOf(original)))
            } else {
                commit(UndoOp.TextEdited(pageId, original, edited))
            }
        }
    }

    /** Live update of the selected texts (formatting from the context bar); one undo step per session. */
    fun updateSelectedTexts(transform: (TextDto) -> TextDto) {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        _state.update { st ->
            val content = st.contents[pageId] ?: return@update st
            st.copy(
                contents = st.contents + (pageId to content.copy(
                    texts = content.texts.map { if (it.id in st.selection) transform(it) else it }
                )),
                versions = st.versions + (pageId to (st.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    /** Locks / unlocks every selected text or image (locked items are skipped by the lasso). */
    fun toggleLockSelection() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val orig = s.contents[pageId] ?: return
        val sel = s.selection
        val anyUnlocked = orig.images.any { it.id in sel && !it.locked } || orig.texts.any { it.id in sel && !it.locked }
        val next = orig.copy(
            images = orig.images.map { if (it.id in sel) it.copy(locked = anyUnlocked) else it },
            texts = orig.texts.map { if (it.id in sel) it.copy(locked = anyUnlocked) else it }
        )
        commit(UndoOp.ContentReplaced(pageId, orig, next))
    }

    fun selectionHasLocked(): Boolean {
        val s = _state.value
        val pageId = s.selectedPageId ?: return false
        val content = s.contents[pageId] ?: return false
        return content.images.any { it.id in s.selection && it.locked } || content.texts.any { it.id in s.selection && it.locked }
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

    // ---------------- image tool: placement, editing, crop, replace ----------------

    /** Image waiting to be placed on the canvas (tap to place / drag to size). */
    data class PendingImage(val path: String, val srcW: Int, val srcH: Int)

    private val _pendingImages = MutableStateFlow<List<PendingImage>>(emptyList())
    /** Images picked by the user that still have to be placed (in picking order). */
    val pendingImages: StateFlow<List<PendingImage>> = _pendingImages.asStateFlow()

    /** Id of the image that was just auto-placed (the screen opens its panel). */
    private val _autoPlacedImageId = MutableStateFlow<String?>(null)
    val autoPlacedImageId: StateFlow<String?> = _autoPlacedImageId.asStateFlow()

    fun consumeAutoPlacedImage() {
        _autoPlacedImageId.value = null
    }

    /** Live rectangle (page-local l,t,r,b) while dragging to place an image. */
    val livePlaceRect = MutableStateFlow<FloatArray?>(null)

    /** Page (id) the live placement rectangle belongs to. */
    val livePlacePage = MutableStateFlow<String?>(null)
    private var placePageId: String? = null
    private var placeStart: InkPoint? = null

    /**
     * Copies every picked image into the notebook and places it immediately in
     * the middle of the CURRENT page (cascade offsets when several images are
     * picked at once). The last one is selected and [autoPlacedImageId] fires so
     * the editor opens the appearance panel — the user sees the image on the
     * page right away and can adjust opacity / borders / crop.
     */
    fun importImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val s = _state.value
            val page = s.pages.getOrNull(s.currentPage) ?: return@launch
            val images = ArrayList<ImageDto>()
            var lastId: String? = null
            uris.forEachIndexed { i, uri ->
                val res = noteStore.importImage(notebookId, uri) ?: return@forEachIndexed
                val (path, dims) = res
                val srcW = dims[0].coerceAtLeast(1)
                val srcH = dims[1].coerceAtLeast(1)
                var w = (page.width * 0.62f).coerceAtMost(430f)
                var h = w * srcH / srcW
                if (h > page.height * 0.62f) {
                    h = page.height * 0.62f
                    w = h * srcW / srcH
                }
                val cascade = (i % 4) * 26f
                val img = ImageDto(
                    id = noteStore.newId(),
                    x = ((page.width - w) / 2f + cascade).coerceIn(0f, (page.width - w).coerceAtLeast(0f)),
                    y = ((page.height - h) / 2f + cascade).coerceIn(0f, (page.height - h).coerceAtLeast(0f)),
                    w = w, h = h, path = path
                )
                images += img
                lastId = img.id
            }
            if (images.isEmpty()) return@launch
            commit(UndoOp.ContentAdded(page.id, images = images))
            _state.update { it.copy(selection = setOf(lastId!!), selectedPageId = page.id) }
            _autoPlacedImageId.value = lastId
            // Legacy tap-to-place queue is no longer used when auto-placing.
            _pendingImages.value = emptyList()
        }
    }

    /** Imports the image currently on the system clipboard (if any). */
    fun importClipboardImage(context: Context): Boolean {
        val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClip
        val uri = clip?.getItemAt(0)?.uri
        if (uri != null) {
            importImages(listOf(uri))
            return true
        }
        return false
    }

    fun hasPendingImages(): Boolean = _pendingImages.value.isNotEmpty()

    /** Tap/drag on the canvas while images are pending: starts sizing the placement. */
    fun placeBegin(pageId: String, p: InkPoint) {
        if (_pendingImages.value.isEmpty()) return
        placePageId = pageId
        placeStart = p
        livePlacePage.value = pageId
        livePlaceRect.value = floatArrayOf(p.x, p.y, p.x, p.y)
    }

    fun placeMove(p: InkPoint) {
        val start = placeStart ?: return
        livePlaceRect.value = floatArrayOf(
            min(start.x, p.x), min(start.y, p.y), max(start.x, p.x), max(start.y, p.y)
        )
    }

    /** Finishes the placement: the image keeps its aspect ratio inside the dragged box. */
    fun placeEnd() {
        val rect = livePlaceRect.value
        val pageId = placePageId
        val start = placeStart
        livePlaceRect.value = null
        livePlacePage.value = null
        placePageId = null
        placeStart = null
        if (pageId == null) return
        val next = _pendingImages.value.firstOrNull() ?: return
        val page = _state.value.pages.firstOrNull { it.id == pageId } ?: return
        val dragged = rect != null && (rect[2] - rect[0]) > 24f && (rect[3] - rect[1]) > 24f
        val aspect = next.srcH.toFloat() / next.srcW.coerceAtLeast(1)
        var w: Float
        var h: Float
        if (dragged && rect != null) {
            // Largest box with the image aspect inside the dragged rectangle.
            val bw = rect[2] - rect[0]
            val bh = rect[3] - rect[1]
            if (bw / bh > 1f / aspect) {
                h = bh; w = h / aspect
            } else {
                w = bw; h = w * aspect
            }
        } else {
            w = (page.width * 0.6f).coerceAtMost(360f)
            h = w * aspect
            if (h > page.height * 0.6f) {
                h = page.height * 0.6f
                w = h / aspect
            }
        }
        val l = if (dragged && rect != null) rect[0] + ((rect[2] - rect[0]) - w) / 2f else (start?.x ?: page.width / 2f) - w / 2f
        val t = if (dragged && rect != null) rect[1] + ((rect[3] - rect[1]) - h) / 2f else (start?.y ?: page.height / 2f) - h / 2f
        val img = ImageDto(
            id = noteStore.newId(),
            x = l.coerceIn(0f, (page.width - w).coerceAtLeast(0f)),
            y = t.coerceIn(0f, (page.height - h).coerceAtLeast(0f)),
            w = w, h = h, path = next.path
        )
        commit(UndoOp.ContentAdded(pageId, images = listOf(img)))
        _state.update { it.copy(selection = setOf(img.id), selectedPageId = pageId) }
        _pendingImages.value = _pendingImages.value.drop(1)
    }

    fun cancelPlacement() {
        _pendingImages.value = emptyList()
        livePlaceRect.value = null
        livePlacePage.value = null
        placePageId = null
        placeStart = null
    }

    /** The selected image when exactly one image is selected (null otherwise). */
    fun selectedImage(): ImageDto? {
        val s = _state.value
        val pageId = s.selectedPageId ?: return null
        if (s.selection.size != 1) return null
        val content = s.contents[pageId] ?: return null
        return content.images.firstOrNull { it.id in s.selection }
    }

    /** True when the selection contains a locked image (move/resize disabled). */
    fun selectionHasLockedImage(): Boolean = selectionHasLocked()

    /** Selects a locked text element (so the context bar can unlock it). */
    fun selectLockedText(pageId: String, id: String) {
        _state.update { it.copy(selection = setOf(id), selectedPageId = pageId) }
    }

    /** Lasso tap on a locked image selects it so it can be unlocked. */
    fun tapSelectLocked(pageId: String, x: Float, y: Float): Boolean {
        val content = _state.value.contents[pageId] ?: return false
        val img = content.images.lastOrNull { im ->
            im.locked && SelectionGeometry.imageBBox(im).let {
                x >= it[0] && x <= it[2] && y >= it[1] && y <= it[3]
            }
        }
        val txt = if (img == null) content.texts.lastOrNull { t ->
            t.locked && SelectionGeometry.textBBox(t).let {
                x >= it[0] && x <= it[2] && y >= it[1] && y <= it[3]
            }
        } else null
        val hitId = img?.id ?: txt?.id ?: return false
        _state.update { it.copy(selection = setOf(hitId), selectedPageId = pageId) }
        return true
    }

    private var imageEditSnapshot: PageContentDto? = null

    /** Opens an editing session (appearance / crop): live edits, one undo step at the end. */
    fun beginImageEdit() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        imageEditSnapshot = s.contents[pageId]
    }

    /** Live update of the selected image (no undo record per tick). */
    fun updateSelectedImage(transform: (ImageDto) -> ImageDto) {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        _state.update { st ->
            val content = st.contents[pageId] ?: return@update st
            st.copy(
                contents = st.contents + (pageId to content.copy(
                    images = content.images.map { if (it.id in st.selection) transform(it) else it }
                )),
                versions = st.versions + (pageId to (st.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    /** Closes the editing session and records a single undo step when something changed. */
    fun endImageEdit() {
        val snap = imageEditSnapshot ?: return
        imageEditSnapshot = null
        val pageId = _state.value.selectedPageId ?: return
        val now = _state.value.contents[pageId] ?: return
        if (now != snap) pushUndo(UndoOp.ContentReplaced(pageId, snap, now))
    }

    /** Toggles the lock of the selected images (locked images are skipped by the lasso). */
    fun toggleLockSelectedImages() {
        val s = _state.value
        val pageId = s.selectedPageId ?: return
        val orig = s.contents[pageId] ?: return
        val sel = s.selection
        val anyUnlocked = orig.images.any { it.id in sel && !it.locked }
        val next = orig.copy(images = orig.images.map { if (it.id in sel) it.copy(locked = anyUnlocked) else it })
        commit(UndoOp.ContentReplaced(pageId, orig, next))
    }

    /** Replaces the bitmap of the selected image, keeping position, size, rotation and style. */
    fun replaceSelectedImage(uri: Uri) {
        viewModelScope.launch {
            beginImageEdit()
            val res = noteStore.importImage(notebookId, uri)
            if (res != null) {
                updateSelectedImage { it.copy(path = res.first) }
            }
            endImageEdit()
        }
    }

    /** Decoded bitmap for the crop editor (downsampled to keep memory bounded). */
    suspend fun decodeImageForEdit(rel: String, maxDim: Int = 1400): Bitmap? =
        withContext(Dispatchers.IO) { noteStore.decodeImageSampled(notebookId, rel, maxDim) }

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
                    pages = s.pages.toMutableList().insertReindexed(page),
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
                    pages = s.pages.filter { it.id != page.id }.reindexed(),
                    currentPage = s.currentPage.coerceAtMost(
                        (s.pages.size - 2).coerceAtLeast(0)
                    ),
                    // The deleted page's PDF bitmap is not needed anymore; undo
                    // re-renders it from the renderer cache.
                    bitmaps = s.bitmaps - page.id
                )
            }
            pushUndo(UndoOp.PageRemoved(page, index))
        }
    }

    /**
     * Both the database (shiftUp / shiftDown in the DAO) and the editor keep
     * page indices contiguous, so inserting a page at its stored index and
     * renumbering the list reproduces the database order exactly.
     */
    private fun MutableList<PageEntity>.insertReindexed(page: PageEntity): List<PageEntity> {
        add(page.pageIndex.coerceIn(0, size), page)
        return reindexed()
    }

    private fun List<PageEntity>.reindexed(): List<PageEntity> =
        mapIndexed { i, p -> if (p.pageIndex == i) p else p.copy(pageIndex = i) }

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

    fun setPaperSize(pageId: String, w: Float, h: Float) {
        viewModelScope.launch {
            repo.setPaperSize(pageId, w, h)
            _state.update { s ->
                s.copy(
                    pages = s.pages.map { if (it.id == pageId) it.copy(width = w, height = h) else it },
                    versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
                )
            }
        }
    }

    fun setPageBgColor(pageId: String, color: Long) {
        viewModelScope.launch {
            repo.setBgColor(pageId, color)
            _state.update { s ->
                s.copy(
                    pages = s.pages.map { if (it.id == pageId) it.copy(bgColor = color) else it },
                    versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
                )
            }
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
                        pages = s.pages.toMutableList().insertReindexed(op.page),
                        contents = s.contents +
                            (op.page.id to (s.contents[op.page.id] ?: PageContentDto.EMPTY)),
                        versions = s.versions + (op.page.id to (s.versions[op.page.id] ?: 0L) + 1L)
                    )
                }
            }
            is UndoOp.PageRemoved -> viewModelScope.launch {
                repo.deletePageEntity(op.page)
                _state.update { s ->
                    s.copy(pages = s.pages.filter { it.id != op.page.id }.reindexed())
                }
            }
            is UndoOp.PagesRemoved -> viewModelScope.launch {
                val ids = op.pages.map { it.id }.toSet()
                op.pages.forEach { repo.deletePageEntity(it) }
                _state.update { s ->
                    val remaining = s.pages.filter { it.id !in ids }
                    s.copy(
                        pages = remaining.reindexed(),
                        currentPage = s.currentPage.coerceIn(0, (remaining.size - 1).coerceAtLeast(0))
                    )
                }
            }
            is UndoOp.TemplateChanged -> applyTemplate(op.pageId, op.new)
            is UndoOp.ItemsRecolored -> applyRecolor(
                op.pageId, op.oldStrokes, op.newStrokes, op.oldTexts, op.newTexts
            )
            is UndoOp.ContentReplaced -> replaceContent(op.pageId, op.new)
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
                _state.update { s ->
                    s.copy(pages = s.pages.filter { it.id != op.page.id }.reindexed())
                }
            }
            is UndoOp.PageRemoved -> viewModelScope.launch {
                repo.insertPageEntity(op.page)
                _state.update { s ->
                    s.copy(
                        pages = s.pages.toMutableList().insertReindexed(op.page),
                        versions = s.versions + (op.page.id to (s.versions[op.page.id] ?: 0L) + 1L)
                    )
                }
            }
            is UndoOp.PagesRemoved -> viewModelScope.launch {
                // Re-insert in ascending original order so index shifting replays correctly.
                op.pages.sortedBy { it.pageIndex }.forEach { page ->
                    repo.insertPageEntity(page)
                    _state.update { s ->
                        s.copy(
                            pages = s.pages.toMutableList().insertReindexed(page),
                            versions = s.versions + (page.id to (s.versions[page.id] ?: 0L) + 1L)
                        )
                    }
                }
            }
            is UndoOp.TemplateChanged -> applyTemplate(op.pageId, op.old)
            is UndoOp.ItemsRecolored -> applyRecolor(
                op.pageId, op.newStrokes, op.oldStrokes, op.newTexts, op.oldTexts
            )
            is UndoOp.ContentReplaced -> replaceContent(op.pageId, op.old)
        }
    }

    private fun replaceContent(pageId: String, content: PageContentDto) {
        _state.update { s ->
            s.copy(
                contents = s.contents + (pageId to content),
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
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

    private fun applyRecolor(
        pageId: String,
        fromStrokes: List<StrokeDto>,
        toStrokes: List<StrokeDto>,
        fromTexts: List<TextDto>,
        toTexts: List<TextDto>
    ) {
        if (fromStrokes.isEmpty() && fromTexts.isEmpty()) return
        _state.update { s ->
            val content = s.contents[pageId] ?: return@update s
            val strokeMap = fromStrokes.map { it.id }.zip(toStrokes).toMap()
            val textMap = fromTexts.map { it.id }.zip(toTexts).toMap()
            s.copy(
                contents = s.contents + (pageId to content.copy(
                    strokes = content.strokes.map { strokeMap[it.id] ?: it },
                    texts = content.texts.map { textMap[it.id] ?: it }
                )),
                versions = s.versions + (pageId to (s.versions[pageId] ?: 0L) + 1L)
            )
        }
        markDirty(pageId)
    }

    private fun markDirty(pageId: String) {
        synchronized(dirtyPages) {
            if (dirtyPages.isEmpty()) dirtySince = SystemClock.elapsedRealtime()
            dirtyPages.add(pageId)
        }
        saveState.value = SaveState.PENDING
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

    /** Fire-and-forget flush (lifecycle stop, export paths). The autosave
     *  loop calls [flushDirtySuspend] directly so saves never overlap. */
    fun flushDirty() {
        viewModelScope.launch { flushDirtySuspend() }
    }

    /**
     * Serialised flush: snapshot the dirty pages, encode + write them on the
     * IO dispatcher, then touch the notebook row at most every
     * [TOUCH_THROTTLE_MS] (each touch re-emits observeNotebook and
     * recomposes the whole editor screen — at autosave cadence that was a
     * recomposition storm mid-writing).
     */
    private suspend fun flushDirtySuspend() {
        val toSave: Map<String, PageContentDto>
        synchronized(dirtyPages) {
            if (dirtyPages.isEmpty()) return
            val s = _state.value
            toSave = dirtyPages.mapNotNull { id ->
                s.contents[id]?.let { id to it }
            }.toMap()
            dirtyPages.clear()
            dirtySince = 0L
        }
        if (toSave.isEmpty()) return
        val failed = noteStore.saveAll(notebookId, toSave)
        if (failed.isNotEmpty()) {
            // Disk error: keep the pages marked dirty so the next autosave
            // tick retries instead of silently losing the edits.
            synchronized(dirtyPages) {
                if (dirtyPages.isEmpty()) dirtySince = SystemClock.elapsedRealtime()
                dirtyPages.addAll(failed)
            }
        } else if (synchronized(dirtyPages) { dirtyPages.isEmpty() }) {
            saveState.value = SaveState.SAVED
        }
        touchNotebookThrottled()
    }

    private var lastTouchPage = -1
    private var lastTouchAt = 0L

    /** Persists updatedAt / last-open page, throttled. */
    private suspend fun touchNotebookThrottled() {
        if (notebook == null) return
        val page = _state.value.currentPage
        val now = SystemClock.elapsedRealtime()
        if (page != lastTouchPage || now - lastTouchAt >= TOUCH_THROTTLE_MS) {
            lastTouchPage = page
            lastTouchAt = now
            repo.touchNotebook(notebookId, page)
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
            // Best effort — never crash the app on exit if the disk fails.
            runCatching {
                kotlinx.coroutines.runBlocking {
                    noteStore.saveAll(notebookId, toSave)
                }
            }
        }
        runCatching {
            kotlinx.coroutines.runBlocking { pdfRender.close() }
        }
        super.onCleared()
    }
}
