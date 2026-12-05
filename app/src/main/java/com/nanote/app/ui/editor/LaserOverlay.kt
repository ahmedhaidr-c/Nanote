package com.nanote.app.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.LaserStyle
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot

/**
 * Dedicated drawing layer for the laser pointer. It sits on top of the page
 * canvas but is a separate composable, so moving the laser never re-draws the
 * pages underneath. The laser is never part of the note data.
 *
 * Styles:
 *  - DOT: a glowing dot under the pointer (plus a faint dot while a stylus hovers);
 *  - LINE: a short comet tail whose end fades out (tail length in dp);
 *  - DELAY: the complete trail stays for a configurable time after lifting, then fades.
 */
@Composable
fun LaserOverlay(
    zoom: ZoomState,
    trailFlow: StateFlow<List<InkPoint>?>,
    drawingFlow: StateFlow<Boolean>,
    active: Boolean,
    style: String,
    color: Long,
    sizeDp: Float,
    trailDp: Int,
    durationSec: Int,
    fadeMs: Int,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trail by trailFlow.collectAsState()
    val drawing by drawingFlow.collectAsState()
    val alpha = remember { Animatable(1f) }
    var hover by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(drawing, trail, style) {
        if (drawing) {
            alpha.snapTo(1f)
        } else if (trail != null && style != LaserStyle.DOT) {
            kotlinx.coroutines.delay(durationSec.coerceIn(0, 30) * 1000L)
            alpha.animateTo(0f, tween(fadeMs.coerceIn(150, 1500)))
            onClear()
        }
    }

    // Stylus hover: a faint dot shows where the laser would point (events are
    // only observed, never consumed, so the canvas below keeps working).
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(active) {
                // Track the stylus hover only while the laser tool is selected:
                // otherwise this layer stays completely idle.
                if (!active) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        val next = when {
                            event.type == PointerEventType.Exit -> null
                            event.type == PointerEventType.Move && change != null && !change.pressed -> change.position
                            else -> hover
                        }
                        if (next != hover) hover = next
                    }
                }
            }
    ) {
        if (!active) return@Canvas
        val col = Color(color)
        val base = sizeDp.dp.toPx()
        withTransform({
            translate(zoom.offset.x, zoom.offset.y)
            scale(zoom.scale, zoom.scale, pivot = Offset.Zero)
        }) {
            val pts = trail.orEmpty()
            val screenScale = 1f / zoom.scale
            if (pts.isNotEmpty()) {
                val head = Offset(pts.last().x, pts.last().y)
                if (style == LaserStyle.DOT) {
                    drawDot(head, col, base, screenScale, alpha.value)
                } else {
                    val visible = when (style) {
                        LaserStyle.LINE -> tailByDistance(pts, trailDp.dp.toPx() * screenScale)
                        else -> pts
                    }
                    if (visible.size > 1) drawGlowPath(visible, col, base, screenScale, alpha.value, fadeTail = style == LaserStyle.LINE)
                    drawDot(head, col, base, screenScale, alpha.value)
                }
            }
            // Hover dot (no pointer down): subtle, no trail.
            if (!drawing && pts.isEmpty()) {
                hover?.let { h ->
                    val c = Offset((h.x - zoom.offset.x) / zoom.scale, (h.y - zoom.offset.y) / zoom.scale)
                    drawCircle(col.copy(alpha = 0.35f), radius = base * 0.9f * screenScale, center = c)
                    drawCircle(Color.White.copy(alpha = 0.5f), radius = base * 0.45f * screenScale, center = c)
                }
            }
        }
    }
}

/** Points of the trail that lie within [maxLen] (content units) of the head. */
private fun tailByDistance(pts: List<InkPoint>, maxLen: Float): List<InkPoint> {
    val out = ArrayList<InkPoint>()
    out.add(pts.last())
    var acc = 0f
    var i = pts.size - 1
    while (i > 0 && acc < maxLen) {
        val a = pts[i]
        val b = pts[i - 1]
        acc += hypot(a.x - b.x, a.y - b.y)
        out.add(0, b)
        i--
    }
    return out
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDot(
    at: Offset, col: Color, base: Float, screenScale: Float, alpha: Float
) {
    val r = base * screenScale
    drawCircle(col.copy(alpha = 0.25f * alpha), radius = r * 2.4f, center = at)
    drawCircle(col.copy(alpha = 0.6f * alpha), radius = r * 1.4f, center = at)
    drawCircle(Color.White.copy(alpha = 0.95f * alpha), radius = r * 0.65f, center = at)
}

/**
 * Glow + core along the trail. With [fadeTail] every segment gets its own
 * alpha so the end of the tail melts away (comet effect).
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlowPath(
    pts: List<InkPoint>, col: Color, base: Float, screenScale: Float, alpha: Float, fadeTail: Boolean
) {
    val r = base * screenScale
    val n = pts.size
    if (fadeTail) {
        // Per-segment alpha ramp: draw the tail as short sub-paths.
        var i = 0
        while (i < n - 1) {
            val t = (i + 1).toFloat() / (n - 1).coerceAtLeast(1)   // 0 at the tail end → 1 at the head
            val a = (t * t) * alpha
            val path = Path()
            path.moveTo(pts[i].x, pts[i].y)
            path.lineTo(pts[i + 1].x, pts[i + 1].y)
            drawPath(path, col.copy(alpha = 0.22f * a), style = Stroke(width = r * 3.4f, cap = StrokeCap.Round))
            drawPath(path, col.copy(alpha = 0.6f * a), style = Stroke(width = r * 1.9f, cap = StrokeCap.Round))
            drawPath(path, Color.White.copy(alpha = 0.95f * a), style = Stroke(width = r * 0.9f, cap = StrokeCap.Round))
            i++
        }
        return
    }
    val path = Path()
    path.moveTo(pts[0].x, pts[0].y)
    for (i in 1 until n) path.lineTo(pts[i].x, pts[i].y)
    val glow = Stroke(width = r * 3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val mid = Stroke(width = r * 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val core = Stroke(width = r * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(path, col.copy(alpha = 0.22f * alpha), style = glow)
    drawPath(path, col.copy(alpha = 0.6f * alpha), style = mid)
    drawPath(path, Color.White.copy(alpha = 0.95f * alpha), style = core)
}
