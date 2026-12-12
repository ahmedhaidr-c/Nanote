package com.nanote.app.learning

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanote.app.data.LibraryRepository
import com.nanote.app.data.db.DeckWithCounts
import com.nanote.app.data.db.GlobalCounts
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.data.db.StudyCardEntity
import com.nanote.app.data.db.StudyDeckEntity
import com.nanote.app.util.runCatchingCancellable
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Hand-off buffer for the Generate screen (no nav-arg limits): an editor text
 * selection, an existing notebook/PDF picked in the Study hub, or an imported
 * document file. Exactly one source is queued at a time.
 */
object StudyInputBuffer {
    data class PendingSource(
        val text: String? = null,
        val title: String? = null,
        /** Notebook id preselected in the Study hub (NOTE or PDF kind). */
        val notebookId: String? = null,
        val isPdf: Boolean = false,
        /** Document (pdf/docx/pptx/txt) uri picked from storage. */
        val fileUri: Uri? = null
    )

    @Volatile private var pending: PendingSource? = null

    fun pushText(text: String, title: String? = null) {
        pending = PendingSource(text = text, title = title)
    }

    fun pushNotebook(id: String, isPdf: Boolean) {
        pending = PendingSource(notebookId = id, isPdf = isPdf)
    }

    fun pushFile(uri: Uri) {
        pending = PendingSource(fileUri = uri)
    }

    fun pop(): PendingSource? = pending.also { pending = null }
}

enum class GeneratePhase { SOURCE, ANALYZING, ANALYZED, GENERATING, RESULTS, SAVING }
enum class SourceTab { NOTE, PDF, FILE, TEXT }

data class GenerateUiState(
    val phase: GeneratePhase = GeneratePhase.SOURCE,
    val sourceTab: SourceTab = SourceTab.NOTE,
    val notes: List<NotebookEntity> = emptyList(),
    val pdfs: List<NotebookEntity> = emptyList(),
    val selectedNotebookId: String? = null,
    val importedUri: Uri? = null,
    val importedName: String? = null,
    val pastedText: String = "",
    val includeHandwriting: Boolean = false,
    val useOcr: Boolean = true,
    val busy: Boolean = false,
    val progressPercent: Int = -1,
    val error: String? = null,
    val scannedDetected: Boolean = false,
    val extracted: DocumentExtractor.ExtractedDoc? = null,
    val analysis: AnalysisResult? = null,
    // generation options
    val maxQuestions: Int = 20,
    val maxFlashcards: Int = 30,
    val kinds: Set<QuestionKind> = setOf(QuestionKind.MCQ),
    val difficulties: Set<Difficulty> = setOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD),
    val languageMode: LanguageMode = LanguageMode.AUTO,
    val focus: FocusMode = FocusMode.ENTIRE,
    val selectedPages: Set<Int> = emptySet(),
    val includeNeedsReview: Boolean = false,
    // v2.3.0: hybrid engine — Enhanced Online mode + offline fallback flag
    val enhancedOnline: Boolean = false,
    val onlineFallback: Boolean = false,
    // results (editable before saving)
    val questions: List<GeneratedQuestion> = emptyList(),
    val cards: List<GeneratedCard> = emptyList(),
    val excludedQuestions: Set<Int> = emptySet(),
    val excludedCards: Set<Int> = emptySet()
) {
    val selectedNotebook: NotebookEntity?
        get() = (notes + pdfs).firstOrNull { it.id == selectedNotebookId }
}

