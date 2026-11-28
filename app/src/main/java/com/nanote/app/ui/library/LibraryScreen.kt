@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nanote.app.ui.library

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.nanote.app.util.ShareUtils
import java.io.File

private const val TAB_HOME = 0
private const val TAB_DOCS = 1
private const val TAB_FOLDERS = 2
private const val TAB_FAVORITES = 3

@Composable
fun LibraryScreen(
    onOpenNotebook: (String) -> Unit,
    onOpenSettings: () -> Unit,
    vm: LibraryViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var tab by rememberSaveable { mutableStateOf(TAB_HOME) }
    var gridMode by rememberSaveable { mutableStateOf(true) }

    var newNotebookOpen by remember { mutableStateOf(false) }
    var newFolderOpen by remember { mutableStateOf(false) }
    var renameNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var deleteNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var renameFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var deleteFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var ctxSheetNb by remember { mutableStateOf<NotebookEntity?>(null) }
    var moveNb by remember { mutableStateOf<NotebookEntity?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }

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

    fun exportsDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    fun switchTab(newTab: Int) {
        tab = newTab
        when (newTab) {
            TAB_FAVORITES -> vm.setFilter(LibraryFilter.FAVORITES)
            TAB_DOCS, TAB_HOME -> vm.setFilter(LibraryFilter.ALL)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp

        @Composable
        fun content(): Unit = when (tab) {
            TAB_HOME -> HomeContent(
                state = state,
                vm = vm,
                onCreateClick = { newNotebookOpen = true },
                onImportPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                onNewFolder = { newFolderOpen = true },
                onOpen = { onOpenNotebook(it.id) },
                onLongPress = { ctxSheetNb = it },
                onSeeAll = { switchTab(TAB_DOCS); vm.setFolder(null) }
            )
            TAB_DOCS -> DocsContent(
                state = state,
                vm = vm,
                gridMode = gridMode,
                onGridModeChange = { gridMode = it },
                sortMenuOpen = sortMenuOpen,
                onSortMenu = { sortMenuOpen = it },
                onSearch = vm::setQuery,
                onOpen = { onOpenNotebook(it.id) },
                onLongPress = { ctxSheetNb = it },
                onToggleFavorite = { vm.setFavorite(it.id, !it.favorite) },
                onClearFolder = { vm.setFolder(null) },
                onRenameFolder = { renameFolder = it },
                onDeleteFolder = { deleteFolder = it },
                onEmptyCta = { newNotebookOpen = true }
            )
            TAB_FOLDERS -> FoldersContent(
                state = state,
                onOpenFolder = {
                    vm.setFolder(it.id)
                    switchTab(TAB_DOCS)
                },
                onNewFolder = { newFolderOpen = true },
                onRename = { renameFolder = it },
                onDelete = { deleteFolder = it }
            )
            else -> FavoritesContent(
                state = state,
                vm = vm,
                gridMode = gridMode,
                onGridModeChange = { gridMode = it },
                onOpen = { onOpenNotebook(it.id) },
                onLongPress = { ctxSheetNb = it },
                onToggleFavorite = { vm.setFavorite(it.id, !it.favorite) },
                onEmptyCta = { switchTab(TAB_DOCS) }
            )
        }

        @Composable
        fun navBar() {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp
            ) {
                NavItem(Icons.Rounded.Home, stringResource(R.string.nav_home), tab == TAB_HOME) { switchTab(TAB_HOME) }
                NavItem(Icons.Rounded.MenuBook, stringResource(R.string.nav_docs), tab == TAB_DOCS) { switchTab(TAB_DOCS) }
                NavItem(Icons.Rounded.Folder, stringResource(R.string.nav_folders), tab == TAB_FOLDERS) { switchTab(TAB_FOLDERS) }
                NavItem(Icons.Rounded.Star, stringResource(R.string.nav_favorites), tab == TAB_FAVORITES) { switchTab(TAB_FAVORITES) }
                NavItem(Icons.Rounded.Settings, stringResource(R.string.settings), false, onOpenSettings)
            }
        }

        @Composable
        fun navRail() {
            NavigationRail(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                RailItem(Icons.Rounded.Home, stringResource(R.string.nav_home), tab == TAB_HOME) { switchTab(TAB_HOME) }
                RailItem(Icons.Rounded.MenuBook, stringResource(R.string.nav_docs), tab == TAB_DOCS) { switchTab(TAB_DOCS) }
                RailItem(Icons.Rounded.Folder, stringResource(R.string.nav_folders), tab == TAB_FOLDERS) { switchTab(TAB_FOLDERS) }
                RailItem(Icons.Rounded.Star, stringResource(R.string.nav_favorites), tab == TAB_FAVORITES) { switchTab(TAB_FAVORITES) }
                RailItem(Icons.Rounded.Settings, stringResource(R.string.settings), false, onOpenSettings)
            }
        }

        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                navRail()
                Box(modifier = Modifier.weight(1f)) {
                    AppHeader(
                        onSearchClick = { switchTab(TAB_DOCS) },
                        content = { content() }
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f)) {
                    AppHeader(
                        onSearchClick = { switchTab(TAB_DOCS) },
                        content = { content() }
                    )
                }
                navBar()
            }
        }

        if (state.importing || state.exporting) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 6.dp,
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(22.dp))
                    Text(
                        stringResource(
                            if (state.importing) R.string.importing else R.string.preparing
                        )
                    )
                }
            }
        }
    }

    // ---- create menu / dialogs happen inside tab content ----

    // ---- notebook context sheet ----
    ctxSheetNb?.let { nb ->
        NotebookContextSheet(
            notebook = nb,
            onDismiss = { ctxSheetNb = null },
            onOpen = { ctxSheetNb = null; onOpenNotebook(nb.id) },
            onRename = { ctxSheetNb = null; renameNotebook = nb },
            onDuplicate = { ctxSheetNb = null; vm.duplicate(nb.id) },
            onMove = { ctxSheetNb = null; moveNb = nb },
            onToggleFavorite = { ctxSheetNb = null; vm.setFavorite(nb.id, !nb.favorite) },
            onShare = {
                ctxSheetNb = null
                vm.exportPdf(nb, exportsDir()) { file ->
                    if (file != null) {
                        ShareUtils.shareFile(context, file, "application/pdf")
                    } else {
                        Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDelete = { ctxSheetNb = null; deleteNotebook = nb }
        )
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

    moveNb?.let { nb ->
        MoveToFolderDialog(
            folders = state.folders,
            current = nb.folderId,
            onDismiss = { moveNb = null },
            onMove = { folderId ->
                moveNb = null
                vm.moveToFolder(nb.id, folderId)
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
                if (state.folderId == f.id) vm.setFolder(null)
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------

@Composable
private fun AppHeader(
    onSearchClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            ) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .size(40.dp)
                    .combinedClickable(onClick = onSearchClick, onLongClick = onSearchClick)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.search_notes),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        content()
    }
}

// ---------------------------------------------------------------------------
// Tab contents
// ---------------------------------------------------------------------------

@Composable
private fun HomeContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    onCreateClick: () -> Unit,
    onImportPdf: () -> Unit,
    onNewFolder: () -> Unit,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onSeeAll: () -> Unit
) {
    var createMenuOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        // Welcome
        Text(
            stringResource(R.string.my_workspace),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            stringResource(R.string.workspace_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))

        if (state.notebooks.isEmpty()) {
            Spacer(Modifier.height(24.dp))
            EmptyState(
                icon = Icons.Rounded.MenuBook,
                title = stringResource(R.string.no_notes_yet),
                subtitle = stringResource(R.string.no_notes_desc),
                actionLabel = stringResource(R.string.create_new_note),
                onAction = onCreateClick
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCreateClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.create_new_note))
                }
                Box {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .size(42.dp)
                            .combinedClickable(
                                onClick = { createMenuOpen = true },
                                onLongClick = { createMenuOpen = true }
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(42.dp)) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = createMenuOpen,
                        onDismissRequest = { createMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.import_pdf)) },
                            leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) },
                            onClick = { createMenuOpen = false; onImportPdf() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.new_folder)) },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = { createMenuOpen = false; onNewFolder() }
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))

            // Recent
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.recent),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onSeeAll) {
                    Text(stringResource(R.string.see_all))
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                state.notebooks.take(8).forEach { nb ->
                    item(nb.id) {
                        val thumb by produceState<Bitmap?>(
                            initialValue = vm.thumbs.cached(nb.id),
                            key1 = nb.id,
                            key2 = nb.updatedAt
                        ) { value = vm.thumbs.thumbnail(nb) }
                        NotebookGridCard(
                            notebook = nb,
                            thumb = thumb,
                            onClick = { onOpen(nb) },
                            onLongClick = { onLongPress(nb) },
                            onToggleFavorite = { vm.setFavorite(nb.id, !nb.favorite) },
                            modifier = Modifier.width(150.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DocsContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    gridMode: Boolean,
    onGridModeChange: (Boolean) -> Unit,
    sortMenuOpen: Boolean,
    onSortMenu: (Boolean) -> Unit,
    onSearch: (String) -> Unit,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit,
    onClearFolder: () -> Unit,
    onRenameFolder: (FolderEntity) -> Unit,
    onDeleteFolder: (FolderEntity) -> Unit,
    onEmptyCta: () -> Unit
) {
    val folder = state.folders.firstOrNull { it.id == state.folderId }
    val searching = state.query.isNotBlank()

    Column(modifier = Modifier.fillMaxSize()) {
        // Search bar
        OutlinedTextField(
            value = state.query,
            onValueChange = onSearch,
            placeholder = { Text(stringResource(R.string.search_notes)) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searching) {
                    IconButton(onClick = { onSearch("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        )

        // Controls row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
        ) {
            if (folder != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            folder.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = onClearFolder,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { onSortMenu(true) }) {
                    Icon(Icons.Rounded.Sort, contentDescription = stringResource(R.string.sort))
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { onSortMenu(false) }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sort_recent)) },
                        onClick = { vm.setSort(LibrarySort.RECENT); onSortMenu(false) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sort_created)) },
                        onClick = { vm.setSort(LibrarySort.CREATED); onSortMenu(false) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sort_title)) },
                        onClick = { vm.setSort(LibrarySort.TITLE); onSortMenu(false) }
                    )
                }
            }
            IconButton(onClick = { onGridModeChange(true) }) {
                Icon(
                    Icons.Rounded.GridView,
                    contentDescription = stringResource(R.string.grid_view),
                    tint = if (gridMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onGridModeChange(false) }) {
                Icon(
                    Icons.Rounded.ViewList,
                    contentDescription = stringResource(R.string.list_view),
                    tint = if (!gridMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when {
            state.notebooks.isEmpty() && searching -> EmptyState(
                icon = Icons.Rounded.Search,
                title = stringResource(R.string.no_results),
                subtitle = stringResource(R.string.no_results_desc)
            )
            state.notebooks.isEmpty() && folder != null -> EmptyState(
                icon = Icons.Rounded.Folder,
                title = folder.name,
                subtitle = stringResource(R.string.no_folders_desc)
            )
            state.notebooks.isEmpty() -> EmptyState(
                icon = Icons.Rounded.MenuBook,
                title = stringResource(R.string.no_notes_yet),
                subtitle = stringResource(R.string.no_notes_desc),
                actionLabel = stringResource(R.string.create_new_note),
                onAction = onEmptyCta
            )
            else -> NotesArea(state, vm, gridMode, onOpen, onLongPress, onToggleFavorite)
        }
    }
}

@Composable
private fun NotesArea(
    state: LibraryUiState,
    vm: LibraryViewModel,
    gridMode: Boolean,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit
) {
    if (gridMode) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(state.notebooks, key = { it.id }) { nb ->
                val thumb by produceState<Bitmap?>(
                    initialValue = vm.thumbs.cached(nb.id),
                    key1 = nb.id,
                    key2 = nb.updatedAt
                ) { value = vm.thumbs.thumbnail(nb) }
                NotebookGridCard(
                    notebook = nb,
                    thumb = thumb,
                    onClick = { onOpen(nb) },
                    onLongClick = { onLongPress(nb) },
                    onToggleFavorite = { onToggleFavorite(nb) }
                )
            }
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            state.notebooks.forEach { nb ->
                item(nb.id) {
                    val thumb by produceState<Bitmap?>(
                        initialValue = vm.thumbs.cached(nb.id),
                        key1 = nb.id,
                        key2 = nb.updatedAt
                    ) { value = vm.thumbs.thumbnail(nb) }
                    NotebookListRow(
                        notebook = nb,
                        thumb = thumb,
                        onClick = { onOpen(nb) },
                        onLongClick = { onLongPress(nb) },
                        onToggleFavorite = { onToggleFavorite(nb) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritesContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    gridMode: Boolean,
    onGridModeChange: (Boolean) -> Unit,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit,
    onEmptyCta: () -> Unit
) {
    val favorites = state.notebooks.filter { it.favorite }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Text(
                stringResource(R.string.nav_favorites),
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { onGridModeChange(true) }) {
                Icon(
                    Icons.Rounded.GridView,
                    contentDescription = stringResource(R.string.grid_view),
                    tint = if (gridMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onGridModeChange(false) }) {
                Icon(
                    Icons.Rounded.ViewList,
                    contentDescription = stringResource(R.string.list_view),
                    tint = if (!gridMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (favorites.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Star,
                title = stringResource(R.string.no_favorites),
                subtitle = stringResource(R.string.no_favorites_desc),
                actionLabel = stringResource(R.string.see_all),
                onAction = onEmptyCta
            )
        } else {
            val favState = state.copy(notebooks = favorites)
            NotesArea(favState, vm, gridMode, onOpen, onLongPress, onToggleFavorite)
        }
    }
}

@Composable
private fun FoldersContent(
    state: LibraryUiState,
    onOpenFolder: (FolderEntity) -> Unit,
    onNewFolder: () -> Unit,
    onRename: (FolderEntity) -> Unit,
    onDelete: (FolderEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Text(
                stringResource(R.string.nav_folders),
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onNewFolder) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.new_folder))
            }
        }
        if (state.folders.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Folder,
                title = stringResource(R.string.no_folders),
                subtitle = stringResource(R.string.no_folders_desc),
                actionLabel = stringResource(R.string.new_folder),
                onAction = onNewFolder
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                state.folders.forEach { folder ->
                    item(folder.id) {
                        FolderRow(
                            folder = folder,
                            count = state.folderCounts[folder.id] ?: 0,
                            onClick = { onOpenFolder(folder) },
                            onRename = { onRename(folder) },
                            onDelete = { onDelete(folder) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    folder: FolderEntity,
    count: Int,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    stringResource(R.string.files_count, count),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.open_folder)) },
                        onClick = { menuOpen = false; onClick() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rename)) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete)) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Navigation items
// ---------------------------------------------------------------------------

@Composable
private fun RowScope.NavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label, maxLines = 1) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer
        )
    )
}

@Composable
private fun RailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label, maxLines = 1) },
        colors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer
        )
    )
}
