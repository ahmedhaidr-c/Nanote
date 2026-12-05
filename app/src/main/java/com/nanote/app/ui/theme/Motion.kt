package com.nanote.app.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Central motion tokens for Nanote: every animation uses one of these
 * durations and easings so the whole app shares one motion language.
 *
 * Durations (ms): Instant 90 · Fast 150 · Normal 240 · Emphasized 380.
 * The brand intro uses its own timeline (see [BrandIntroTimings]).
 */
object Motion {
    const val Instant = 90
    const val Fast = 150
    const val Normal = 240
    const val Emphasized = 380

    /** Standard accelerating-then-decelerating curve for UI moves. */
    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** Decelerating curve for elements entering the screen. */
    val Decelerate: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)
    /** Emphasised curve for larger transitions (panels, sidebars). */
    val EmphasizedEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Accelerating curve for elements leaving the screen. */
    val Accelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}

/** Brand intro timeline (ms), tuned for a ~3 s sequence. */
object BrandIntroTimings {
    const val LOGO_IN = 450
    const val LOGO_HOLD = 200
    const val EXPAND = 850
    const val EXPANDED_HOLD = 350
    const val RETRACT = 650
    const val TAGLINE_1 = 550
    const val TAGLINE_2 = 450
    const val TAGLINE_HOLD = 700
    const val EXIT = 450
}

/** Whether interface motion is enabled right now (settings + system scale). */
val LocalMotion = androidx.compose.runtime.staticCompositionLocalOf { true }

/**
 * True when animations should run. False when the user disabled motion in the
 * app settings or the system animator scale is 0 ("Remove animations").
 */
@Composable
fun rememberMotionEnabled(userReduceMotion: Boolean): Boolean {
    val context = LocalContext.current
    val systemScale = remember {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }
    return !userReduceMotion && systemScale > 0f
}
