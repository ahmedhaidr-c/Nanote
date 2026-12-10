package com.nanote.app.ui.editor

import android.graphics.Picture
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import com.nanote.app.ink.SelectionGeometry
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.PageContentDto
import com.nanote.app.domain.PenConfig
import com.nanote.app.data.FingerAction as FingerActionSettings
import com.nanote.app.data.PalmRejection
import com.nanote.app.input.StylusInputMonitor
import com.nanote.app.input.InputEventLogger
import com.nanote.app.domain.ShapeConfig
import com.nanote.app.domain.ShapeType
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.Tool
import com.nanote.app.ink.PagePainter
import com.nanote.app.ink.ShapeRenderer
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeoutOrNull

/** Layout constants shared by the canvas and the screen (content points, 1/72"). */
const val PAGE_GAP = 28f
const val PAGE_PAD = 22f

/** Callback bundle passed into the canvas. */
data class NoteCanvasCallbacks(
    val strokeBegin: (String, InkPoint) -> Unit = { _, _ -> },
    val strokeMove: (InkPoint) -> Unit = {},
    val strokeEnd: () -> Unit = {},
    val strokeCancel: () -> Unit = {},
    val strokeCommitShape: (String, ShapeType, Float, Float, Float, Float) -> Unit = { _, _, _, _, _, _ -> },
    /** Canvas zoom changed (used for adaptive PDF re-rendering). */
    val onZoom: (Float) -> Unit = { },
    val eraseAt: (String, Float, Float) -> Unit = { _, _, _ -> },
    val endErase: () -> Unit = {},
    val lassoBegin: (String, InkPoint) -> Unit = { _, _ -> },
    val lassoMove: (InkPoint) -> Unit = {},
    val lassoEnd: () -> Unit = {},
    val selectionMoveBy: (Float, Float) -> Unit = { _, _ -> },
    val endSelectionMove: () -> Unit = {},
    val onTap: (String, Float, Float) -> Unit = { _, _, _ -> },
    /** Tap with the lasso tool (page-local coords): selects a locked image or clears. */
    val onLassoTap: (String, Float, Float) -> Unit = { _, _, _ -> },
    /** Text selection: tap / long-press on a page at page-local coords. */
    val onTextTap: (String, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    /** Tap on the page while a text selection is active → dismiss the selection. */
    val onDismissTextSelection: () -> Unit = { },
    val onVisiblePages: (Set<String>) -> Unit = {},
    val onCurrentPage: (Int) -> Unit = {},
    val imageDecoder: (String) -> android.graphics.Bitmap? = { null },
    /** Laser pointer (content coordinates; the trail is never persisted). */
    val laserBegin: (InkPoint) -> Unit = {},
    val laserMove: (InkPoint) -> Unit = {},
    val laserEnd: () -> Unit = {},
    val laserClear: () -> Unit = {},
    /** Straighten the live highlighter stroke (pen held still). */
    val strokeStraighten: () -> Unit = {},
    /** Image placement (tap to place / drag to size the next pending image). */
    val placeBegin: (String, InkPoint) -> Unit = { _, _ -> },
    val placeMove: (InkPoint) -> Unit = {},
    val placeEnd: () -> Unit = {},
    /** Any pointer went down on the canvas (used to commit the inline text editor). */
    val onCanvasTouch: () -> Unit = {},
    /** Heartbeat: a pointer is down and events are flowing (drawing, erasing,
     *  lassoing, panning, pinching…). Drives the input-aware autosave — the
     *  flush never runs while the user is actively gesturing. */
    val onCanvasInput: () -> Unit = {},
    /** Turn pages by [delta] (±1, Int.MAX/MIN for first/last) — buttons & keyboard. */
    val onPageTurn: (Int) -> Unit = {},
    /** Text tool dragged a box (page-local left/top/width) to create a text element. */
    val onTextDrag: (String, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    /** Closed pen loop became a lasso selection ("circle to lasso"). */
    val lassoFromPoints: (String, List<InkPoint>) -> Unit = { _, _ -> },
    /** Selection box transforms (resize handles / rotation handle). */
    val selectionTransformBegin: () -> Unit = {},
    val selectionRotateBegin: (Float, Float) -> Unit = { _, _ -> },
    val selectionResize: (Int, Float, Float) -> Unit = { _, _, _ -> },
    val selectionRotate: (Float, Float) -> Unit = { _, _ -> },
    val selectionTransformEnd: () -> Unit = {}
)

/**
 * Computes page positions inside the content space.
 *  - VERTICAL: the classic continuous column (pages stacked top to bottom);
 *  - PAGED: the pages sit side by side so panning / flinging horizontally
 *    flips through them like a horizontal notebook.
 */
class PageLayoutInfo(val pages: List<PageEntity>, val horizontal: Boolean = false) {
    val tops: FloatArray = FloatArray(pages.size)
    /** Horizontal offset of every page (0 in vertical mode). */
    val lefts: FloatArray = FloatArray(pages.size)
    val contentW: Float
    val contentH: Float
    /** Width used for the initial "fit" (one page in paged mode). */
    val fitW: Float

    init {
        if (horizontal) {
            var x = PAGE_PAD
            var maxH = 0f
            pages.forEachIndexed { i, p ->
                lefts[i] = x
                tops[i] = PAGE_PAD
                x += p.width + PAGE_GAP
                if (p.height > maxH) maxH = p.height
            }
            contentW = if (pages.isEmpty()) 595f + PAGE_PAD * 2 else x - PAGE_GAP + PAGE_PAD
            contentH = if (pages.isEmpty()) PAGE_PAD * 2 else maxH + PAGE_PAD * 2
            fitW = (pages.firstOrNull()?.width ?: 595f) + PAGE_PAD * 2
        } else {
            var y = PAGE_PAD
            var maxW = 0f
            pages.forEachIndexed { i, p ->
                tops[i] = y
                y += p.height + PAGE_GAP
                if (p.width > maxW) maxW = p.width
            }
            contentH = if (pages.isEmpty()) PAGE_PAD * 2 else y - PAGE_GAP + PAGE_PAD
            contentW = if (pages.isEmpty()) 595f + PAGE_PAD * 2 else maxW + PAGE_PAD * 2
            fitW = contentW
        }
    }

    fun topOf(pageId: String): Float? {
        val idx = pages.indexOfFirst { it.id == pageId }
        return if (idx >= 0) tops[idx] else null
    }

    fun leftOf(pageId: String): Float? {
        val idx = pages.indexOfFirst { it.id == pageId }
        return if (idx >= 0) lefts[idx] else null
    }

    fun topOfIndex(index: Int): Float = tops.getOrNull(index) ?: 0f
    fun leftOfIndex(index: Int): Float = lefts.getOrNull(index) ?: 0f

    fun pageAt(x: Float, y: Float): PageEntity? {
        pages.forEachIndexed { i, p ->
            if (horizontal) {
                val left = lefts[i]
                if (x >= left && x < left + p.width && y >= PAGE_PAD && y < PAGE_PAD + p.height) return p
            } else {
                val top = tops[i]
                if (y >= top && y < top + p.height && x >= 0f && x <= p.width) return p
            }
        }
        return null
    }
}

/** Tools with which a finger long-press selects text. */
private val FINGER_TEXT_SELECT_TOOLS = setOf(
    Tool.PEN, Tool.HIGHLIGHTER, Tool.TEXT, Tool.TEXT_SELECT
)

/** Start/current corners of the shape being dragged (page-local). */
private class QuadRect(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

private const val MODE_PAN = 0
private const val MODE_DRAW = 1
private const val MODE_ERASE = 2
private const val MODE_LASSO = 3
private const val MODE_MOVE = 4
private const val MODE_ZOOM = 5
private const val MODE_LASER = 6
private const val MODE_HANDLE = 7
private const val MODE_PLACE = 8
private const val MODE_TEXTDRAG = 9
private const val MODE_IGNORE = 10

/** Handles of the selection box (corners, edge midpoints, rotation). */
private const val HANDLE_TL = 0
private const val HANDLE_TR = 1
private const val HANDLE_BR = 2
private const val HANDLE_BL = 3
private const val HANDLE_TOP = 4
private const val HANDLE_RIGHT = 5
private const val HANDLE_BOTTOM = 6
private const val HANDLE_LEFT = 7
private const val HANDLE_ROTATE = 8

/** Pen must stay still this long to straighten a highlighter / convert a loop. */
private const val HOLD_MS = 420L
// Grace window after a hold timeout: a busy main thread (autosave, a heavy
// render) delays event dispatch and starves the timeout while the pen is
// still moving. Only a pen that stays silent for the grace window too is
// really being held still.
private const val HOLD_GRACE_MS = 48L

/** Positions (page-local) of the eight resize handles of a selection box. */
private fun handlePositions(bb: FloatArray): Array<Pair<Float, Float>> {
    val l = bb[0]; val t = bb[1]; val r = bb[2]; val b = bb[3]
    val cx = (l + r) / 2f
    val cy = (t + b) / 2f
    return arrayOf(
        l to t, r to t, r to b, l to b,
        cx to t, r to cy, cx to b, l to cy
    )
}

/** Trail fade-out time once the laser dwell time has elapsed. */
private const val LASER_FADE_MS = 450

/** Debug names of the gesture modes (input diagnostics only). */
private fun modeName(mode: Int): String = when (mode) {
    MODE_PAN -> "PAN"; MODE_DRAW -> "DRAW"; MODE_ERASE -> "ERASE"; MODE_LASSO -> "LASSO"
    MODE_MOVE -> "MOVE"; MODE_ZOOM -> "ZOOM"; MODE_LASER -> "LASER"; MODE_HANDLE -> "HANDLE"
    MODE_PLACE -> "PLACE"; MODE_TEXTDRAG -> "TEXTDRAG"; MODE_IGNORE -> "IGNORE"
    else -> "?"
}

@Composable
fun NoteCanvas(
    state: EditorUiState,
    zoom: ZoomState,
    stylusOnly: Boolean,
    live: EditorLiveFlows,
    /** VERTICAL (continuous) or PAGED (pages side by side, horizontal flips). */
    pageMode: String = "VERTICAL",
    /** What a single finger does: DRAW / SCROLL / IGNORE. */
    fingerAction: String = "SCROLL",
    /** Palm-rejection level applied to finger drawing (OFF / BALANCED / STRICT). */
    palmRejection: String = "OFF",
    textSelectionActive: Boolean = false,
    callbacks: NoteCanvasCallbacks,
    modifier: Modifier = Modifier
) {
    val st = rememberUpdatedState(state)
    val cb = rememberUpdatedState(callbacks)
    // Collected here (not in the editor screen): only this canvas re-draws on
    // every pen / laser move, the rest of the screen stays untouched.
    val liveStroke by live.liveStroke.collectAsState()
    val liveLasso by live.liveLasso.collectAsState()
    val snapGuides by live.snapGuides.collectAsState()
    val transformAngle by live.transformAngle.collectAsState()
    val pendingImages by live.pendingImages.collectAsState()
    val livePlaceRect by live.livePlaceRect.collectAsState()
    val livePlacePage by live.livePlacePage.collectAsState()
    val pendingImageCount = pendingImages.size
    // Universal Stylus System: the live pen state is deliberately NOT
    // collected here. Collecting it recomposed this whole canvas on EVERY
    // stylus event (hover and touch alike) — a needless per-event cost. The
    // monitor is still read reactively by the diagnostics screens and
    // non-reactively by the palm rejection below (stylusActiveRecently).
    // Laser pointer (drawn here, never in an overlay that could intercept gestures).
    val laserTrail by live.laserTrail.collectAsState()
    val laserDrawing by live.laserDrawing.collectAsState()
    val laserCfg = state.penConfigs[Tool.LASER] ?: PenConfig(0xFFFF453A, 6f)
    val laserAlpha = rememberLaserAlpha(
        drawing = laserDrawing,
        trail = laserTrail,
        style = state.laserStyle,
        durationSec = state.laserDurationSec,
        fadeMs = state.laserFadeMs,
        onClear = { cb.value.laserClear() }
    )
    val liveStrokeState = rememberUpdatedState(liveStroke)
    val textMeasurer = rememberTextMeasurer()
    // pointerInput(Unit) captures values once - keep these updated manually.
    val selActive = rememberUpdatedState(textSelectionActive)
    val layout = remember(state.pages, pageMode) { PageLayoutInfo(state.pages, horizontal = pageMode == "PAGED") }
    val layoutState = rememberUpdatedState(layout)

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    // Last pointer type that went down (set by the main gesture handler) - the
    // tap layer consults it so only FINGERS long-press to select text.
    var lastPointerType by remember { mutableStateOf(PointerType.Touch) }
    var liveStrokePageId by remember { mutableStateOf<String?>(null) }
    var liveShapePageId by remember { mutableStateOf<String?>(null) }
    var liveShape by remember { mutableStateOf<QuadRect?>(null) }
    var lassoPageId by remember { mutableStateOf<String?>(null) }
    var liveTextRect by remember { mutableStateOf<FloatArray?>(null) }
    var liveTextPage by remember { mutableStateOf<String?>(null) }

    val pictureCache = remember { HashMap<String, Pair<Long, Picture>>() }

    LaunchedEffect(layout) {
        zoom.updateContent(layout.contentW, layout.contentH, layout.fitW)
    }

    fun reportVisible() {
        val l = layoutState.value
        val vp = canvasSize
        if (l.pages.isEmpty() || vp == IntSize.Zero) return
        val topContent = zoom.screenToContent(Offset(0f, 0f)).y
        val bottomContent = zoom.screenToContent(Offset(0f, vp.height.toFloat())).y
        val leftContent = zoom.screenToContent(Offset(0f, 0f)).x
        val rightContent = zoom.screenToContent(Offset(vp.width.toFloat(), 0f)).x
        val centerX = (leftContent + rightContent) / 2f
        val centerY = (topContent + bottomContent) / 2f
        val visible = mutableSetOf<String>()
        var current = -1
        l.pages.forEachIndexed { i, p ->
            val top = l.tops[i]
            val left = l.lefts[i]
            if (top + p.height >= topContent && top <= bottomContent &&
                left + p.width >= leftContent && left <= rightContent
            ) visible.add(p.id)
            val inX = if (l.horizontal) centerX >= left && centerX < left + p.width else true
            if (inX && centerY >= top && centerY < top + p.height) current = i
        }
        cb.value.onVisiblePages(visible)
        if (current >= 0) cb.value.onCurrentPage(current)
    }

    LaunchedEffect(Unit) {
        snapshotFlow { zoom.offset to zoom.scale }
            .collect {
                reportVisible()
                cb.value.onZoom(zoom.scale)
            }
    }
    LaunchedEffect(state.pages.size) {
        reportVisible()
    }

    fun hitSelection(point: Offset): Boolean {
        val s = st.value
        val pid = s.selectedPageId ?: return false
        val content = s.contents[pid] ?: return false
        val selTop = layoutState.value.topOf(pid) ?: return false
        val selLeft = layoutState.value.leftOf(pid) ?: 0f
        // point is content-space; the bbox is page-local — subtract both edges
        // (in paged mode every page has a different left offset).
        val local = Offset(point.x - selLeft, point.y - selTop)
        val bb = SelectionGeometry.selectionBBox(content, s.selection) ?: return false
        val pad = 4f
        return local.x >= bb[0] - pad && local.x <= bb[2] + pad && local.y >= bb[1] - pad && local.y <= bb[3] + pad
    }

    /** Handle under the content point (page-local), or null. */
    fun hitSelectionHandle(contentPoint: Offset): Pair<Int, Float>? {
        val s = st.value
        val pid = s.selectedPageId ?: return null
        val content = s.contents[pid] ?: return null
        val top = layoutState.value.topOf(pid) ?: return null
        val left = layoutState.value.leftOf(pid) ?: 0f
        val bb = SelectionGeometry.selectionBBox(content, s.selection) ?: return null
        val local = Offset(contentPoint.x - left, contentPoint.y - top)
        val radius = 16f / zoom.scale
        val pad = 4f / zoom.scale
        val l = bb[0] - pad; val t = bb[1] - pad; val r = bb[2] + pad; val b = bb[3] + pad
        val cx = (l + r) / 2f
        val rotY = t - 30f / zoom.scale
        if (abs(local.x - cx) <= radius && abs(local.y - rotY) <= radius) return HANDLE_ROTATE to top
        val positions = arrayOf(l to t, r to t, r to b, l to b, cx to t, r to (t + b) / 2f, cx to b, l to (t + b) / 2f)
        positions.forEachIndexed { i, (hx, hy) ->
            if (abs(local.x - hx) <= radius && abs(local.y - hy) <= radius) return i to top
        }
        return null
    }

    val chromeColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant
    val borderColor = androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant
    val lassoColor = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val selectionColor = androidx.compose.material3.MaterialTheme.colorScheme.primary

    val toolState = rememberUpdatedState(state.tool)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged {
                canvasSize = it
                zoom.updateViewport(it)
            }
            .onPreviewKeyEvent { event ->
                // Hardware keyboard page navigation.
                if (event.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) {
                    val target = when (event.key) {
                        androidx.compose.ui.input.key.Key.PageDown, androidx.compose.ui.input.key.Key.DirectionRight -> 1
                        androidx.compose.ui.input.key.Key.PageUp, androidx.compose.ui.input.key.Key.DirectionLeft -> -1
                        androidx.compose.ui.input.key.Key.MoveEnd -> Int.MAX_VALUE
                        androidx.compose.ui.input.key.Key.MoveHome -> Int.MIN_VALUE
                        else -> 0
                    }
                    if (target != 0) {
                        cb.value.onPageTurn(target)
                        true
                    } else false
                } else false
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    zoom.stopFling()
                    cb.value.onCanvasTouch()
                    cb.value.onCanvasInput()
                    val s = st.value
                    lastPointerType = down.type
                    if (InputEventLogger.enabled) InputEventLogger.gestureDown(
                        down.id.value, down.type.toString(), down.pressure, s.tool.name
                    )
                    // var: a palm-first gesture hands all of these over to the
                    // pen the moment it touches (see "stylus preemption" below).
                    var isStylus = down.type == PointerType.Stylus
                    var isPenEraser = down.type == PointerType.Eraser
                    var isMouse = down.type == PointerType.Mouse
                    var isFinger = !isStylus && !isMouse && !isPenEraser
                    // Finger drawing is gated by palm rejection: STRICT keeps
                    // drawing stylus-only; AUTO blocks fingers whenever the pen
                    // is in range (hover included) with a short grace period;
                    // BALANCED ignores fingers while the stylus is (or was very
                    // recently) in use; OFF always lets the configured finger
                    // mode apply. Only the DRAW finger action ever inks —
                    // SCROLL and IGNORE must pan / do nothing.
                    val fingerCanDraw = isFinger && !stylusOnly &&
                        fingerAction == FingerActionSettings.DRAW &&
                        when (palmRejection) {
                            PalmRejection.OFF -> true
                            PalmRejection.BALANCED -> !StylusInputMonitor.stylusActiveRecently()
                            PalmRejection.AUTO -> !StylusInputMonitor.stylusActiveRecently(4000L)
                            else -> false // STRICT: only the stylus draws
                        }
                    var canDraw = isStylus || isMouse || isPenEraser || fingerCanDraw
                    val fingerIgnore = isFinger && fingerAction == FingerActionSettings.IGNORE

                    // Hand tool always pans, regardless of pointer type.
                    val isHandTool = s.tool == Tool.HAND
                    val effectiveTool = if (isPenEraser) Tool.ERASER else if (isHandTool) Tool.HAND else s.tool
                    val isShapeTool = effectiveTool == Tool.SHAPE
                    // Long-press text selection with a finger is allowed while
                    // drawing tools are active (see the tap gesture layer below);
                    // a stylus never triggers it.

                    // Coordinates passed to the ViewModel are PAGE-LOCAL (origin at the
                    // page's top-left). The canvas renders each page picture translated by
                    // its top offset, so strokes must be stored page-relative to land
                    // exactly under the pen tip on every page (PDF or paper).
                    var mode = if (fingerIgnore) MODE_IGNORE else MODE_PAN
                    var handleKind = -1
                    var holdDone = false
                    var textDragStart = Offset.Zero
                    var pageId: String? = null
                    var pageTop = 0f // content-space Y of the active page's top edge
                    var pageLeft = 0f // content-space X of the active page's left edge (paged mode)
                    val downContent = zoom.screenToContent(down.position)
                    fun setPage(p: PageEntity?) {
                        if (p != null) {
                            pageId = p.id
                            pageTop = layoutState.value.topOf(p.id) ?: 0f
                            pageLeft = layoutState.value.leftOf(p.id) ?: 0f
                        }
                    }

                    when {
                        canDraw && (effectiveTool == Tool.PEN || effectiveTool == Tool.HIGHLIGHTER) -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_DRAW
                                setPage(hit)
                                liveStrokePageId = hit.id
                                cb.value.strokeBegin(
                                    hit.id,
                                    InkPoint(downContent.x - pageLeft, downContent.y - pageTop, down.pressure, down.uptimeMillis)
                                )
                            }
                        }
                        canDraw && isShapeTool -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_DRAW
                                setPage(hit)
                                liveShapePageId = hit.id
                                liveShape = QuadRect(downContent.x - pageLeft, downContent.y - pageTop, 0f, 0f)
                            }
                        }
                        canDraw && effectiveTool == Tool.ERASER -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_ERASE
                                setPage(hit)
                                cb.value.eraseAt(hit.id, downContent.x - pageLeft, downContent.y - pageTop)
                            }
                        }
                        canDraw && effectiveTool == Tool.LASSO -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            val handle = if (s.selection.isNotEmpty()) hitSelectionHandle(downContent) else null
                            if (handle != null) {
                                mode = MODE_HANDLE
                                pageId = s.selectedPageId
                                handleKind = handle.first
                                pageTop = handle.second
                                pageLeft = layoutState.value.leftOf(s.selectedPageId ?: "") ?: 0f
                                cb.value.selectionTransformBegin()
                                if (handleKind == HANDLE_ROTATE) {
                                    cb.value.selectionRotateBegin(downContent.x - pageLeft, downContent.y - pageTop)
                                }
                            } else if (s.selection.isNotEmpty() && hitSelection(downContent)) {
                                mode = MODE_MOVE
                                pageId = s.selectedPageId
                            } else if (hit != null) {
                                mode = MODE_LASSO
                                setPage(hit)
                                lassoPageId = hit.id
                                cb.value.lassoBegin(
                                    hit.id,
                                    InkPoint(downContent.x - pageLeft, downContent.y - pageTop, down.pressure, down.uptimeMillis)
                                )
                            }
                        }
                        canDraw && effectiveTool == Tool.TEXT && (isStylus || isMouse) -> {
                            // Stylus with the text tool: drag to size the new text box,
                            // a plain tap creates a default-sized one (see gesture end).
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_TEXTDRAG
                                setPage(hit)
                                textDragStart = Offset(downContent.x - pageLeft, downContent.y - pageTop)
                                liveTextPage = hit.id
                                liveTextRect = floatArrayOf(textDragStart.x, textDragStart.y, textDragStart.x, textDragStart.y)
                            }
                        }
                        pendingImageCount > 0 -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_PLACE
                                setPage(hit)
                                cb.value.placeBegin(
                                    hit.id,
                                    InkPoint(downContent.x - pageLeft, downContent.y - pageTop, 0f, down.uptimeMillis)
                                )
                            }
                        }
                        else -> if (effectiveTool == Tool.LASER && (isStylus || isMouse)) {
                            // The laser pointer is stylus-driven (pen or mouse); a finger
                            // keeps panning the canvas, exactly like the other pen tools.
                            mode = MODE_LASER
                            cb.value.laserBegin(
                                InkPoint(downContent.x, downContent.y, 0f, down.uptimeMillis)
                            )
                        } else {
                            mode = MODE_PAN
                        }
                    }

                    val drawingShape = isShapeTool && mode == MODE_DRAW
                    val shapeStart =
                        if (drawingShape) Offset(downContent.x - pageLeft, downContent.y - pageTop) else Offset.Zero

                    var lastPos = down.position
                    val velocity = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    if (mode == MODE_PAN || mode == MODE_ZOOM) velocity.addPosition(down.uptimeMillis, down.position)
                    var farMoved = false
                    var activeId = down.id
                    var upTime = down.uptimeMillis

                    fun processActive(active: androidx.compose.ui.input.pointer.PointerInputChange) {
                        // The text-selection handles consume their drags — but
                        // that gate only ever applied to FINGERS. A stylus / pen
                        // eraser / mouse stroke owns the gesture: another
                        // layer's consumption must never starve the ink
                        // (v2.3.7 — silently dropping consumed pen moves could
                        // freeze the stroke mid-write).
                        if (active.isConsumed && active.type == PointerType.Touch) {
                            if (InputEventLogger.enabled) InputEventLogger.gestureDrop("consumed", active.id.value)
                            return
                        }
                        if (InputEventLogger.enabled) {
                            val alive = when (mode) {
                                MODE_DRAW -> liveStrokePageId != null || liveShapePageId != null
                                MODE_ERASE -> pageId != null
                                else -> true
                            }
                            InputEventLogger.gestureMove(active.id.value, active.pressure, alive, st.value.tool.name)
                        }
                        val pos = active.position
                        val delta = pos - lastPos
                        lastPos = pos
                        if (delta.getDistance() > 3f) farMoved = true
                        val contentP = zoom.screenToContent(pos)
                        when (mode) {
                            MODE_DRAW -> {
                                if (drawingShape) {
                                    liveShape = QuadRect(
                                        shapeStart.x, shapeStart.y,
                                        contentP.x - pageLeft,     // page-local x
                                        contentP.y - pageTop       // page-local y
                                    )
                                } else {
                                    cb.value.strokeMove(
                                        InkPoint(contentP.x - pageLeft, contentP.y - pageTop, active.pressure, active.uptimeMillis)
                                    )
                                }
                            }
                            MODE_ERASE -> {
                                val hitPage = layoutState.value.pageAt(contentP.x, contentP.y)
                                val pid = hitPage?.id ?: pageId
                                if (pid != null) {
                                    val t = hitPage?.let { layoutState.value.topOf(it.id) } ?: pageTop
                                    val l = hitPage?.let { layoutState.value.leftOf(it.id) } ?: pageLeft
                                    cb.value.eraseAt(pid, contentP.x - l, contentP.y - t)
                                }
                            }
                            MODE_LASSO -> cb.value.lassoMove(
                                InkPoint(contentP.x - pageLeft, contentP.y - pageTop, active.pressure, active.uptimeMillis)
                            )
                            MODE_MOVE -> cb.value.selectionMoveBy(
                                delta.x / zoom.scale,
                                delta.y / zoom.scale
                            )
                            MODE_LASER -> cb.value.laserMove(
                                InkPoint(contentP.x, contentP.y, 0f, active.uptimeMillis)
                            )
                            MODE_PLACE -> cb.value.placeMove(
                                InkPoint(contentP.x - pageLeft, contentP.y - pageTop, 0f, active.uptimeMillis)
                            )
                            MODE_TEXTDRAG -> {
                                liveTextRect = floatArrayOf(
                                    min(textDragStart.x, contentP.x - pageLeft), min(textDragStart.y, contentP.y - pageTop),
                                    max(textDragStart.x, contentP.x - pageLeft), max(textDragStart.y, contentP.y - pageTop)
                                )
                            }
                            MODE_HANDLE -> {
                                val lx = contentP.x - pageLeft // page-local, like selectionResizeBegin
                                val ly = contentP.y - pageTop
                                if (handleKind == HANDLE_ROTATE) cb.value.selectionRotate(lx, ly)
                                else cb.value.selectionResize(handleKind, lx, ly)
                            }
                        }
                    }

                    // v2.3.7: the gesture loop (and the clean-up after it) is
                    // wrapped in try/finally. If the pointerInput coroutine is
                    // ever cancelled mid-gesture (canvas disposal / composition
                    // change), the finally closes the stroke exactly like a
                    // normal pen lift instead of leaving it dangling.
                    var gestureClosed = false
                    try {
                    while (true) {
                        // Holding the pen still: straighten the highlighter stroke or turn a
                        // closed pen loop into a lasso selection (Notewise-style).
                        val cur = st.value
                        val holdEnabled = mode == MODE_DRAW && !drawingShape && !holdDone && (
                            (cur.hlStraight && cur.tool == Tool.HIGHLIGHTER) ||
                                (cur.lassoSettings.circleToLasso && cur.tool == Tool.PEN)
                            )
                        val event = if (holdEnabled) {
                            withTimeoutOrNull(HOLD_MS) { awaitPointerEvent() }
                                ?: withTimeoutOrNull(HOLD_GRACE_MS) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }
                        if (event == null) {
                            holdDone = true
                            if (InputEventLogger.enabled) InputEventLogger.holdFired(cur.tool.name)
                            if (cur.tool == Tool.HIGHLIGHTER) {
                                cb.value.strokeStraighten()
                            } else {
                                val pts = liveStrokeState.value?.points ?: emptyList()
                                val minDim = 28f / zoom.scale
                                val closedGap = 26f / zoom.scale
                                var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
                                var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
                                pts.forEach { q ->
                                    minX = min(minX, q.x); minY = min(minY, q.y)
                                    maxX = max(maxX, q.x); maxY = max(maxY, q.y)
                                }
                                val closed = pts.size >= 12 &&
                                    hypot(pts.first().x - pts.last().x, pts.first().y - pts.last().y) < closedGap &&
                                    (maxX - minX) >= minDim && (maxY - minY) >= minDim
                                val circlePage = pageId
                                if (closed && circlePage != null) {
                                    cb.value.strokeCancel()
                                    liveStrokePageId = null
                                    cb.value.lassoFromPoints(circlePage, pts)
                                    // Let the user move the new selection right away.
                                    mode = MODE_MOVE
                                    pageId = st.value.selectedPageId ?: pageId
                                    holdDone = true
                                }
                            }
                            continue
                        }
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            upTime = event.changes.firstOrNull()?.uptimeMillis ?: upTime
                            if (InputEventLogger.enabled) {
                                // A CANCEL from the system arrives exactly like this
                                // (all pointers gone while one was just pressed) —
                                // the flags make the difference visible in the log.
                                val cancelled = event.changes.any { it.previousPressed } &&
                                    event.changes.any { it.isConsumed }
                                InputEventLogger.gestureEnd(
                                    cancelled = cancelled,
                                    mode = modeName(mode),
                                    strokePoints = liveStrokeState.value?.points?.size ?: 0,
                                    durationMs = upTime - down.uptimeMillis
                                )
                            }
                            break
                        }
                        // Gesture still in progress — keep the autosave quiet.
                        cb.value.onCanvasInput()

                        // ---- Stylus preemption ----
                        // The palm very often lands on the glass a moment BEFORE
                        // the pen tip. Such a gesture starts as a finger pan (or a
                        // finger drawing); the moment the pen touches, the pen
                        // takes the gesture over entirely and writing / erasing
                        // begins mid-gesture — the user never has to lift the pen
                        // and start again just because the hand settled first.
                        if (!isStylus && !isPenEraser &&
                            (mode == MODE_PAN || mode == MODE_ZOOM || mode == MODE_IGNORE ||
                                (isFinger && (mode == MODE_DRAW || mode == MODE_ERASE)))
                        ) {
                            val pen = pressed.firstOrNull {
                                it.type == PointerType.Stylus || it.type == PointerType.Eraser
                            }
                            if (pen != null) {
                                val ps = st.value
                                val effTool = when {
                                    pen.type == PointerType.Eraser -> Tool.ERASER
                                    ps.tool == Tool.HAND -> Tool.HAND
                                    else -> ps.tool
                                }
                                if (effTool == Tool.PEN || effTool == Tool.HIGHLIGHTER ||
                                    effTool == Tool.ERASER || effTool == Tool.LASSO
                                ) {
                                    val pd = zoom.screenToContent(pen.position)
                                    val hitP = layoutState.value.pageAt(pd.x, pd.y)
                                    if (hitP != null) {
                                        // End the finger gesture cleanly before the pen takes over.
                                        if (mode == MODE_DRAW) {
                                            cb.value.strokeCancel()
                                            liveStrokePageId = null
                                        }
                                        if (mode == MODE_ERASE) cb.value.endErase()
                                        setPage(hitP)
                                        isStylus = pen.type == PointerType.Stylus
                                        isPenEraser = pen.type == PointerType.Eraser
                                        isMouse = false
                                        isFinger = false
                                        canDraw = true
                                        activeId = pen.id
                                        lastPointerType = pen.type
                                        lastPos = pen.position
                                        farMoved = true
                                        holdDone = true // the rebound gesture starts fresh
                                        zoom.stopFling()
                                        if (InputEventLogger.enabled) InputEventLogger.preempted()
                                        when (effTool) {
                                            Tool.PEN, Tool.HIGHLIGHTER -> {
                                                mode = MODE_DRAW
                                                liveStrokePageId = hitP.id
                                                cb.value.strokeBegin(
                                                    hitP.id,
                                                    InkPoint(pd.x - pageLeft, pd.y - pageTop, pen.pressure, pen.uptimeMillis)
                                                )
                                            }
                                            Tool.LASSO -> {
                                                mode = MODE_LASSO
                                                lassoPageId = hitP.id
                                                cb.value.lassoBegin(
                                                    hitP.id,
                                                    InkPoint(pd.x - pageLeft, pd.y - pageTop, pen.pressure, pen.uptimeMillis)
                                                )
                                            }
                                            else -> {
                                                mode = MODE_ERASE
                                                cb.value.eraseAt(hitP.id, pd.x - pageLeft, pd.y - pageTop)
                                            }
                                        }
                                        continue
                                    }
                                }
                            }
                        }

                        // Palm rejection: while the pen — tip OR eraser end — is
                        // working, finger pointers (the palm resting on the glass)
                        // never alter the gesture: no pinch-zoom conversion, no
                        // panning. Only the pen keeps inking / erasing.
                        val workingWithPen = (isStylus || isPenEraser) &&
                            (mode == MODE_DRAW || mode == MODE_ERASE || mode == MODE_LASSO ||
                                mode == MODE_MOVE || mode == MODE_LASER || mode == MODE_HANDLE || mode == MODE_PLACE)
                        if (workingWithPen && pressed.any { it.type == PointerType.Touch }) {
                            pressed.firstOrNull { it.id == activeId && it.type != PointerType.Touch }
                                ?.let { processActive(it) }
                            continue
                        }

                            if (mode != MODE_PAN && mode != MODE_ZOOM && pressed.size >= 2 &&
                                !((isStylus || isPenEraser) && pressed.any { it.type == PointerType.Touch })
                            ) {
                                // second finger arrived while touch-drawing -> convert to pinch zoom
                                when (mode) {
                                    MODE_DRAW -> {
                                        if (drawingShape) {
                                            liveShape = null
                                            liveShapePageId = null
                                        } else {
                                            cb.value.strokeCancel()
                                            liveStrokePageId = null
                                        }
                                    }
                                    MODE_ERASE -> cb.value.endErase()
                                    MODE_LASSO -> {
                                        cb.value.lassoEnd()
                                        lassoPageId = null
                                    }
                                    MODE_MOVE -> cb.value.endSelectionMove()
                                    MODE_LASER -> cb.value.laserEnd()
                                    MODE_HANDLE -> cb.value.selectionTransformEnd()
                                    MODE_PLACE -> cb.value.placeEnd()
                                    MODE_TEXTDRAG -> {
                                        val r = liveTextRect
                                        liveTextRect = null
                                        val dragPage = pageId
                                        if (dragPage != null) {
                                            if (farMoved && r != null && (r[2] - r[0]) > 40f) {
                                                cb.value.onTextDrag(dragPage, r[0], r[1], (r[2] - r[0]).coerceAtLeast(80f))
                                            } else {
                                                cb.value.onTap(dragPage, textDragStart.x, textDragStart.y)
                                            }
                                        }
                                    }
                                }
                                mode = MODE_ZOOM
                                continue
                            }

                        if (mode == MODE_IGNORE) {
                            continue
                        }
                        if (mode == MODE_PAN || mode == MODE_ZOOM) {
                            if (pressed.size == 1) {
                                val c = pressed[0]
                                // The selection handles consume their drags -
                                // never pan the canvas underneath them.
                                if (c.isConsumed) {
                                    lastPos = c.position
                                    continue
                                }
                                zoom.panBy(c.position - c.previousPosition)
                                velocity.addPosition(c.uptimeMillis, c.position)
                                lastPos = c.position
                                // Real movement enables the inertia fling and stops
                                // quick flicks from being misread as taps below.
                                if ((c.position - down.position).getDistance() > 3f) farMoved = true
                            } else if (pressed.size >= 2) {
                                val a = pressed[0]
                                val b = pressed[1]
                                val curSpread = (a.position - b.position).getDistance()
                                val prevSpread = (a.previousPosition - b.previousPosition).getDistance()
                                val curCentroid = (a.position + b.position) / 2f
                                val prevCentroid = (a.previousPosition + b.previousPosition) / 2f
                                // Two-finger behaviour from the stylus settings:
                                // zoom+pan (default), zoom only, or pan only.
                                val two = st.value.stylus.twoFingerAction
                                if (two != com.nanote.app.data.TwoFingerAction.PAN_ONLY && prevSpread > 1f) {
                                    zoom.zoomBy(curSpread / prevSpread, curCentroid)
                                    farMoved = true
                                }
                                if (two != com.nanote.app.data.TwoFingerAction.ZOOM_ONLY) {
                                    zoom.panBy(curCentroid - prevCentroid)
                                    farMoved = true
                                }
                                lastPos = curCentroid
                            }
                            continue
                        }

                        val active = pressed.firstOrNull { it.id == activeId }
                            ?: pressed[0].also { activeId = it.id }
                        processActive(active)
                    }

                    // gesture finished: inertia scrolling after a fast pan
                    if ((mode == MODE_PAN || mode == MODE_ZOOM) && farMoved) {
                        val v = velocity.calculateVelocity()
                        zoom.fling(v.x, v.y)
                    }
                    when (mode) {
                        MODE_DRAW -> {
                            if (drawingShape) {
                                val pid = liveShapePageId
                                val rect = liveShape
                                liveShape = null
                                liveShapePageId = null
                                if (pid != null && rect != null && farMoved) {
                                    val cfg = st.value.shapeConfig
                                    cb.value.strokeCommitShape(
                                        pid, cfg.shapeType,
                                        rect.x1, rect.y1, rect.x2, rect.y2
                                    )
                                }
                            } else if (
                                !isStylus && !farMoved && selActive.value &&
                                st.value.tool in FINGER_TEXT_SELECT_TOOLS &&
                                // A quick tap dismisses the selection; releasing
                                // a long-press keeps it (it just created it).
                                (upTime - down.uptimeMillis) < 400
                            ) {
                                // A plain finger tap while text is selected just
                                // dismisses the selection (no dot is drawn).
                                cb.value.strokeCancel()
                                liveStrokePageId = null
                                cb.value.onDismissTextSelection()
                            } else {
                                cb.value.strokeEnd()
                                liveStrokePageId = null
                            }
                        }
                        MODE_ERASE -> cb.value.endErase()
                        MODE_LASER -> cb.value.laserEnd()
                        MODE_HANDLE -> cb.value.selectionTransformEnd()
                        MODE_LASSO -> {
                            cb.value.lassoEnd()
                            lassoPageId = null
                        }
                        MODE_MOVE -> cb.value.endSelectionMove()
                        MODE_PAN -> {
                            val duration = upTime - down.uptimeMillis
                            if (!farMoved && duration < 250) {
                                val s2 = st.value
                                if (s2.tool == Tool.TEXT && !isStylus && !isPenEraser) {
                                    val cp = zoom.screenToContent(down.position)
                                    layoutState.value.pageAt(cp.x, cp.y)?.let {
                                        val t = layoutState.value.topOf(it.id) ?: 0f
                                        val l = layoutState.value.leftOf(it.id) ?: 0f
                                        cb.value.onTap(it.id, cp.x - l, cp.y - t)
                                    }
                                } else if (s2.tool == Tool.LASSO) {
                                    val cp = zoom.screenToContent(down.position)
                                    layoutState.value.pageAt(cp.x, cp.y)?.let { pg ->
                                        val t = layoutState.value.topOf(pg.id) ?: 0f
                                        val l = layoutState.value.leftOf(pg.id) ?: 0f
                                        cb.value.onLassoTap(pg.id, cp.x - l, cp.y - t)
                                    } ?: cb.value.onLassoTap("", cp.x, cp.y)
                                } else if (
                                    s2.tool != Tool.TEXT_SELECT &&
                                    s2.tool in FINGER_TEXT_SELECT_TOOLS &&
                                    !isStylus && !isPenEraser &&
                                    selActive.value
                                ) {
                                    // Plain finger tap with a selection active:
                                    // dismiss it (works with stylus-only too).
                                    cb.value.onDismissTextSelection()
                                }
                            }
                        }
                        else -> Unit
                    }
                    gestureClosed = true
                    } finally {
                        if (!gestureClosed) {
                            if (InputEventLogger.enabled) {
                                InputEventLogger.gestureCoroutineCancelled(modeName(mode))
                            }
                            when (mode) {
                                MODE_DRAW -> {
                                    if (drawingShape) {
                                        val pid = liveShapePageId
                                        val rect = liveShape
                                        liveShape = null
                                        liveShapePageId = null
                                        if (pid != null && rect != null && farMoved) {
                                            val cfg = st.value.shapeConfig
                                            cb.value.strokeCommitShape(
                                                pid, cfg.shapeType,
                                                rect.x1, rect.y1, rect.x2, rect.y2
                                            )
                                        }
                                    } else {
                                        cb.value.strokeEnd()
                                        liveStrokePageId = null
                                    }
                                }
                                MODE_ERASE -> cb.value.endErase()
                                MODE_LASER -> cb.value.laserEnd()
                                MODE_HANDLE -> cb.value.selectionTransformEnd()
                                MODE_LASSO -> {
                                    cb.value.lassoEnd()
                                    lassoPageId = null
                                }
                                MODE_MOVE -> cb.value.endSelectionMove()
                                MODE_PLACE -> cb.value.placeEnd()
                                MODE_TEXTDRAG -> liveTextRect = null
                                else -> Unit
                            }
                        }
                    }
                }
            }
            // ---- Text selection taps / long-presses ----
            // A dedicated gesture layer (same technique Compose itself uses for
            // its long-press timeouts). Long-press works with a finger while the
            // pen / highlighter / text / text-select tools are active — exactly
            // like Notewise: hold a finger on a word and the ink dot that was
            // started on touch-down is cancelled, the word gets selected and the
            // floating menu appears. Any drag still pans/zooms or draws through
            // the main gesture handler above.
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { pos ->
                        if (toolState.value == Tool.TEXT_SELECT) {
                            val cp = zoom.screenToContent(pos)
                            val pg = layoutState.value.pageAt(cp.x, cp.y) ?: return@detectTapGestures
                            val t = layoutState.value.topOf(pg.id) ?: 0f
                            val l = layoutState.value.leftOf(pg.id) ?: 0f
                            cb.value.onTextTap(pg.id, cp.x - l, cp.y - t, false)
                        }
                    },
                    onLongPress = { pos ->
                        // Only a finger long-press selects text. A stylus held
                        // still must keep drawing its dot instead.
                        if (lastPointerType != PointerType.Touch) return@detectTapGestures
                        val tool = toolState.value
                        if (tool !in FINGER_TEXT_SELECT_TOOLS) return@detectTapGestures
                        val cp = zoom.screenToContent(pos)
                        val pg = layoutState.value.pageAt(cp.x, cp.y) ?: return@detectTapGestures
                        val t = layoutState.value.topOf(pg.id) ?: 0f
                        val l = layoutState.value.leftOf(pg.id) ?: 0f
                        // Cancel the ink dot / highlighter dab that touch-down started.
                        if (liveStrokePageId != null) {
                            cb.value.strokeCancel()
                            liveStrokePageId = null
                        }
                        cb.value.onTextTap(pg.id, cp.x - l, cp.y - t, true)
                    }
                )
            }
    ) {
        drawRect(color = chromeColor, size = size)
        if (layout.pages.isEmpty()) return@Canvas

        withTransform({
            translate(zoom.offset.x, zoom.offset.y)
            scale(zoom.scale, zoom.scale, pivot = Offset.Zero)
        }) {
            val visTop = (-zoom.offset.y / zoom.scale) - 80f
            val visBottom = (size.height - zoom.offset.y) / zoom.scale + 80f
            val visLeft = (-zoom.offset.x / zoom.scale) - 80f
            val visRight = (size.width - zoom.offset.x) / zoom.scale + 80f

            layout.pages.forEachIndexed { index, page ->
                val top = layout.tops[index]
                if (top + page.height < visTop || top > visBottom) return@forEachIndexed
                // In paged mode all pages share one top — cull horizontally too,
                // otherwise every page of the strip is drawn each frame.
                val left = layout.lefts[index]
                if (left + page.width < visLeft || left > visRight) return@forEachIndexed

                val content = state.contents[page.id] ?: PageContentDto.EMPTY
                val version = state.versions[page.id] ?: 0L
                var cached = pictureCache[page.id]
                if (cached == null || cached.first != version) {
                    if (pictureCache.size > 24) {
                        // Trim to the pages that still exist instead of wiping the
                        // whole cache (a full clear makes every visible page
                        // re-record its picture on the same frame).
                        val live = layout.pages.mapTo(HashSet()) { it.id }
                        pictureCache.keys.retainAll(live)
                        if (pictureCache.size > 24) pictureCache.clear()
                    }
                    val picture = PagePainter.recordPagePicture(
                        page, content, state.bitmaps[page.id]
                    ) { rel -> cb.value.imageDecoder(rel) }
                    cached = version to picture
                    pictureCache[page.id] = cached
                }

                drawIntoCanvas { c ->
                    c.nativeCanvas.save()
                    c.nativeCanvas.translate(left, top)
                    c.nativeCanvas.drawPicture(cached!!.second)
                    c.nativeCanvas.restore()
                }

                drawRect(
                    color = borderColor,
                    topLeft = Offset(left, top),
                    size = Size(page.width, page.height),
                    style = Stroke(width = 1f / zoom.scale)
                )
            }

            // live stroke
            liveStroke?.let { ls ->
                val pid = liveStrokePageId
                if (pid != null) {
                    val top = layout.topOf(pid)
                    if (top != null) {
                        // The page base is needed by the highlighter (marker tint).
                        val page = layout.pages.firstOrNull { it.id == pid }
                        val base = page?.let { pg ->
                            PagePainter.pageBase(
                                pg, state.bitmaps[pg.id],
                                state.contents[pg.id]?.images ?: emptyList()
                            ) { rel -> cb.value.imageDecoder(rel) }
                        }
                        val left = layout.leftOf(pid) ?: 0f
                        drawIntoCanvas { c ->
                            c.nativeCanvas.save()
                            c.nativeCanvas.translate(left, top)
                            PagePainter.drawStroke(c.nativeCanvas, ls, base)
                            c.nativeCanvas.restore()
                        }
                    }
                }
            }

            // laser pointer trail: glow + bright core, constant on-screen width
            if (state.tool == Tool.LASER) {
                drawLaserTrail(
                    zoom = zoom,
                    trail = laserTrail,
                    style = state.laserStyle,
                    color = laserCfg.color,
                    sizeDp = laserCfg.size,
                    trailDp = state.laserTrailDp,
                    alpha = laserAlpha.value
                )
            }

            // live text box being sized with the stylus (text tool drag)
            liveTextRect?.let { r ->
                val tt = liveTextPage?.let { layout.topOf(it) } ?: 0f
                val tl = liveTextPage?.let { layout.leftOf(it) } ?: 0f
                drawRect(
                    color = selectionColor.copy(alpha = 0.08f),
                    topLeft = Offset(r[0] + tl, r[1] + tt),
                    size = Size(r[2] - r[0], (r[3] - r[1]).coerceAtLeast(18f))
                )
                drawRect(
                    color = selectionColor,
                    topLeft = Offset(r[0] + tl, r[1] + tt),
                    size = Size(r[2] - r[0], (r[3] - r[1]).coerceAtLeast(18f)),
                    style = Stroke(width = 1.2f / zoom.scale)
                )
            }

            // live image placement rectangle (tap = default size, drag = fit inside)
            livePlaceRect?.let { r ->
                val top = livePlacePage?.let { layout.topOf(it) } ?: 0f
                val left = livePlacePage?.let { layout.leftOf(it) } ?: 0f
                drawRect(
                    color = selectionColor.copy(alpha = 0.15f),
                    topLeft = Offset(r[0] + left, r[1] + top),
                    size = Size(r[2] - r[0], r[3] - r[1])
                )
                drawRect(
                    color = selectionColor,
                    topLeft = Offset(r[0] + left, r[1] + top),
                    size = Size(r[2] - r[0], r[3] - r[1]),
                    style = Stroke(width = 1.5f / zoom.scale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f / zoom.scale, 6f / zoom.scale)))
                )
            }

            // live shape preview (fill + opaque outline, same math as committed ink)
            liveShape?.let { rect ->
                val pid = liveShapePageId
                if (pid != null) {
                    val top = layout.topOf(pid)
                    if (top != null) {
                        val cfg = state.shapeConfig
                        val left = layout.leftOf(pid) ?: 0f
                        drawIntoCanvas { c ->
                            c.nativeCanvas.save()
                            c.nativeCanvas.translate(left, top)
                            ShapeRenderer.draw(
                                c.nativeCanvas, cfg.shapeType, rect.x1, rect.y1, rect.x2, rect.y2, cfg
                            )
                            c.nativeCanvas.restore()
                        }
                    }
                }
            }

            // snap-to-align guides (page-local lines of the active page)
            if (snapGuides.isNotEmpty()) {
                val gTop = state.selectedPageId?.let { layout.topOf(it) } ?: 0f
                val gLeft = state.selectedPageId?.let { layout.leftOf(it) } ?: 0f
                val gPage = state.selectedPageId?.let { id -> layout.pages.firstOrNull { it.id == id } }
                val gBottom = gTop + (gPage?.height ?: 0f)
                val gRight = gPage?.width ?: size.width / zoom.scale
                snapGuides.forEach { g ->
                    val path = Path()
                    if (g.vertical) {
                        path.moveTo(g.pos + gLeft, gTop)
                        path.lineTo(g.pos + gLeft, gBottom)
                    } else {
                        path.moveTo(gLeft, g.pos + gTop)
                        path.lineTo(gLeft + gRight, g.pos + gTop)
                    }
                    drawPath(
                        path = path,
                        color = selectionColor.copy(alpha = 0.8f),
                        style = Stroke(
                            width = 1.2f / zoom.scale,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f / zoom.scale, 6f / zoom.scale))
                        )
                    )
                }
            }

            // live lasso polygon (free-form or rectangle)
            liveLasso?.let { poly ->
                if (poly.size > 1) {
                    val top = lassoPageId?.let { layout.topOf(it) } ?: 0f
                    val left = lassoPageId?.let { layout.leftOf(it) } ?: 0f
                    val lassoStyle = Stroke(
                        width = 1.4f / zoom.scale,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(8f / zoom.scale, 5f / zoom.scale)
                        )
                    )
                    if (state.lassoSettings.rectangle && poly.size >= 3) {
                        val a = poly[0]
                        val c = poly[2]
                        drawRect(
                            color = lassoColor,
                            topLeft = Offset(min(a.x, c.x) + left, min(a.y, c.y) + top),
                            size = Size(abs(c.x - a.x), abs(c.y - a.y)),
                            style = lassoStyle
                        )
                    } else {
                        val path = Path()
                        path.moveTo(poly[0].x + left, poly[0].y + top)
                        poly.drop(1).forEach { path.lineTo(it.x + left, it.y + top) }
                        drawPath(path = path, color = lassoColor, style = lassoStyle)
                    }
                }
            }

            // selection box: blue frame, 8 resize handles, rotation handle, pivot
            if (state.selection.isNotEmpty()) {
                val pid = state.selectedPageId
                if (pid != null) {
                    val top = layout.topOf(pid) ?: 0f
                    val left = layout.leftOf(pid) ?: 0f
                    val content = state.contents[pid] ?: PageContentDto.EMPTY
                    val bb = SelectionGeometry.selectionBBox(content, state.selection)
                    if (bb != null) {
                        val pad = 4f / zoom.scale
                        val l = bb[0] - pad
                        val t = bb[1] - pad
                        val r = bb[2] + pad
                        val b = bb[3] + pad
                        val cx = (l + r) / 2f
                        val cy = (t + b) / 2f
                        val lineWidth = 1.5f / zoom.scale
                        val handleSize = 11f / zoom.scale
                        val handleFill = Color.White
                        val handleBorder = selectionColor

                        drawRect(
                            color = selectionColor,
                            topLeft = Offset(l + left, t + top),
                            size = Size(r - l, b - t),
                            style = Stroke(width = lineWidth)
                        )
                        // rotation stem + handle
                        val rotY = t - 30f / zoom.scale
                        drawLine(
                            color = selectionColor,
                            start = Offset(cx + left, t + top),
                            end = Offset(cx + left, rotY + top),
                            strokeWidth = lineWidth
                        )
                        drawCircle(
                            color = handleFill,
                            radius = 7f / zoom.scale,
                            center = Offset(cx + left, rotY + top)
                        )
                        drawCircle(
                            color = handleBorder,
                            radius = 7f / zoom.scale,
                            center = Offset(cx + left, rotY + top),
                            style = Stroke(width = lineWidth)
                        )
                        // 8 resize handles
                        handlePositions(floatArrayOf(l, t, r, b)).forEach { (hx, hy) ->
                            drawRect(
                                color = handleFill,
                                topLeft = Offset(hx - handleSize / 2f + left, hy - handleSize / 2f + top),
                                size = Size(handleSize, handleSize)
                            )
                            drawRect(
                                color = handleBorder,
                                topLeft = Offset(hx - handleSize / 2f + left, hy - handleSize / 2f + top),
                                size = Size(handleSize, handleSize),
                                style = Stroke(width = lineWidth)
                            )
                        }
                        // centre pivot
                        drawCircle(
                            color = selectionColor.copy(alpha = 0.9f),
                            radius = 2.6f / zoom.scale,
                            center = Offset(cx + left, cy + top)
                        )
                        // rotation angle label
                        transformAngle?.let { angle ->
                            val label = "%.0f°".format(angle)
                            val layout = textMeasurer.measure(
                                label,
                                style = TextStyle(
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            )
                            val bg = Offset(r + left + 8f / zoom.scale, t + top)
                            drawRect(
                                color = selectionColor,
                                topLeft = bg,
                                size = Size(layout.size.width + 10f, layout.size.height + 4f)
                            )
                            drawText(layout, topLeft = bg + Offset(5f, 2f))
                        }
                    }
                }
            }
        }

        // No in-app hover cursor: a floating dot / ring above the glass
        // distracted writers (and forced a recomposition on every stylus
        // event). The system pointer is left at its platform default too —
        // see MainActivity (v2.3.7: manipulating it mid-touch could cancel
        // the pen stream on some OEM ROMs).
    }
}
