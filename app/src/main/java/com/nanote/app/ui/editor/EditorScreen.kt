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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.offset
import com.nanote.app.domain.Tool
import kotlinx.coroutines.launch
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
    onOpenStudyGenerate: () -> Unit = {},
    vm: EditorViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val textSelection by vm.textSelection.collectAsStateWithLifecycle()
    val ocrState by vm.ocrState.collectAsStateWithLifecycle()
    val ocrPrompt by vm.ocrPrompt.collectAsStateWithLifecycle()
    val saveState by vm.saveState.collectAsStateWithLifecycle()
    val handwritingBusy by vm.handwritingBusy.collectAsStateWithLifecycle()
    val pendingImages by vm.pendingImages.collectAsStateWithLifecycle()
    val autoPlacedImageId by vm.autoPlacedImageId.collectAsStateWithLifecycle()

    // NaNote Translation Engine — floating popup over the document.
    com.nanote.app.ui.translation.TranslationPopupHost(
        coordinator = vm.translation,
        onInsertIntoNote = vm::insertTranslationIntoNote
    )

    val settingsVm: SettingsViewModel = hiltViewModel()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val zoom = remember { ZoomState() }
    // Must match the canvas layout: PAGED mode lays the pages out side by side
    // (a vertical-only layout here made every animated page jump scroll to a
    // meaningless position in horizontal mode).
    val layout = remember(state.pages, state.pageMode) {
        PageLayoutInfo(state.pages, horizontal = state.pageMode == "PAGED")
    }

    var renameOpen by remember { mutableStateOf(false) }
    var templateOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var pagesPopupOpen by remember { mutableStateOf(false) }
    // Tablets: pages are shown in a dockable sidebar instead of the pop-up.
    var pagesSidebarOpen by remember { mutableStateOf(false) }
    val wideScreen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    var dockCollapsed by remember { mutableStateOf(false) }
    var newTextAt by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
    var editPair by remember { mutableStateOf<Pair<String, TextDto>?>(null) }
    // Inline text editor session (null = closed).
    var textSession by remember { mutableStateOf<TextEditSession?>(null) }

    /** Opens the inline editor for a (new or existing) text element at (x, y). */
    fun startTextSession(pageId: String, x: Float, y: Float, width: Float? = null) {
        val st = vm.state.value
        val page = st.pages.firstOrNull { it.id == pageId } ?: return
        val content = st.contents[pageId]
        // Tap on an existing text element edits it (locked ones are selected instead).
        val hit = content?.texts?.lastOrNull { t ->
            val bb = com.nanote.app.ink.SelectionGeometry.textBBox(t)
            x >= bb[0] && x <= bb[2] && y >= bb[1] && y <= bb[3]
        }
        if (hit != null) {
            if (hit.locked) {
                vm.clearSelection()
                vm.selectLockedText(pageId, hit.id)
            } else {
                textSession = TextEditSession(
                    pageId, hit, hit,
                    androidx.compose.ui.text.input.TextFieldValue(hit.text, androidx.compose.ui.text.TextRange(hit.text.length))
                )
            }
            return
        }
        val w = (width ?: (page.width * 0.55f)).coerceIn(120f, (page.width - x - 16f).coerceAtLeast(120f))
        val dto = com.nanote.app.domain.TextDto(
            id = java.util.UUID.randomUUID().toString(),
            x = x, y = y, text = "", color = 0xFF0F172A, size = 16f, width = w
        )
        textSession = TextEditSession(pageId, null, dto, androidx.compose.ui.text.input.TextFieldValue(""))
    }

    fun commitTextSession() {
        val s = textSession ?: return
        textSession = null
        vm.commitText(s.pageId, s.original, s.current)
    }
    // Recognized handwriting waiting for the user's confirmation (pageId to text).
    var handwritingResult by remember { mutableStateOf<Pair<String, String>?>(null) }
    var recognizing by remember { mutableStateOf(false) }
    // Image tool state.
    var imageSourceOpen by remember { mutableStateOf(false) }
    var imagePanelOpen by remember { mutableStateOf(false) }
    var cropBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var cropTarget by remember { mutableStateOf<com.nanote.app.domain.ImageDto?>(null) }

    // An image that was just auto-placed gets selected + its settings panel
    // opens immediately (opacity / border / crop live on the page).
    androidx.compose.runtime.LaunchedEffect(autoPlacedImageId) {
        val id = autoPlacedImageId ?: return@LaunchedEffect
        val s = vm.state.value
        if (s.selection == setOf(id)) {
            vm.beginImageEdit()
            imagePanelOpen = true
            vm.consumeAutoPlacedImage()
        }
    }

    val failedMsg = stringResource(R.string.failed)
    val savedMsg = stringResource(R.string.saved)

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
            onTap = { pageId, x, y -> startTextSession(pageId, x, y) },
            onTextDrag = { pageId, x, y, w -> startTextSession(pageId, x, y, w) },
            onCanvasTouch = { if (textSession != null) commitTextSession() },
            onCanvasInput = vm::onCanvasInput,
            onPageTurn = vm::turnPage,
            onLassoTap = { p, x, y ->
                // A tap on a locked image selects it (so it can be unlocked);
                // any other tap just clears the selection.
                if (!vm.tapSelectLocked(p, x, y)) vm.clearSelection()
            },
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
            laserClear = vm::laserClear,
            strokeStraighten = vm::strokeStraighten,
            lassoFromPoints = vm::selectWithPolygon,
            selectionTransformBegin = vm::beginSelectionTransform,
            selectionRotateBegin = vm::beginSelectionRotation,
            selectionResize = vm::selectionResize,
            selectionRotate = vm::selectionRotate,
            selectionTransformEnd = vm::endSelectionTransform,
            placeBegin = vm::placeBegin,
            placeMove = vm::placeMove,
            placeEnd = vm::placeEnd
        )
    }

    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Send the current selection (text boxes or handwriting via on-device OCR)
    // to the study generator.
    fun studySelection() {
        scope.launch {
            val text = vm.studySelectionText()
            if (text.isNullOrBlank()) {
                android.widget.Toast.makeText(
                    context, context.getString(R.string.study_selection_empty),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                com.nanote.app.learning.StudyInputBuffer.pushText(text, state.notebook?.title)
                onOpenStudyGenerate()
            }
        }
    }
    fun convertHandwriting() {
        val pageId = state.selectedPageId ?: return
        recognizing = true
        scope.launch {
            val text = vm.recognizeSelectionHandwriting()
            recognizing = false
            if (text.isNullOrBlank()) {
                Toast.makeText(context, context.getString(R.string.handwriting_unrecognized), Toast.LENGTH_SHORT).show()
            } else {
                handwritingResult = pageId to text
            }
        }
    }

    // Image sources: gallery (multi-select), camera, clipboard; plus the
    // replace-image picker. Picked images are queued and placed on the canvas.
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> vm.importImages(uris) }
    var cameraUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) cameraUri?.let { vm.importImages(listOf(it)) }
        cameraUri = null
    }
    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::replaceSelectedImage)
    }
    fun launchCamera() {
        // v2.3.8: the whole launch can fail (no camera app, FileProvider issues,
        // security exceptions) — recover by dropping the pending URI and telling
        // the user instead of crashing.
        runCatching {
            val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
            val file = java.io.File(dir, "shot_${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            cameraUri = uri
            cameraPicker.launch(uri)
        }.onFailure {
            cameraUri = null
            Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
        }
    }

    fun exportsDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        uri?.let {
            vm.savePdfTo(it, exportsDir()) { ok ->
                Toast.makeText(
                    context,
                    if (ok) savedMsg else failedMsg,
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

    /** Animated jump to a page using the configured transition style. */
    var pendingScroll by remember { mutableStateOf<PageScrollRequest?>(null) }
    var scrollSeq by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var pageFade by androidx.compose.runtime.mutableFloatStateOf(0f)
    fun jumpToPage(index: Int) {
        vm.setCurrentPage(index)
        scrollSeq++
        pendingScroll = PageScrollRequest(index, state.transition, state.transitionMs, scrollSeq)
    }
    // A new request cancels a running transition (LaunchedEffect restart), and
    // the finally guarantees the fade scrim is cleared even on cancellation.
    androidx.compose.runtime.LaunchedEffect(pendingScroll) {
        val req = pendingScroll ?: return@LaunchedEffect
        val horizontal = layout.horizontal
        val x = (if (horizontal) layout.leftOfIndex(req.index) else 0f) - 10f
        val y = (if (horizontal) 0f else layout.topOfIndex(req.index)) - 10f
        try {
            zoom.smoothScrollTo(x.coerceAtLeast(0f), y.coerceAtLeast(0f), req.style, req.ms, fade = { pageFade = it })
        } finally {
            pageFade = 0f
        }
    }

    // Page turns requested by the quick bar, the keyboard and the stylus
    // buttons — the view model asks, this effect turns it into the animated
    // transition (and scrolls the canvas to the target page).
    androidx.compose.runtime.LaunchedEffect(state.navRequest) {
        val req = state.navRequest ?: return@LaunchedEffect
        vm.clearNavRequest()
        if (state.pages.indices.contains(req.target)) jumpToPage(req.target)
    }

    // Switching the page layout re-anchors the view on the current page.
    androidx.compose.runtime.LaunchedEffect(state.pageMode) {
        if (state.notebook != null && state.pages.isNotEmpty()) {
            jumpToPage(state.currentPage.coerceIn(0, state.pages.lastIndex))
        }
    }

    // AI assistant chosen by the user
    // Stylus barrel buttons (detected from the raw Android events).
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.nanote.app.input.StylusInputMonitor.buttonEvents.collect { ev ->
            val action = when (ev.kind) {
                com.nanote.app.input.StylusButtonKind.PRIMARY ->
                    if (ev.press == com.nanote.app.input.StylusButtonPressType.DOUBLE) state.stylus.doublePressAction
                    else state.stylus.primaryAction
                com.nanote.app.input.StylusButtonKind.SECONDARY -> state.stylus.secondaryAction
            }
            vm.executeStylusAction(action)
        }
    }

    // One-shot requests raised by stylus button actions (zoom, tool settings).
    var toolSettingsRequest by androidx.compose.runtime.mutableIntStateOf(0)
    val stylusTrigger by vm.stylusActionTrigger.collectAsStateWithLifecycle()
    val stylusHostView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.LaunchedEffect(stylusTrigger) {
        val trig = stylusTrigger ?: return@LaunchedEffect
        when {
            trig == "TOOL_SETTINGS" -> {
                dockCollapsed = false
                toolSettingsRequest++
            }
            trig.startsWith("ZOOM:") -> {
                val factor = trig.removePrefix("ZOOM:").toFloatOrNull() ?: return@LaunchedEffect
                zoom.zoomBy(
                    factor,
                    androidx.compose.ui.geometry.Offset(
                        stylusHostView.width / 2f,
                        stylusHostView.height / 2f
                    )
                )
            }
        }
        vm.consumeStylusActionTrigger()
    }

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
                // ---- Canvas workspace (+ optional pages sidebar on tablets) ----
                Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    zoom.flingEnabled = state.flingEnabled
                    NoteCanvas(
                        state = state,
                        zoom = zoom,
                        stylusOnly = settings.stylusOnly,
                        live = vm.live,
                        pageMode = state.pageMode,
                        fingerAction = state.stylus.fingerAction,
                        palmRejection = state.stylus.palmRejection,
                        textSelectionActive = textSelection != null,
                        callbacks = callbacks,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Inline text editor (positioned on the text element).
                    textSession?.let { session ->
                        TextObjectEditor(
                            session = session,
                            zoom = zoom,
                            pageTop = layout.topOf(session.pageId) ?: 0f,
                            pageLeft = layout.leftOf(session.pageId) ?: 0f,
                            onSession = { textSession = it },
                            onDone = { commitTextSession() }
                        )
                    }

                    // Image appearance panel (single selected image).
                    if (imagePanelOpen) {
                        val img = vm.selectedImage()
                        if (img != null) {
                            ImageSettingsPanel(
                                image = img,
                                onChange = { newImg -> vm.updateSelectedImage { _ -> newImg } },
                                onClose = {
                                    imagePanelOpen = false
                                    vm.endImageEdit()
                                },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp)
                            )
                        } else {
                            imagePanelOpen = false
                        }
                    }

                    // Pending image placement banner.
                    if (pendingImages.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(bottom = 96.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Text(
                                    stringResource(R.string.place_image_hint, pendingImages.size),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                androidx.compose.material3.TextButton(onClick = vm::cancelPlacement) {
                                    Text(stringResource(R.string.cancel))
                                }
                            }
                        }
                    }

                    // ---- Lasso selection context bar (above the selection) ----
                    SelectionContextLayer(
                        state = state,
                        layout = layout,
                        zoom = zoom,
                        handwritingBusy = recognizing || handwritingBusy,
                        askAiAvailable = aiApp != null,
                        onDuplicate = vm::duplicateSelection,
                        onCopy = { vm.copySelection() },
                        onCut = vm::cutSelection,
                        onPaste = { vm.pasteClipboard() },
                        onDelete = vm::deleteSelection,
                        onGroup = vm::groupSelection,
                        onUngroup = vm::ungroupSelection,
                        onToFront = { vm.reorderSelection(true) },
                        onToBack = { vm.reorderSelection(false) },
                        onRecolor = vm::recolorSelection,
                        onConvertHandwriting = ::convertHandwriting,
                        onCopyText = { TextActions.copy(context, vm.selectedElementsText()) },
                        onTranslate = { vm.translateSelection() },
                        onStudy = { studySelection() },
                        onAskAi = if (aiApp != null) {
                            { TextActions.askAi(context, vm.selectedElementsText(), aiApp) }
                        } else null,
                        onShare = { TextActions.share(context, vm.selectedElementsText()) },
                        onDismiss = vm::clearSelection,
                        onPasteWithoutSelection = { vm.pasteClipboard() },
                        canConvertHandwriting = vm.selectionHasHandwriting() && vm.handwritingRecognitionAvailable(),
                        onCropImage = {
                            val img = vm.selectedImage() ?: return@SelectionContextLayer
                            cropTarget = img
                            scope.launch { cropBitmap = vm.decodeImageForEdit(img.path) }
                        },
                        onImageAppearance = {
                            vm.beginImageEdit()
                            imagePanelOpen = true
                        },
                        onReplaceImage = { replacePicker.launch(arrayOf("image/*")) },
                        onToggleLockImage = vm::toggleLockSelection,
                        selectionLocked = vm.selectionHasLocked()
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
                        onTranslate = { vm.translateSelection() },
                        onStudy = { studySelection() },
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
                        onOpenPages = { if (wideScreen) pagesSidebarOpen = !pagesSidebarOpen else pagesPopupOpen = true },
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

                    // Transition fade scrim (FADE style).
                    if (pageFade > 0f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background.copy(alpha = pageFade))
                        )
                    }

                    // ---- Quick page navigation bar (auto-hides with the setting) ----
                    if (state.quickNav && state.pages.size > 1) {
                        QuickNavBar(
                            currentPage = state.currentPage,
                            pageCount = state.pages.size,
                            onTurn = vm::turnPage,
                            onJump = ::jumpToPage,
                            thumb = { pageIdx ->
                                val page = state.pages.getOrNull(pageIdx) ?: return@QuickNavBar
                                PageThumb(
                                    page = page,
                                    content = state.contents[page.id] ?: com.nanote.app.domain.PageContentDto.EMPTY,
                                    version = state.versions[page.id] ?: 0L,
                                    pdfBitmap = state.bitmaps[page.id],
                                    highlight = true,
                                    elevated = false,
                                    renderPdfPage = { pdfIdx, wPx -> vm.renderPdfThumb(pdfIdx, wPx) },
                                    modifier = Modifier.width(96.dp)
                                )
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(bottom = if (state.toolbarAtTop) 12.dp else 72.dp)
                        )
                    }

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
                        settingsRequest = toolSettingsRequest,
                        onCollapseChange = { dockCollapsed = it },
                        onSelectTool = vm::setTool,
                        onConfigChange = vm::setToolConfig,
                        onEraserSizeChange = vm::setEraserSize,
                        onShapeConfigChange = vm::setShapeConfig,
                        onSaveShapePreset = vm::saveShapePreset,
                        onApplyShapePreset = vm::applyShapePreset,
                        onDeleteShapePreset = vm::deleteShapePreset,
                        onImage = { imageSourceOpen = true },
                        onAddPage = { vm.addPage(state.currentPage) },
                        onDeletePage = { if (state.pages.size > 1) vm.deletePage(state.currentPage) },
                        onTemplate = { templateOpen = true },
                        onDeleteSelection = vm::deleteSelection,
                        onClearSelection = vm::clearSelection,
                        onDuplicateSelection = vm::duplicateSelection,
                        onRecolorSelection = vm::recolorSelection,
                        onSelectionTextCopy = { TextActions.copy(context, vm.selectedElementsText()) },
                        onSelectionTextTranslate = { vm.translateSelection() },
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
                        onLaserStyleChange = vm::setLaserStyle,
                        onLaserTrailChange = vm::setLaserTrailDp,
                        onLaserFadeChange = vm::setLaserFadeMs,
                        onLassoSettingsChange = vm::updateLassoSettings,
                        onFingerModeChange = { mode -> vm.updateStylus { it.copy(fingerAction = mode) } },
                        onHighlighterStraight = vm::setHighlighterStraight,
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
                androidx.compose.animation.AnimatedVisibility(
                    visible = pagesSidebarOpen && state.notebook != null,
                    enter = androidx.compose.animation.slideInHorizontally(animationSpec = androidx.compose.animation.core.tween(com.nanote.app.ui.theme.Motion.Emphasized, easing = com.nanote.app.ui.theme.Motion.EmphasizedEasing)) { it } + androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.slideOutHorizontally(animationSpec = androidx.compose.animation.core.tween(com.nanote.app.ui.theme.Motion.Normal, easing = com.nanote.app.ui.theme.Motion.Accelerate)) { it } + androidx.compose.animation.fadeOut()
                ) {
                    PagesSidebar(
                        pages = state.pages,
                        contents = state.contents,
                        versions = state.versions,
                        pdfBitmaps = state.bitmaps,
                        currentPage = state.currentPage,
                        isPdfKind = state.notebook?.kind == "PDF",
                        onJumpToPage = ::jumpToPage,
                        onAddPage = { vm.addPage(it) },
                        onDeletePage = { if (state.pages.size > 1) vm.deletePage(it) },
                        onDuplicatePage = { vm.duplicatePage(it) },
                        onMovePage = { from, to -> vm.movePage(from, to) },
                        renderPdfPage = { pdfIdx, wPx -> vm.renderPdfThumb(pdfIdx, wPx) },
                        onDismiss = { pagesSidebarOpen = false }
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

    if (imageSourceOpen) {
        ImageSourceSheet(
            onDismiss = { imageSourceOpen = false },
            onGallery = { imageSourceOpen = false; imagePicker.launch("image/*") },
            onCamera = { imageSourceOpen = false; launchCamera() },
            onClipboard = {
                imageSourceOpen = false
                if (!vm.importClipboardImage(context)) {
                    Toast.makeText(context, context.getString(R.string.clipboard_no_image), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    cropTarget?.let { target ->
        if (cropBitmap != null) {
            ImageCropDialog(
                image = target,
                bitmap = cropBitmap,
                onDismiss = { cropTarget = null; cropBitmap = null },
                onApply = { crop ->
                    // v2.3.8: the selection may have changed while the dialog was
                    // open — only apply the crop while the image is still selected.
                    if (vm.selectedImage()?.id == target.id) {
                        vm.beginImageEdit()
                        vm.updateSelectedImage { it.copy(crop = crop) }
                        vm.endImageEdit()
                    }
                    cropTarget = null
                    cropBitmap = null
                }
            )
        }
    }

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

    // Handwriting → text: the recognized text is editable and the original
    // strokes stay untouched until the user confirms.
    handwritingResult?.let { (pageId, text) ->
        val bb = remember(text) { vm.selectionBounds() }
        val page = state.pages.firstOrNull { it.id == pageId }
        TextElementDialog(
            initial = null,
            prefill = text,
            onDismiss = { handwritingResult = null },
            onSave = { t, color, size ->
                val x = (bb?.get(0) ?: 40f).coerceAtLeast(8f)
                val y = (bb?.get(3) ?: 60f) + 8f
                val width = page?.let { (it.width - x - 20f).coerceAtLeast(120f) } ?: 300f
                if (y + size * 2f < (page?.height ?: Float.MAX_VALUE)) {
                    vm.addText(pageId, x, y, t, color, size, width)
                } else {
                    vm.addText(pageId, x, ((bb?.get(1) ?: 20f) - size * 1.6f).coerceAtLeast(8f), t, color, size, width)
                }
                handwritingResult = null
            }
        )
    }
}

/** One animated page-scroll request — [seq] makes repeats re-trigger the effect. */
private data class PageScrollRequest(val index: Int, val style: String, val ms: Int, val seq: Int)

/**
 * Positions the selection context bar right above the selection box (or
 * below it when the box touches the top bar). Also offers a paste button
 * when nothing is selected but the clipboard holds elements.
 */
@Composable
private fun SelectionContextLayer(
    state: EditorUiState,
    layout: PageLayoutInfo,
    zoom: ZoomState,
    handwritingBusy: Boolean,
    askAiAvailable: Boolean,
    onDuplicate: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    onToFront: () -> Unit,
    onToBack: () -> Unit,
    onRecolor: (Long) -> Unit,
    onConvertHandwriting: () -> Unit,
    onCopyText: () -> Unit,
    onTranslate: () -> Unit,
    onStudy: (() -> Unit)? = null,
    onAskAi: (() -> Unit)?,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    onPasteWithoutSelection: () -> Unit,
    canConvertHandwriting: Boolean,
    onCropImage: () -> Unit,
    onImageAppearance: () -> Unit,
    onReplaceImage: () -> Unit,
    onToggleLockImage: () -> Unit,
    selectionLocked: Boolean
) {
    val pid = state.selectedPageId
    val content = pid?.let { state.contents[it] }
    val sel = state.selection
    if (pid == null || content == null || sel.isEmpty()) {
        if (state.hasClipboard && state.tool == Tool.LASSO) {
            Box(Modifier.fillMaxSize()) {
                var barWidth by remember { mutableStateOf(0) }
                SelectionContextBar(
                    actions = SelectionActions(false, false, false, false, true),
                    onDuplicate = onDuplicate, onCopy = onCopy, onCut = onCut, onPaste = onPasteWithoutSelection,
                    onDelete = onDelete, onGroup = onGroup, onUngroup = onUngroup, onToFront = onToFront,
                    onToBack = onToBack, onRecolor = onRecolor, onConvertHandwriting = onConvertHandwriting,
                    onCopyText = onCopyText, onTranslate = onTranslate, onStudy = onStudy, onAskAi = onAskAi, onShare = onShare,
                    onDismiss = onDismiss,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 96.dp)
                        .onSizeChanged { barWidth = it.width }
                )
            }
        }
        return
    }
    val bb = remember(sel, content, state.versions[pid]) {
        com.nanote.app.ink.SelectionGeometry.selectionBBox(content, sel)
    } ?: return
    val grouped = remember(sel, content) {
        val bundles = ArrayList<String>()
        content.strokes.forEach { if (it.id in sel) bundles += it.bundle }
        content.texts.forEach { if (it.id in sel) bundles += it.bundle }
        content.images.forEach { if (it.id in sel) bundles += it.bundle }
        bundles.isNotEmpty() && bundles.all { it.isNotEmpty() && it == bundles[0] }
    }
    val hasText = content.texts.any { it.id in sel }
    val canConvert = canConvertHandwriting
    val selectedImage = if (sel.size == 1) content.images.firstOrNull { it.id in sel } else null
    var barWidth by remember { mutableStateOf(0) }
    var barHeight by remember { mutableStateOf(0) }
    val top = layout.topOf(pid) ?: 0f
    val left = layout.leftOf(pid) ?: 0f
    // content (page-local) → screen
    val sx = { x: Float -> (x + left) * zoom.scale + zoom.offset.x }
    val sy = { y: Float -> (y + top) * zoom.scale + zoom.offset.y }
    val boxLeft = sx(bb[0]); val boxRight = sx(bb[2])
    val boxTop = sy(bb[1]); val boxBottom = sy(bb[3])
    val placeBelow = boxTop - barHeight - 52f < 0f
    val y = if (placeBelow) boxBottom + 14f else boxTop - barHeight - 14f - 30f * zoom.scale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxW = with(LocalDensity.current) { maxWidth.toPx() }
        val centerX = ((boxLeft + boxRight) / 2f - barWidth / 2f)
            .coerceIn(8f, (maxW - barWidth - 8f).coerceAtLeast(8f))
        SelectionContextBar(
            actions = SelectionActions(
                canGroup = sel.size >= 2 && !grouped,
                canUngroup = grouped,
                canConvertHandwriting = canConvert,
                hasText = hasText,
                canPaste = state.hasClipboard,
                handwritingBusy = handwritingBusy,
                askAiAvailable = askAiAvailable,
                imageSelected = selectedImage != null,
                imageLocked = selectionLocked
            ),
            onCropImage = onCropImage,
            onImageAppearance = onImageAppearance,
            onReplaceImage = onReplaceImage,
            onToggleLockImage = onToggleLockImage,
            onDuplicate = onDuplicate, onCopy = onCopy, onCut = onCut, onPaste = onPaste,
            onDelete = onDelete, onGroup = onGroup, onUngroup = onUngroup, onToFront = onToFront,
            onToBack = onToBack, onRecolor = onRecolor, onConvertHandwriting = onConvertHandwriting,
            onCopyText = onCopyText, onTranslate = onTranslate, onStudy = onStudy, onAskAi = onAskAi, onShare = onShare,
            onDismiss = onDismiss,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(centerX.toInt(), y.toInt().coerceAtLeast(52)) }
                .onSizeChanged { barWidth = it.width; barHeight = it.height }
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
