package com.nanote.app.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CancellationException

/**
 * Animated navigation between pages. Runs from a composition coroutine
 * (LaunchedEffect / rememberCoroutineScope) so the frame clock is available.
 *
 * Transition styles:
 *  - INSTANT: no movement;
 *  - SLIDE: the content glides to the target page;
 *  - FADE:   a short fade via [fade] (screen dim) around an instant jump;
 *  - FLIP:   a page-flip feel — the outgoing page accelerates out with an
 *    emphasized curve (a light 2-D approximation of a paper turn; a full 3-D
 *    curl is intentionally avoided to protect rendering performance).
 *
 * The pan is applied from *inside* the animation block (the same proven
 * pattern the inertia fling uses) so every frame is applied at display
 * refresh rate. The previous polling approach never applied a frame because
 * the launched animation coroutines had not started yet when the loop's
 * condition was first evaluated — turning SLIDE/FLIP into a delayed jump.
 *
 * Cancellation: a new touch (or a new programmatic jump) bumps
 * [ZoomState.programmaticGen]; the animation aborts itself with a
 * [CancellationException] so the caller's try/finally can restore state
 * (e.g. clear the fade scrim).
 */
object PageTransition { const val INSTANT = "INSTANT"; const val SLIDE = "SLIDE"; const val FADE = "FADE"; const val FLIP = "FLIP" }

/** Animates the canvas from the current pan to the given content point. */
suspend fun ZoomState.smoothScrollTo(
    targetX: Float,
    targetY: Float,
    style: String,
    durationMs: Int,
    fade: (Float) -> Unit
) {
    fun targetOffset(): Offset {
        val dx = -(targetX * scale + offset.x)
        val dy = -(targetY * scale + offset.y)
        return Offset(dx, dy)
    }

    // Captured at entry: bumping programmaticGen (via stopFling() on a new
    // touch, or a superseding scroll) aborts this animation at the next frame.
    var startGen = programmaticGen

    fun cancelled(): Boolean = programmaticGen != startGen

    when (style) {
        PageTransition.INSTANT -> Unit
        PageTransition.FADE -> {
            val a = Animatable(0f)
            a.animateTo(1f, tween((durationMs * 0.4f).toInt().coerceAtLeast(60))) {
                if (cancelled()) throw CancellationException("smooth scroll superseded")
                fade(value)
            }
            scrollToContent(targetX, targetY)
            // The snap legitimately stops the fling (which bumps the
            // generation); re-sync so the fade-out phase still runs.
            startGen = programmaticGen
            a.animateTo(0f, tween((durationMs * 0.6f).toInt().coerceAtLeast(90))) {
                if (cancelled()) throw CancellationException("smooth scroll superseded")
                fade(value)
            }
        }
        PageTransition.FLIP, PageTransition.SLIDE -> {
            val d = targetOffset()
            val spec = if (style == PageTransition.FLIP) {
                tween<Float>(durationMs.coerceIn(220, 600), easing = com.nanote.app.ui.theme.Motion.EmphasizedEasing)
            } else {
                tween<Float>(durationMs.coerceIn(90, 600), easing = com.nanote.app.ui.theme.Motion.Standard)
            }
            val startX = offset.x
            val startY = offset.y
            var lastX = startX
            var lastY = startY
            val a = Animatable(0f)
            a.animateTo(1f, spec) {
                if (cancelled()) throw CancellationException("smooth scroll superseded")
                // Interpolate the absolute offset for this frame and apply the
                // delta — clamping inside panBy keeps the intermediate
                // positions valid.
                val nx = startX + d.x * value
                val ny = startY + d.y * value
                panBy(Offset(nx - lastX, ny - lastY))
                lastX = nx
                lastY = ny
            }
            // Snap exactly (cheap, idempotent).
            scrollToContent(targetX, targetY)
        }
    }
    scrollToContent(targetX, targetY)
}
