package com.nanote.app.ui.editor

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.nanote.app.R
import com.nanote.app.SettingsViewModel
import com.nanote.app.domain.TextDto
import com.nanote.app.ink.PagePainter
import com.nanote.app.util.ShareUtils
import java.io.File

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

    var renameOpen by remember { mutableStateOf(false) }
    var templateOpen by remember { mutableStateOf(false) }
    var newTextAt by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
    var editPair by remember { mutableStateOf<Pair<String, TextDto>?>(null) }

    val failedMsg = stringResource(R.string.failed)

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

    // Fullscreen canvas with floating chrome (Notewise style)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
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

            // Title chip (top-center, transparent overlay, below status bar)
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 3.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 8.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clickable { renameOpen = true }
                ) {
                    Text(
                        text = state.notebook?.title ?: "",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.page_indicator,
                            (state.currentPage + 1).coerceAtLeast(1),
                            state.pages.size.coerceAtLeast(1)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Floating toolbar (bottom-center)
            FloatingToolbar(
                state = state,
                zoom = zoom,
                onBack = onBack,
                onUndo = vm::undo,
                onRedo = vm::redo,
                onSelectTool = vm::setTool,
                onConfigChange = vm::setToolConfig,
                onImage = { imagePicker.launch(arrayOf("image/*")) },
                onAddPage = { vm.addPage(state.currentPage) },
                onDeletePage = { if (state.pages.size > 1) vm.deletePage(state.currentPage) },
                onTemplate = { templateOpen = true },
                onRename = { renameOpen = true },
                onExportPdf = {
                    vm.exportPdf(exportsDir()) { file ->
                        if (file != null) {
                            ShareUtils.shareFile(context, file, "application/pdf")
                        } else {
                            Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onExportPng = {
                    vm.exportPng(exportsDir()) { file ->
                        if (file != null) {
                            ShareUtils.shareFile(context, file, "image/png")
                        } else {
                            Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onSaveAs = {
                    val title = state.notebook?.title ?: "notebook"
                    saveAsLauncher.launch("$title.pdf")
                },
                onSettings = onOpenSettings,
                onDeleteSelection = vm::deleteSelection,
                onClearSelection = vm::clearSelection,
                onToggleFavoriteColor = vm::toggleFavoriteColor,
                onSavePreset = vm::savePenPreset,
                onApplyPreset = vm::applyPenPreset,
                onDeletePreset = vm::deletePenPreset,
                onToolbarOrderChange = vm::setToolbarTools,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 8.dp)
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
