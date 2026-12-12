package com.nanote.app.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanote.app.data.db.StudyCardEntity
import com.nanote.app.data.db.StudyDeckEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

enum class PracticeMode { INSTANT, EXAM }

data class PracticeUiState(
    val deck: StudyDeckEntity? = null,
    val queue: List<StudyCardEntity> = emptyList(),
    val index: Int = 0,
    val selectedIndex: Int = -1,
    val revealed: Boolean = false,
    val mode: PracticeMode = PracticeMode.INSTANT,
    val timerOn: Boolean = false,
    val finished: Boolean = false,
    val sessionId: String = "",
    val answers: List<PracticeAnswer> = emptyList(),
    val startedAt: Long = 0,
    val elapsedMs: Long = 0,
    val deckAccuracy: Int = 0
) {
    val current: StudyCardEntity? get() = queue.getOrNull(index)
    val total: Int get() = queue.size
    val answered: Int get() = answers.size
    val correctCount: Int get() = answers.count { it.correct }
    val scorePercent: Int get() =
        if (answers.isEmpty()) 0 else (correctCount * 100 / answers.size)
    val wrongAnswers: List<PracticeAnswer> get() = answers.filter { !it.correct }
}

data class PracticeAnswer(
    val card: StudyCardEntity,
    val selectedIndex: Int,
    val correct: Boolean,
    val timeMs: Long
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val repo: StudyRepository
) : ViewModel() {

    private val _state = MutableStateFlow(PracticeUiState())
    val state: StateFlow<PracticeUiState> = _state.asStateFlow()

    private var questionShownAt = 0L

    fun load(deckId: Long) {
        viewModelScope.launch {
            val deck = withContext(Dispatchers.IO) { repo.deck(deckId) }
            val accuracy = withContext(Dispatchers.IO) { repo.deckAccuracy(deckId) }
            // v2.3.8: keep an in-progress session when the same deck is reloaded
            // (e.g. re-entering Practice) instead of wiping the queue/answers.
            _state.value =
                if (_state.value.deck?.id == deckId &&
                    (_state.value.queue.isNotEmpty() || _state.value.answers.isNotEmpty())
                ) {
                    _state.value.copy(deck = deck, deckAccuracy = accuracy)
                } else {
                    PracticeUiState(deck = deck, deckAccuracy = accuracy)
                }
        }
    }

    fun setMode(m: PracticeMode) = update { it.copy(mode = m) }
    fun setTimer(v: Boolean) = update { it.copy(timerOn = v) }

    fun start() {
        val deckId = _state.value.deck?.id ?: return
        viewModelScope.launch {
            val cards = withContext(Dispatchers.IO) { repo.quizCards(deckId) }
            questionShownAt = System.currentTimeMillis()
            update {
                it.copy(
                    queue = cards.shuffled(),
                    index = 0, selectedIndex = -1, revealed = false,
                    finished = cards.isEmpty(),
                    sessionId = UUID.randomUUID().toString(),
                    answers = emptyList(),
                    startedAt = System.currentTimeMillis(),
                    elapsedMs = 0
                )
            }
        }
    }

    fun selectOption(i: Int) {
        val s = _state.value
        val card = s.current ?: return
        if (s.revealed || s.selectedIndex >= 0) return
        val correct = i == card.correctIndex
        update { it.copy(selectedIndex = i, revealed = s.mode == PracticeMode.INSTANT) }
        val timeMs = System.currentTimeMillis() - questionShownAt
        val answer = PracticeAnswer(card, i, correct, timeMs)
        update { it.copy(answers = it.answers + answer) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.recordAttempt(card, s.sessionId, i, correct, timeMs)
            }
        }
    }

    /** SHORT_ANSWER self-grading. */
    fun selfGrade(knewIt: Boolean) {
        val s = _state.value
        val card = s.current ?: return
        if (s.revealed) return
        val timeMs = System.currentTimeMillis() - questionShownAt
        update { it.copy(revealed = true, selectedIndex = if (knewIt) 0 else 1) }
        val answer = PracticeAnswer(card, if (knewIt) 0 else -1, knewIt, timeMs)
        update { it.copy(answers = it.answers + answer) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.recordAttempt(card, s.sessionId, if (knewIt) 0 else -1, knewIt, timeMs) }
        }
    }

    fun revealShortAnswer() {
        update { it.copy(revealed = true) }
    }

    fun next() {
        val s = _state.value
        if (s.selectedIndex < 0 && s.current?.kind != "SHORT_ANSWER" && s.current?.kind != "MATCHING") return
        if (s.index + 1 >= s.queue.size) {
            finish()
            return
        }
        questionShownAt = System.currentTimeMillis()
        update { it.copy(index = s.index + 1, selectedIndex = -1, revealed = false) }
    }

    fun finish() {
        update {
            it.copy(finished = true, elapsedMs = System.currentTimeMillis() - it.startedAt)
        }
    }

    fun retakeAll() = start()

    fun retakeWrong() {
        val s = _state.value
        val wrong = s.wrongAnswers.map { it.card }
        if (wrong.isEmpty()) return
        questionShownAt = System.currentTimeMillis()
        update {
            it.copy(
                queue = wrong, index = 0, selectedIndex = -1, revealed = false,
                finished = false, answers = emptyList(),
                sessionId = UUID.randomUUID().toString(),
                startedAt = System.currentTimeMillis()
            )
        }
    }

    fun tick() {
        update { it.copy(elapsedMs = System.currentTimeMillis() - it.startedAt) }
    }

    /** v2.3.0: edits a card in place (persisted + reflected in the queue). */
    fun updateCard(card: StudyCardEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.updateCard(card) }
            update { st ->
                st.copy(
                    queue = st.queue.map { if (it.id == card.id) card else it },
                    answers = st.answers.map { if (it.card.id == card.id) it.copy(card = card) else it }
                )
            }
        }
    }

    private inline fun update(block: (PracticeUiState) -> PracticeUiState) {
        _state.value = block(_state.value)
    }
}

