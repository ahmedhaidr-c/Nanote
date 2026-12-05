package com.nanote.app.ink

import com.nanote.app.domain.CropInfo
import com.nanote.app.domain.ImageDto
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.PageContentDto
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.TextDto
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Bounds and affine transforms of the editable page elements (strokes, texts,
 * images). All functions are pure: the editor keeps the originals of a gesture
 * and derives the live state from them, so a resize / rotation never
 * accumulates rounding errors.
 */
object SelectionGeometry {

    /** Axis-aligned bounds [left, top, right, bottom] of a stroke (ink width included). */
    fun strokeBBox(s: StrokeDto, pad: Float = 3f): FloatArray {
        val half = if (s.isShapeFill) 0f else s.size / 2f
        return InkGeometry.strokeBBox(s, pad + half)
    }

    /** Bounds of a text element (rotation aware). */
    fun textBBox(t: TextDto): FloatArray {
        val m = PagePainter.measureText(t)
        return rotatedAABB(t.x, t.y, t.x + m[0], t.y + m[1], t.rotation)
    }

    /** Bounds of the visible part of an image element (crop + rotation aware). */
    fun imageBBox(img: ImageDto): FloatArray {
        val crop = img.crop
        val poly = crop?.polygon
        return when {
            crop != null && crop.mode != CropInfo.MODE_FREEFORM && crop.rect != null -> {
                val r = crop.rect
                rotatedAABB(
                    img.x + r.l * img.w, img.y + r.t * img.h,
                    img.x + r.r * img.w, img.y + r.b * img.h, img.rotation
                )
            }
            crop != null && poly != null && poly.size >= 3 -> {
                var l = Float.MAX_VALUE; var t = Float.MAX_VALUE
                var rr = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
                poly.forEach { q ->
                    l = min(l, q.x); t = min(t, q.y); rr = max(rr, q.x); b = max(b, q.y)
                }
                rotatedAABB(
                    img.x + l * img.w, img.y + t * img.h,
                    img.x + rr * img.w, img.y + b * img.h, img.rotation
                )
            }
            else -> rotatedAABB(img.x, img.y, img.x + img.w, img.y + img.h, img.rotation)
        }
    }

    /** Bounding box of a rectangle rotated around its centre by [rotationDeg]. */
    fun rotatedAABB(l: Float, t: Float, r: Float, b: Float, rotationDeg: Float): FloatArray {
        if (rotationDeg == 0f) return floatArrayOf(l, t, r, b)
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cos = cos(rad).toFloat()
        val sin = sin(rad).toFloat()
        var minL = Float.MAX_VALUE
        var minT = Float.MAX_VALUE
        var maxR = -Float.MAX_VALUE
        var maxB = -Float.MAX_VALUE
        val corners = floatArrayOf(l, t, r, t, r, b, l, b)
        var i = 0
        while (i < 8) {
            val x = corners[i]
            val y = corners[i + 1]
            val rx = cx + (x - cx) * cos - (y - cy) * sin
            val ry = cy + (x - cx) * sin + (y - cy) * cos
            minL = min(minL, rx); minT = min(minT, ry); maxR = max(maxR, rx); maxB = max(maxB, ry)
            i += 2
        }
        return floatArrayOf(minL, minT, maxR, maxB)
    }

    /** Union bounds of the elements with the given ids (null when empty). */
    fun selectionBBox(content: PageContentDto, ids: Set<String>): FloatArray? {
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        content.strokes.forEach { s ->
            if (s.id in ids) {
                val bb = strokeBBox(s)
                l = min(l, bb[0]); t = min(t, bb[1]); r = max(r, bb[2]); b = max(b, bb[3])
            }
        }
        content.texts.forEach { x ->
            if (x.id in ids) {
                val bb = textBBox(x)
                l = min(l, bb[0]); t = min(t, bb[1]); r = max(r, bb[2]); b = max(b, bb[3])
            }
        }
        content.images.forEach { img ->
            if (img.id in ids) {
                val bb = imageBBox(img)
                l = min(l, bb[0]); t = min(t, bb[1]); r = max(r, bb[2]); b = max(b, bb[3])
            }
        }
        return if (l == Float.MAX_VALUE) null else floatArrayOf(l, t, r, b)
    }

    /** Bounds of every element on the page (used for snap guides). */
    fun allBBoxes(content: PageContentDto, exclude: Set<String>): List<FloatArray> {
        val out = ArrayList<FloatArray>()
        content.strokes.forEach { if (it.id !in exclude) out += strokeBBox(it) }
        content.texts.forEach { if (it.id !in exclude) out += textBBox(it) }
        content.images.forEach { if (it.id !in exclude) out += imageBBox(it) }
        return out
    }

