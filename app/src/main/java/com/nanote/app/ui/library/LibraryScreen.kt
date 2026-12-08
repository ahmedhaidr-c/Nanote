@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nanote.app.ui.library

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import com.nanote.app.ui.library.LibraryKind
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.data.db.FolderEntity
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.ui.components.EmptyState
import com.nanote.app.ui.theme.Brand500
import com.nanote.app.ui.theme.Brand700
import com.nanote.app.util.CoverPalette
import com.nanote.app.util.ShareUtils
import java.io.File
import java.text.DateFormat
import java.util.Date

private val TabHome = LibraryTab.HOME
private val TabFavorites = LibraryTab.FAVORITES
private val TabRecent = LibraryTab.RECENT
private val TabFolders = LibraryTab.FOLDERS
private val TabPdfs = LibraryTab.PDFS
private val TabBin = LibraryTab.BIN

@Composable
fun LibraryScreen(
    onOpenNotebook: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStudy: () -> Unit,
    vm: LibraryViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settingsVm: com.nanote.app.SettingsViewModel = hiltViewModel()
    val appSettings by settingsVm.settings.collectAsStateWithLifecycle()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val isDark = when (appSettings.themeMode) {
        com.nanote.app.data.ThemeMode.LIGHT -> false
        com.nanote.app.data.ThemeMode.DARK -> true
        else -> systemDark
    }
    val onToggleTheme: () -> Unit = {
        settingsVm.setThemeMode(if (isDark) com.nanote.app.data.ThemeMode.LIGHT else com.nanote.app.data.ThemeMode.DARK)
    }

    var tab by rememberSaveable { mutableStateOf(LibraryTab.HOME) }
        // FOLDERS / PDFS tabs were removed from the bar: never restore into them.
        if (tab == TabFolders || tab == TabPdfs) tab = LibraryTab.HOME
    // Multi-selection of notebooks (ids); empty = normal mode.
    var selectedIds by rememberSaveable { mutableStateOf(setOf<String>()) }
    var moveSelectionOpen by remember { mutableStateOf(false) }
    var exportingCount by remember { mutableStateOf(0) }
    val exportedFiles = remember { ArrayList<File>() }

    var folderColorTarget by remember { mutableStateOf<FolderEntity?>(null) }

    var newNotebookOpen by remember { mutableStateOf(false) }
    var newFolderOpen by remember { mutableStateOf(false) }
    var renameNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var deleteNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var renameFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var deleteFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var ctxSheetNb by remember { mutableStateOf<NotebookEntity?>(null) }
    var moveNb by remember { mutableStateOf<NotebookEntity?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var emptyBinConfirm by remember { mutableStateOf(false) }

    val failedMsg = stringResource(R.string.failed)
    val movedToBinMsg = stringResource(R.string.moved_to_bin)

    val currentFolder = state.folders.firstOrNull { it.id == state.folderId }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            vm.importPdf(
                it,
                targetFolderId = state.folderId,
                onImported = { id -> onOpenNotebook(id) },
                onError = { Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show() }
            )
        }
    }

    fun exportsDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    /** Exports one notebook as PDF and opens the share sheet. */
    fun exportNotebook(nb: NotebookEntity) {
        vm.exportPdf(nb, exportsDir()) { file ->
            if (file != null) {
                ShareUtils.shareFile(context, file, "application/pdf")
            } else {
                Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun switchTab(newTab: LibraryTab) {
        tab = newTab
        selectedIds = emptySet()
        vm.setFilter(if (newTab == LibraryTab.FAVORITES) LibraryFilter.FAVORITES else LibraryFilter.ALL)
        vm.setQuery("")
        // Only the Home tab browses inside folders.
        if (newTab != LibraryTab.HOME) vm.setFolder(null)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp

        @Composable
        fun content(): Unit = when (tab) {
            TabHome -> HomeContent(
                state = state,
                vm = vm,
                currentFolder = currentFolder,
                selection = selectedIds,
                onToggleTheme = onToggleTheme,
                onOpenSettings = onOpenSettings,
                onOpenFolder = { vm.setFolder(it.id) },
                onClearFolder = { vm.setFolder(null) },
                onOpen = { onOpenNotebook(it.id) },
                onLongPress = { ctxSheetNb = it },
                onTap = { nb -> selectedIds = if (nb.id in selectedIds) selectedIds - nb.id else selectedIds + nb.id },
                onToggleFavorite = { vm.setFavorite(it.id, !it.favorite) },
                onRenameFolder = { renameFolder = it },
                onDeleteFolder = { deleteFolder = it },
                onColorFolder = { folderColorTarget = it },
                onCreateNotebook = { newNotebookOpen = true },
                onNewFolder = { newFolderOpen = true }
            )
            TabFavorites -> FavoritesContent(
                state = state,
                vm = vm,
                selection = selectedIds,
                onOpen = { onOpenNotebook(it.id) },
                onLongPress = { ctxSheetNb = it },
                onTap = { nb -> selectedIds = if (nb.id in selectedIds) selectedIds - nb.id else selectedIds + nb.id },
                onToggleFavorite = { vm.setFavorite(it.id, !it.favorite) }
            )
            TabFolders -> FoldersContent(
                state = state,
                vm = vm,
                onOpenFolder = { vm.setFolder(it.id); tab = TabHome },
                onRenameFolder = { renameFolder = it },
                onDeleteFolder = { deleteFolder = it },
                onColorFolder = { folderColorTarget = it },
                onNewFolder = { newFolderOpen = true }
            )
            TabPdfs -> PdfsContent(
                state = state,
                vm = vm,
                selection = selectedIds,
                onOpen = { onOpenNotebook(it.id) },
                onLongPress = { ctxSheetNb = it },
                onTap = { nb -> selectedIds = if (nb.id in selectedIds) selectedIds - nb.id else selectedIds + nb.id },
                onToggleFavorite = { vm.setFavorite(it.id, !it.favorite) },
                onImportPdf = { pdfPicker.launch(arrayOf("application/pdf")) }
            )
            TabRecent -> RecentContent(
                state = state,
                vm = vm,
                selection = selectedIds,
                onOpen = { onOpenNotebook(it.id) },
                onLongPress = { ctxSheetNb = it },
                onTap = { nb -> selectedIds = if (nb.id in selectedIds) selectedIds - nb.id else selectedIds + nb.id },
                onToggleFavorite = { vm.setFavorite(it.id, !it.favorite) }
            )
            else -> BinContent(
                state = state,
                onRestore = { vm.restoreNotebook(it.id) },
                onDeleteForever = { vm.purgeNotebook(it.id) },
                onEmptyBin = { emptyBinConfirm = true }
            )
        }

        @Composable
        fun navBar() {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp
            ) {
                NavItem(Icons.Rounded.Home, stringResource(R.string.nav_home), tab == TabHome) { switchTab(TabHome) }
                NavItem(Icons.Rounded.School, stringResource(R.string.nav_study), false) { onOpenStudy() }
                NavItem(Icons.Rounded.History, stringResource(R.string.nav_recent), tab == TabRecent) { switchTab(TabRecent) }
                NavItem(Icons.Rounded.Star, stringResource(R.string.nav_favorites), tab == TabFavorites) { switchTab(TabFavorites) }
                NavItem(Icons.Rounded.DeleteOutline, stringResource(R.string.nav_bin), tab == TabBin) { switchTab(TabBin) }
            }
        }

        @Composable
        fun navRail() {
            NavigationRail(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                RailItem(Icons.Rounded.Home, stringResource(R.string.nav_home), tab == TabHome) { switchTab(TabHome) }
                RailItem(Icons.Rounded.School, stringResource(R.string.nav_study), false) { onOpenStudy() }
                RailItem(Icons.Rounded.History, stringResource(R.string.nav_recent), tab == TabRecent) { switchTab(TabRecent) }
                RailItem(Icons.Rounded.Star, stringResource(R.string.nav_favorites), tab == TabFavorites) { switchTab(TabFavorites) }
                RailItem(Icons.Rounded.DeleteOutline, stringResource(R.string.nav_bin), tab == TabBin) { switchTab(TabBin) }
            }
        }

        val fabVisible = tab != TabBin
        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                navRail()
                Box(modifier = Modifier.weight(1f)) { content() }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f)) { content() }
                navBar()
            }
        }

        // ---- Unified create button (bottom-right) with a drop-down menu ----
        AnimatedVisibility(
            visible = fabVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(AbsoluteAlignment.BottomRight)
                .absolutePadding(right = 20.dp, bottom = if (wide) 24.dp else 88.dp)
        ) {
            CreateFab(
                inFolder = currentFolder != null,
                onNewNote = { newNotebookOpen = true },
                onImportPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                onNewFolder = { newFolderOpen = true }
            )
        }

        // ---- Multi-selection action bar ----
        AnimatedVisibility(
            visible = selectedIds.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .absolutePadding(bottom = if (wide) 20.dp else 84.dp)
        ) {
            SelectionActionBar(
                count = selectedIds.size,
                onMove = { moveSelectionOpen = true },
                onFavorite = {
                    // Favourite everything that is not yet a favourite.
                    state.notebooks.filter { it.id in selectedIds && !it.favorite }.forEach { vm.setFavorite(it.id, true) }
                    selectedIds = emptySet()
                },
                onExport = {
                    val targets = state.notebooks.filter { it.id in selectedIds }
                    selectedIds = emptySet()
                    if (targets.size == 1) {
                        exportNotebook(targets[0])
                    } else if (targets.size > 1) {
                        exportedFiles.clear()
                        exportingCount = targets.size
                        targets.forEach { nb ->
                            vm.exportPdf(nb, exportsDir()) { file ->
                                exportingCount -= 1
                                if (exportingCount == 0) ShareUtils.shareFiles(context, exportedFiles, "application/pdf")
                                file?.let { exportedFiles.add(it) }
                            }
                        }
                    }
                },
                onDelete = {
                    state.notebooks.filter { it.id in selectedIds }.forEach { vm.deleteNotebook(it.id) }
                    selectedIds = emptySet()
                    Toast.makeText(context, movedToBinMsg, Toast.LENGTH_SHORT).show()
                },
                onCancel = { selectedIds = emptySet() }
            )
        }

        if (moveSelectionOpen) {
            MoveSelectionDialog(
                folders = state.folders,
                onDismiss = { moveSelectionOpen = false },
                onPick = { target ->
                    moveSelectionOpen = false
                    selectedIds.forEach { vm.moveToFolder(it, target) }
                    selectedIds = emptySet()
                }
            )
        }

        if (state.importing || state.exporting) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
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
                exportNotebook(nb)
            },
            onDelete = { ctxSheetNb = null; deleteNotebook = nb },
            onSelect = { ctxSheetNb = null; selectedIds = setOf(nb.id) }
        )
    }

    // ---- dialogs ----

    if (newNotebookOpen) {
        CreateNoteSheet(
            folders = state.folders,
            currentFolderId = state.folderId,
            defaultTemplate = appSettings.defaultTemplate,
            onDismiss = { newNotebookOpen = false },
            onCreate = { title, template, folderId, width, height, bgColor ->
                newNotebookOpen = false
                // Inside a folder the note is filed there unless another folder was picked.
                val target = folderId ?: state.folderId
                vm.createNotebook(title, template, target, width, height, bgColor) { id -> onOpenNotebook(id) }
            }
        )
    }

    folderColorTarget?.let { folder ->
        FolderColorDialog(
            current = folder.colorIndex,
            onDismiss = { folderColorTarget = null },
            onPick = {
                vm.setFolderColor(folder.id, it)
                folderColorTarget = null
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
                Toast.makeText(context, movedToBinMsg, Toast.LENGTH_SHORT).show()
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

    if (emptyBinConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { emptyBinConfirm = false },
            title = { Text(stringResource(R.string.empty_bin)) },
            text = { Text(stringResource(R.string.empty_bin_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    emptyBinConfirm = false
                    vm.emptyBin()
                }) { Text(stringResource(R.string.empty_bin), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { emptyBinConfirm = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Unified create FAB
// ---------------------------------------------------------------------------

/**
 * The single "add" button of the library (bottom-right corner). Tapping it
 * opens a drop-down menu with the things that can be created: a note, a PDF
 * import or a folder. It is also shown while browsing a folder, so a folder
 * (or anything else) can be created inside the folder currently open.
 */
@Composable
private fun CreateFab(
    inFolder: Boolean,
    onNewNote: () -> Unit,
    onImportPdf: () -> Unit,
    onNewFolder: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        // Anchors the drop-down above the button.
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            offset = androidx.compose.ui.unit.DpOffset(0.dp, (-16).dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.absolutePadding(right = 4.dp)
        ) {
            CreateMenuItem(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                tint = MaterialTheme.colorScheme.primary,
                title = stringResource(R.string.create_new_note),
                subtitle = stringResource(
                    if (inFolder) R.string.create_inside_folder else R.string.create_new_note_desc
                )
            ) { menuOpen = false; onNewNote() }
            CreateMenuItem(
                icon = Icons.Rounded.PictureAsPdf,
                tint = Color(0xFFE11D48),
                title = stringResource(R.string.import_pdf),
                subtitle = stringResource(R.string.import_pdf_desc)
            ) { menuOpen = false; onImportPdf() }
            CreateMenuItem(
                icon = Icons.Rounded.CreateNewFolder,
                tint = Color(0xFFF59E0B),
                title = stringResource(R.string.new_folder),
                subtitle = stringResource(
                    if (inFolder) R.string.create_inside_folder else R.string.new_folder_desc
                )
            ) { menuOpen = false; onNewFolder() }
        }
        FloatingActionButton(
            onClick = { menuOpen = true },
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                defaultElevation = 6.dp,
                pressedElevation = 8.dp
            ),
            modifier = Modifier.size(58.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_item), Modifier.size(28.dp))
        }
    }
}

@Composable
private fun CreateMenuItem(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        onClick = onClick,
        leadingIcon = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.14f))
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
            }
        },
        text = {
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

// ---------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------

/**
 * Brand header docked to the top edge: gradient hero with the app name, the
 * current location (workspace or folder) and a search pill.
 */

/**
 * Library header: app mark + section title, search, quick theme toggle and
 * settings. Clean surface (no gradient) with a hairline bottom border.
 */
@Composable
private fun AppHeader(
    title: String,
    subtitle: String,
    query: String,
    onQueryChange: (String) -> Unit,
    searching: Boolean,
    onSearchToggle: () -> Unit,
    showSearch: Boolean,
    onBackFromFolder: (() -> Unit)?,
    onToggleTheme: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val hairline = MaterialTheme.colorScheme.outlineVariant
    Column(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .drawBehind {
                drawLine(
                    color = hairline,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)
        ) {
            if (onBackFromFolder != null) {
                IconButton(onClick = onBackFromFolder, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                // App mark
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (onBackFromFolder == null) stringResource(R.string.app_name) else title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (onBackFromFolder == null) subtitle else stringResource(R.string.notes_in_folder),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showSearch && !searching) {
                IconButton(onClick = onSearchToggle, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.search_notes),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onToggleTheme != null) {
                IconButton(onClick = onToggleTheme, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Rounded.DarkMode,
                        contentDescription = stringResource(R.string.toggle_theme),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onOpenSettings != null) {
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (searching) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.search_notes)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.close))
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(4.dp))
        }
    }
    content()
    }
}

// ---------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------

@Composable
private fun SectionTitle(text: String, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** Folder card (Notewise-like): colour, name and file count, with a context menu. */
@Composable
private fun FolderTile(
    folder: FolderEntity,
    count: Int,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onColor: (() -> Unit)? = null
) {
    var menuOpen by remember { mutableStateOf(false) }
    val c1 = CoverPalette.color1(folder.colorIndex)
    val c2 = CoverPalette.color2(folder.colorIndex)
    Box {
        Surface(
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 2.dp,
            modifier = Modifier
                .width(160.dp)
                .height(160.dp)
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(Color(c1), Color(c2))))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.95f),
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.more_tools),
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    stringResource(R.string.files_count, count),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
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
            if (onColor != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.change_color)) },
                    leadingIcon = { Icon(Icons.Rounded.Palette, null) },
                    onClick = { menuOpen = false; onColor() }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { menuOpen = false; onDelete() }
            )
        }
    }
}

