@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.library

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.data.db.FolderEntity
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.ui.components.EmptyState

@Composable
fun LibraryScreen(
    onOpenNotebook: (String) -> Unit,
    onOpenSettings: () -> Unit,
    vm: LibraryViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var searchOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var fabMenuOpen by remember { mutableStateOf(false) }
    var newNotebookOpen by remember { mutableStateOf(false) }
    var newFolderOpen by remember { mutableStateOf(false) }
    var renameNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var deleteNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var renameFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var deleteFolder by remember { mutableStateOf<FolderEntity?>(null) }

    val failedMsg = stringResource(R.string.failed)

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            vm.importPdf(
                it,
                onImported = { id -> onOpenNotebook(id) },
                onError = { Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show() }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searchOpen) {
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = vm::setQuery,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.search_notes)) },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = {
                                    if (state.query.isNotBlank()) vm.setQuery("") else searchOpen = false
                                }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null)
                                }
                            }
                        )
                    } else {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search_notes))
                    }
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(Icons.Rounded.Sort, contentDescription = stringResource(R.string.sort))
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.sort_recent)) },
                                onClick = { vm.setSort(LibrarySort.RECENT); sortMenuOpen = false }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.sort_created)) },
                                onClick = { vm.setSort(LibrarySort.CREATED); sortMenuOpen = false }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.sort_title)) },
                                onClick = { vm.setSort(LibrarySort.TITLE); sortMenuOpen = false }
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(
                    onClick = { fabMenuOpen = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.new_notebook)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
                DropdownMenu(expanded = fabMenuOpen, onDismissRequest = { fabMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.new_notebook)) },
                        leadingIcon = { Icon(Icons.Rounded.MenuBook, null) },
                        onClick = { fabMenuOpen = false; newNotebookOpen = true }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.import_pdf)) },
                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) },
                        onClick = { fabMenuOpen = false; pdfPicker.launch(arrayOf("application/pdf")) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.new_folder)) },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                        onClick = { fabMenuOpen = false; newFolderOpen = true }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = state.filter == LibraryFilter.ALL && state.folderId == null,
                        onClick = { vm.setFilter(LibraryFilter.ALL); vm.setFolder(null) },
                        label = { Text(stringResource(R.string.all)) }
                    )
                    FilterChip(
                        selected = state.filter == LibraryFilter.FAVORITES,
                        onClick = {
                            vm.setFilter(
                                if (state.filter == LibraryFilter.FAVORITES) LibraryFilter.ALL
                                else LibraryFilter.FAVORITES
                            )
                        },
                        label = { Text(stringResource(R.string.favorites)) },
                        leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(16.dp)) }
                    )
                    state.folders.forEach { folder ->
                        FilterChip(
                            selected = state.folderId == folder.id,
                            onClick = {
                                vm.setFolder(if (state.folderId == folder.id) null else folder.id)
                            },
                            label = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Rounded.Folder, null, Modifier.size(16.dp)) }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
                when {
                    state.loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.notebooks.isEmpty() -> {
                        EmptyState(
                            icon = Icons.Rounded.MenuBook,
                            title = stringResource(R.string.empty_title),
                            subtitle = stringResource(R.string.empty_subtitle)
                        )
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 150.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.notebooks, key = { it.id }) { nb ->
                                NotebookCard(
                                    notebook = nb,
                                    onClick = { onOpenNotebook(nb.id) },
                                    onToggleFavorite = { vm.setFavorite(nb.id, !nb.favorite) },
                                    onRename = { renameNotebook = nb },
                                    onDelete = { deleteNotebook = nb },
                                    onDuplicate = { vm.duplicate(nb.id) },
                                    onMoveToFolder = { vm.moveToFolder(nb.id, null) }
                                )
                            }
                        }
                    }
                }

                if (state.importing) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        shape = MaterialTheme.shapes.large,
                        shadowElevation = 4.dp,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Row(
                            modifier = Modifier.padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp))
                            Text(stringResource(R.string.importing))
                        }
                    }
                }
            }
        }
    }

    // ---- dialogs ----

    if (newNotebookOpen) {
        NewNotebookDialog(
            folders = state.folders,
            onDismiss = { newNotebookOpen = false },
            onCreate = { title, template, folderId ->
                newNotebookOpen = false
                vm.createNotebook(title, template, folderId) { id -> onOpenNotebook(id) }
            }
        )
    }

    if (newFolderOpen) {
        TextInputDialog(
            title = stringResource(R.string.new_folder),
            label = stringResource(R.string.folder_name),
            onDismiss = { newFolderOpen = false },
            onConfirm = {
                newFolderOpen = false
                if (it.isNotBlank()) vm.createFolder(it)
            }
        )
    }

    renameNotebook?.let { nb ->
        TextInputDialog(
            title = stringResource(R.string.rename),
            label = stringResource(R.string.notebook_name),
            initial = nb.title,
            onDismiss = { renameNotebook = null },
            onConfirm = {
                renameNotebook = null
                if (it.isNotBlank()) vm.renameNotebook(nb.id, it)
            }
        )
    }

    deleteNotebook?.let { nb ->
        ConfirmDeleteNotebookDialog(
            notebookTitle = nb.title,
            onDismiss = { deleteNotebook = null },
            onConfirm = {
                deleteNotebook = null
                vm.deleteNotebook(nb.id)
            }
        )
    }

    renameFolder?.let { f ->
        TextInputDialog(
            title = stringResource(R.string.rename),
            label = stringResource(R.string.folder_name),
            initial = f.name,
            onDismiss = { renameFolder = null },
            onConfirm = {
                renameFolder = null
                if (it.isNotBlank()) vm.renameFolder(f.id, it)
            }
        )
    }

    deleteFolder?.let { f ->
        ConfirmDeleteFolderDialog(
            onDismiss = { deleteFolder = null },
            onConfirm = {
                deleteFolder = null
                vm.deleteFolder(f.id)
            }
        )
    }
}
