package com.nanote.app.ink

import android.graphics.Path
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.ShapeType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Generates the geometry of every [ShapeType] from a drag rectangle
 * (start corner → current corner), in page-local coordinates.
 *
 * The same math is shared by the live preview (Path based) and by the
 * committed ink (point polylines), so what you see while dragging is exactly
 * what gets stored.
 */
object ShapeGeometry {

    /** Outline polylines + optional closed fill polygon (dense vertices). */
    class Parts(val outlines: List<List<InkPoint>>, val fill: List<InkPoint>?)

    private const val PI_F = PI.toFloat()

    fun build(type: ShapeType, x1: Float, y1: Float, x2: Float, y2: Float): Parts {
        val l = min(x1, x2)
        val r = max(x1, x2)
        val t = min(y1, y2)
        val b = max(y1, y2)
        val w = r - l
        val h = b - t
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val rx = w / 2f
        val ry = h / 2f

        fun pts(vararg xy: Float): List<InkPoint> {
            val out = ArrayList<InkPoint>(xy.size / 2)
            var i = 0
            while (i < xy.size) {
                out.add(InkPoint(xy[i], xy[i + 1], 0.8f, 0))
                i += 2
            }
            return out
        }

        fun line(ax: Float, ay: Float, bx: Float, by: Float, n: Int = 24): List<InkPoint> =
            (0..n).map { i ->
                val u = i / n.toFloat()
                InkPoint(ax + (bx - ax) * u, ay + (by - ay) * u, 0.8f, 0)
            }

        fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, n: Int = 72, start: Float = 0f, sweep: Float = 2f * PI_F): List<InkPoint> =
            (0..n).map { i ->
                val a = start + sweep * i / n
                InkPoint(cx + rx * cos(a), cy + ry * sin(a), 0.8f, 0)
            }

        /** Rounded rectangle, clockwise from the bottom-left corner. */
        fun roundedRect(l: Float, t: Float, r: Float, b: Float, radius: Float): List<InkPoint> {
            val rad = min(radius, min(w, h) / 2f)
            val out = ArrayList<InkPoint>()
            fun arc(ccx: Float, ccy: Float, a0: Float, a1: Float) {
                val n = 7
                for (i in 0..n) {
                    val a = a0 + (a1 - a0) * i / n
                    out.add(InkPoint(ccx + rad * cos(a), ccy + rad * sin(a), 0.8f, 0))
                }
            }
            // bottom edge (left -> right), corners as quarter arcs
            out.add(InkPoint(l + rad, b, 0.8f, 0))
            out.add(InkPoint(r - rad, b, 0.8f, 0))
            arc(r - rad, b - rad, PI_F / 2f, 0f)          // bottom-right
            out.add(InkPoint(r, t + rad, 0.8f, 0))
            arc(r - rad, t + rad, 0f, -PI_F / 2f)         // top-right
            out.add(InkPoint(l + rad, t, 0.8f, 0))
            arc(l + rad, t + rad, -PI_F / 2f, -PI_F)      // top-left
            out.add(InkPoint(l, b - rad, 0.8f, 0))
            arc(l + rad, b - rad, PI_F, PI_F / 2f)        // bottom-left
            return out
        }