@Composable
private fun HomeContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    currentFolder: FolderEntity?,
    selection: Set<String>,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFolder: (FolderEntity) -> Unit,
    onClearFolder: () -> Unit,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onTap: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit,
    onRenameFolder: (FolderEntity) -> Unit,
    onDeleteFolder: (FolderEntity) -> Unit,
    onColorFolder: (FolderEntity) -> Unit,
    onCreateNotebook: () -> Unit,
    onNewFolder: () -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    val searching = searchOpen && state.query.isNotBlank()
    val prefs = state.prefs
    AppHeader(
        title = currentFolder?.name ?: stringResource(R.string.app_name),
        subtitle = if (currentFolder != null) {
            stringResource(R.string.files_count, state.notebooks.size)
        } else {
            stringResource(R.string.workspace_subtitle)
        },
        query = state.query,
        onQueryChange = vm::setQuery,
        searching = searchOpen,
        onSearchToggle = {
            searchOpen = !searchOpen
            if (!searchOpen) vm.setQuery("")
        },
        showSearch = true,
        onBackFromFolder = currentFolder?.let { { onClearFolder(); vm.setQuery("") } },
        onToggleTheme = onToggleTheme,
        onOpenSettings = onOpenSettings
    ) {
        val shelfFolders = state.folders.filter {
            (it.parentId == null && currentFolder == null) ||
                (currentFolder != null && it.parentId == currentFolder.id)
        }
        NotebookGallery(
            sections = listOf(GallerySection(null, state.notebooks)),
            vm = vm,
            prefs = prefs,
            selection = selection,
            onOpen = onOpen,
            onLongPress = onLongPress,
            onTap = onTap,
            onToggleFavorite = onToggleFavorite,
            modifier = Modifier.fillMaxSize()
        ) {
            // ---- Recent searches / kind filter ----
            if (searching) {
                item(key = "kind-chips", span = { GridItemSpan(maxLineSpan) }) {
                    KindChips(state.kind, vm::setKind)
                    Spacer(Modifier.height(10.dp))
                }
            } else if (searchOpen && state.query.isBlank()) {
                item(key = "recent-searches", span = { GridItemSpan(maxLineSpan) }) {
                    RecentSearches(state.recentSearches) { vm.setQuery(it) }
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (!searching && currentFolder == null) {
                item(key = "home-kind-chips", span = { GridItemSpan(maxLineSpan) }) {
                    KindChips(state.kind, vm::setKind)
                    Spacer(Modifier.height(10.dp))
                }
            }
            // ---- Breadcrumb (folder path) ----
            if (currentFolder != null) {
                item(key = "breadcrumb", span = { GridItemSpan(maxLineSpan) }) {
                    FolderBreadcrumb(
                        path = remember(currentFolder.id, state.folders) { folderPath(state.folders, currentFolder) },
                        onHome = { onClearFolder(); vm.setQuery("") },
                        onOpen = { vm.setFolder(it.id) }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            // ---- Folders shelf (sub-folders of the current level) ----
            if (shelfFolders.isNotEmpty() && !searching) {
                item(key = "folders-header", span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SectionTitle(
                            if (currentFolder == null) stringResource(R.string.nav_folders) else stringResource(R.string.subfolders),
                            Icons.Rounded.Folder
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onNewFolder) {
                            Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.new_folder))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                item(key = "folders-shelf", span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 6.dp)
                    ) {
                        items(shelfFolders.size, key = { shelfFolders[it].id }) { i ->
                            val folder = shelfFolders[i]
                            FolderTile(
                                folder = folder,
                                count = state.folderCounts[folder.id] ?: 0,
                                onClick = { onOpenFolder(folder) },
                                onRename = { onRenameFolder(folder) },
                                onDelete = { onDeleteFolder(folder) },
                                onColor = { onColorFolder(folder) }
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }
            // ---- Notes section header with view controls ----
            item(key = "notes-header", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SectionTitle(
                        if (searching) stringResource(R.string.search_results)
                        else if (currentFolder != null) stringResource(R.string.notes_in_folder)
                        else stringResource(R.string.all_notes),
                        if (searching) Icons.Rounded.Search else Icons.AutoMirrored.Rounded.MenuBook
                    )
                    Spacer(Modifier.weight(1f))
                    GalleryViewControls(
                        prefs = prefs,
                        onToggleView = { vm.setViewMode(!prefs.isGrid) },
                        onDensity = vm::setDensity,
                        onSort = vm::setSort,
                        onAscending = vm::setAscending
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            when {
                state.notebooks.isEmpty() && searching -> item(key = "empty-search", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = stringResource(R.string.no_results),
                        subtitle = stringResource(R.string.no_results_desc)
                    )
                }
                state.notebooks.isEmpty() && currentFolder != null -> item(key = "empty-folder", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        icon = Icons.Rounded.FolderOpen,
                        title = stringResource(R.string.folder_empty_title),
                        subtitle = stringResource(R.string.folder_empty_desc),
                        actionLabel = stringResource(R.string.create_new_note),
                        onAction = onCreateNotebook
                    )
                }
                state.notebooks.isEmpty() && shelfFolders.isEmpty() -> item(key = "empty-home", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = stringResource(R.string.no_notes_yet),
                        subtitle = stringResource(R.string.no_notes_desc),
                        actionLabel = stringResource(R.string.create_new_note),
                        onAction = onCreateNotebook
                    )
                }
            }
        }
    }
}

/** Ancestors of [folder] from the top level down to it. */
private fun folderPath(all: List<FolderEntity>, folder: FolderEntity): List<FolderEntity> {
    val byId = all.associateBy { it.id }
    val path = ArrayList<FolderEntity>()
    var cur: FolderEntity? = folder
    var guard = 0
    while (cur != null && guard++ < 32) {
        path.add(0, cur)
        cur = cur.parentId?.let { byId[it] }
    }
    return path
}

/** Notewise-style folder path: Home > Folder > Sub-folder (tap to jump). */
@Composable
private fun FolderBreadcrumb(
    path: List<FolderEntity>,
    onHome: () -> Unit,
    onOpen: (FolderEntity) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Icon(
            Icons.Rounded.Home,
            contentDescription = stringResource(R.string.nav_home),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onHome)
                .padding(6.dp)
        )
        path.forEachIndexed { i, folder ->
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            val last = i == path.lastIndex
            Text(
                text = folder.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (last) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (last) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !last) { onOpen(folder) }
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Recent (dedicated tab, grouped by day)
// ---------------------------------------------------------------------------

@Composable
private fun RecentContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    selection: Set<String>,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onTap: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    val day = 24L * 60L * 60L * 1000L
    val groups = listOf(
        stringResource(R.string.today) to now - day,
        stringResource(R.string.yesterday) to now - 2 * day,
        stringResource(R.string.this_week) to now - 7 * day,
        stringResource(R.string.this_month) to now - 31 * day
    )
    val olderLabel = stringResource(R.string.older)
    val sorted = state.notebooks.sortedByDescending { maxOf(it.updatedAt, it.openedAt) }
    val sections = remember(sorted, groups, olderLabel) {
        val out = ArrayList<GallerySection>()
        var remaining = sorted
        groups.forEach { (label, since) ->
            val inGroup = remaining.filter { maxOf(it.updatedAt, it.openedAt) > since }
            if (inGroup.isNotEmpty()) {
                remaining = remaining.filter { maxOf(it.updatedAt, it.openedAt) <= since }
                out += GallerySection(label, inGroup)
            }
        }
        if (remaining.isNotEmpty()) out += GallerySection(olderLabel, remaining)
        out
    }
    AppHeader(
        title = stringResource(R.string.nav_recent),
        subtitle = stringResource(R.string.files_count, sorted.size),
        query = state.query,
        onQueryChange = vm::setQuery,
        searching = false,
        onSearchToggle = { },
        showSearch = false,
        onBackFromFolder = null
    ) {
        if (sorted.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.no_notes_yet),
                subtitle = stringResource(R.string.no_notes_desc)
            )
        } else {
            NotebookGallery(
                sections = sections,
                vm = vm,
                prefs = state.prefs,
                selection = selection,
                onOpen = onOpen,
                onLongPress = onLongPress,
                onTap = onTap,
                onToggleFavorite = onToggleFavorite,
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "recent-controls", span = { GridItemSpan(maxLineSpan) }) {
                    GalleryViewControls(
                        prefs = state.prefs,
                        onToggleView = { vm.setViewMode(!state.prefs.isGrid) },
                        onDensity = vm::setDensity,
                        onSort = vm::setSort,
                        onAscending = vm::setAscending,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Folders section (every folder, nested ones with their parent name)
// ---------------------------------------------------------------------------

@Composable
private fun FoldersContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    onOpenFolder: (FolderEntity) -> Unit,
    onRenameFolder: (FolderEntity) -> Unit,
    onDeleteFolder: (FolderEntity) -> Unit,
    onColorFolder: (FolderEntity) -> Unit,
    onNewFolder: () -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    val searching = searchOpen && state.query.isNotBlank()
    val byId = state.folders.associateBy { it.id }
    val folders = state.folders
        .filter { it.name.contains(state.query, ignoreCase = true) || searching.not() }
        .sortedWith(compareBy({ it.parentId != null }, { it.name.lowercase() }))
    AppHeader(
        title = stringResource(R.string.nav_folders),
        subtitle = stringResource(R.string.folders_count, state.folders.size),
        query = state.query,
        onQueryChange = vm::setQuery,
        searching = searching,
        onSearchToggle = { searchOpen = !searchOpen; if (!searchOpen) vm.setQuery("") },
        showSearch = true,
        onBackFromFolder = null
    ) {
        if (folders.isEmpty() && searching) {
            EmptyState(icon = Icons.Rounded.Search, title = stringResource(R.string.no_results), subtitle = stringResource(R.string.no_results_desc))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "folders-new", span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(onClick = onNewFolder) {
                        Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.new_folder))
                    }
                }
                items(folders.size, key = { folders[it].id }) { i ->
                    val folder = folders[i]
                    val parent = folder.parentId?.let { byId[it]?.name }
                    Column {
                        FolderTile(
                            folder = folder,
                            count = state.folderCounts[folder.id] ?: 0,
                            onClick = { onOpenFolder(folder) },
                            onRename = { onRenameFolder(folder) },
                            onDelete = { onDeleteFolder(folder) },
                            onColor = { onColorFolder(folder) }
                        )
                        if (parent != null) {
                            Text(
                                stringResource(R.string.inside_folder, parent),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// PDF documents section
// ---------------------------------------------------------------------------

@Composable
private fun PdfsContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    selection: Set<String>,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onTap: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit,
    onImportPdf: () -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    val searching = searchOpen && state.query.isNotBlank()
    val pdfs = state.notebooks.filter { it.kind == "PDF" }
    AppHeader(
        title = stringResource(R.string.nav_pdfs),
        subtitle = stringResource(R.string.files_count, pdfs.size),
        query = state.query,
        onQueryChange = vm::setQuery,
        searching = searching,
        onSearchToggle = { searchOpen = !searchOpen; if (!searchOpen) vm.setQuery("") },
        showSearch = true,
        onBackFromFolder = null
    ) {
        if (pdfs.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.PictureAsPdf,
                title = stringResource(R.string.no_pdfs_yet),
                subtitle = stringResource(R.string.no_pdfs_desc),
                actionLabel = stringResource(R.string.import_pdf),
                onAction = onImportPdf
            )
        } else {
            NotebookGallery(
                sections = listOf(GallerySection(null, pdfs)),
                vm = vm,
                prefs = state.prefs,
                selection = selection,
                onOpen = onOpen,
                onLongPress = onLongPress,
                onTap = onTap,
                onToggleFavorite = onToggleFavorite,
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "pdf-controls", span = { GridItemSpan(maxLineSpan) }) {
                    GalleryViewControls(
                        prefs = state.prefs,
                        onToggleView = { vm.setViewMode(!state.prefs.isGrid) },
                        onDensity = vm::setDensity,
                        onSort = vm::setSort,
                        onAscending = vm::setAscending,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Favorites
// ---------------------------------------------------------------------------

@Composable
private fun FavoritesContent(
    state: LibraryUiState,
    vm: LibraryViewModel,
    selection: Set<String>,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onTap: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit
) {
    val favorites = state.notebooks.filter { it.favorite }
    AppHeader(
        title = stringResource(R.string.nav_favorites),
        subtitle = stringResource(R.string.favorites_subtitle, favorites.size),
        query = state.query,
        onQueryChange = vm::setQuery,
        searching = false,
        onSearchToggle = { },
        showSearch = false,
        onBackFromFolder = null
    ) {
        if (favorites.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Star,
                title = stringResource(R.string.no_favorites_yet),
                subtitle = stringResource(R.string.no_favorites_desc)
            )
        } else {
            NotebookGallery(
                sections = listOf(GallerySection(null, favorites)),
                vm = vm,
                prefs = state.prefs,
                selection = selection,
                onOpen = onOpen,
                onLongPress = onLongPress,
                onTap = onTap,
                onToggleFavorite = onToggleFavorite,
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "fav-controls", span = { GridItemSpan(maxLineSpan) }) {
                    GalleryViewControls(
                        prefs = state.prefs,
                        onToggleView = { vm.setViewMode(!state.prefs.isGrid) },
                        onDensity = vm::setDensity,
                        onSort = vm::setSort,
                        onAscending = vm::setAscending,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Bin
// ---------------------------------------------------------------------------

@Composable
private fun BinContent(
    state: LibraryUiState,
    onRestore: (NotebookEntity) -> Unit,
    onDeleteForever: (NotebookEntity) -> Unit,
    onEmptyBin: () -> Unit
) {
    val items = state.deleted
    AppHeader(
        title = stringResource(R.string.nav_bin),
        subtitle = stringResource(R.string.bin_subtitle, items.size),
        query = state.query,
        onQueryChange = { },
        searching = false,
        onSearchToggle = { },
        showSearch = false,
        onBackFromFolder = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            if (items.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.DeleteOutline,
                    title = stringResource(R.string.bin_empty_title),
                    subtitle = stringResource(R.string.bin_empty_desc)
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.bin_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onEmptyBin) {
                        Icon(Icons.Rounded.DeleteForever, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.empty_bin),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                items.forEach { nb ->
                    BinRow(nb, onRestore = { onRestore(nb) }, onDeleteForever = { onDeleteForever(nb) })
                    Spacer(Modifier.height(10.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BinRow(
    nb: NotebookEntity,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    if (nb.kind == "PDF") Icons.Rounded.PictureAsPdf else Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    nb.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    stringResource(R.string.pages_count, nb.pageCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRestore) {
                Icon(
                    Icons.Rounded.RestoreFromTrash,
                    contentDescription = stringResource(R.string.restore),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onDeleteForever) {
                Icon(
                    Icons.Rounded.DeleteForever,
                    contentDescription = stringResource(R.string.delete_forever),
                    tint = MaterialTheme.colorScheme.error
                )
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
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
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