    // ---- transforms ------------------------------------------------------------

    private fun scalePoint(x: Float, y: Float, sx: Float, sy: Float, ax: Float, ay: Float): Pair<Float, Float> =
        (ax + (x - ax) * sx) to (ay + (y - ay) * sy)

    /** Width factor that keeps ink looking natural under a non-uniform scale. */
    fun widthScale(sx: Float, sy: Float): Float = ((abs(sx) + abs(sy)) / 2f).coerceAtLeast(0.05f)

    fun scaleStroke(s: StrokeDto, sx: Float, sy: Float, ax: Float, ay: Float): StrokeDto {
        val ws = widthScale(sx, sy)
        return s.copy(
            size = (s.size * ws).coerceAtLeast(0.3f),
            points = s.points.map { p ->
                val (x, y) = scalePoint(p.x, p.y, sx, sy, ax, ay)
                p.copy(x = x, y = y)
            }
        )
    }

    /**
     * Uniform scaling (corner handles) scales the font with the box; a
     * one-axis stretch (edge handles) only changes the width so the glyphs are
     * never distorted — the text simply re-wraps.
     */
    fun scaleText(t: TextDto, sx: Float, sy: Float, ax: Float, ay: Float): TextDto {
        val (x, y) = scalePoint(t.x, t.y, sx, sy, ax, ay)
        val uniform = abs(abs(sx) - abs(sy)) < 0.01f
        return t.copy(
            x = x, y = y,
            size = if (uniform) (t.size * abs(sx)).coerceAtLeast(4f) else t.size,
            width = (t.width * abs(sx)).coerceAtLeast(8f)
        )
    }

    fun scaleImage(img: ImageDto, sx: Float, sy: Float, ax: Float, ay: Float): ImageDto {
        val (x, y) = scalePoint(img.x, img.y, sx, sy, ax, ay)
        return img.copy(x = x, y = y, w = (img.w * abs(sx)).coerceAtLeast(2f), h = (img.h * abs(sy)).coerceAtLeast(2f))
    }

    private fun rotatePoint(x: Float, y: Float, cx: Float, cy: Float, cos: Float, sin: Float): Pair<Float, Float> =
        (cx + (x - cx) * cos - (y - cy) * sin) to (cy + (x - cx) * sin + (y - cy) * cos)

    /** Rotates the stroke points by [angleDeg] (clockwise) around (cx, cy). */
    fun rotateStroke(s: StrokeDto, angleDeg: Float, cx: Float, cy: Float): StrokeDto {
        val rad = Math.toRadians(angleDeg.toDouble())
        val cos = cos(rad).toFloat()
        val sin = sin(rad).toFloat()
        return s.copy(points = s.points.map { p ->
            val (x, y) = rotatePoint(p.x, p.y, cx, cy, cos, sin)
            p.copy(x = x, y = y)
        })
    }

    /**
     * Rotates a text element: the box centre moves around the pivot and the
     * element's own rotation advances by the same angle.
     */
    fun rotateText(t: TextDto, angleDeg: Float, cx: Float, cy: Float): TextDto {
        val m = PagePainter.measureText(t)
        val w = m[0]
        val h = m[1]
        val rad = Math.toRadians(angleDeg.toDouble())
        val cos = cos(rad).toFloat()
        val sin = sin(rad).toFloat()
        val (ncx, ncy) = rotatePoint(t.x + w / 2f, t.y + h / 2f, cx, cy, cos, sin)
        return t.copy(x = ncx - w / 2f, y = ncy - h / 2f, rotation = (t.rotation + angleDeg) % 360f)
    }

    fun rotateImage(img: ImageDto, angleDeg: Float, cx: Float, cy: Float): ImageDto {
        val rad = Math.toRadians(angleDeg.toDouble())
        val cos = cos(rad).toFloat()
        val sin = sin(rad).toFloat()
        val (ncx, ncy) = rotatePoint(img.x + img.w / 2f, img.y + img.h / 2f, cx, cy, cos, sin)
        return img.copy(x = ncx - img.w / 2f, y = ncy - img.h / 2f, rotation = (img.rotation + angleDeg) % 360f)
    }

    /** Moves a point list by (dx, dy). */
    fun movePoints(points: List<InkPoint>, dx: Float, dy: Float): List<InkPoint> =
        points.map { it.copy(x = it.x + dx, y = it.y + dy) }
}
