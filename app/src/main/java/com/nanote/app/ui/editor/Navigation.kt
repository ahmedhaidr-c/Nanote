package com.nanote.app.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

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
    when (style) {
        PageTransition.INSTANT -> Unit
        PageTransition.FADE -> {
            val a = Animatable(0f)
            a.animateTo(1f, tween((durationMs * 0.4f).toInt().coerceAtLeast(60))) { fade(value) }
            scrollToContent(targetX, targetY)
            a.animateTo(0f, tween((durationMs * 0.6f).toInt().coerceAtLeast(90))) { fade(value) }
        }
        PageTransition.FLIP, PageTransition.SLIDE -> {
            val d = targetOffset()
            val ax = Animatable(0f)
            val ay = Animatable(0f)
            val spec = if (style == PageTransition.FLIP) {
                tween<Float>(durationMs.coerceIn(220, 600), easing = com.nanote.app.ui.theme.Motion.EmphasizedEasing)
            } else {
                tween<Float>(durationMs.coerceIn(90, 600), easing = com.nanote.app.ui.theme.Motion.Standard)
            }
            kotlinx.coroutines.coroutineScope {
                launch { ax.animateTo(d.x, spec) }
                launch { ay.animateTo(d.y, spec) }
                var lastX = 0f
                var lastY = 0f
                while (ax.isRunning || ay.isRunning) {
                    kotlinx.coroutines.delay(16)
                    val dxv = ax.value - lastX
                    val dyv = ay.value - lastY
                    lastX = ax.value
                    lastY = ay.value
                    panBy(Offset(dxv, dyv))
                }
            }
        }
    }
    scrollToContent(targetX, targetY)
}
