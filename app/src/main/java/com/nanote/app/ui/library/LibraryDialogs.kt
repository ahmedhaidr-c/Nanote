@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxWidth
import com.nanote.app.util.CoverPalette
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.data.db.FolderEntity
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.domain.PageTemplate

/**
 * Creates a new note: name, paper template (live previews), paper colour,
 * paper size and orientation — a full sheet instead of a cramped dialog.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CreateNoteSheet(
    folders: List<FolderEntity>,
    currentFolderId: String?,
    defaultTemplate: String,
    onDismiss: () -> Unit,
    onCreate: (title: String, template: PageTemplate, folderId: String?, width: Float, height: Float, bgColor: Long) -> Unit
) {
    data class PaperSize(val label: String, val w: Float, val h: Float)
    val sizes = listOf(
        PaperSize("A4", 595f, 842f),
        PaperSize("A5", 420f, 595f),
        PaperSize("B5", 498f, 709f),
        PaperSize("Letter", 612f, 792f)
    )
    var title by remember { mutableStateOf("") }
    var template by remember {
        mutableStateOf(runCatching { PageTemplate.valueOf(defaultTemplate) }.getOrDefault(PageTemplate.LINED))
    }
    var folderId by remember { mutableStateOf<String?>(null) }
    var size by remember { mutableStateOf(sizes[0]) }
    var landscape by remember { mutableStateOf(false) }
    var bgColor by remember { mutableStateOf(-1L) }
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)

    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(stringResource(R.string.new_notebook), style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.notebook_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(stringResource(R.string.template), style = MaterialTheme.typography.titleSmall)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.nanote.app.ui.components.ALL_TEMPLATES.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { tpl ->
                            com.nanote.app.ui.components.TemplatePreview(
                                template = tpl,
                                selected = template == tpl,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { template = tpl }
                            )
                        }
                        repeat(3 - row.size) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            Text(stringResource(R.string.paper_color), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.nanote.app.ink.PagePainter.paperColors.forEach { c ->
                    val selected = bgColor == c || (bgColor < 0L && c == 0xFFFFFFFFL)
                    Box(
                        modifier = Modifier
                            .size(if (selected) 32.dp else 26.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape
                            )
                            .clickable { bgColor = if (c == 0xFFFFFFFFL) -1L else c }
                    )
                }
            }

            Text(stringResource(R.string.paper_size), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sizes.forEach { s ->
                    FilterChip(selected = size.label == s.label, onClick = { size = s }, label = { Text(s.label) })
                }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                FilterChip(
                    selected = landscape,
                    onClick = { landscape = !landscape },
                    label = { Text(stringResource(if (landscape) R.string.landscape else R.string.portrait)) }
                )
            }

            if (folders.isNotEmpty()) {
                Text(stringResource(R.string.folder), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    FilterChip(selected = folderId == null, onClick = { folderId = null }, label = { Text(stringResource(R.string.current_folder)) })
                    folders.forEach { f ->
                        FilterChip(selected = folderId == f.id, onClick = { folderId = f.id }, label = { Text(f.name) })
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cancel))
                }
                androidx.compose.material3.Button(
                    onClick = {
                        val w = if (landscape) size.h else size.w
                        val h = if (landscape) size.w else size.h
                        onCreate(title.trim(), template, folderId ?: currentFolderId, w, h, bgColor)
                    },
                    modifier = Modifier.weight(2f)
                ) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.create_note))
                }
            }
        }
    }
}

/** Picks a new colour for a folder. */
@Composable
fun FolderColorDialog(
    current: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_color)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0, 1, 2, 3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        (row * 4 until row * 4 + 4).forEach { idx ->
                            val c1 = CoverPalette.color1(idx)
                            val c2 = CoverPalette.color2(idx)
                            Box(
                                modifier = Modifier
                                    .size(if (current == idx) 40.dp else 34.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(Color(c1), Color(c2))))
                                    .border(
                                        if (current == idx) 3.dp else 1.dp,
                                        if (current == idx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape
                                    )
                                    .clickable { onPick(idx) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Simple text input dialog used for renaming notebooks/folders and creating folders. */
@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun ConfirmDeleteNotebookDialog(
    notebookTitle: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_notebook_title)) },
        text = { Text(stringResource(R.string.delete_notebook_msg, notebookTitle)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun ConfirmDeleteFolderDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_folder_title)) },
        text = { Text(stringResource(R.string.delete_folder_msg)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Move-to-folder picker shown from the notebook context menu. */
@Composable
fun MoveToFolderDialog(
    folders: List<FolderEntity>,
    current: String?,
    onDismiss: () -> Unit,
    onMove: (String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_to_folder)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                FolderOption(
                    label = stringResource(R.string.no_folder),
                    selected = current == null,
                    onClick = { onMove(null) }
                )
                folders.forEach { f ->
                    FolderOption(
                        label = f.name,
                        selected = current == f.id,
                        onClick = { onMove(f.id) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun FolderOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

/** Notewise-style context menu (bottom sheet) for a notebook. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NotebookContextSheet(
    notebook: NotebookEntity,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onMove: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onSelect: (() -> Unit)? = null
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(
        skipPartiallyExpanded = true
    )
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                notebook.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            androidx.compose.material3.HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp)
            )
            SheetAction(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.open), onOpen)
            if (onSelect != null) {
                SheetAction(Icons.Rounded.CheckCircle, stringResource(R.string.select_multiple), onSelect)
            }
            SheetAction(Icons.Rounded.Edit, stringResource(R.string.rename), onRename)
            SheetAction(Icons.Rounded.FileCopy, stringResource(R.string.duplicate), onDuplicate)
            SheetAction(Icons.Rounded.DriveFileMove, stringResource(R.string.move_to_folder), onMove)
            SheetAction(
                icon = if (notebook.favorite) Icons.Rounded.StarBorder else Icons.Rounded.Star,
                label = stringResource(
                    if (notebook.favorite) R.string.remove_favorite else R.string.add_favorite
                ),
                onClick = onToggleFavorite
            )
            SheetAction(Icons.Rounded.Share, stringResource(R.string.share_pdf), onShare)
            SheetAction(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.move_to_bin),
                onClick = onDelete,
                destructive = true
            )
        }
    }
}

@Composable
private fun SheetAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

/** Picks a target folder for a multi-selection (or "no folder"). */
@Composable
fun MoveSelectionDialog(
    folders: List<FolderEntity>,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_to_folder)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                androidx.compose.material3.TextButton(onClick = { onPick(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.no_folder))
                }
                folders.forEach { f ->
                    androidx.compose.material3.TextButton(onClick = { onPick(f.id) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(f.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