// ======================================================================
// Flashcard review (SM-2)
// ======================================================================

data class FlashcardUiState(
    val deck: StudyDeckEntity? = null,
    val queue: List<StudyCardEntity> = emptyList(),
    val index: Int = 0,
    val showingBack: Boolean = false,
    val finished: Boolean = false,
    val reviewedCount: Int = 0,
    val againCount: Int = 0,
    val goodCount: Int = 0,
    val previews: Map<LearningScheduler.Grade, String> = emptyMap(),
    val deckStats: LearningScheduler.Stats? = null
) {
    val current: StudyCardEntity? get() = queue.getOrNull(index)
    val remaining: Int get() = queue.size - index
}

@HiltViewModel
class FlashcardReviewViewModel @Inject constructor(
    private val repo: StudyRepository
) : ViewModel() {

    private val _state = MutableStateFlow(FlashcardUiState())
    val state: StateFlow<FlashcardUiState> = _state.asStateFlow()

    fun load(deckId: Long) {
        viewModelScope.launch {
            val deck = withContext(Dispatchers.IO) { repo.deck(deckId) }
            // v2.3.8: keep the in-progress review session when the same deck reloads.
            _state.value =
                if (_state.value.deck?.id == deckId && _state.value.queue.isNotEmpty()) {
                    _state.value.copy(deck = deck)
                } else {
                    FlashcardUiState(deck = deck)
                }
        }
    }

    fun start() {
        val deckId = _state.value.deck?.id ?: return
        viewModelScope.launch {
            val cards = withContext(Dispatchers.IO) { repo.dueFlashcards(deckId) }
            _state.value = FlashcardUiState(deck = _state.value.deck, queue = cards, finished = cards.isEmpty())
            refreshPreviews()
        }
    }

    fun flip() = update { it.copy(showingBack = !it.showingBack) }

    // v2.3.8: re-entrancy guard — while a review write is still in flight, extra
    // taps on the grade buttons must be ignored (a double-tap used to advance
    // and record the same card twice).
    @Volatile private var gradingInFlight = false

    fun grade(g: LearningScheduler.Grade) {
        val s = _state.value
        val card = s.current ?: return
        if (gradingInFlight) return
        gradingInFlight = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repo.reviewFlashcard(card, g) }
                val idx = s.index + 1
                update {
                    it.copy(
                        index = idx,
                        showingBack = false,
                        finished = idx >= it.queue.size,
                        reviewedCount = s.reviewedCount + 1,
                        againCount = s.againCount + if (g == LearningScheduler.Grade.AGAIN) 1 else 0,
                        goodCount = s.goodCount + if (g >= LearningScheduler.Grade.GOOD) 1 else 0
                    )
                }
            } finally {
                gradingInFlight = false
            }
            refreshPreviews()
        }
    }

    /** v2.3.0: edits a card in place (persisted + reflected in the queue). */
    fun updateCard(card: StudyCardEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.updateCard(card) }
            update { st -> st.copy(queue = st.queue.map { if (it.id == card.id) card else it }) }
        }
    }

    private fun refreshPreviews() {
        val s = _state.value
        val card = s.current ?: return
        val state = LearningScheduler.Sm2State(
            card.ease, card.intervalDays, card.repetitions, card.lapses,
            card.timesSeen, card.timesCorrect, card.lastReviewAt, card.dueAt
        )
        update {
            it.copy(
                previews = mapOf(
                    LearningScheduler.Grade.AGAIN to LearningScheduler.preview(state, LearningScheduler.Grade.AGAIN),
                    LearningScheduler.Grade.HARD to LearningScheduler.preview(state, LearningScheduler.Grade.HARD),
                    LearningScheduler.Grade.GOOD to LearningScheduler.preview(state, LearningScheduler.Grade.GOOD),
                    LearningScheduler.Grade.EASY to LearningScheduler.preview(state, LearningScheduler.Grade.EASY)
                )
            )
        }
    }

    private inline fun update(block: (FlashcardUiState) -> FlashcardUiState) {
        _state.value = block(_state.value)
    }
}

// ======================================================================
// Engine self-test
// ======================================================================

@HiltViewModel
class SelfTestViewModel @Inject constructor() : ViewModel() {

    private val _report = MutableStateFlow<SelfTestReport?>(null)
    val report: StateFlow<SelfTestReport?> = _report.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    fun run() {
        if (_running.value) return
        _running.value = true
        _report.value = null
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { SelfTest().run() }
            _report.value = r
            _running.value = false
        }
    }
}
