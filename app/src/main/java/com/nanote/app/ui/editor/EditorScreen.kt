package com.nanote.app.ui.editor

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.SettingsViewModel
import com.nanote.app.domain.TextDto
import com.nanote.app.ink.PagePainter
import com.nanote.app.pdf.OcrState
import com.nanote.app.util.AiApps
import com.nanote.app.util.ShareUtils
import com.nanote.app.util.TextActions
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
    val laserTrail by vm.laserTrail.collectAsStateWithLifecycle()
    val laserDrawing by vm.laserDrawing.collectAsStateWithLifecycle()
    val textSelection by vm.textSelection.collectAsStateWithLifecycle()
    val ocrState by vm.ocrState.collectAsStateWithLifecycle()
    val ocrPrompt by vm.ocrPrompt.collectAsStateWithLifecycle()
    val saveState by vm.saveState.collectAsStateWithLifecycle()

    val settingsVm: SettingsViewModel = hiltViewModel()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val zoom = remember { ZoomState() }
    val layout = remember(state.pages) { PageLayoutInfo(state.pages) }

    var renameOpen by remember { mutableStateOf(false) }
    var templateOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var pagesPopupOpen by remember { mutableStateOf(false) }
    var dockCollapsed by remember { mutableStateOf(false) }
    var newTextAt by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
    var editPair by remember { mutableStateOf<Pair<String, TextDto>?>(null) }

    val failedMsg = stringResource(R.string.failed)

    val callbacks = remember(vm) {
        NoteCanvasCallbacks(
            strokeBegin = vm::strokeBegin,
            strokeMove = vm::strokeMove,
            strokeEnd = vm::strokeEnd,
            strokeCancel = vm::strokeCancel,
            strokeCommitShape = vm::commitShape,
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
            onTextTap = { pageId, x, y, longPress ->
                if (longPress) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                vm.textSelectAt(pageId, x, y, longPress)
            },
            onDismissTextSelection = { vm.clearTextSelection() },
            onVisiblePages = vm::onVisiblePagesChanged,
            onCurrentPage = vm::setCurrentPage,
            onZoom = vm::reportZoom,
            imageDecoder = { rel -> vm.decodeImage(rel) },
            laserBegin = vm::laserBegin,
            laserMove = vm::laserMove,
            laserEnd = vm::laserEnd,
            laserClear = vm::laserClear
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
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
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

    fun jumpToPage(index: Int) {
        val top = layout.topOfIndex(index)
        zoom.scrollToContentY(top - 10f)
        vm.setCurrentPage(index)
    }

    // AI assistant chosen by the user
    val aiApp = AiApps.byPackage(state.aiAppPackage)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (state.notebook == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        } else {
            run {
                // ---- Canvas workspace ----
                Box(Modifier.fillMaxSize()) {
                    NoteCanvas(
                        state = state,
                        zoom = zoom,
                        stylusOnly = settings.stylusOnly,
                        liveStroke = liveStroke,
                        liveLasso = liveLasso,
                        textSelectionActive = textSelection != null,
                        laserTrail = laserTrail,
                        laserDrawing = laserDrawing,
                        laserDurationSec = state.laserDurationSec,
                        callbacks = callbacks,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Floating page counter at the far right, shown while flipping pages.
                    PageIndicatorChip(
                        current = state.currentPage + 1,
                        total = state.pages.size,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(end = 6.dp)
                    )

                    // Text selection overlay (bands + handles + action menu + OCR)
                    TextSelectionOverlay(
                        selection = textSelection,
                        layout = layout,
                        zoom = zoom,
                        ocrState = ocrState,
                        showOcrPrompt = ocrPrompt != null,
                        onHandleDrag = { isStart, x, y -> vm.moveSelectionHandle(isStart, x, y) },
                        onHandleDragEnd = { },
                        onCopy = { TextActions.copy(context, vm.selectedText()) },
                        onSelectAll = { vm.selectAllText() },
                        onTranslate = { TextActions.translate(context, vm.selectedText()) },
                        onAskAi = if (aiApp != null) {
                            { TextActions.askAi(context, vm.selectedText(), aiApp) }
                        } else null,
                        onShare = { TextActions.share(context, vm.selectedText()) },
                        onSearch = { TextActions.search(context, vm.selectedText()) },
                        onHighlight = {
                            vm.highlightSelection()
                            vm.clearTextSelection()
                        },
                        onRunOcr = { ocrPrompt?.let { vm.runOcr(it) } },
                        onDismissOcr = { vm.dismissOcrPrompt() }
                    )

                    // ---- Top bar ----
                    EditorTopBar(
                        title = state.notebook?.title ?: "",
                        currentPage = state.currentPage,
                        pageCount = state.pages.size,
                        canUndo = state.canUndo,
                        canRedo = state.canRedo,
                        saveState = saveState,
                        pagesPopupOpen = pagesPopupOpen,
                        toolbarAtTop = state.toolbarAtTop,
                        onBack = onBack,
                        onRename = { renameOpen = true },
                        onUndo = vm::undo,
                        onRedo = vm::redo,
                        onSearch = { searchOpen = true },
                        onOpenPages = { pagesPopupOpen = true },
                        onTemplate = { templateOpen = true },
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
                        onMoveToolbar = { vm.setToolbarAtTop(!state.toolbarAtTop) },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    // ---- Floating toolbar ----
                    val dockModifier = if (state.toolbarAtTop) {
                        Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(top = 58.dp)
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(bottom = 8.dp)
                    }
                    FloatingToolbar(
                        state = state,
                        zoom = zoom,
                        collapsed = dockCollapsed,
                        atTop = state.toolbarAtTop,
                        onCollapseChange = { dockCollapsed = it },
                        onSelectTool = vm::setTool,
                        onConfigChange = vm::setToolConfig,
                        onShapeConfigChange = vm::setShapeConfig,
                        onSaveShapePreset = vm::saveShapePreset,
                        onApplyShapePreset = vm::applyShapePreset,
                        onDeleteShapePreset = vm::deleteShapePreset,
                        onImage = { imagePicker.launch(arrayOf("image/*")) },
                        onAddPage = { vm.addPage(state.currentPage) },
                        onDeletePage = { if (state.pages.size > 1) vm.deletePage(state.currentPage) },
                        onTemplate = { templateOpen = true },
                        onDeleteSelection = vm::deleteSelection,
                        onClearSelection = vm::clearSelection,
                        onDuplicateSelection = vm::duplicateSelection,
                        onRecolorSelection = vm::recolorSelection,
                        onSelectionTextCopy = { TextActions.copy(context, vm.selectedElementsText()) },
                        onSelectionTextTranslate = { TextActions.translate(context, vm.selectedElementsText()) },
                        onSelectionTextAsk = if (aiApp != null) {
                            { TextActions.askAi(context, vm.selectedElementsText(), aiApp) }
                        } else null,
                        onSelectionTextShare = { TextActions.share(context, vm.selectedElementsText()) },
                        onToggleFavoriteColor = vm::toggleFavoriteColor,
                        onSavePreset = vm::savePenPreset,
                        onApplyPreset = vm::applyPenPreset,
                        onDeletePreset = vm::deletePenPreset,
                        onToolbarOrderChange = vm::setToolbarTools,
                        onLaserDurationChange = vm::setLaserDuration,
                        modifier = dockModifier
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
    }

    // ---- pages overview pop-up ----

    if (pagesPopupOpen && state.notebook != null) {
        PagesPopupDialog(
            pages = state.pages,
            contents = state.contents,
            versions = state.versions,
            pdfBitmaps = state.bitmaps,
            currentPage = state.currentPage,
            isPdfKind = state.notebook?.kind == "PDF",
            onDismiss = { pagesPopupOpen = false },
            onJumpToPage = ::jumpToPage,
            onAddPage = { vm.addPage(it) },
            onDuplicatePages = { vm.duplicatePages(it) },
            onDeletePages = { vm.deletePages(it) },
            onMovePage = { from, to -> vm.movePage(from, to) },
            renderPdfPage = { pdfIdx, wPx -> vm.renderPdfThumb(pdfIdx, wPx) }
        )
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
                currentWidth = page.width,
                currentHeight = page.height,
                currentBg = page.bgColor,
                isPdfPage = page.pdfPageIndex >= 0,
                onDismiss = { templateOpen = false },
                onSelect = { tpl ->
                    templateOpen = false
                    vm.setTemplate(page.id, tpl)
                },
                onSize = { w, h -> vm.setPaperSize(page.id, w, h) },
                onBgColor = { c -> vm.setPageBgColor(page.id, c) }
            )
        } else {
            templateOpen = false
        }
    }

    if (searchOpen) {
        DocumentSearchSheet(
            onSearch = { q, cb -> vm.searchDocument(q, cb) },
            onHitSelected = { hit ->
                jumpToPage(hit.pageIndex)
                vm.selectSearchHit(hit)
            },
            onDismiss = { searchOpen = false }
        )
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

/**
 * Small semi-transparent page counter floating at the far right of the
 * workspace. It appears while the user flips through pages (current page
 * changes) and fades away after a short pause.
 */
@Composable
private fun PageIndicatorChip(current: Int, total: Int, modifier: Modifier = Modifier) {
    if (total <= 1) return
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(current, total) {
        visible = true
        kotlinx.coroutines.delay(1600)
        visible = false
    }
    val desc = stringResource(R.string.page_of_pages, current, total)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInHorizontally { it / 2 },
        exit = fadeOut() + slideOutHorizontally { it / 2 },
        modifier = modifier
    ) {
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
            border = androidx.compose.foundation.BorderStroke(
                1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            ),
            shadowElevation = 4.dp,
            modifier = Modifier.semantics { contentDescription = desc }
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = current.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.page_of_total, total),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
