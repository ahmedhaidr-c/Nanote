package com.nanote.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.PageContentDto

/**
 * Dockable page sidebar for tablets: live thumbnails of every page with
 * jump, reorder (up / down), duplicate, delete and add — shown beside the
 * canvas so the document stays visible while navigating.
 */
@Composable
fun PagesSidebar(
    pages: List<PageEntity>,
    contents: Map<String, PageContentDto>,
    versions: Map<String, Long>,
    pdfBitmaps: Map<String, Bitmap>,
    currentPage: Int,
    isPdfKind: Boolean,
    onJumpToPage: (Int) -> Unit,
    onAddPage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    renderPdfPage: (suspend (Int, Int) -> Bitmap?)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier.width(196.dp).fillMaxHeight()
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 2.dp)
            ) {
                Text(
                    stringResource(R.string.pages_n, pages.size),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onAddPage(pages.lastIndex) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_page), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close), modifier = Modifier.size(18.dp))
                }
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { index, page ->
                    val isCurrent = index == currentPage
                    Column {
                        PageThumb(
                            page = page,
                            content = contents[page.id] ?: PageContentDto.EMPTY,
                            version = versions[page.id] ?: 0L,
                            pdfBitmap = pdfBitmaps[page.id],
                            highlight = isCurrent,
                            elevated = false,
                            renderPdfPage = renderPdfPage,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToPage(index) }
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 4.dp)
                            )
                            MiniAction(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.move_up), index > 0) { onMovePage(index, index - 1) }
                            MiniAction(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.move_down), index < pages.lastIndex) { onMovePage(index, index + 1) }
                            MiniAction(Icons.Rounded.ContentCopy, stringResource(R.string.duplicate_page), true) { onDuplicatePage(index) }
                            MiniAction(Icons.Rounded.Delete, stringResource(R.string.delete_page), pages.size > 1) { onDeletePage(index) }
                        }
                    }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
private fun MiniAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp)) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
            modifier = Modifier.size(16.dp)
        )
    }
}
