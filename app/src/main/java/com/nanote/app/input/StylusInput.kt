package com.nanote.app.input

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** A stylus barrel button event, already de-bounced and classified. */
enum class StylusButtonKind { PRIMARY, SECONDARY }
enum class StylusButtonPressType { SINGLE, DOUBLE }

data class StylusButtonEvent(
    val kind: StylusButtonKind,
    val press: StylusButtonPressType
)

/**
 * Watches the raw Android input events (dispatched through the activity) to
 * read what Compose does not expose: stylus barrel buttons, tilt and hover.
 *
 * The events are tapped *without* consuming them, so normal Compose pointer
 * handling is completely unaffected — this is a passive observer.
 *
 * Barrel-button classification: a single PRIMARY press is delayed by
 * [DOUBLE_WINDOW_MS]; if a second press arrives within the window a DOUBLE
 * is emitted instead, so a mapped single-press action never fires together
 * with (and then immediately undo) a double-press action.
 */
object StylusInputMonitor {

    val buttonEvents: SharedFlow<StylusButtonEvent> = MutableSharedFlow(extraBufferCapacity = 16)

    /** Latest stylus state, for the diagnostics screen. */
    @Volatile var pressure: Float = 0f
        private set
    @Volatile var tilt: Float = 0f
        private set
    @Volatile var hover: Boolean = false
        private set
    @Volatile var eraser: Boolean = false
        private set
    @Volatile var lastButtons: Int = 0
        private set

    /** Uptime millis of the last stylus contact / hover (palm rejection). */
    @Volatile private var lastStylusActivityMs: Long = 0L

    private var lastPrimaryPressUptime = 0L
    private val handler = Handler(Looper.getMainLooper())
    private var pendingSingle: Runnable? = null
    private const val DOUBLE_WINDOW_MS = 350L

    /**
     * True while the stylus is (or was very recently) in use — the window in
     * which "balanced" palm rejection ignores finger input. Only real events
     * count, so devices without a stylus never trigger it.
     */
    fun stylusActiveRecently(windowMs: Long = 1500L): Boolean =
        pressure > 0f || hover ||
            (lastStylusActivityMs != 0L && SystemClock.uptimeMillis() - lastStylusActivityMs < windowMs)

    /** Call from Activity.dispatchTouchEvent. */
    fun onTouchEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE -> {
                val pressed = event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS
                val buttons = event.buttonState
                if (pressed) {
                    if (buttons and MotionEvent.BUTTON_STYLUS_PRIMARY != 0) emitPrimary()
                    if (buttons and MotionEvent.BUTTON_STYLUS_SECONDARY != 0) emitSecondary()
                }
                lastButtons = buttons
            }
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val tool = event.getToolType(0)
                if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
                    pressure = event.getPressure(0)
                    tilt = event.getAxisValue(MotionEvent.AXIS_TILT, 0)
                    eraser = tool == MotionEvent.TOOL_TYPE_ERASER
                    hover = false
                    lastStylusActivityMs = SystemClock.uptimeMillis()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tool = event.getToolType(0)
                if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
                    lastStylusActivityMs = SystemClock.uptimeMillis()
                }
                pressure = 0f
                tilt = 0f
            }
        }
    }

    /**
     * Call from Activity.dispatchGenericMotionEvent (hover). Purely
     * observational — the return value is informational only and must not
     * be used to consume the event.
     */
    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val tool = event.getToolType(0)
        if (tool != MotionEvent.TOOL_TYPE_STYLUS) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                hover = true
                pressure = 0f
                tilt = event.getAxisValue(MotionEvent.AXIS_TILT, 0)
                lastStylusActivityMs = SystemClock.uptimeMillis()
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                hover = false
                return true
            }
        }
        return false
    }

    private fun emitPrimary() {
        val now = SystemClock.uptimeMillis()
        val double = now - lastPrimaryPressUptime < DOUBLE_WINDOW_MS
        lastPrimaryPressUptime = now
        if (double) {
            // The earlier press turns out to be the first half of a double:
            // cancel its pending single-press action.
            pendingSingle?.let { handler.removeCallbacks(it) }
            pendingSingle = null
            (buttonEvents as MutableSharedFlow).tryEmit(
                StylusButtonEvent(StylusButtonKind.PRIMARY, StylusButtonPressType.DOUBLE)
            )
        } else {
            val pending = Runnable {
                pendingSingle = null
                (buttonEvents as MutableSharedFlow).tryEmit(
                    StylusButtonEvent(StylusButtonKind.PRIMARY, StylusButtonPressType.SINGLE)
                )
            }
            pendingSingle = pending
            handler.postDelayed(pending, DOUBLE_WINDOW_MS)
        }
    }

    private fun emitSecondary() {
        (buttonEvents as MutableSharedFlow).tryEmit(StylusButtonEvent(StylusButtonKind.SECONDARY, StylusButtonPressType.SINGLE))
    }

    /** Stylus-like input devices visible to the app (for the diagnostics list). */
    fun stylusDevices(): List<InputDevice> {
        val out = ArrayList<InputDevice>()
        for (id in InputDevice.getDeviceIds()) {
            val d = InputDevice.getDevice(id) ?: continue
            val stylusBit: Int = InputDevice.SOURCE_STYLUS
            val touchBit: Int = InputDevice.SOURCE_TOUCHSCREEN
            if (d.sources and stylusBit != 0 || d.sources and touchBit != 0) out.add(d)
        }
        return out
    }
}