@HiltViewModel
class GenerateViewModel @Inject constructor(
    private val extractor: DocumentExtractor,
    private val engine: LearningEngine,
    private val repo: StudyRepository,
    private val library: LibraryRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _state = MutableStateFlow(GenerateUiState())
    val state: StateFlow<GenerateUiState> = _state.asStateFlow()

    private var job: Job? = null

    /** v2.3.0: optional online knowledge / verification layer (term-level only). */
    private val online by lazy { OnlineKnowledgeEngine(context) }

    init {
        viewModelScope.launch {
            library.observeNotebooks().collect { nbs ->
                _state.value = _state.value.copy(
                    notes = nbs.filter { it.kind == "NOTE" },
                    pdfs = nbs.filter { it.kind == "PDF" }
                )
            }
        }
    }

    fun setTab(tab: SourceTab) = _state.update { it.copy(sourceTab = tab, error = null) }

    fun selectNotebook(id: String?) = _state.update { it.copy(selectedNotebookId = id, error = null) }

    fun setPastedText(text: String) = _state.update { it.copy(pastedText = text) }

    fun setImportedFile(uri: Uri?, name: String?) =
        _state.update { it.copy(importedUri = uri, importedName = name, error = null, selectedNotebookId = null) }

    fun setHandwriting(v: Boolean) = _state.update { it.copy(includeHandwriting = v) }
    fun setOcr(v: Boolean) = _state.update { it.copy(useOcr = v) }

    fun setMaxQuestions(n: Int) = _state.update { it.copy(maxQuestions = n.coerceIn(5, 60)) }
    fun setMaxFlashcards(n: Int) = _state.update { it.copy(maxFlashcards = n.coerceIn(5, 80)) }
    fun toggleKind(k: QuestionKind) = _state.update {
        val next = if (k in it.kinds) it.kinds - k else it.kinds + k
        it.copy(kinds = if (next.isEmpty()) setOf(k) else next)
    }
    fun toggleDifficulty(d: Difficulty) = _state.update {
        val next = if (d in it.difficulties) it.difficulties - d else it.difficulties + d
        it.copy(difficulties = if (next.isEmpty()) setOf(d) else next)
    }
    fun setLanguage(m: LanguageMode) = _state.update { it.copy(languageMode = m) }
    fun setFocus(f: FocusMode) = _state.update { it.copy(focus = f) }
    fun setNeedsReview(v: Boolean) = _state.update { it.copy(includeNeedsReview = v) }
    fun setEnhancedOnline(v: Boolean) = _state.update { it.copy(enhancedOnline = v) }
    fun togglePage(page: Int) = _state.update {
        val next = if (page in it.selectedPages) it.selectedPages - page else it.selectedPages + page
        it.copy(selectedPages = next)
    }

    /**
     * Picks up whatever the Study hub / editor queued: a text selection, a
     * preselected notebook (note or PDF) or an imported file — and starts the
     * analysis immediately so the user lands directly on the analysis screen.
     */
    fun loadPendingSelection() {
        val pending = StudyInputBuffer.pop() ?: return
        pending.text?.let { text ->
            _state.update {
                it.copy(sourceTab = SourceTab.TEXT, pastedText = text, error = null)
            }
            analyze()
            return
        }
        pending.notebookId?.let { id ->
            _state.update {
                it.copy(
                    sourceTab = if (pending.isPdf) SourceTab.PDF else SourceTab.NOTE,
                    selectedNotebookId = id,
                    error = null
                )
            }
            analyze()
            return
        }
        pending.fileUri?.let { uri ->
            setImportedFile(uri, null)
            analyze()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.update {
            it.copy(
                busy = false, progressPercent = -1,
                phase = if (it.analysis != null) GeneratePhase.ANALYZED else GeneratePhase.SOURCE
            )
        }
        // Drop the cached local copy of an imported PDF (no longer needed).\n        _state.value.extracted?.file?.takeIf { it.absolutePath.contains("study_") }?.delete()
    }

    /** Phase 1: extract + clean + analyze (background, cancellable, progress). */
    fun analyze() {
        val s = _state.value
        if (s.busy) return
        job?.cancel()
        _state.update { it.copy(busy = true, error = null, progressPercent = 0, phase = GeneratePhase.ANALYZING, scannedDetected = false) }
        job = viewModelScope.launch {
            try {
                val base = withContext(Dispatchers.IO) {
                    extractDoc(s) ?: throw IllegalStateException("EMPTY")
                }
                // v2.3.8: audit fix — the OCR result used to be discarded, so
                // a scanned PDF was analyzed from its (mostly empty) raw text.
                // Use the OCR'd document when OCR succeeds, keep the raw one
                // when it does not, and report the scanned flag below from
                // whichever document is actually analyzed.
                val doc = if (base.isScanned && s.useOcr && base.sourceKind == SourceKind.PDF) {
                    _state.update { it.copy(progressPercent = 10) }
                    ocrDoc(base) ?: base
                } else {
                    base
                }
                _state.update { it.copy(scannedDetected = doc.isScanned) }
                val text = doc.pages.sumOf { it.second.length }
                if (text < 60) {
                    _state.update { it.copy(busy = false, phase = GeneratePhase.SOURCE, error = "NO_TEXT") }
                    return@launch
                }
                _state.update { it.copy(progressPercent = 25) }
                val analysis = withContext(Dispatchers.Default) {
                    engine.analyze(doc) { p -> _state.update { st -> st.copy(progressPercent = 25 + p.percent * 3 / 4) } }
                }
                _state.update {
                    it.copy(
                        busy = false, progressPercent = -1, phase = GeneratePhase.ANALYZED,
                        extracted = doc, analysis = analysis
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, phase = GeneratePhase.SOURCE, error = e.message ?: "ERROR") }
            }
        }
    }

    private suspend fun extractDoc(s: GenerateUiState): DocumentExtractor.ExtractedDoc? {
        return when (s.sourceTab) {
            SourceTab.NOTE -> s.selectedNotebookId?.let { id ->
                extractor.fromNotebook(id, s.includeHandwriting) { d, t ->
                    _state.update { it.copy(progressPercent = (d * 20 / t.coerceAtLeast(1))) }
                }
            }
            SourceTab.PDF -> s.selectedNotebookId?.let { id ->
                extractor.fromPdfNotebook(id) { d, t ->
                    _state.update { it.copy(progressPercent = (d * 20 / t.coerceAtLeast(1))) }
                }
            }
            SourceTab.FILE -> s.importedUri?.let { uri ->
                extractor.fromUri(uri, s.importedName) { d, t ->
                    _state.update { it.copy(progressPercent = (d * 20 / t.coerceAtLeast(1))) }
                }
            }
            SourceTab.TEXT -> {
                val text = s.pastedText.ifBlank { return null }
                extractor.fromPastedText(text, s.importedName ?: "Pasted text")
            }
        }
    }

    private suspend fun ocrDoc(base: DocumentExtractor.ExtractedDoc): DocumentExtractor.ExtractedDoc? {
        // Prefer the local copy the extractor kept; fall back to the stored PDF
        // when the document comes from a notebook (never a stale selection).
        val file = base.file ?: base.notebookId?.let { id ->
            _state.value.pdfs.find { it.id == id }?.let { library.pdfFileFor(it) }
        }
        if (file == null || !file.exists() || !base.isScanned) return base
        _state.update { it.copy(busy = true, progressPercent = 8) }
        val doc = extractor.ocrScannedPdf(base, file) { d, t ->
            _state.update { it.copy(progressPercent = 8 + d * 12 / t.coerceAtLeast(1)) }
        }
        _state.update { it.copy(scannedDetected = doc.isScanned) }
        return doc
    }

    private fun optionsFor(s: GenerateUiState): GenerationOptions = GenerationOptions(
        maxQuestions = s.maxQuestions,
        maxFlashcards = s.maxFlashcards,
        questionKinds = s.kinds,
        difficulties = s.difficulties,
        language = s.languageMode,
        focus = s.focus,
        selectedPages = s.selectedPages,
        includeNeedsReview = s.includeNeedsReview
    )

    fun generateQuestions() {
        val s = _state.value
        val analysis = s.analysis ?: return
        job?.cancel()
        _state.update { it.copy(busy = true, phase = GeneratePhase.GENERATING, error = null, progressPercent = 0) }
        job = viewModelScope.launch {
            try {
                val used = withContext(Dispatchers.IO) { repo.usedFactHashes() }
                val generated = withContext(Dispatchers.Default) {
                    engine.generateQuestions(analysis, optionsFor(s).copy(avoidDuplicatesOf = used)) { p ->
                        _state.update { st -> st.copy(progressPercent = p.percent) }
                    }
                }
                // v2.3.0: optional scientific verification (Enhanced Online mode).
                val questions = if (s.enhancedOnline) verifyQuestions(generated) else generated
                _state.update {
                    it.copy(busy = false, progressPercent = -1, phase = GeneratePhase.RESULTS,
                        questions = questions, cards = emptyList(),
                        excludedQuestions = emptySet(), excludedCards = emptySet())
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, phase = GeneratePhase.ANALYZED, error = e.message) }
            }
        }
    }

    fun generateFlashcards() {
        val s = _state.value
        val analysis = s.analysis ?: return
        job?.cancel()
        _state.update { it.copy(busy = true, phase = GeneratePhase.GENERATING, error = null, progressPercent = 0) }
        job = viewModelScope.launch {
            try {
                val used = withContext(Dispatchers.IO) { repo.usedFactHashes() }
                val generated = withContext(Dispatchers.Default) {
                    engine.generateFlashcards(analysis, optionsFor(s).copy(avoidDuplicatesOf = used)) { p ->
                        _state.update { st -> st.copy(progressPercent = p.percent) }
                    }
                }
                val cards = if (s.enhancedOnline) verifyCards(generated) else generated
                _state.update {
                    it.copy(busy = false, progressPercent = -1, phase = GeneratePhase.RESULTS,
                        cards = cards, questions = emptyList(),
                        excludedQuestions = emptySet(), excludedCards = emptySet())
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, phase = GeneratePhase.ANALYZED, error = e.message) }
            }
        }
    }

    // ---- v2.3.0: Enhanced Online mode (scientific verification) ----

    /** Max items verified per run (bounds latency and request count). */
    private val verifyCap = 24

    private suspend fun verifyQuestions(list: List<GeneratedQuestion>): List<GeneratedQuestion> {
        if (list.isEmpty()) return list
        if (!runCatchingCancellable { online.isReachable() }.getOrDefault(false)) { // v2.3.8: cancellation-safe (was runCatching)
            // Dual-mode spec: with no connection, fall back to the fully
            // offline engine — generation is never blocked.
            _state.update { it.copy(onlineFallback = true) }
            return list
        }
        _state.update { it.copy(onlineFallback = false) }
        val capped = minOf(list.size, verifyCap)
        return list.mapIndexed { i, q ->
            if (i >= capped) q
            else {
                _state.update { st -> st.copy(progressPercent = (i + 1) * 100 / capped) }
                val v = runCatchingCancellable { online.verify(q.fact.statement, q.fact.concept) }.getOrNull()
                if (v != null) q.copy(verification = v) else q
            }
        }
    }

    private suspend fun verifyCards(list: List<GeneratedCard>): List<GeneratedCard> {
        if (list.isEmpty()) return list
        if (!runCatchingCancellable { online.isReachable() }.getOrDefault(false)) { // v2.3.8: cancellation-safe (was runCatching)
            _state.update { it.copy(onlineFallback = true) }
            return list
        }
        _state.update { it.copy(onlineFallback = false) }
        val capped = minOf(list.size, verifyCap)
        return list.mapIndexed { i, c ->
            if (i >= capped) c
            else {
                _state.update { st -> st.copy(progressPercent = (i + 1) * 100 / capped) }
                val v = runCatchingCancellable { online.verify(c.fact.statement, c.fact.concept) }.getOrNull()
                if (v != null) c.copy(verification = v) else c
            }
        }
    }

    // ---- edit & review results before saving ----

    fun updateQuestion(index: Int, q: GeneratedQuestion) = _state.update {
        if (index !in it.questions.indices) it
        else it.copy(questions = it.questions.toMutableList().also { list -> list[index] = q })
    }

    fun updateCard(index: Int, c: GeneratedCard) = _state.update {
        if (index !in it.cards.indices) it
        else it.copy(cards = it.cards.toMutableList().also { list -> list[index] = c })
    }

    fun toggleQuestionExcluded(index: Int) = _state.update {
        val next = if (index in it.excludedQuestions) it.excludedQuestions - index else it.excludedQuestions + index
        it.copy(excludedQuestions = next)
    }

    fun toggleCardExcluded(index: Int) = _state.update {
        val next = if (index in it.excludedCards) it.excludedCards - index else it.excludedCards + index
        it.copy(excludedCards = next)
    }

    fun removeQuestion(index: Int) = _state.update {
        if (index !in it.questions.indices) it
        else it.copy(
            questions = it.questions.filterIndexed { i, _ -> i != index },
            excludedQuestions = it.excludedQuestions.mapNotNull { e -> when { e == index -> null; e > index -> e - 1; else -> e } }.toSet()
        )
    }

    fun removeCard(index: Int) = _state.update {
        if (index !in it.cards.indices) it
        else it.copy(
            cards = it.cards.filterIndexed { i, _ -> i != index },
            excludedCards = it.excludedCards.mapNotNull { e -> when { e == index -> null; e > index -> e - 1; else -> e } }.toSet()
        )
    }

    fun reset() {
        job?.cancel()
        // v2.3.8: drop the cached study_ import too (was only done in cancel).
        _state.value.extracted?.file?.takeIf { it.absolutePath.contains("study_") }?.delete()
        _state.update {
            GenerateUiState(
                notes = it.notes, pdfs = it.pdfs,
                kinds = it.kinds, difficulties = it.difficulties,
                maxQuestions = it.maxQuestions, maxFlashcards = it.maxFlashcards,
                enhancedOnline = it.enhancedOnline
            )
        }
    }

    fun backToSource() {
        job?.cancel()
        // v2.3.8: drop the cached study_ import too (was only done in cancel).
        _state.value.extracted?.file?.takeIf { it.absolutePath.contains("study_") }?.delete()
        _state.update { it.copy(phase = GeneratePhase.SOURCE, analysis = null, extracted = null, questions = emptyList(), cards = emptyList(), error = null) }
    }

    fun backToOptions() {
        _state.update { it.copy(phase = GeneratePhase.ANALYZED, questions = emptyList(), cards = emptyList()) }
    }

    /** Saves the current (edited) results as a new deck; returns its id. */
    fun saveDeck(title: String, onSaved: (Long) -> Unit) {
        val s = _state.value
        val doc = s.extracted ?: return
        _state.update { it.copy(phase = GeneratePhase.SAVING) }
        viewModelScope.launch {
            try {
                val qs = s.questions.filterIndexed { i, _ -> i !in s.excludedQuestions }
                val cs = s.cards.filterIndexed { i, _ -> i !in s.excludedCards }
                val lang = when (s.languageMode) {
                    LanguageMode.EN -> "en"
                    LanguageMode.AR -> "ar"
                    else -> s.analysis?.language ?: "en"
                }
                val id = withContext(Dispatchers.IO) {
                    repo.saveDeck(
                        title = title,
                        sourceType = doc.sourceKind,
                        sourceName = doc.sourceName,
                        notebookId = when (doc.sourceKind) {
                            SourceKind.NOTE, SourceKind.PDF -> s.selectedNotebookId
                            else -> null
                        },
                        language = lang,
                        questions = qs,
                        cards = cs
                    )
                }
                _state.update { it.copy(phase = GeneratePhase.RESULTS) }
                onSaved(id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(phase = GeneratePhase.RESULTS, error = e.message) }
            }
        }
    }

    // v2.3.8: the hand-rolled MutableStateFlow.update extension that used to
    // live at the bottom of this class was removed in favour of the standard
    // kotlinx.coroutines.flow.update — an atomic compareAndSet loop, so a
    // background progress update can no longer be lost to a concurrent
    // setter racing the same state snapshot.
}

