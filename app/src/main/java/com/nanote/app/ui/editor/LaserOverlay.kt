package com.nanote.app.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.LaserStyle
import kotlin.math.hypot

/**
 * Laser pointer rendering (drawn inside the page canvas — there is deliberately
 * NO full-screen overlay above the canvas, so the laser can never intercept
 * pen or finger gestures).
 *
 * Styles:
 *  - DOT: a glowing dot under the pointer, no trail;
 *  - LINE: a short comet tail (length in dp) whose end fades out;
 *  - DELAY: the complete trail stays for a configurable time after lifting,
 *    then fades away.
 */
@Composable
fun rememberLaserAlpha(
    drawing: Boolean,
    trail: List<InkPoint>?,
    style: String,
    durationSec: Int,
    fadeMs: Int,
    onClear: () -> Unit
): State<Float> {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(drawing, trail, style) {
        if (drawing) {
            alpha.snapTo(1f)
        } else if (trail != null && style != LaserStyle.DOT) {
            kotlinx.coroutines.delay(durationSec.coerceIn(0, 30) * 1000L)
            alpha.animateTo(0f, tween(fadeMs.coerceIn(150, 1500)))
            onClear()
        }
    }
    return alpha.asState()
}

/** Draws the laser trail / dot in content coordinates (inside the page transform). */
fun DrawScope.drawLaserTrail(
    zoom: ZoomState,
    trail: List<InkPoint>?,
    style: String,
    color: Long,
    sizeDp: Float,
    trailDp: Int,
    alpha: Float
) {
    val pts = trail.orEmpty()
    if (pts.isEmpty()) return
    val col = Color(color)
    val base = sizeDp.dp.toPx()
    val screenScale = 1f / zoom.scale
    val head = Offset(pts.last().x, pts.last().y)
    if (style == LaserStyle.DOT) {
        drawDot(head, col, base, screenScale, alpha)
        return
    }
    val visible = when (style) {
        LaserStyle.LINE -> tailByDistance(pts, trailDp.dp.toPx() * screenScale)
        else -> pts
    }
    if (visible.size > 1) {
        drawGlowPath(visible, col, base, screenScale, alpha, fadeTail = style == LaserStyle.LINE)
    }
    drawDot(head, col, base, screenScale, alpha)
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
