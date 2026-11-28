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
        var minDist = Float.MAX_VALUE
        var i = 0
        while (i < pts.size) {
            val d = distance(x, y, pts[i].x, pts[i].y)
            if (d < minDist) minDist = d
            if (minDist < 0.5f) return minDist
            i += step
        }
        return minDist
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
        var i = 0
        while (i < pts.size) {
            if (polygonContains(polygon, pts[i].x, pts[i].y)) return true
            i += 5
        }
        // A filled shape is also selected when the lasso is drawn inside it.
        if (stroke.isShapeFill) {
            i = 0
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
