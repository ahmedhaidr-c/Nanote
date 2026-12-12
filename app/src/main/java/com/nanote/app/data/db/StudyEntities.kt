package com.nanote.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Study decks & cards of the NaNote Learning Engine. A deck is one saved
 * "Generate Study Materials" result (questions and/or flashcards) with full
 * source traceability: file name, page number and the original sentence.
 */
@Entity(tableName = "study_decks")
data class StudyDeckEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val sourceType: String,          // NOTE / PDF / DOCX / PPTX / TXT / TEXT / SELECTION
    val sourceName: String,          // notebook or file title
    val notebookId: String? = null,   // origin notebook (jump back to source)
    val language: String = "en",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "study_cards",
    foreignKeys = [
        ForeignKey(
            entity = StudyDeckEntity::class,
            parentColumns = ["id"],
            childColumns = ["deckId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("deckId"), Index("dueAt")]
)
data class StudyCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deckId: Long,
    val kind: String,                 // MCQ / EXCEPT / TRUE_FALSE / FILL_BLANK / SHORT_ANSWER / MATCHING / SCENARIO / FLASHCARD
    val front: String,
    val back: String,                 // flashcard back / short-answer expected answer
    val optionsJson: String = "",   // MCQ-style options (JSON array), MATCHING pairs (JSON array of pairs)
    val correctIndex: Int = -1,
    val explanation: String = "",
    val factType: String = "",
    val difficulty: String = "MEDIUM",
    val quality: Int = 0,
    val factHash: String = "",
    val sourceFile: String = "",
    val sourcePage: Int = -1,
    val sourceNote: String = "",     // original sentence (traceability)
    val language: String = "en",
    // SM-2 spaced repetition state
    val ease: Double = 2.5,
    val intervalDays: Double = 0.0,
    val repetitions: Int = 0,
    val lapses: Int = 0,
    val dueAt: Long = 0,
    val lastReviewAt: Long = 0,
    val timesSeen: Int = 0,
    val timesCorrect: Int = 0,
    val suspended: Boolean = false,
    val edited: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isFlashcard: Boolean get() = kind == "FLASHCARD"
    val isQuiz: Boolean get() = kind != "FLASHCARD"
    val mastered: Boolean get() = intervalDays >= 21.0
}

@Entity(
    tableName = "study_attempts",
    foreignKeys = [
        ForeignKey(
            entity = StudyCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["cardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cardId"), Index("sessionId")]
)
data class StudyAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val deckId: Long,
    val sessionId: String = "",
    val selectedIndex: Int = -1,
    val correct: Boolean = false,
    val timeMs: Long = 0,
    val at: Long = System.currentTimeMillis()
)

/** Deck row + aggregate counts for the deck list (single query). */
data class DeckWithCounts(
    val id: Long,
    val title: String,
    val sourceType: String,
    val sourceName: String,
    val notebookId: String?,
    val language: String,
    val createdAt: Long,
    val cardCount: Int,
    val flashcardCount: Int,
    val quizCount: Int,
    val dueCount: Int,
    val masteredCount: Int
)

@Dao
interface StudyDeckDao {
    @Query(
        """SELECT d.id, d.title, d.sourceType, d.sourceName, d.notebookId, d.language, d.createdAt,
        (SELECT COUNT(*) FROM study_cards c WHERE c.deckId = d.id) AS cardCount,
        (SELECT COUNT(*) FROM study_cards c WHERE c.deckId = d.id AND c.kind = 'FLASHCARD') AS flashcardCount,
        (SELECT COUNT(*) FROM study_cards c WHERE c.deckId = d.id AND c.kind != 'FLASHCARD') AS quizCount,
        (SELECT COUNT(*) FROM study_cards c WHERE c.deckId = d.id AND c.dueAt <= :now AND c.suspended = 0) AS dueCount,
        (SELECT COUNT(*) FROM study_cards c WHERE c.deckId = d.id AND c.intervalDays >= 21.0) AS masteredCount
        FROM study_decks d ORDER BY d.createdAt DESC"""
    )
    fun observeDecks(now: Long): Flow<List<DeckWithCounts>>

    @Query("SELECT * FROM study_decks WHERE id = :id")
    suspend fun byId(id: Long): StudyDeckEntity?

    /** v2.3.8: reactive single-deck row — a rename is reflected live in the
     *  browse screen (the old one-shot query kept the stale title). */
    @Query("SELECT * FROM study_decks WHERE id = :id")
    fun observeById(id: Long): Flow<StudyDeckEntity?>

    @Query("SELECT COUNT(*) FROM study_decks")
    suspend fun count(): Int

    @Insert
    suspend fun insert(deck: StudyDeckEntity): Long

    @Query("UPDATE study_decks SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("DELETE FROM study_decks WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface StudyCardDao {
    @Query("SELECT * FROM study_cards WHERE deckId = :deckId ORDER BY id ASC")
    fun observeForDeck(deckId: Long): Flow<List<StudyCardEntity>>

    @Query("SELECT * FROM study_cards WHERE deckId = :deckId ORDER BY id ASC")
    suspend fun forDeck(deckId: Long): List<StudyCardEntity>

    @Query("SELECT * FROM study_cards WHERE id = :id")
    suspend fun byId(id: Long): StudyCardEntity?

    @Query(
        "SELECT * FROM study_cards WHERE deckId = :deckId AND kind != 'FLASHCARD' AND suspended = 0 " +
            "AND (:difficulty = '' OR difficulty = :difficulty) ORDER BY id ASC"
    )
    suspend fun quizCards(deckId: Long, difficulty: String): List<StudyCardEntity>

    @Query(
        "SELECT * FROM study_cards WHERE deckId = :deckId AND kind = 'FLASHCARD' AND suspended = 0 " +
            "AND dueAt <= :now ORDER BY dueAt ASC LIMIT :limit"
    )
    suspend fun dueFlashcards(deckId: Long, now: Long, limit: Int): List<StudyCardEntity>

    @Insert
    suspend fun insertAll(cards: List<StudyCardEntity>): List<Long>

    @Update
    suspend fun update(card: StudyCardEntity)

    @Query("DELETE FROM study_cards WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM study_cards WHERE deckId = :deckId")
    suspend fun deleteForDeck(deckId: Long)

    @Query("SELECT factHash FROM study_cards WHERE factHash != ''")
    suspend fun allFactHashes(): List<String>

    @Query(
        "SELECT COUNT(*) AS total, " +
            "SUM(CASE WHEN intervalDays >= 21.0 THEN 1 ELSE 0 END) AS matured, " +
            "SUM(CASE WHEN dueAt <= :now AND repetitions > 0 THEN 1 ELSE 0 END) AS due, " +
            "SUM(CASE WHEN lapses >= 2 THEN 1 ELSE 0 END) AS hard " +
            "FROM study_cards WHERE suspended = 0"
    )
    suspend fun globalStats(now: Long): GlobalCounts?

    /** Cards answered wrong in a practice session (for the review-wrong flow). */
    @Query(
        "SELECT c.* FROM study_cards c JOIN study_attempts a ON a.cardId = c.id " +
            "WHERE a.sessionId = :sessionId AND a.correct = 0 GROUP BY c.id ORDER BY c.id"
    )
    suspend fun wrongCardsOfSession(sessionId: String): List<StudyCardEntity>
}

/** Aggregate row of [StudyCardDao.globalStats]. */
data class GlobalCounts(
    val total: Int,
    val matured: Int,
    val due: Int,
    val hard: Int
)

@Dao
interface StudyAttemptDao {
    @Insert
    suspend fun insert(attempt: StudyAttemptEntity): Long

    @Query("SELECT * FROM study_attempts WHERE sessionId = :sessionId ORDER BY at ASC")
    suspend fun forSession(sessionId: String): List<StudyAttemptEntity>

    @Query(
        "SELECT SUM(correct) * 100.0 / COUNT(*) FROM study_attempts WHERE deckId = :deckId AND selectedIndex >= 0"
    )
    suspend fun deckAccuracy(deckId: Long): Double?

    @Query("DELETE FROM study_attempts WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)
}

/** Adds the study tables (decks / cards / attempts) — user data is untouched. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS study_decks (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            title TEXT NOT NULL,
            sourceType TEXT NOT NULL,
            sourceName TEXT NOT NULL,
            notebookId TEXT,
            language TEXT NOT NULL DEFAULT 'en',
            createdAt INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS study_cards (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            deckId INTEGER NOT NULL,
            kind TEXT NOT NULL,
            front TEXT NOT NULL,
            back TEXT NOT NULL,
            optionsJson TEXT NOT NULL DEFAULT '',
            correctIndex INTEGER NOT NULL DEFAULT -1,
            explanation TEXT NOT NULL DEFAULT '',
            factType TEXT NOT NULL DEFAULT '',
            difficulty TEXT NOT NULL DEFAULT 'MEDIUM',
            quality INTEGER NOT NULL DEFAULT 0,
            factHash TEXT NOT NULL DEFAULT '',
            sourceFile TEXT NOT NULL DEFAULT '',
            sourcePage INTEGER NOT NULL DEFAULT -1,
            sourceNote TEXT NOT NULL DEFAULT '',
            language TEXT NOT NULL DEFAULT 'en',
            ease REAL NOT NULL DEFAULT 2.5,
            intervalDays REAL NOT NULL DEFAULT 0,
            repetitions INTEGER NOT NULL DEFAULT 0,
            lapses INTEGER NOT NULL DEFAULT 0,
            dueAt INTEGER NOT NULL DEFAULT 0,
            lastReviewAt INTEGER NOT NULL DEFAULT 0,
            timesSeen INTEGER NOT NULL DEFAULT 0,
            timesCorrect INTEGER NOT NULL DEFAULT 0,
            suspended INTEGER NOT NULL DEFAULT 0,
            edited INTEGER NOT NULL DEFAULT 0,
            createdAt INTEGER NOT NULL DEFAULT 0,
            FOREIGN KEY(deckId) REFERENCES study_decks(id) ON DELETE CASCADE)"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_study_cards_deckId ON study_cards(deckId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_study_cards_dueAt ON study_cards(dueAt)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS study_attempts (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            cardId INTEGER NOT NULL,
            deckId INTEGER NOT NULL,
            sessionId TEXT NOT NULL DEFAULT '',
            selectedIndex INTEGER NOT NULL DEFAULT -1,
            correct INTEGER NOT NULL DEFAULT 0,
            timeMs INTEGER NOT NULL DEFAULT 0,
            at INTEGER NOT NULL DEFAULT 0,
            FOREIGN KEY(cardId) REFERENCES study_cards(id) ON DELETE CASCADE)"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_study_attempts_cardId ON study_attempts(cardId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_study_attempts_sessionId ON study_attempts(sessionId)")
    }
}
