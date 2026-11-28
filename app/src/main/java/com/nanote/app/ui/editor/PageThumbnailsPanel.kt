@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nanote.app.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.RectF
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.nanote.app.R
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.PageContentDto
import com.nanote.app.ink.PagePainter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Collapsible page-thumbnail sidebar: jump to a page, add / duplicate /
 * delete pages and reorder them with long-press drag & drop.
 */
@Composable
fun PageThumbnailsPanel(
    pages: List<PageEntity>,
    contents: Map<String, PageContentDto>,
    versions: Map<String, Long>,
    pdfBitmaps: Map<String, Bitmap>,
    currentPage: Int,
    isPdfKind: Boolean,
    onJumpToPage: (Int) -> Unit,
    onAddPage: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    renderPdfPage: (suspend (Int, Int) -> Bitmap?)? = null,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragTargetIndex by remember { mutableIntStateOf(-1) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    // Keep the current page visible (without fighting user scrolling).
    LaunchedEffect(currentPage, pages.size) {
        if (pages.isEmpty()) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.none { it.index == currentPage }) {
            listState.scrollToItem((currentPage - 1).coerceIn(0, pages.lastIndex))
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 8.dp)
    ) {
        // Header: page indicator + add
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = "${(currentPage + 1).coerceAtLeast(1)}/${pages.size.coerceAtLeast(1)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            IconButton(onClick = { onAddPage(currentPage) }, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.add_page),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 6.dp),
                modifier = Modifier.fillMaxHeight()
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { index, page ->
                    val content = contents[page.id] ?: PageContentDto.EMPTY
                    val version = versions[page.id] ?: 0L
                    val bmp = pdfBitmaps[page.id]
                    var itemSize by remember(page.id) { mutableStateOf(IntSize.Zero) }
                    val isDraggingFrom = dragStartIndex == index
                    val isDropTarget = dragTargetIndex == index && dragStartIndex >= 0 && dragStartIndex != index

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .onSizeChanged { itemSize = it }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        if (isDropTarget && dragStartIndex > index) {
                            DropIndicator()
                        }
                        Box {
                            PageThumb(
                                page = page,
                                content = content,
                                version = version,
                                pdfBitmap = bmp,
                                widthPx = 132,
                                highlight = index == currentPage,
                                elevated = isDraggingFrom,
                                renderPdfPage = renderPdfPage,
                                modifier = Modifier
                                    .alpha(if (isDraggingFrom) 0.85f else 1f)
                                    .pointerInput(index) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                dragStartIndex = index
                                                dragTargetIndex = index
                                                dragAccumY = 0f
                                            },
                                            onDragEnd = {
                                                if (dragStartIndex >= 0 &&
                                                    dragTargetIndex >= 0 &&
                                                    dragStartIndex != dragTargetIndex
                                                ) {
                                                    onMovePage(dragStartIndex, dragTargetIndex)
                                                }
                                                dragStartIndex = -1
                                                dragTargetIndex = -1
                                            },
                                            onDragCancel = {
                                                dragStartIndex = -1
                                                dragTargetIndex = -1
                                            }
                                        ) { change, amount ->
                                            change.consume()
                                            // Virtual target: shift by whole item heights.
                                            dragAccumY += amount.y
                                            val step = itemSize.height.coerceAtLeast(1)
                                            val shift = (dragAccumY / step).roundToInt()
                                            dragTargetIndex = (dragStartIndex + shift)
                                                .coerceIn(0, pages.lastIndex.coerceAtLeast(0))
                                        }
                                    }
                                    .clickable { onJumpToPage(index) }
                            )
                            // page number badge
                            Surface(
                                color = if (index == currentPage) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (index == currentPage) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(18.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                        if (isDropTarget && dragStartIndex < index) {
                            DropIndicator()
                        }
                    }
                }
            }
        }

        // Footer actions on the current page: duplicate / delete
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            IconButton(
                onClick = { onDuplicatePage(currentPage) },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.duplicate_page),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(
                onClick = { if (pages.size > 1) onDeletePage(currentPage) },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.delete_page),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        if (isPdfKind) {
            Text(
                text = stringResource(R.string.drag_reorder_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }
    }
}

/** Shared vertical drag accumulator is kept in the panel scope above. */

@Composable
private fun DropIndicator() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.primary)
    )
}

/**
 * Renders a live page thumbnail: real template, ink, texts and PDF bitmap,
 * re-rendered whenever the page content version changes. PDF pages without
 * a full bitmap are rendered on demand at thumbnail resolution.
 */
@Composable
private fun PageThumb(
    page: PageEntity,
    content: PageContentDto,
    version: Long,
    pdfBitmap: Bitmap?,
    widthPx: Int,
    highlight: Boolean,
    elevated: Boolean,
    renderPdfPage: (suspend (Int, Int) -> Bitmap?)? = null,
    modifier: Modifier = Modifier
) {
    var thumb by remember(page.id, version, widthPx) {
        mutableStateOf<ImageBitmap?>(null)
    }
    LaunchedEffect(page.id, version, widthPx) {
        thumb = withContext(Dispatchers.Default) {
            runCatching {
                var src = pdfBitmap
                if (src == null && page.pdfPageIndex >= 0 && renderPdfPage != null) {
                    src = renderPdfPage(page.pdfPageIndex, 320)
                }
                val picture = PagePainter.recordPagePicture(page, content, src) { null }
                val w = widthPx
                val h = (w * page.height / page.width.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawPicture(picture, RectF(0f, 0f, w.toFloat(), h.toFloat()))
                bmp.asImageBitmap()
            }.getOrNull()
        }
    }

    val density = LocalDensity.current
    val wdp = with(density) { widthPx.toDp() }
    val aspect = if (page.width > 0) page.height / page.width else 1.4f
    val hdp = (wdp * aspect).coerceAtMost(220.dp)

    Surface(
        shape = RoundedCornerShape(8.dp),
        shadowElevation = if (elevated) 8.dp else 1.dp,
        border = BorderStroke(
            if (highlight) 2.dp else 1.dp,
            if (highlight) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier.size(wdp, hdp)
    ) {
        Box(
            Modifier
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
