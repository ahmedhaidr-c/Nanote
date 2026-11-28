package com.nanote.app.ink

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.nanote.app.domain.ShapeConfig
import com.nanote.app.domain.ShapeType

/**
 * Path-based rendering of a shape with its configuration — used for the live
 * preview while dragging and for the shape picker thumbnails. It shares the
 * geometry with the committed ink ([ShapeGeometry]), so the preview matches
 * the stored result exactly.
 */
object ShapeRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun draw(
        canvas: Canvas,
        type: ShapeType,
        x1: Float, y1: Float, x2: Float, y2: Float,
        cfg: ShapeConfig,
        scale: Float = 1f
    ) {
        if (type.hasFill && cfg.filled) {
            val path = Path()
            if (ShapeGeometry.fillPath(type, x1, y1, x2, y2, path)) {
                fillPaint.color = cfg.fillColor.toInt()
                fillPaint.alpha = (cfg.fillOpacity * 255).toInt().coerceIn(0, 255)
                canvas.drawPath(path, fillPaint)
            }
        }
        val outline = Path()
        ShapeGeometry.outlinePath(type, x1, y1, x2, y2, outline)
        outlinePaint.color = cfg.color.toInt()
        outlinePaint.alpha = 255
        outlinePaint.strokeWidth = cfg.strokeWidth * scale
        canvas.drawPath(outline, outlinePaint)
    }
}