        return when (type) {
            ShapeType.LINE -> Parts(listOf(line(x1, y1, x2, y2)), null)
            ShapeType.ARROW -> Parts(arrowParts(x1, y1, x2, y2, ::line), null)
            ShapeType.RECT -> Parts(listOf(pts(l, t, r, t, r, b, l, b, l, t)), pts(l, t, r, t, r, b, l, b))
            ShapeType.ROUNDED_RECT -> Parts(
                listOf(roundedRect(l, t, r, b, min(w, h) * 0.16f)),
                roundedRect(l, t, r, b, min(w, h) * 0.16f)
            )
            ShapeType.ELLIPSE -> Parts(listOf(ellipse(cx, cy, rx, ry)), ellipse(cx, cy, rx, ry))
            ShapeType.TRIANGLE -> Parts(
                listOf(pts(cx, t, r, b, l, b, cx, t)),
                pts(cx, t, r, b, l, b)
            )
            ShapeType.RIGHT_TRIANGLE -> Parts(
                listOf(pts(l, t, l, b, r, b, l, t)),
                pts(l, t, l, b, r, b)
            )
            ShapeType.DIAMOND -> Parts(
                listOf(pts(cx, t, r, cy, cx, b, l, cy, cx, t)),
                pts(cx, t, r, cy, cx, b, l, cy)
            )
            ShapeType.PENTAGON -> Parts(
                listOf(ellipse(cx, cy, rx, ry, 5, -PI_F / 2f)),
                ellipse(cx, cy, rx, ry, 5, -PI_F / 2f)
            )
            ShapeType.HEXAGON -> Parts(
                listOf(ellipse(cx, cy, rx, ry, 6, 0f)),
                ellipse(cx, cy, rx, ry, 6, 0f)
            )
            ShapeType.STAR -> Parts(listOf(star(cx, cy, rx, ry)), star(cx, cy, rx, ry))
            ShapeType.PARALLELOGRAM -> Parts(
                listOf(pts(l + 0.25f * w, t, r, t, r - 0.25f * w, b, l, b, l + 0.25f * w, t)),
                pts(l + 0.25f * w, t, r, t, r - 0.25f * w, b, l, b)
            )
            ShapeType.TRAPEZOID -> Parts(
                listOf(pts(l + 0.2f * w, t, r - 0.2f * w, t, r, b, l, b, l + 0.2f * w, t)),
                pts(l + 0.2f * w, t, r - 0.2f * w, t, r, b, l, b)
            )
            ShapeType.HEART -> {
                val hp = heart(cx, cy, rx, ry)
                Parts(listOf(hp), hp)
            }
            ShapeType.SPEECH_BUBBLE -> {
                val poly = speechBubble(l, t, r, b)
                Parts(listOf(poly), poly)
            }
            ShapeType.CYLINDER -> {
                val ryE = min(h * 0.12f, rx)
                val top = ellipse(cx, t + ryE, rx, ryE)
                val bottomFront = ellipse(cx, b - ryE, rx, ryE, 36, 0f, PI_F)
                // Fill silhouette: proper elliptical top cap (left -> top ->
                // right), right side and the front bottom arc; close() adds the
                // left side, so no straight chords cut the ellipse.
                val sil = ArrayList<InkPoint>()
                sil.addAll(ellipse(cx, t + ryE, rx, ryE, 36, PI_F, PI_F))
                sil.add(InkPoint(r, b - ryE, 0.8f, 0))
                sil.addAll(bottomFront)
                Parts(
                    listOf(
                        top,
                        line(l, t + ryE, l, b - ryE, 2),
                        bottomFront,
                        line(r, b - ryE, r, t + ryE, 2)
                    ),
                    sil
                )
            }
            ShapeType.CUBE -> {
                val yTop = cy - 0.25f * h
                val yBot = cy + 0.25f * h
                val hex = pts(cx, t, r, yTop, r, yBot, cx, b, l, yBot, l, yTop, cx, t)
                Parts(
                    listOf(
                        hex,
                        line(l, yTop, cx, cy, 2),
                        line(r, yTop, cx, cy, 2),
                        line(cx, cy, cx, b, 2)
                    ),
                    hex
                )
            }
        }
    }

    private fun star(cx: Float, cy: Float, rx: Float, ry: Float): List<InkPoint> {
        val n = 10
        return (0..n).map { i ->
            val a = -PI_F / 2f + i * PI_F / 5f
            val k = if (i % 2 == 0) 1f else 0.42f
            InkPoint(cx + rx * k * cos(a), cy + ry * k * sin(a), 0.8f, 0)
        }
    }

    private fun heart(cx: Float, cy: Float, rx: Float, ry: Float): List<InkPoint> {
        val n = 80
        // Classic parametric heart: x = 16 sin^3 t, y = 13 cos t - 5 cos 2t - ...
        // (x in [-16,16], y in [-17,12] with y pointing up) -> normalize to the rect.
        return (0..n).map { i ->
            val t = i * 2f * PI_F / n
            val hx = 16f * sin(t).let { s -> s * s * s }
            val hy = 13f * cos(t) - 5f * cos(2 * t) - 2f * cos(3 * t) - cos(4 * t)
            val nx = hx / 32f          // -0.5..0.5
            val ny = -(hy - (-2.5f)) / 30f  // flip (screen y down), center vertically
            InkPoint(cx + nx * 2f * rx, cy + ny * 2f * ry, 0.8f, 0)
        }
    }

    private fun speechBubble(l: Float, t: Float, r: Float, b: Float): List<InkPoint> {
        val w = r - l
        val h = b - t
        val rad = min(w, h) * 0.14f
        val bodyBottom = t + 0.78f * h
        val out = ArrayList<InkPoint>()
        fun arc(ccx: Float, ccy: Float, a0: Float, a1: Float) {
            val n = 7
            for (i in 0..n) {
                val a = a0 + (a1 - a0) * i / n
                out.add(InkPoint(ccx + rad * cos(a), ccy + rad * sin(a), 0.8f, 0))
            }
        }
        // Start at the tail's right base, go clockwise around the body, end at the tail.
        out.add(InkPoint(l + 0.40f * w, bodyBottom, 0.8f, 0))
        out.add(InkPoint(r - rad, bodyBottom, 0.8f, 0))
        arc(r - rad, bodyBottom - rad, PI_F / 2f, 0f)
        out.add(InkPoint(r, t + rad, 0.8f, 0))
        arc(r - rad, t + rad, 0f, -PI_F / 2f)
        out.add(InkPoint(l + rad, t, 0.8f, 0))
        arc(l + rad, t + rad, -PI_F / 2f, -PI_F)
        out.add(InkPoint(l, bodyBottom - rad, 0.8f, 0))
        arc(l + rad, bodyBottom - rad, PI_F, PI_F / 2f)
        out.add(InkPoint(l + 0.24f * w, bodyBottom, 0.8f, 0))
        // tail
        out.add(InkPoint(l + 0.14f * w, b, 0.8f, 0))
        return out
    }

    private fun arrowParts(
        x1: Float, y1: Float, x2: Float, y2: Float,
        line: (Float, Float, Float, Float, Int) -> List<InkPoint>
    ): List<List<InkPoint>> {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = max(kotlin.math.sqrt(dx * dx + dy * dy), 0.01f)
        val ang = kotlin.math.atan2(dy, dx)
        val head = min(len * 0.32f, max(12f, len * 0.1f))
        val wing = 0.52f
        val ax = x2 - head * cos(ang - wing)
        val ay = y2 - head * sin(ang - wing)
        val bx = x2 - head * cos(ang + wing)
        val by = y2 - head * sin(ang + wing)
        return listOf(
            line(x1, y1, x2, y2, 32),
            line(x2, y2, ax, ay, 12),
            line(x2, y2, bx, by, 12)
        )
    }

    // ---- Path based rendering for the live preview & thumbnails ----

    /** Appends every outline polyline of [type] to [path] (moveTo per part). */
    fun outlinePath(type: ShapeType, x1: Float, y1: Float, x2: Float, y2: Float, path: Path) {
        build(type, x1, y1, x2, y2).outlines.forEach { poly -> appendPolyline(poly, path, close = false) }
    }

    /** Closed polygon of the fillable interior, or null for line-like shapes. */
    fun fillPath(type: ShapeType, x1: Float, y1: Float, x2: Float, y2: Float, path: Path): Boolean {
        val fill = build(type, x1, y1, x2, y2).fill ?: return false
        appendPolyline(fill, path, close = true)
        return true
    }

    fun appendPolyline(poly: List<InkPoint>, path: Path, close: Boolean) {
        if (poly.isEmpty()) return
        path.moveTo(poly[0].x, poly[0].y)
        for (i in 1 until poly.size) path.lineTo(poly[i].x, poly[i].y)
        if (close) path.close()
    }
}
