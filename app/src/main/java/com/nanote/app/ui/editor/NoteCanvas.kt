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
import androidx.compose.ui.layout.onSizeChanged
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

/** Computes vertical page positions inside the content space. */
class PageLayoutInfo(val pages: List<PageEntity>) {
    val tops: FloatArray = FloatArray(pages.size)
    val contentW: Float
    val contentH: Float

    init {
        var y = PAGE_PAD
        var maxW = 0f
        pages.forEachIndexed { i, p ->
            tops[i] = y
            y += p.height + PAGE_GAP
            if (p.width > maxW) maxW = p.width
        }
        contentH = if (pages.isEmpty()) PAGE_PAD * 2 else y - PAGE_GAP + PAGE_PAD
        contentW = if (pages.isEmpty()) 595f + PAGE_PAD * 2 else maxW + PAGE_PAD * 2
    }

    fun topOf(pageId: String): Float? {
        val idx = pages.indexOfFirst { it.id == pageId }
        return if (idx >= 0) tops[idx] else null
    }

    fun topOfIndex(index: Int): Float = tops.getOrNull(index) ?: 0f

    fun pageAt(x: Float, y: Float): PageEntity? {
        pages.forEachIndexed { i, p ->
            val top = tops[i]
            if (y >= top && y < top + p.height && x >= 0f && x <= p.width) return p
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

@Composable
fun NoteCanvas(
    state: EditorUiState,
    zoom: ZoomState,
    stylusOnly: Boolean,
    live: EditorLiveFlows,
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
    val layout = remember(state.pages) { PageLayoutInfo(state.pages) }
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
        zoom.updateContent(layout.contentW, layout.contentH)
    }

    fun reportVisible() {
        val l = layoutState.value
        val vp = canvasSize
        if (l.pages.isEmpty() || vp == IntSize.Zero) return
        val topContent = zoom.screenToContent(Offset(0f, 0f)).y
        val bottomContent = zoom.screenToContent(Offset(0f, vp.height.toFloat())).y
        val centerY = (topContent + bottomContent) / 2f
        val visible = mutableSetOf<String>()
        var current = -1
        l.pages.forEachIndexed { i, p ->
            val top = l.tops[i]
            if (top + p.height >= topContent && top <= bottomContent) visible.add(p.id)
            if (centerY >= top && centerY < top + p.height) current = i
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
        val local = Offset(point.x, point.y - selTop)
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
        val bb = SelectionGeometry.selectionBBox(content, s.selection) ?: return null
        val local = Offset(contentPoint.x, contentPoint.y - top)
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
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    zoom.stopFling()
                    cb.value.onCanvasTouch()
                    val s = st.value
                    lastPointerType = down.type
                    val isStylus = down.type == PointerType.Stylus
                    val isPenEraser = down.type == PointerType.Eraser
                    val isMouse = down.type == PointerType.Mouse
                    val canDraw = isStylus || isMouse || isPenEraser || !stylusOnly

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
                    var mode = MODE_PAN
                    var handleKind = -1
                    var holdDone = false
                    var textDragStart = Offset.Zero
                    var pageId: String? = null
                    var pageTop = 0f // content-space Y of the active page's top edge
                    val downContent = zoom.screenToContent(down.position)

                    when {
                        canDraw && (effectiveTool == Tool.PEN || effectiveTool == Tool.HIGHLIGHTER) -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_DRAW
                                pageId = hit.id
                                pageTop = layoutState.value.topOf(hit.id) ?: 0f
                                liveStrokePageId = hit.id
                                cb.value.strokeBegin(
                                    hit.id,
                                    InkPoint(downContent.x, downContent.y - pageTop, down.pressure, down.uptimeMillis)
                                )
                            }
                        }
                        canDraw && isShapeTool -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_DRAW
                                pageId = hit.id
                                pageTop = layoutState.value.topOf(hit.id) ?: 0f
                                liveShapePageId = hit.id
                                liveShape = QuadRect(downContent.x, downContent.y - pageTop, 0f, 0f)
                            }
                        }
                        canDraw && effectiveTool == Tool.ERASER -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_ERASE
                                pageId = hit.id
                                pageTop = layoutState.value.topOf(hit.id) ?: 0f
                                cb.value.eraseAt(hit.id, downContent.x, downContent.y - pageTop)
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
                                cb.value.selectionTransformBegin()
                                if (handleKind == HANDLE_ROTATE) {
                                    cb.value.selectionRotateBegin(downContent.x, downContent.y - pageTop)
                                }
                            } else if (s.selection.isNotEmpty() && hitSelection(downContent)) {
                                mode = MODE_MOVE
                                pageId = s.selectedPageId
                            } else if (hit != null) {
                                mode = MODE_LASSO
                                pageId = hit.id
                                pageTop = layoutState.value.topOf(hit.id) ?: 0f
                                lassoPageId = hit.id
                                cb.value.lassoBegin(
                                    hit.id,
                                    InkPoint(downContent.x, downContent.y - pageTop, down.pressure, down.uptimeMillis)
                                )
                            }
                        }
                        canDraw && effectiveTool == Tool.TEXT && (isStylus || isMouse) -> {
                            // Stylus with the text tool: drag to size the new text box,
                            // a plain tap creates a default-sized one (see gesture end).
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_TEXTDRAG
                                pageId = hit.id
                                pageTop = layoutState.value.topOf(hit.id) ?: 0f
                                textDragStart = Offset(downContent.x, downContent.y - pageTop)
                                liveTextPage = hit.id
                                liveTextRect = floatArrayOf(textDragStart.x, textDragStart.y, textDragStart.x, textDragStart.y)
                            }
                        }
                        pendingImageCount > 0 -> {
                            val hit = layoutState.value.pageAt(downContent.x, downContent.y)
                            if (hit != null) {
                                mode = MODE_PLACE
                                pageId = hit.id
                                pageTop = layoutState.value.topOf(hit.id) ?: 0f
                                cb.value.placeBegin(
                                    hit.id,
                                    InkPoint(downContent.x, downContent.y - pageTop, 0f, down.uptimeMillis)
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
                        if (drawingShape) Offset(downContent.x, downContent.y - pageTop) else Offset.Zero

                    var lastPos = down.position
                    val velocity = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    if (mode == MODE_PAN || mode == MODE_ZOOM) velocity.addPosition(down.uptimeMillis, down.position)
                    var farMoved = false
                    var activeId = down.id
                    var upTime = down.uptimeMillis

                    fun processActive(active: androidx.compose.ui.input.pointer.PointerInputChange) {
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
                                        contentP.x,                 // page-local x
                                        contentP.y - pageTop        // page-local y
                                    )
                                } else {
                                    cb.value.strokeMove(
                                        InkPoint(contentP.x, contentP.y - pageTop, active.pressure, active.uptimeMillis)
                                    )
                                }
                            }
                            MODE_ERASE -> {
                                val hitPage = layoutState.value.pageAt(contentP.x, contentP.y)
                                val pid = hitPage?.id ?: pageId
                                if (pid != null) {
                                    val t = hitPage?.let { layoutState.value.topOf(it.id) } ?: pageTop
                                    cb.value.eraseAt(pid, contentP.x, contentP.y - t)
                                }
                            }
                            MODE_LASSO -> cb.value.lassoMove(
                                InkPoint(contentP.x, contentP.y - pageTop, active.pressure, active.uptimeMillis)
                            )
                            MODE_MOVE -> cb.value.selectionMoveBy(
                                delta.x / zoom.scale,
                                delta.y / zoom.scale
                            )
                            MODE_LASER -> cb.value.laserMove(
                                InkPoint(contentP.x, contentP.y, 0f, active.uptimeMillis)
                            )
                            MODE_PLACE -> cb.value.placeMove(
                                InkPoint(contentP.x, contentP.y - pageTop, 0f, active.uptimeMillis)
                            )
                            MODE_TEXTDRAG -> {
                                liveTextRect = floatArrayOf(
                                    min(textDragStart.x, contentP.x), min(textDragStart.y, contentP.y - pageTop),
                                    max(textDragStart.x, contentP.x), max(textDragStart.y, contentP.y - pageTop)
                                )
                            }
                            MODE_HANDLE -> {
                                val lx = contentP.x
                                val ly = contentP.y - pageTop
                                if (handleKind == HANDLE_ROTATE) cb.value.selectionRotate(lx, ly)
                                else cb.value.selectionResize(handleKind, lx, ly)
                            }
                        }
                    }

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
                        } else {
                            awaitPointerEvent()
                        }
                        if (event == null) {
                            holdDone = true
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
                                if (closed && pageId != null) {
                                    cb.value.strokeCancel()
                                    liveStrokePageId = null
                                    cb.value.lassoFromPoints(pageId!!, pts)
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
                            break
                        }

                        // Palm rejection: while working with a stylus, ignore touch pointers.
                        val workingWithStylus = isStylus &&
                            (mode == MODE_DRAW || mode == MODE_ERASE || mode == MODE_LASSO ||
                                mode == MODE_MOVE || mode == MODE_LASER || mode == MODE_HANDLE || mode == MODE_PLACE)
                        if (workingWithStylus && pressed.any { it.type == PointerType.Touch }) {
                            pressed.firstOrNull { it.id == activeId && it.type != PointerType.Touch }
                                ?.let { processActive(it) }
                            continue
                        }

                        if (mode != MODE_PAN && mode != MODE_ZOOM && pressed.size >= 2) {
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
                            if (pageId != null) {
                                if (farMoved && r != null && (r[2] - r[0]) > 40f) {
                                    cb.value.onTextDrag(pageId, r[0], r[1], (r[2] - r[0]).coerceAtLeast(80f))
                                } else {
                                    cb.value.onTap(pageId, textDragStart.x, textDragStart.y)
                                }
                            }
                        }
                                MODE_PLACE -> cb.value.placeEnd()
                                MODE_TEXTDRAG -> liveTextRect = null
                            }
                            mode = MODE_ZOOM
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
                            } else if (pressed.size >= 2) {
                                val a = pressed[0]
                                val b = pressed[1]
                                val curSpread = (a.position - b.position).getDistance()
                                val prevSpread = (a.previousPosition - b.previousPosition).getDistance()
                                val curCentroid = (a.position + b.position) / 2f
                                val prevCentroid = (a.previousPosition + b.previousPosition) / 2f
                                if (prevSpread > 1f) {
                                    zoom.zoomBy(curSpread / prevSpread, curCentroid)
                                }
                                zoom.panBy(curCentroid - prevCentroid)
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
                                        cb.value.onTap(it.id, cp.x, cp.y - t)
                                    }
                                } else if (s2.tool == Tool.LASSO) {
                                    val cp = zoom.screenToContent(down.position)
                                    layoutState.value.pageAt(cp.x, cp.y)?.let { pg ->
                                        val t = layoutState.value.topOf(pg.id) ?: 0f
                                        cb.value.onLassoTap(pg.id, cp.x, cp.y - t)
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
                            cb.value.onTextTap(pg.id, cp.x, cp.y - t, false)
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
                        // Cancel the ink dot / highlighter dab that touch-down started.
                        if (liveStrokePageId != null) {
                            cb.value.strokeCancel()
                            liveStrokePageId = null
                        }
                        cb.value.onTextTap(pg.id, cp.x, cp.y - t, true)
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

            layout.pages.forEachIndexed { index, page ->
                val top = layout.tops[index]
                if (top + page.height < visTop || top > visBottom) return@forEachIndexed

                val content = state.contents[page.id] ?: PageContentDto.EMPTY
                val version = state.versions[page.id] ?: 0L
                var cached = pictureCache[page.id]
                if (cached == null || cached.first != version) {
                    if (pictureCache.size > 24) pictureCache.clear()
                    val picture = PagePainter.recordPagePicture(
                        page, content, state.bitmaps[page.id]
                    ) { rel -> cb.value.imageDecoder(rel) }
                    cached = version to picture
                    pictureCache[page.id] = cached
                }

                drawIntoCanvas { c ->
                    c.nativeCanvas.save()
                    c.nativeCanvas.translate(0f, top)
                    c.nativeCanvas.drawPicture(cached!!.second)
                    c.nativeCanvas.restore()
                }

                drawRect(
                    color = borderColor,
                    topLeft = Offset(0f, top),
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
                        drawIntoCanvas { c ->
                            c.nativeCanvas.save()
                            c.nativeCanvas.translate(0f, top)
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
                drawRect(
                    color = selectionColor.copy(alpha = 0.08f),
                    topLeft = Offset(r[0], r[1] + tt),
                    size = Size(r[2] - r[0], (r[3] - r[1]).coerceAtLeast(18f))
                )
                drawRect(
                    color = selectionColor,
                    topLeft = Offset(r[0], r[1] + tt),
                    size = Size(r[2] - r[0], (r[3] - r[1]).coerceAtLeast(18f)),
                    style = Stroke(width = 1.2f / zoom.scale)
                )
            }

            // live image placement rectangle (tap = default size, drag = fit inside)
            livePlaceRect?.let { r ->
                val top = livePlacePage?.let { layout.topOf(it) } ?: 0f
                drawRect(
                    color = selectionColor.copy(alpha = 0.15f),
                    topLeft = Offset(r[0], r[1] + top),
                    size = Size(r[2] - r[0], r[3] - r[1])
                )
                drawRect(
                    color = selectionColor,
                    topLeft = Offset(r[0], r[1] + top),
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
                        drawIntoCanvas { c ->
                            c.nativeCanvas.save()
                            c.nativeCanvas.translate(0f, top)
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
                val gPage = state.selectedPageId?.let { id -> layout.pages.firstOrNull { it.id == id } }
                val gBottom = gTop + (gPage?.height ?: 0f)
                val gRight = gPage?.width ?: size.width / zoom.scale
                snapGuides.forEach { g ->
                    val path = Path()
                    if (g.vertical) {
                        path.moveTo(g.pos, gTop)
                        path.lineTo(g.pos, gBottom)
                    } else {
                        path.moveTo(0f, g.pos + gTop)
                        path.lineTo(gRight, g.pos + gTop)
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
                            topLeft = Offset(min(a.x, c.x), min(a.y, c.y) + top),
                            size = Size(abs(c.x - a.x), abs(c.y - a.y)),
                            style = lassoStyle
                        )
                    } else {
                        val path = Path()
                        path.moveTo(poly[0].x, poly[0].y + top)
                        poly.drop(1).forEach { path.lineTo(it.x, it.y + top) }
                        drawPath(path = path, color = lassoColor, style = lassoStyle)
                    }
                }
            }

            // selection box: blue frame, 8 resize handles, rotation handle, pivot
            if (state.selection.isNotEmpty()) {
                val pid = state.selectedPageId
                if (pid != null) {
                    val top = layout.topOf(pid) ?: 0f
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
                            topLeft = Offset(l, t + top),
                            size = Size(r - l, b - t),
                            style = Stroke(width = lineWidth)
                        )
                        // rotation stem + handle
                        val rotY = t - 30f / zoom.scale
                        drawLine(
                            color = selectionColor,
                            start = Offset(cx, t + top),
                            end = Offset(cx, rotY + top),
                            strokeWidth = lineWidth
                        )
                        drawCircle(
                            color = handleFill,
                            radius = 7f / zoom.scale,
                            center = Offset(cx, rotY + top)
                        )
                        drawCircle(
                            color = handleBorder,
                            radius = 7f / zoom.scale,
                            center = Offset(cx, rotY + top),
                            style = Stroke(width = lineWidth)
                        )
                        // 8 resize handles
                        handlePositions(floatArrayOf(l, t, r, b)).forEach { (hx, hy) ->
                            drawRect(
                                color = handleFill,
                                topLeft = Offset(hx - handleSize / 2f, hy - handleSize / 2f + top),
                                size = Size(handleSize, handleSize)
                            )
                            drawRect(
                                color = handleBorder,
                                topLeft = Offset(hx - handleSize / 2f, hy - handleSize / 2f + top),
                                size = Size(handleSize, handleSize),
                                style = Stroke(width = lineWidth)
                            )
                        }
                        // centre pivot
                        drawCircle(
                            color = selectionColor.copy(alpha = 0.9f),
                            radius = 2.6f / zoom.scale,
                            center = Offset(cx, cy + top)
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
                            val bg = Offset(r + 8f / zoom.scale, t + top)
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
    }
}
