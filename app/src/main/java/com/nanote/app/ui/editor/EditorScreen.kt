package com.nanote.app.ui.editor

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.SettingsViewModel
import com.nanote.app.domain.PenConfig
import com.nanote.app.domain.TextDto
import com.nanote.app.ink.PagePainter
import com.nanote.app.util.ShareUtils
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    notebookId: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: EditorViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val liveStroke by vm.liveStroke.collectAsStateWithLifecycle()
    val liveLasso by vm.liveLasso.collectAsStateWithLifecycle()

    val settingsVm: SettingsViewModel = hiltViewModel()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val zoom = remember { ZoomState() }

    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var templateOpen by remember { mutableStateOf(false) }
    var newTextAt by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
    var editPair by remember { mutableStateOf<Pair<String, TextDto>?>(null) }

    val failedMsg = stringResource(R.string.failed)

    fun findTextAt(pageId: String, x: Float, y: Float): TextDto? {
        val content = state.contents[pageId] ?: return null
        content.texts.forEach { t ->
            val m = PagePainter.measureText(t)
            if (x >= t.x - 4 && x <= t.x + m[0] + 4 && y >= t.y - 4 && y <= t.y + m[1] + 4) {
                return t
            }
        }
        return null
    }

    val callbacks = remember(vm) {
        NoteCanvasCallbacks(
            strokeBegin = vm::strokeBegin,
            strokeMove = vm::strokeMove,
            strokeEnd = vm::strokeEnd,
            strokeCancel = vm::strokeCancel,
            strokeCommitParts = vm::strokeCommitParts,
            eraseAt = vm::eraseAt,
            endErase = vm::endErase,
            lassoBegin = vm::lassoBegin,
            lassoMove = vm::lassoMove,
            lassoEnd = vm::lassoEnd,
            selectionMoveBy = vm::selectionMoveBy,
            endSelectionMove = vm::endSelectionMove,
            onTap = { pageId, x, y ->
                val st = vm.state.value
                val hit = st.contents[pageId]?.texts?.firstOrNull { t ->
                    val m = PagePainter.measureText(t)
                    x >= t.x - 4 && x <= t.x + m[0] + 4 && y >= t.y - 4 && y <= t.y + m[1] + 4
                }
                if (hit != null) {
                    editPair = pageId to hit
                } else {
                    newTextAt = Triple(pageId, x, y)
                }
            },
            onLassoTap = { vm.clearSelection() },
            onVisiblePages = vm::onVisiblePagesChanged,
            onCurrentPage = vm::setCurrentPage,
            imageDecoder = { rel -> vm.decodeImage(rel) }
        )
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(vm::addImage) }

    fun exportsDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        uri?.let {
            vm.savePdfTo(it, exportsDir()) { ok ->
                Toast.makeText(
                    context,
                    if (ok) "Saved" else failedMsg,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // flush pending changes when leaving / backgrounding
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.flushNow()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.flushNow()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.notebook?.title ?: "",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(
                                R.string.page_indicator,
                                (state.currentPage + 1).coerceAtLeast(1),
                                state.pages.size.coerceAtLeast(1)
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = vm::undo, enabled = state.canUndo) {
                        Icon(Icons.Rounded.Undo, contentDescription = stringResource(R.string.undo))
                    }
                    IconButton(onClick = vm::redo, enabled = state.canRedo) {
                        Icon(Icons.Rounded.Redo, contentDescription = stringResource(R.string.redo))
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = null
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_page)) },
                            leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) },
                            onClick = {
                                menuOpen = false
                                vm.addPage(state.currentPage)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete_page)) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = {
                                menuOpen = false
                                if (state.pages.size > 1) vm.deletePage(state.currentPage)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.template)) },
                            onClick = { menuOpen = false; templateOpen = true }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.insert_image)) },
                            leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, null) },
                            onClick = {
                                menuOpen = false
                                imagePicker.launch(arrayOf("image/*"))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Zoom +") },
                            onClick = {
                                menuOpen = false
                                zoom.zoomBy(1.4f, androidx.compose.ui.geometry.Offset(400f, 400f))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Zoom -") },
                            onClick = {
                                menuOpen = false
                                zoom.zoomBy(1f / 1.4f, androidx.compose.ui.geometry.Offset(400f, 400f))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export_pdf)) },
                            leadingIcon = { Icon(Icons.Rounded.FileDownload, null) },
                            onClick = {
                                menuOpen = false
                                vm.exportPdf(exportsDir()) { file ->
                                    if (file != null) {
                                        ShareUtils.shareFile(context, file, "application/pdf")
                                    } else {
                                        Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export_png)) },
                            leadingIcon = { Icon(Icons.Rounded.Image, null) },
                            onClick = {
                                menuOpen = false
                                vm.exportPng(exportsDir()) { file ->
                                    if (file != null) {
                                        ShareUtils.shareFile(context, file, "image/png")
                                    } else {
                                        Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.save_as)) },
                            leadingIcon = { Icon(Icons.Rounded.Save, null) },
                            onClick = {
                                menuOpen = false
                                val title = state.notebook?.title ?: "notebook"
                                saveAsLauncher.launch("$title.pdf")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings)) },
                            leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                            onClick = {
                                menuOpen = false
                                onOpenSettings()
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            if (state.selection.isNotEmpty()) {
                SelectionBar(
                    count = state.selection.size,
                    onDelete = vm::deleteSelection,
                    onDeselect = vm::clearSelection
                )
            } else {
                ToolDock(
                    state = state,
                    onSelectTool = vm::setTool,
                    onConfigChange = { tool, color, size ->
                        vm.setToolConfig(tool, PenConfig(color, size))
                    }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.notebook == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                NoteCanvas(
                    state = state,
                    zoom = zoom,
                    stylusOnly = settings.stylusOnly,
                    liveStroke = liveStroke,
                    liveLasso = liveLasso,
                    callbacks = callbacks,
                    modifier = Modifier.fillMaxSize()
                )
                if (state.exporting) {
                    CircularProgressIndicator(
                        Modifier
                            .align(Alignment.Center)
                            .padding(16.dp)
                    )
                }
            }
        }
    }

    // ---- dialogs ----

    if (renameOpen && state.notebook != null) {
        com.nanote.app.ui.library.TextInputDialog(
            title = stringResource(R.string.rename),
            label = stringResource(R.string.notebook_name),
            initial = state.notebook?.title ?: "",
            onDismiss = { renameOpen = false },
            onConfirm = {
                renameOpen = false
                if (it.isNotBlank()) vm.renameNotebook(it)
            }
        )
    }

    if (templateOpen) {
        val page = state.pages.getOrNull(state.currentPage)
        if (page != null) {
            TemplateDialog(
                current = page.template,
                onDismiss = { templateOpen = false },
                onSelect = { tpl ->
                    templateOpen = false
                    vm.setTemplate(page.id, tpl)
                }
            )
        } else {
            templateOpen = false
        }
    }

    newTextAt?.let { (pageId, x, y) ->
        TextElementDialog(
            initial = null,
            onDismiss = { newTextAt = null },
            onSave = { text, color, size ->
                val page = state.pages.firstOrNull { it.id == pageId }
                if (page != null) {
                    val width = (page.width - x - 20f).coerceAtLeast(120f)
                    vm.addText(pageId, x, y, text, color, size, width)
                }
                newTextAt = null
            }
        )
    }

    editPair?.let { (pageId, dto) ->
        TextElementDialog(
            initial = dto,
            onDismiss = { editPair = null },
            onSave = { text, color, size ->
                vm.editText(pageId, dto, text, color, size)
                editPair = null
            }
        )
    }
}