// ======================================================================
// Study home (decks list + statistics)
// ======================================================================

@HiltViewModel
class StudyHomeViewModel @Inject constructor(
    private val repo: StudyRepository,
    private val library: LibraryRepository
) : ViewModel() {

    val decks: StateFlow<List<DeckWithCounts>> = repo.observeDecks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Notebooks of the workspace, split by kind — the study source picker. */
    val sources: StateFlow<Pair<List<NotebookEntity>, List<NotebookEntity>>> =
        library.observeNotebooks()
            .map { nbs ->
                nbs.filter { it.kind == "NOTE" }.sortedByDescending { it.updatedAt } to
                    nbs.filter { it.kind == "PDF" }.sortedByDescending { it.updatedAt }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<NotebookEntity>() to emptyList<NotebookEntity>())

    private val _stats = MutableStateFlow<GlobalCounts?>(null)
    val stats: StateFlow<GlobalCounts?> = _stats.asStateFlow()

    init {
        refreshStats()
    }

    fun refreshStats() {
        viewModelScope.launch {
            _stats.value = withContext(Dispatchers.IO) { repo.globalStats() }
        }
    }

    fun deleteDeck(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.deleteDeck(id) }
            refreshStats()
        }
    }
}

// ======================================================================
// Browse & edit a deck
// ======================================================================

