package com.nanote.app.learning

import com.nanote.app.data.db.DeckWithCounts
import com.nanote.app.data.db.GlobalCounts
import com.nanote.app.data.db.StudyAttemptEntity
import com.nanote.app.data.db.StudyCardEntity
import com.nanote.app.data.db.StudyCardDao
import com.nanote.app.data.db.StudyDeckDao
import com.nanote.app.data.db.StudyDeckEntity
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Storage layer of the Learning Engine: saves generated questions & cards as
 * editable decks, runs the spaced-repetition scheduler against the Room
 * database and computes study statistics. Purely local — no network, no
 * accounts, no subscriptions.
 */
@Singleton
class StudyRepository @Inject constructor(
    private val deckDao: StudyDeckDao,
    private val cardDao: StudyCardDao,
    private val attemptDao: com.nanote.app.data.db.StudyAttemptDao,
    private val db: com.nanote.app.data.db.AppDatabase
) {

    private val json = Json { ignoreUnknownKeys = true }

    // ---- observation ----

    fun observeDecks(): Flow<List<DeckWithCounts>> =
        deckDao.observeDecks(System.currentTimeMillis())

    fun observeCards(deckId: Long): Flow<List<StudyCardEntity>> =
        cardDao.observeForDeck(deckId)

    suspend fun deck(deckId: Long): StudyDeckEntity? = deckDao.byId(deckId)

    // ---- saving generated material ----

    suspend fun saveDeck(
        title: String,
        sourceType: String,
        sourceName: String,
        notebookId: String?,
        language: String,
        questions: List<GeneratedQuestion>,
        cards: List<GeneratedCard>
    ): Long = db.withTransaction {
        val deckId = deckDao.insert(
            StudyDeckEntity(
                title = title.ifBlank { sourceName.ifBlank { "Study deck" } },
                sourceType = sourceType,
                sourceName = sourceName,
                notebookId = notebookId,
                language = language
            )
        )
        val entities = ArrayList<StudyCardEntity>(questions.size + cards.size)
        for (q in questions) {
            val optionsJson = if (q.kind == QuestionKind.MATCHING && q.pairs.isNotEmpty()) {
                json.encodeToString(
                    ListSerializer(ListSerializer(String.serializer())),
                    q.pairs.map { listOf(it.first, it.second) }
                )
            } else if (q.options.isNotEmpty()) {
                json.encodeToString(ListSerializer(String.serializer()), q.options)
            } else ""
            entities.add(
                StudyCardEntity(
                    deckId = deckId,
                    kind = q.kind.name,
                    front = q.stem,
                    back = answerTextOf(q),
                    optionsJson = optionsJson,
                    correctIndex = q.correctIndex,
                    explanation = q.explanation,
                    factType = q.fact.type.name,
                    difficulty = q.difficulty.name,
                    quality = q.quality,
                    factHash = q.fact.hash,
                    sourceFile = q.fact.source.fileName,
                    sourcePage = q.fact.source.page,
                    sourceNote = q.fact.source.text,
                    language = q.fact.conceptLang
                )
            )
        }
        for (c in cards) {
            entities.add(
                StudyCardEntity(
                    deckId = deckId,
                    kind = "FLASHCARD",
                    front = c.front,
                    back = c.back,
                    explanation = c.fact.source.text,
                    factType = c.fact.type.name,
                    quality = c.quality,
                    factHash = c.fact.hash,
                    sourceFile = c.fact.source.fileName,
                    sourcePage = c.fact.source.page,
                    sourceNote = c.fact.source.text,
                    language = c.fact.conceptLang
                )
            )
        }
        cardDao.insertAll(entities)
        deckId
    }

    private fun answerTextOf(q: GeneratedQuestion): String =
        if (q.correctIndex in q.options.indices) q.options[q.correctIndex] else q.fact.statement

    // ---- editing (mandatory: results are editable before & after saving) ----

    suspend fun updateCard(card: StudyCardEntity) =
        cardDao.update(card.copy(edited = true))

    suspend fun deleteCard(id: Long) = cardDao.delete(id)

    suspend fun renameDeck(id: Long, title: String) = deckDao.rename(id, title)

    /** v2.3.8: live row for a single deck — the browse screen observes it so
     *  an in-place rename is reflected immediately (was a one-shot read). */
    fun observeDeck(id: Long): Flow<StudyDeckEntity?> = deckDao.observeById(id)

    suspend fun deleteDeck(id: Long) = deckDao.delete(id)

    // ---- practice ----

    suspend fun quizCards(deckId: Long, difficulty: String = ""): List<StudyCardEntity> =
        cardDao.quizCards(deckId, difficulty)

    suspend fun dueFlashcards(deckId: Long, limit: Int = 200): List<StudyCardEntity> =
        cardDao.dueFlashcards(deckId, System.currentTimeMillis(), limit)

    suspend fun recordAttempt(
        card: StudyCardEntity,
        sessionId: String,
        selectedIndex: Int,
        correct: Boolean,
        timeMs: Long
    ) {
        // v2.3.8: attempt insert + SM-2 update must be atomic (one transaction).
        db.withTransaction {
            attemptDao.insert(
                StudyAttemptEntity(
                    cardId = card.id,
                    deckId = card.deckId,
                    sessionId = sessionId,
                    selectedIndex = selectedIndex,
                    correct = correct,
                    timeMs = timeMs
                )
            )
            if (correct) {
                val state = LearningScheduler.Sm2State(
                    card.ease, card.intervalDays, card.repetitions, card.lapses,
                    card.timesSeen, card.timesCorrect, card.lastReviewAt, card.dueAt
                )
                val next = LearningScheduler.next(state, LearningScheduler.Grade.GOOD, System.currentTimeMillis())
                cardDao.update(
                    card.copy(
                        timesSeen = next.timesSeen, timesCorrect = next.timesCorrect,
                        dueAt = next.dueAt, lastReviewAt = next.lastReviewAt,
                        ease = next.ease, intervalDays = next.intervalDays, repetitions = next.repetitions
                    )
                )
            } else {
                cardDao.update(card.copy(timesSeen = card.timesSeen + 1))
            }
        }
    }

    /** SM-2 review of a flashcard (Again / Hard / Good / Easy). */
    suspend fun reviewFlashcard(card: StudyCardEntity, grade: LearningScheduler.Grade) {
        val state = LearningScheduler.Sm2State(
            card.ease, card.intervalDays, card.repetitions, card.lapses,
            card.timesSeen, card.timesCorrect, card.lastReviewAt, card.dueAt
        )
        val next = LearningScheduler.next(state, grade, System.currentTimeMillis())
        cardDao.update(
            card.copy(
                ease = next.ease,
                intervalDays = next.intervalDays,
                repetitions = next.repetitions,
                lapses = next.lapses,
                timesSeen = next.timesSeen,
                timesCorrect = next.timesCorrect,
                lastReviewAt = next.lastReviewAt,
                dueAt = next.dueAt
            )
        )
    }

    suspend fun wrongCardsOfSession(sessionId: String): List<StudyCardEntity> =
        cardDao.wrongCardsOfSession(sessionId)

    suspend fun deckAccuracy(deckId: Long): Int =
        (attemptDao.deckAccuracy(deckId) ?: 0.0).toInt()

    // ---- stats ----

    suspend fun globalStats(): GlobalCounts? =
        cardDao.globalStats(System.currentTimeMillis())

    suspend fun usedFactHashes(): Set<String> = cardDao.allFactHashes().toSet()

    // ---- option serialization helpers used by the UI ----

    fun decodeOptions(card: StudyCardEntity): List<String> =
        if (card.optionsJson.isBlank()) emptyList()
        else runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), card.optionsJson)
        }.getOrDefault(emptyList())

    /** MATCHING pairs: list of [left, right] lists → pairs. */
    fun decodePairs(card: StudyCardEntity): List<Pair<String, String>> =
        if (card.optionsJson.isBlank() || card.kind != "MATCHING") emptyList()
        else runCatching {
            json.decodeFromString(
                ListSerializer(ListSerializer(String.serializer())),
                card.optionsJson
            ).mapNotNull { p -> if (p.size >= 2) p[0] to p[1] else null }
        }.getOrDefault(emptyList())
}
