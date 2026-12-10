package com.nanote.app.ui.editor

import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Choreographer-backed MonotonicFrameClock. Every Compose animation drives
 * itself with withFrameNanos, which REQUIRES such a clock in the coroutine
 * context; a bare Dispatchers.Main scope has none — that is exactly how the
 * v2.3.2 crash happened ("A MonotonicFrameClock is not available in this
 * CoroutineContext", thrown on the main thread from a fast page swipe).
 */
private object UiFrameClock : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
        suspendCancellableCoroutine { cont ->
            val choreographer = Choreographer.getInstance()
            val callback = Choreographer.FrameCallback { nanos ->
                cont.resumeWith(Result.success(onFrame(nanos)))
            }
            choreographer.postFrameCallback(callback)
            cont.invokeOnCancellation { choreographer.removeFrameCallback(callback) }
        }
}

/**
 * Pan/zoom state for the editor canvas.
 * Screen position = content position * scale + offset.
 * Content units are PDF points (1/72").
 */
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    private var initialized = false
    private var contentW = 0f
    private var contentH = 0f
    private var viewport = IntSize.Zero

    /** Width used by the initial fit (one page in paged mode). */
    private var fitContentW = 0f

    /** Inertia scrolling can be disabled by the user (settings). */
    var flingEnabled: Boolean = true

    fun updateContent(contentWidth: Float, contentHeight: Float, fitWidth: Float = contentWidth) {
        contentW = contentWidth
        contentH = contentHeight
        fitContentW = if (fitWidth > 0f) fitWidth else contentWidth
        maybeInit()
        clamp()
    }

    fun updateViewport(size: IntSize) {
        viewport = size
        maybeInit()
        clamp()
    }

    val fitScale: Float
        get() = if (viewport == IntSize.Zero || contentW <= 0f) 1f
        else viewport.width / (if (fitContentW > 0f) fitContentW else contentW)

    fun screenToContent(p: Offset): Offset =
        Offset((p.x - offset.x) / scale, (p.y - offset.y) / scale)

    fun panBy(delta: Offset) {
        offset += delta
        clamp()
    }

    /** Dispatchers.Main + [UiFrameClock] — the clock is what Animatable
     *  animations require; without it every fast swipe crashed the app. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + UiFrameClock)
    private var flingJob: Job? = null

    /**
     * Generation of the programmatic (animated) page scroll. Bumped by
     * [stopFling] — which is called on every new touch — so a running
     * smooth scroll aborts itself instead of fighting the user's finger.
     */
    var programmaticGen: Long = 0L
        private set

    /** Stops a running fling (new touch, programmatic scroll, zoom…). */
    fun stopFling() {
        flingJob?.cancel()
        flingJob = null
        programmaticGen++
    }

    /**
     * Inertia scrolling (Notewise-style): the pages keep moving after the
     * finger is lifted and slow down with an exponential decay, so a fast,
     * long swipe flips several pages while a gentle one barely moves.
     * Velocities are in screen pixels per second.
     *
     * Runs in [scope] — the editor's scope with its Choreographer-backed [UiFrameClock] supplying the
     * withFrameNanos heartbeat that Animatable.animateDecay requires. The old
     * Dispatchers.Main-only scope threw IllegalStateException
     * "A MonotonicFrameClock is not available in this CoroutineContext" and
     * killed the app on every fast swipe (v2.3.2 crash report).
     */
    fun fling(vx: Float, vy: Float) {
        stopFling()
        if (!flingEnabled) return
        if (kotlin.math.abs(vx) < 200f && kotlin.math.abs(vy) < 200f) return
        flingJob = scope.launch {
            try {
                // Each axis decays independently; the per-frame delta is applied
                // to the pan from inside the animation block.
                coroutineScope {
                    val ax = Animatable(0f)
                    val ay = Animatable(0f)
                    launch {
                        var last = 0f
                        ax.animateDecay(vx, exponentialDecay(frictionMultiplier = 1.6f)) {
                            val dx = value - last
                            last = value
                            if (dx != 0f) panBy(Offset(dx, 0f))
                        }
                    }
                    launch {
                        var last = 0f
                        ay.animateDecay(vy, exponentialDecay(frictionMultiplier = 1.6f)) {
                            val dy = value - last
                            last = value
                            if (dy != 0f) panBy(Offset(0f, dy))
                        }
                    }
                }
            } catch (e: IllegalStateException) {
                // Frame clock missing (should not happen — [scope] carries [UiFrameClock]): settle where we are instead of crashing.
                // CancellationException is not an IllegalStateException, so a
                // stopFling() cancel still propagates normally.
            }
        }
    }

    fun zoomBy(zoomFactor: Float, centroid: Offset) {
        val minS = fitScale * 0.75f
        val newScale = (scale * zoomFactor).coerceIn(minS, 12f)
        val k = newScale / scale
        offset = Offset(
            centroid.x - (centroid.x - offset.x) * k,
            centroid.y - (centroid.y - offset.y) * k
        )
        scale = newScale
        clamp()
    }

    /** Zooms in/out around the viewport center. */
    fun zoomCenter(zoomFactor: Float) {
        val c = Offset(viewport.width / 2f, viewport.height / 2f)
        zoomBy(zoomFactor, c)
    }

    /** Fits the content width into the viewport at the current scroll position. */
    fun fitWidth() {
        stopFling()
        if (viewport == IntSize.Zero || contentW <= 0f) return
        // In paged mode the content is a full side-by-side strip — fit ONE page
        // (same as maybeInit), not the whole strip.
        val fitW = if (fitContentW > 0f) fitContentW else contentW
        val target = viewport.width / fitW
        val centerY = (viewport.height / 2f - offset.y) / scale
        scale = target.coerceIn(fitScale * 0.75f, 12f)
        offset = Offset(
            (viewport.width - contentW * scale) / 2f,
            viewport.height / 2f - centerY * scale
        )
        clamp()
    }

    /** Centers content point [content] at screen point [screen]. */
    fun focusOn(content: Offset, screen: Offset, targetScale: Float? = null) {
        stopFling()
        val newScale = targetScale?.coerceIn(fitScale * 0.75f, 12f) ?: scale
        scale = newScale
        offset = Offset(
            screen.x - content.x * newScale,
            screen.y - content.y * newScale
        )
        clamp()
    }

    /** Brings content-space y to the top of the viewport. */
    fun scrollToContentY(y: Float) {
        stopFling()
        offset = Offset(offset.x, -y * scale)
        clamp()
    }

    /** Brings a content-space point to the top-left of the viewport. */
    fun scrollToContent(x: Float, y: Float) {
        stopFling()
        offset = Offset(-x * scale, -y * scale)
        clamp()
    }

    private fun maybeInit() {
        if (initialized || viewport == IntSize.Zero || contentW <= 0f) return
        initialized = true
        // Fit one page (fitContentW) — in paged mode the full strip width
        // would shrink every page to fit the screen at once.
        val fitW = if (fitContentW > 0f) fitContentW else contentW
        scale = viewport.width / fitW
        offset = Offset(0f, 0f)
    }

    private fun clamp() {
        if (viewport == IntSize.Zero || contentW <= 0f) return
        val cw = contentW * scale
        val ch = contentH * scale
        val vw = viewport.width.toFloat()
        val vh = viewport.height.toFloat()
        val ox = if (cw <= vw) (vw - cw) / 2f else offset.x.coerceIn(vw - cw, 0f)
        val oy = if (ch <= vh) 0f else offset.y.coerceIn(vh - ch, 0f)
        offset = Offset(ox, oy)
    }
}
