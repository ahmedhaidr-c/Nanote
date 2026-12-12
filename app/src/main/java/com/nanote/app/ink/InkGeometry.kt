package com.nanote.app.ink

import android.graphics.Path
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.StrokeDto
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometry utilities for the ink engine: smoothing, hit-testing,
 * lasso selection and shape sampling.
 */
object InkGeometry {

    /** Builds a smooth Catmull-Rom -> cubic Bezier path from raw points. */
    fun smoothPath(points: List<InkPoint>, path: Path) {
        when (points.size) {
            0 -> return
            1 -> {
                val p = points[0]
                path.moveTo(p.x, p.y)
                path.lineTo(p.x + 0.05f, p.y)
                return
            }
        }
        path.moveTo(points[0].x, points[0].y)
        for (i in 0 until points.size - 1) {
            val p0 = points[maxOf(i - 1, 0)]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = points[minOf(i + 2, points.size - 1)]
            val c1x = p1.x + (p2.x - p0.x) / 6f
            val c1y = p1.y + (p2.y - p0.y) / 6f
            val c2x = p2.x - (p3.x - p1.x) / 6f
            val c2y = p2.y - (p3.y - p1.y) / 6f
            path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
        }
    }

    /** Average-pressure based stroke width: light strokes draw thinner. */
    fun strokeWidth(stroke: StrokeDto): Float {
        if (stroke.tool == "HIGHLIGHTER") return stroke.size
        val avgP = if (stroke.points.isEmpty()) 0.6f
        else stroke.points.map { it.p }.average().toFloat().coerceIn(0f, 1f)
        return stroke.size * (0.55f + 0.45f * avgP)
    }

    fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return sqrt(dx * dx + dy * dy)
    }

    fun distanceToStroke(x: Float, y: Float, stroke: StrokeDto, step: Int = 3): Float {
        val pts = stroke.points
        if (pts.isEmpty()) return Float.MAX_VALUE
        // Filled shape interiors are hit anywhere inside their polygon.
        if (stroke.isShapeFill && pts.size >= 3 && polygonContains(pts, x, y)) return 0f
        // v2.3.8: track the bounding box while sampling the vertices — the
        // exact segment distance below is only needed inside it.
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var minDist = Float.MAX_VALUE
        var i = 0
        while (i < pts.size) {
            val p = pts[i]
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
            val d = distance(x, y, p.x, p.y)
            if (d < minDist) minDist = d
            if (minDist < 0.5f) return minDist
            i += step
        }
        // v2.3.8: bounding-box rejection — a point clearly outside the stroke
        // (padded by its size) can never be closer than the sampled vertices.
        val size = stroke.size
        if (x < minX - size || x > maxX + size || y < minY - size || y > maxY + size) return minDist
        // v2.3.8: fine pass — the true distance to the drawn polyline, not
        // just to its (sub-sampled) vertices.
        var best = minDist
        for (j in 1 until pts.size) {
            val a = pts[j - 1]
            val b = pts[j]
            val d = distanceToSegment(x, y, a.x, a.y, b.x, b.y)
            if (d < best) best = d
            if (best < 0.5f) return best
        }
        return best
    }

    /** v2.3.8: exact distance from a point to the segment (ax,ay)-(bx,by). */
    private fun distanceToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-4f) return distance(px, py, ax, ay)
        var t = ((px - ax) * dx + (py - ay) * dy) / len2
        if (t < 0f) t = 0f
        if (t > 1f) t = 1f
        return distance(px, py, ax + dx * t, ay + dy * t)
    }

    fun polygonContains(polygon: List<InkPoint>, x: Float, y: Float): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val pi = polygon[i]
            val pj = polygon[j]
            if ((pi.y > y) != (pj.y > y) &&
                x < (pj.x - pi.x) * (y - pi.y) / (pj.y - pi.y + 0.00001f) + pi.x
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    fun strokeInLasso(stroke: StrokeDto, polygon: List<InkPoint>): Boolean {
        val pts = stroke.points
        if (pts.isEmpty() || polygon.size < 3) return false
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        pts.forEach {
            if (it.x < minX) minX = it.x
            if (it.y < minY) minY = it.y
            if (it.x > maxX) maxX = it.x
            if (it.y > maxY) maxY = it.y
        }
        if (polygonContains(polygon, (minX + maxX) / 2f, (minY + maxY) / 2f)) return true
        // v2.3.8: test EVERY stroke point — the old every-5th sampling missed
        // short strokes whose sampled points fell outside the lasso.
        for (p in pts) {
            if (polygonContains(polygon, p.x, p.y)) return true
        }
        // v2.3.8: a stroke that merely crosses the lasso boundary selects too
        // — test every stroke segment against every lasso edge.
        for (i in 1 until pts.size) {
            for (j in polygon.indices) {
                val a = polygon[j]
                val b = polygon[(j + 1) % polygon.size]
                if (segmentsIntersect(pts[i - 1].x, pts[i - 1].y, pts[i].x, pts[i].y, a.x, a.y, b.x, b.y)) return true
            }
        }
        // A filled shape is also selected when the lasso is drawn inside it.
        if (stroke.isShapeFill) {
            var i = 0
            while (i < polygon.size) {
                val p = polygon[i]
                if (p.x >= minX && p.x <= maxX && p.y >= minY && p.y <= maxY &&
                    polygonContains(pts, p.x, p.y)
                ) return true
                i += 3
            }
        }
        return false
    }

    /** v2.3.8: proper segment–segment intersection test (collinear included). */
    private fun segmentsIntersect(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Boolean {
        fun orient(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float): Float =
            (x2 - x1) * (y3 - y1) - (y2 - y1) * (x3 - x1)
        val o1 = orient(ax, ay, bx, by, cx, cy)
        val o2 = orient(ax, ay, bx, by, dx, dy)
        val o3 = orient(cx, cy, dx, dy, ax, ay)
        val o4 = orient(cx, cy, dx, dy, bx, by)
        if (o1 == 0f && o2 == 0f) {
            // Collinear: overlapping ranges?
            return max(ax, bx) >= min(cx, dx) && max(cx, dx) >= min(ax, bx) &&
                max(ay, by) >= min(cy, dy) && max(cy, dy) >= min(ay, by)
        }
        if ((o1 > 0f) != (o2 > 0f)) {
            if ((o3 > 0f) != (o4 > 0f)) {
                return true
            }
        }
        return false
    }

    /** Returns [left, top, right, bottom] of the stroke (padded). */
    fun strokeBBox(stroke: StrokeDto, pad: Float = 0f): FloatArray {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        stroke.points.forEach {
            if (it.x < minX) minX = it.x
            if (it.y < minY) minY = it.y
            if (it.x > maxX) maxX = it.x
            if (it.y > maxY) maxY = it.y
        }
        return floatArrayOf(minX - pad, minY - pad, maxX + pad, maxY + pad)
    }

    // ---- shape sampling ----

    fun sampleLine(x1: Float, y1: Float, x2: Float, y2: Float, segments: Int = 48): List<InkPoint> {
        return (0..segments).map { i ->
            val t = i / segments.toFloat()
            InkPoint(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, 0.75f, 0)
        }
    }

    fun sampleRect(x1: Float, y1: Float, x2: Float, y2: Float): List<InkPoint> {
        val l = min(x1, x2)
        val r = max(x1, x2)
        val t = min(y1, y2)
        val b = max(y1, y2)
        val pts = ArrayList<InkPoint>(130)
        fun seg(ax: Float, ay: Float, bx: Float, by: Float, n: Int) {
            for (i in 0 until n) {
                val u = i / n.toFloat()
                pts.add(InkPoint(ax + (bx - ax) * u, ay + (by - ay) * u, 0.75f, 0))
            }
        }
        seg(l, t, r, t, 32)
        seg(r, t, r, b, 32)
        seg(r, b, l, b, 32)
        seg(l, b, l, t, 32)
        pts.add(InkPoint(l, t, 0.75f, 0))
        return pts
    }

    fun sampleCircle(x1: Float, y1: Float, x2: Float, y2: Float): List<InkPoint> {
        val cx = (x1 + x2) / 2f
        val cy = (y1 + y2) / 2f
        val rx = abs(x2 - x1) / 2f
        val ry = abs(y2 - y1) / 2f
        val n = 96
        return (0..n).map { i ->
            val a = (i / n.toFloat()) * 2f * Math.PI.toFloat()
            InkPoint(cx + rx * cos(a), cy + ry * sin(a), 0.75f, 0)
        }
    }

    /** Arrow: shaft + two head wings (each becomes its own stroke). */
    fun sampleArrowParts(x1: Float, y1: Float, x2: Float, y2: Float): List<List<InkPoint>> {
        val len = distance(x1, y1, x2, y2)
        val head = min(len * 0.28f, 22f)
        val ang = atan2(y2 - y1, x2 - x1)
        val wing = 0.5f
        val p3x = x2 - head * cos(ang - wing)
        val p3y = y2 - head * sin(ang - wing)
        val p4x = x2 - head * cos(ang + wing)
        val p4y = y2 - head * sin(ang + wing)
        return listOf(
            sampleLine(x1, y1, x2, y2),
            sampleLine(x2, y2, p3x, p3y, 10),
            sampleLine(x2, y2, p4x, p4y, 10)
        )
    }
}
