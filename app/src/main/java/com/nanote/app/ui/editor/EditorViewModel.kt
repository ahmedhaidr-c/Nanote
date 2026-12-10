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
