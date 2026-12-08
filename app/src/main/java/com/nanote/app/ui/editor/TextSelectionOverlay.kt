@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.pdf.OcrState
import kotlin.math.roundToInt

/**
 * Overlay layer rendered on top of the note canvas:
 *  - translucent blue selection bands per line,
 *  - two draggable selection handles,
 *  - the floating text action menu (copy / select all / translate / ask AI /
 *    share / search / highlight),
 *  - the on-demand OCR prompt for scanned PDFs.
 *
 * It never intercepts canvas gestures: only the handles and the menu are
 * touchable; everything else passes through to the canvas below.
 */
@Composable
fun TextSelectionOverlay(
    selection: TextSelection?,
    layout: PageLayoutInfo,
    zoom: ZoomState,
    ocrState: OcrState,
    showOcrPrompt: Boolean,
    onHandleDrag: (isStart: Boolean, pageLocalX: Float, pageLocalY: Float) -> Unit,
    onHandleDragEnd: () -> Unit,
    onCopy: () -> Unit,
    onSelectAll: () -> Unit,
    onTranslate: () -> Unit,
    onStudy: (() -> Unit)? = null,
    onAskAi: (() -> Unit)?,
    onShare: () -> Unit,
    onSearch: () -> Unit,
    onHighlight: () -> Unit,
    onRunOcr: () -> Unit,
    onDismissOcr: () -> Unit
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { viewport = it }
    ) {
        val sel = selection
        if (sel != null && sel.words.isNotEmpty()) {
            val pageTop = layout.topOf(sel.pageId) ?: 0f
            val pageLeft = layout.leftOf(sel.pageId) ?: 0f

            // ---- selection bands ----
            Canvas(Modifier.fillMaxSize()) {
                val color = Color(0xFF2563EB)
                sel.lineRects.forEach { r ->
                    val topLeft = contentToScreen(Offset(pageLeft + r[0], pageTop + r[1]), zoom)
                    val bottomRight = contentToScreen(Offset(pageLeft + r[2], pageTop + r[3]), zoom)
                    drawRoundRect(
                        color = color.copy(alpha = 0.26f),
                        topLeft = topLeft,
                        size = Size(
                            (bottomRight.x - topLeft.x).coerceAtLeast(4f),
                            (bottomRight.y - topLeft.y).coerceAtLeast(4f)
                        ),
                        cornerRadius = CornerRadius(3.dp.toPx())
                    )
                }
            }

            // ---- handles ----
            // RTL (Arabic) lines read right-to-left: word 0 is the RIGHT-most
            // word, so the START handle anchors on the right edge of the first
            // word and the END handle on the left edge of the last one.
            // (Anchoring them like LTR put both handles INSIDE the selection
            // and made dragging jump to unrelated words.)
            val firstWord = sel.words[sel.lo]
            val lastWord = sel.words[sel.hi]
            val rtl = sel.isRtl
            SelectionHandle(
                anchorContent = Offset(
                    if (rtl) firstWord.x1 else firstWord.x0,
                    firstWord.lineBottom
                ),
                pageTop = pageTop,
                pageLeft = pageLeft,
                zoom = zoom,
                label = stringResource(R.string.selection_start_handle),
                onDrag = { x, y -> onHandleDrag(true, x, y) },
                onDragEnd = onHandleDragEnd
            )
            SelectionHandle(
                anchorContent = Offset(
                    if (rtl) lastWord.x0 else lastWord.x1,
                    lastWord.lineBottom
                ),
                pageTop = pageTop,
                pageLeft = pageLeft,
                zoom = zoom,
                label = stringResource(R.string.selection_end_handle),
                onDrag = { x, y -> onHandleDrag(false, x, y) },
                onDragEnd = onHandleDragEnd
            )

            // ---- floating action menu ----
            val b = sel.bounds
            val density = LocalDensity.current
            val menuH = with(density) { 52.dp.toPx() }
            val vMargin = with(density) { 84.dp.toPx() }
            val selTopScreen = contentToScreen(Offset(pageLeft + b[0], pageTop + b[1]), zoom)
            val selBottomScreen = contentToScreen(Offset(pageLeft + b[2], pageTop + b[3]), zoom)
            val placeAbove = selTopScreen.y - menuH - 12f > vMargin
            val anchorY = if (placeAbove) selTopScreen.y - menuH - 12f
            else selBottomScreen.y + 12f
            val menuX = selTopScreen.x.coerceIn(16f, (viewport.width - 16f).coerceAtLeast(16f))
            val menuY = anchorY.coerceIn(
                vMargin * 0.7f,
                (viewport.height - vMargin - menuH).coerceAtLeast(vMargin * 0.7f)
            )
            TextActionMenu(
                offset = IntOffset((menuX - 44f * density.density).roundToInt(), menuY.roundToInt()),
                onCopy = onCopy,
                onSelectAll = onSelectAll,
                onTranslate = onTranslate,
                onStudy = onStudy,
                onAskAi = onAskAi,
                onShare = onShare,
                onSearch = onSearch,
                onHighlight = onHighlight
            )
        }

        // ---- OCR prompt for scanned pages ----
        AnimatedVisibility(
            visible = showOcrPrompt,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 8.dp,
                modifier = Modifier.padding(top = 12.dp)
            ) {
                when (ocrState) {
                    is OcrState.Running -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        CircularProgressIndicator(
                            Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            stringResource(R.string.ocr_running),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    }
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            stringResource(R.string.ocr_prompt),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                        TextButton(onClick = onRunOcr) {
                            Text(stringResource(R.string.ocr_run))
                        }
                        TextButton(onClick = onDismissOcr) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.close),
                                Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun contentToScreen(content: Offset, zoom: ZoomState): Offset =
    Offset(content.x * zoom.scale + zoom.offset.x, content.y * zoom.scale + zoom.offset.y)

/**
 * One draggable teardrop handle anchored to a content-space point. The drag is
 * tracked with accumulated screen deltas so recompositions (selection updates)
 * never corrupt the finger position.
 */
@Composable
private fun SelectionHandle(
    anchorContent: Offset,
    pageTop: Float,
    pageLeft: Float = 0f,
    zoom: ZoomState,
    label: String,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val anchor = contentToScreen(Offset(pageLeft + anchorContent.x, pageTop + anchorContent.y), zoom)
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val currentAnchor by rememberUpdatedState(anchor)
    val currentDrag by rememberUpdatedState(onDrag)
    val currentEnd by rememberUpdatedState(onDragEnd)
    val density = LocalDensity.current
    val half = with(density) { 28.dp.toPx() }
    var fingerCenter by remember { mutableStateOf(Offset.Zero) }

    Box(
        Modifier
            .offset {
                IntOffset(
                    (currentAnchor.x - half).roundToInt(),
                    (currentAnchor.y - half).roundToInt()
                )
            }
            .size(56.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { local ->
                        // absolute screen position of the finger at drag start
                        fingerCenter = Offset(
                            currentAnchor.x - half + local.x,
                            currentAnchor.y - half + local.y
                        )
                    },
                    onDragEnd = { currentEnd() },
                    onDragCancel = { currentEnd() }
                ) { change, amount ->
                    change.consume()
                    fingerCenter += amount
                    val content = Offset(
                        (fingerCenter.x - zoom.offset.x) / zoom.scale,
                        (fingerCenter.y - zoom.offset.y) / zoom.scale
                    )
                    // Page-LOCAL coordinates: on side-by-side (paged) layouts the
                    // page's left offset must be subtracted, otherwise the drag
                    // targets words on a neighbouring part of the line and the
                    // selection "jumps to random text".
                    currentDrag(content.x - pageLeft, content.y - pageTop)
                }
            }
    ) {
        Canvas(Modifier.size(56.dp)) {
            val r = 9.dp.toPx()
            val c = Offset(28.dp.toPx(), 28.dp.toPx())
            // stem
            drawLine(
                color = primary,
                start = Offset(c.x, c.y + r * 0.35f),
                end = Offset(c.x, c.y + r * 1.5f),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            // knob
            drawCircle(color = primary, radius = r, center = c)
            drawCircle(color = surface, radius = r * 0.42f, center = c)
        }
    }
}

/** The floating pill of text actions shown while a selection is active. */
@Composable
fun TextActionMenu(
    offset: IntOffset,
    onCopy: () -> Unit,
    onSelectAll: () -> Unit,
    onTranslate: () -> Unit,
    onStudy: (() -> Unit)? = null,
    onAskAi: (() -> Unit)?,
    onShare: () -> Unit,
    onSearch: () -> Unit,
    onHighlight: () -> Unit
) {
    Box(Modifier.offset { offset }) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 10.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                MenuAction(Icons.Rounded.ContentCopy, stringResource(R.string.copy), onCopy)
                MenuAction(Icons.Rounded.SelectAll, stringResource(R.string.select_all), onSelectAll)
                MenuAction(Icons.Rounded.Translate, stringResource(R.string.translate), onTranslate)
                if (onStudy != null) {
                    MenuAction(Icons.Rounded.School, stringResource(R.string.study_from_selection), onStudy)
                }
                if (onAskAi != null) {
                    MenuAction(Icons.Rounded.AutoAwesome, stringResource(R.string.ask_ai), onAskAi)
                }
                MenuAction(Icons.Rounded.Share, stringResource(R.string.share), onShare)
                MenuAction(Icons.Rounded.Search, stringResource(R.string.search_web), onSearch)
                MenuAction(
                    Icons.Rounded.Highlight,
                    stringResource(R.string.highlight_text),
                    onHighlight,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun MenuAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.Transparent)
            .clickable(onClick = onClick)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}