@HiltViewModel
class BrowseDeckViewModel @Inject constructor(
    private val repo: StudyRepository
) : ViewModel() {

    val deckId = MutableStateFlow(-1L)

    val deck: StateFlow<StudyDeckEntity?> = deckId
        .flatMapLatest { id ->
            // v2.3.8: observe the row reactively — the old one-shot
            // repo.deck() kept the stale title after an in-place rename.
            if (id > 0) repo.observeDeck(id) else flowOf<StudyDeckEntity?>(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val cards: StateFlow<List<StudyCardEntity>> = deckId
        .flatMapLatest { id ->
            if (id > 0) repo.observeCards(id) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateCard(card: StudyCardEntity) {
        viewModelScope.launch { withContext(Dispatchers.IO) { repo.updateCard(card) } }
    }

    fun deleteCard(id: Long) {
        viewModelScope.launch { withContext(Dispatchers.IO) { repo.deleteCard(id) } }
    }

    fun renameDeck(title: String) {
        val id = deckId.value
        if (id > 0) viewModelScope.launch { withContext(Dispatchers.IO) { repo.renameDeck(id, title) } }
    }

    fun deleteDeck(onDone: () -> Unit) {
        val id = deckId.value
        if (id > 0) viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.deleteDeck(id) }
            onDone()
        }
    }
}
