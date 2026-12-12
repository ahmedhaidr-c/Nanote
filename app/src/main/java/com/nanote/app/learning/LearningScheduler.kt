package com.nanote.app.learning

/**
 * Spaced Repetition scheduler (SM-2 family) for flashcard review.
 * Supports Again / Hard / Good / Easy, tracks ease factor, interval,
 * repetitions, lapses, mastery level and the next due date — fully local.
 */
object LearningScheduler {

    enum class Grade { AGAIN, HARD, GOOD, EASY }

    /** Review state kept per flashcard (mirrored in the Room entity). */
    data class Sm2State(
        val ease: Double = 2.5,
        val intervalDays: Double = 0.0,
        val repetitions: Int = 0,
        val lapses: Int = 0,
        val timesSeen: Int = 0,
        val timesCorrect: Int = 0,
        val lastReviewAt: Long = 0,
        val dueAt: Long = 0
    )

    private const val MIN_EASE = 1.3
    private const val MAX_EASE = 2.8
    private const val DAY_MS = 24 * 60 * 60 * 1000.0
    private const val TEN_MIN_MS = 10L * 60 * 1000

    /** Applies [grade] to [state] at time [now] and returns the new state. */
    fun next(state: Sm2State, grade: Grade, now: Long): Sm2State {
        var ease = state.ease
        var interval = state.intervalDays
        var reps = state.repetitions
        var lapses = state.lapses
        when (grade) {
            Grade.AGAIN -> {
                reps = 0
                interval = 0.0
                lapses += 1
                ease -= 0.20
            }
            Grade.HARD -> {
                interval = if (state.repetitions == 0) 1.0 else maxOf(1.0, interval * 1.2)
                reps += 1
                ease -= 0.15
            }
            Grade.GOOD -> {
                interval = when (state.repetitions) {
                    0 -> 1.0
                    1 -> 6.0
                    else -> interval * ease
                }
                reps += 1
            }
            Grade.EASY -> {
                interval = when (state.repetitions) {
                    0 -> 4.0
                    1 -> 8.0
                    else -> interval * ease * 1.3
                }
                reps += 1
                ease += 0.15
            }
        }
        ease = ease.coerceIn(MIN_EASE, MAX_EASE)
        if (interval > 365.0) interval = 365.0
        val due = if (grade == Grade.AGAIN) now + TEN_MIN_MS
        else now + (interval * DAY_MS).toLong()
        return state.copy(
            ease = ease,
            intervalDays = interval,
            repetitions = reps,
            lapses = lapses,
            timesSeen = state.timesSeen + 1,
            timesCorrect = state.timesCorrect + if (grade == Grade.AGAIN) 0 else 1,
            lastReviewAt = now,
            dueAt = due
        )
    }

    /** Short preview of what each grade would do (for the review buttons). */
    fun preview(state: Sm2State, grade: Grade): String {
        val next = next(state, grade, 0L)
        return when (grade) {
            Grade.AGAIN -> "10m"
            else -> when {
                next.intervalDays < 1.0 -> "<1d"
                next.intervalDays < 30.0 -> "${next.intervalDays.toInt()}d"
                else -> "${(next.intervalDays / 30.0).toInt()}mo"
            }
        }
    }

    /** Mastery classification for the statistics screens. */
    enum class Mastery { NEW, LEARNING, YOUNG, MATURE }

    fun masteryOf(state: Sm2State): Mastery = when {
        state.repetitions == 0 -> Mastery.NEW
        state.intervalDays >= 21.0 -> Mastery.MATURE
        state.intervalDays >= 4.0 -> Mastery.YOUNG
        else -> Mastery.LEARNING
    }

    // v2.3.8: drop the repetitions == 0 special case — it made lapsed cards
    // (AGAIN resets repetitions to 0 but schedules them +10 min) instantly due
    // again. A card is due exactly when dueAt has passed (new cards have
    // dueAt == 0 and stay due as before).
    fun isDue(state: Sm2State, now: Long): Boolean = state.dueAt <= now

    /** Retention statistics over a set of states. */
    data class Stats(
        val total: Int,
        val newCards: Int,
        val due: Int,
        val matured: Int,
        val hard: Int,
        val correctRate: Float
    )

    fun stats(states: List<Sm2State>, now: Long): Stats {
        var newCards = 0
        var due = 0
        var matured = 0
        var hard = 0
        var seen = 0
        var correct = 0
        for (s in states) {
            when (masteryOf(s)) {
                Mastery.NEW -> newCards++
                Mastery.MATURE -> matured++
                else -> {}
            }
            if (s.dueAt in 1L..now) due++
            if (s.lapses >= 2) hard++
            if (s.timesSeen > 0) {
                seen++
                correct += s.timesCorrect
            }
        }
        return Stats(
            total = states.size,
            newCards = newCards,
            due = due,
            matured = matured,
            hard = hard,
            correctRate = if (seen == 0) 0f else correct.toFloat() / states.sumOf { it.timesSeen }.coerceAtLeast(1)
        )
    }
}
