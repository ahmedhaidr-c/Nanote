package com.nanote.app.ui.editor

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.ui.editor.EditorViewModel.SaveState

/**
 * Compact app bar docked to the very top edge of the screen (behind the status
 * bar). It is only 46 dp tall so the document keeps the maximum reading area,
 * yet carries everything: back, title (tap to rename), page indicator,
 * autosave state, undo / redo, search, page overview and the overflow menu.
 */
@Composable
fun EditorTopBar(
    title: String,
    currentPage: Int,
    pageCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    saveState: SaveState,
    pagesPopupOpen: Boolean,
    toolbarAtTop: Boolean,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSearch: () -> Unit,
    onOpenPages: () -> Unit,
    onTemplate: () -> Unit,
    onExportPdf: () -> Unit,
    onExportPng: () -> Unit,
    onSaveAs: () -> Unit,
    onSettings: () -> Unit,
    onMoveToolbar: () -> Unit,
    modifier: Modifier = Modifier
) {
    var moreOpen by remember { mutableStateOf(false) }
    val barHeight = 46.dp
    val hairline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                // hairline separator between the bar and the document
                drawLine(
                    color = hairline,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1f
                )
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier
                .fillMaxWidth()
                // The bar surface extends behind the status bar; only the
                // controls are pushed below it (edge-to-edge look).
                .windowInsetsPadding(WindowInsets.statusBars)
                .height(barHeight)
                .padding(start = 2.dp, end = 4.dp)
        ) {
            TopBarIcon(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                desc = stringResource(R.string.back),
                onClick = onBack
            )

            // Title + page indicator + autosave state (single compact line)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                    .clickable(onClick = onRename)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = stringResource(
                        R.string.page_indicator,
                        (currentPage + 1).coerceAtLeast(1),
                        pageCount.coerceAtLeast(1)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val tint = MaterialTheme.colorScheme.primary
                if (saveState == SaveState.PENDING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                        color = tint
                    )
                } else {
                    Icon(
                        Icons.Rounded.CloudDone,
                        contentDescription = stringResource(R.string.autosaved),
                        tint = tint.copy(alpha = 0.8f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            TopBarIcon(
                icon = Icons.Rounded.Undo,
                desc = stringResource(R.string.undo),
                onClick = onUndo,
                enabled = canUndo
            )
            TopBarIcon(
                icon = Icons.Rounded.Redo,
                desc = stringResource(R.string.redo),
                onClick = onRedo,
                enabled = canRedo
            )
            TopBarIcon(
                icon = Icons.Rounded.Search,
                desc = stringResource(R.string.search_document),
                onClick = onSearch
            )
            TopBarIcon(
                icon = Icons.Rounded.ViewAgenda,
                desc = stringResource(R.string.page_thumbnails),
                onClick = onOpenPages,
                selected = pagesPopupOpen
            )

            Box {
                TopBarIcon(
                    icon = Icons.Rounded.MoreHoriz,
                    desc = stringResource(R.string.more_tools),
                    onClick = { moreOpen = true }
                )
                DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rename)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { moreOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.template)) },
                        leadingIcon = { Icon(Icons.Rounded.HorizontalRule, null) },
                        onClick = { moreOpen = false; onTemplate() }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    R.string.move_toolbar,
                                    stringResource(if (toolbarAtTop) R.string.bottom else R.string.top)
                                )
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.SwapVert, null) },
                        onClick = { moreOpen = false; onMoveToolbar() }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.export_pdf)) },
                        leadingIcon = { Icon(Icons.Rounded.FileUpload, null) },
                        onClick = { moreOpen = false; onExportPdf() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.export_png)) },
                        leadingIcon = { Icon(Icons.Rounded.Image, null) },
                        onClick = { moreOpen = false; onExportPng() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.save_as)) },
                        leadingIcon = { Icon(Icons.Rounded.AutoDelete, null) },
                        onClick = { moreOpen = false; onSaveAs() }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.settings)) },
                        leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                        onClick = { moreOpen = false; onSettings() }
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBarIcon(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "topbarBg"
    )
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(11.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(20.dp))
    }
}
