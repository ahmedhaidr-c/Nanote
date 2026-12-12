@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nanote.app.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nanote.app.R
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.PageContentDto
import com.nanote.app.ink.PagePainter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Pop-up overview of the document: a grid of live page thumbnails.
 *  - tap a thumbnail → jump to that page;
 *  - long-press → multi-select mode: select a page or a whole group of pages,
 *    then duplicate or delete them in one go (undo-able);
 *  - add a blank page after the current / last selected page;
 *  - reorder mode: long-press drag thumbnails to move pages.
 */
@Composable
fun PagesPopupDialog(
    pages: List<PageEntity>,
    contents: Map<String, PageContentDto>,
    versions: Map<String, Long>,
    pdfBitmaps: Map<String, Bitmap>,
    currentPage: Int,
    isPdfKind: Boolean,
    onDismiss: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onAddPage: (Int) -> Unit,
    onDuplicatePages: (List<Int>) -> Unit,
    onDeletePages: (List<Int>) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    renderPdfPage: (suspend (Int, Int) -> Bitmap?)? = null
) {
    val gridState = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var reorderMode by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selectionMode = selected.isNotEmpty()

    // Scroll to the current page when the popup opens.
    LaunchedEffect(Unit) {
        if (pages.isNotEmpty()) {
            val target = (currentPage - 2).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
            runCatching { gridState.scrollToItem(target) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 2.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // ---- Header / selection action bar ----
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (selectionMode) {
                        IconButton(onClick = { selected = emptySet() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel))
                        }
                        Text(
                            stringResource(R.string.pages_selected_n, selected.size),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { selected = pages.indices.toSet() }) {
                            Text(stringResource(R.string.select_all))
                        }
                        IconButton(
                            onClick = {
                                onDuplicatePages(selected.sorted())
                                selected = emptySet()
                            },
                            enabled = selected.isNotEmpty(),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.duplicate_page))
                        }
                        IconButton(
                            onClick = { confirmDelete = true },
                            enabled = selected.isNotEmpty() && pages.size - selected.size >= 1,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.delete_selected_pages),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        Text(
                            stringResource(R.string.page_thumbnails),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${(currentPage + 1).coerceAtLeast(1)} / ${pages.size.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = {
                                // after the current page (or append when on the last page)
                                onAddPage(currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_page))
                        }
                        IconButton(
                            onClick = { reorderMode = !reorderMode },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SwapVert,
                                contentDescription = stringResource(R.string.reorder_pages),
                                tint = if (reorderMode) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
                        }
                    }
                }

                if (reorderMode && !selectionMode) {
                    Text(
                        stringResource(R.string.drag_reorder_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectionMode) {
                    Text(
                        stringResource(R.string.pages_select_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))

                // ---- Thumbnails grid ----
                // Bounds are keyed by page id (not grid index): indices shift on
                // delete/duplicate while the popup is open and stale index-keyed
                // rects would resolve the drop to the wrong page.
                val bounds = remember { HashMap<String, Rect>() }
                var dragging by remember { mutableStateOf(-1) }
                var dragTarget by remember { mutableStateOf(-1) }
                var dragCenter by remember { mutableStateOf(Offset.Zero) }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    itemsIndexed(pages, key = { _, p -> p.id }) { index, page ->
                        val isSelected = index in selected
                        val isCurrent = index == currentPage
                        Box(
                            modifier = Modifier
                                .onGloballyPositioned { bounds[page.id] = it.boundsInRoot() }
                        ) {
                            PageThumb(
                                page = page,
                                content = contents[page.id] ?: PageContentDto.EMPTY,
                                version = versions[page.id] ?: 0L,
                                pdfBitmap = pdfBitmaps[page.id],
                                highlight = if (selectionMode) isSelected else isCurrent,
                                elevated = dragging == index,
                                renderPdfPage = renderPdfPage,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerInput(index, reorderMode, selectionMode) {
                                        if (!reorderMode) return@pointerInput
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                dragging = index
                                                dragTarget = index
                                                bounds[page.id]?.let { dragCenter = it.center }
                                            },
                                            onDragEnd = {
                                                if (dragging >= 0 && dragTarget >= 0 && dragging != dragTarget) {
                                                    onMovePage(dragging, dragTarget)
                                                }
                                                dragging = -1
                                                dragTarget = -1
                                            },
                                            onDragCancel = { dragging = -1; dragTarget = -1 }
                                        ) { change, amount ->
                                            change.consume()
                                            dragCenter += amount
                                            dragTarget = bounds.entries.firstOrNull { it.value.contains(dragCenter) }?.key
                                                ?.let { id -> pages.indexOfFirst { it.id == id } }
                                                ?.takeIf { it >= 0 }
                                                ?: dragTarget
                                        }
                                    }
                                    .combinedClickable(
                                        onClick = {
                                            when {
                                                reorderMode -> Unit
                                                selectionMode -> selected = if (isSelected) selected - index else selected + index
                                                else -> {
                                                    onJumpToPage(index)
                                                    onDismiss()
                                                }
                                            }
                                        },
                                        // v2.3.8: long-press a page to jump straight into
                                        // multi-select from the grid (with haptic tick).
                                        onLongClick = {
                                            if (reorderMode) return@combinedClickable
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selected = selected + index
                                        }
                                    )
                            )
                            // page number badge / selection check
                            Surface(
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    isCurrent && !selectionMode -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)
                                },
                                contentColor = when {
                                    isSelected || (isCurrent && !selectionMode) -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .size(20.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isSelected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    } else {
                                        Text(text = "${index + 1}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            if (dragTarget == index && dragging >= 0 && dragging != index) {
                                Box(
                                    Modifier
                                        .matchParentSize()
                                        .padding(2.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_selected_pages)) },
            text = { Text(stringResource(R.string.delete_selected_pages_msg, selected.size)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeletePages(selected.sorted())
                        selected = emptySet()
                    }
                ) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

/**
 * Renders a live page thumbnail: real template, ink, shapes, texts and PDF
 * bitmap, re-rendered whenever the page content version changes. PDF pages
 * without a full bitmap are rendered on demand at thumbnail resolution.
 */
@Composable
internal fun PageThumb(
    page: PageEntity,
    content: PageContentDto,
    version: Long,
    pdfBitmap: Bitmap?,
    highlight: Boolean,
    elevated: Boolean,
    renderPdfPage: (suspend (Int, Int) -> Bitmap?)?,
    modifier: Modifier = Modifier
) {
    var thumb by remember(page.id, version) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(page.id, version) {
        thumb = withContext(Dispatchers.Default) {
            runCatching {
                var src = pdfBitmap
                if (src == null && page.pdfPageIndex >= 0 && renderPdfPage != null) {
                    src = renderPdfPage(page.pdfPageIndex, 320)
                }
                val picture = PagePainter.recordPagePicture(page, content, src) { null }
                val w = 200
                val h = (w * page.height / page.width.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawPicture(picture, RectF(0f, 0f, w.toFloat(), h.toFloat()))
                bmp.asImageBitmap()
            }.getOrNull()
        }
    }

    val aspect = if (page.width > 0) page.height / page.width else 1.4f
    Surface(
        shape = RoundedCornerShape(9.dp),
        shadowElevation = if (elevated) 8.dp else 1.dp,
        border = BorderStroke(
            if (highlight) 2.dp else 1.dp,
            if (highlight) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .aspectRatio(1f / aspect)  // width : height
                .background(Color.White)
                .drawBehind {
                    thumb?.let {
                        drawImage(
                            it,
                            dstSize = IntSize(
                                size.width.roundToInt(),
                                size.height.roundToInt()
                            )
                        )
                    }
                }
        )
    }
}
