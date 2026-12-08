package com.nanote.app.input

import com.nanote.app.data.PressureCurve
import com.nanote.app.data.StylusSettings
import kotlin.math.pow

/**
 * Pressure Processing Engine — the single place raw digitizer pressure
 * becomes the value the renderer sees.
 *
 * Pipeline:  normalize (min/max clamp to the pen's real range)
 *          → threshold (tiny contacts / palm drift map to 0)
 *          → curve (SOFT / BALANCED / FIRM / LINEAR / CUSTOM gamma)
 *          → width response (how much pressure changes the width)
 *
 * The EMA smoothing runs per stroke in the editor view model.
 * All settings come from [StylusSettings] so profiles switch behaviour
 * atomically, and every pen maps through its OWN range — a pen reporting a
 * maximum of 0.62 keeps full expressiveness after normalization.
 */
object PressureEngine {

    /** Raw → normalized 0..1 using the pen's learned range. */
    fun normalize(raw: Float, s: StylusSettings): Float {
        val min = s.pressureMin.coerceIn(0f, 0.9f)
        val max = s.pressureMax.coerceAtLeast(min + 0.05f).coerceIn(0.1f, 1f)
        val p = (raw - min) / (max - min)
        return p.coerceIn(0f, 1f)
    }

    /** Applies the response curve to a normalized 0..1 pressure. */
    fun curve(normalized: Float, s: StylusSettings): Float {
        val p = normalized.coerceIn(0f, 1f)
        val shaped = when (s.pressureCurve) {
            PressureCurve.SOFT -> p * p * p
            PressureCurve.FIRM -> p.pow(0.5f)
            PressureCurve.LINEAR -> p
            PressureCurve.CUSTOM -> p.pow(s.customCurveGamma.coerceIn(0.3f, 4f))
            else -> p * p * (3f - 2f * p) // BALANCED (smoothstep)
        }
        return shaped.coerceIn(0f, 1f)
    }

    /**
     * Full mapping for a new ink point: normalize → threshold → curve →
     * strength → width response. This is what `InkPoint.p` stores, so the
     * renderer needs no knowledge of the engine.
     */
    fun mapPoint(raw: Float, s: StylusSettings): Float {
        val p = normalize(raw, s)
        if (p < s.pressureThreshold) return 0f
        val shaped = curve(p, s)
        val strength = shaped * s.pressureStrength
        // Width response: 0 → constant 0.6 "pen" width, 1 → natural, 2 → exaggerated.
        val widthModulated = 0.6f + (strength - 0.6f) * s.widthResponse.coerceIn(0f, 2f)
        return widthModulated.coerceIn(0.02f, 1f)
    }

    /** EMA smoothing for the live stroke (factor from settings: 0 = raw). */
    fun smooth(previous: Float, current: Float, s: StylusSettings): Float {
        val alpha = 1f - s.pressureSmoothing.coerceIn(0f, 0.95f)
        return previous + (current - previous) * alpha
    }

    /**
     * Tilt contribution to the effective pressure (wide-marker feel):
     * tilt is 0 (perpendicular) .. ~π/2 (flat); sensitivity scales it.
     */
    fun tiltBoost(pressure: Float, tilt: Float, s: StylusSettings): Float {
        if (!s.tiltWidth || tilt <= 0f) return pressure
        val boost = 1f + tilt.coerceIn(0f, 1.5f) * 0.45f * s.tiltSensitivity.coerceIn(0f, 2f)
        return (pressure * boost).coerceIn(0.02f, 1f)
    }

    /**
     * Shading: flat pen angle keeps more of the stroke's opacity budget for
     * the dark, soft pencil look (opacityResponse 0..1, 0 = off).
     */
    fun shadingAlpha(baseAlpha: Int, pressure: Float, s: StylusSettings): Int {
        if (s.opacityResponse <= 0.01f) return baseAlpha
        val factor = 1f - s.opacityResponse.coerceIn(0f, 1f) * (1f - pressure.coerceIn(0f, 1f)) * 0.75f
        return (baseAlpha * factor).toInt().coerceIn(8, 255)
    }
}
