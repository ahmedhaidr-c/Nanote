package com.nanote.app.input

import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * TEMPORARY input diagnostic system (v2.3.7) — used to prove exactly what the
 * pen input pipeline does while the user writes.
 *
 * Records a bounded ring buffer of what the canvas gesture handler received:
 * event type, pointer id, tool type, pressure, the active editor tool, the
 * stroke state, plus anomaly detections (MOVE gaps, unexpected cancellations,
 * lost pointer ids, dropped consumed events). Everything lives in memory
 * only — nothing is written to disk, and with [enabled] = false the cost is
 * a single volatile read per call (effectively free).
 *
 * Toggle it from the stylus test screen (Settings → Stylus → Test screen →
 * "Input diagnostics"). Share the summary straight from there.
 */
object InputEventLogger {

    /** Master switch — default OFF so normal writing never pays for logging. */
    @Volatile var enabled: Boolean = false

    private const val CAPACITY = 512

    private val buffer = ArrayDeque<String>(CAPACITY)
    private val lock = Any()

    // ---- counters (reset with the log) ----
    @Volatile private var received = 0L      // events handed to the gesture handler
    @Volatile private var processed = 0L     // events that produced ink / pan / erase
    @Volatile private var dropped = 0L        // events skipped (consumed, no active pointer…)
    @Volatile private var cancels = 0L        // all-pointers-gone terminations
    @Volatile private var moveGaps = 0L       // MOVE pauses > GAP_WARN_MS while pressed
    @Volatile private var maxMoveGapMs = 0L
    @Volatile private var lastMoveAt = 0L
    @Volatile private var gestureStartAt = 0L
    @Volatile private var lastPointerId = -1L

    /** A pause longer than this while the pen is still down is suspicious. */
    const val GAP_WARN_MS = 120L

    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private fun ts(): String = timeFmt.format(Date(System.currentTimeMillis()))

    private fun add(line: String) {
        synchronized(lock) {
            if (buffer.size >= CAPACITY) buffer.removeFirst()
            buffer.addLast(line)
        }
    }

    // ---------------------------------------------------------------- API

    fun clear() {
        synchronized(lock) { buffer.clear() }
        received = 0; processed = 0; dropped = 0; cancels = 0
        moveGaps = 0; maxMoveGapMs = 0; lastMoveAt = 0
        gestureStartAt = 0; lastPointerId = -1
    }

    /** The ring buffer (oldest first), for the diagnostics screen. */
    fun snapshot(): List<String> = synchronized(lock) { buffer.toList() }

    /** One-line counters for the diagnostics header. */
    fun summary(): String =
        "received=$received processed=$processed dropped=$dropped cancels=$cancels " +
            "moveGaps=$moveGaps maxGap=${maxMoveGapMs}ms"

    // ------------------------------------------------------------- events

    /** A pointer went down and a gesture started. */
    fun gestureDown(pointerId: Long, toolType: String, pressure: Float, activeTool: String) {
        if (!enabled) return
        gestureStartAt = SystemClock.elapsedRealtime()
        lastMoveAt = gestureStartAt
        lastPointerId = pointerId
        received++
        add("${ts()} DOWN pid=$pointerId tool=$toolType p=${"%.2f".format(pressure)} editor=$activeTool")
    }

    /** A pointer MOVE arrived while a stroke was active. */
    fun gestureMove(pointerId: Long, pressure: Float, strokeAlive: Boolean, activeTool: String) {
        if (!enabled) return
        received++
        val now = SystemClock.elapsedRealtime()
        if (lastMoveAt != 0L) {
            val gap = now - lastMoveAt
            if (gap > GAP_WARN_MS) {
                moveGaps++
                if (gap > maxMoveGapMs) maxMoveGapMs = gap
                add("${ts()} !! MOVE GAP ${gap}ms while pressed (pid=$pointerId, strokeAlive=$strokeAlive)")
            }
        }
        if (pointerId != lastPointerId && lastPointerId != -1L) {
            add("${ts()} !! POINTER ID CHANGED ${lastPointerId} -> $pointerId")
        }
        lastMoveAt = now
        lastPointerId = pointerId
        if (strokeAlive) processed++ else dropped++
        if (received % 32 == 1L) {
            add("${ts()} MOVE pid=$pointerId p=${"%.2f".format(pressure)} editor=$activeTool alive=$strokeAlive")
        }
    }

    /** Any pointer event that was skipped (consumed elsewhere / no active pointer). */
    fun gestureDrop(reason: String, pointerId: Long) {
        if (!enabled) return
        dropped++
        add("${ts()} DROP pid=$pointerId reason=$reason")
    }

    /** All pointers reported up/cancelled — the gesture ended. */
    fun gestureEnd(cancelled: Boolean, mode: String, strokePoints: Int, durationMs: Long) {
        if (!enabled) return
        if (cancelled) cancels++
        val kind = if (cancelled) "CANCELLED(all-up)" else "UP"
        add("${ts()} $kind mode=$mode points=$strokePoints dur=${durationMs}ms")
        lastMoveAt = 0L
        lastPointerId = -1L
    }

    /** The gesture coroutine died mid-gesture (recomposition / disposal). */
    fun gestureCoroutineCancelled(mode: String) {
        if (!enabled) return
        add("${ts()} !! COROUTINE CANCELLED mid-gesture mode=$mode")
    }

    /** The hold-detector timeout fired (pen held still). */
    fun holdFired(tool: String) {
        if (!enabled) return
        add("${ts()} HOLD fired tool=$tool")
    }

    /** Stylus preemption: the pen took a finger gesture over. */
    fun preempted() {
        if (!enabled) return
        add("${ts()} STYLUS PREEMPTED a finger gesture")
    }
}
