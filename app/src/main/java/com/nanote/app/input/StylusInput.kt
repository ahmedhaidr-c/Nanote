package com.nanote.app.input

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** A stylus barrel button event, already de-bounced and classified. */
enum class StylusButtonKind { PRIMARY, SECONDARY }
enum class StylusButtonPressType { SINGLE, DOUBLE }

data class StylusButtonEvent(
    val kind: StylusButtonKind,
    val press: StylusButtonPressType
)

/**
 * Everything the passive observer currently knows about the pen — used by the
 * hover cursor, palm rejection, the diagnostics screen and the test screen.
 * Coordinates are window-space pixels (the same MotionEvent x/y the system
 * delivers).
 */
data class StylusLiveState(
    val active: Boolean = false,
    val hover: Boolean = false,
    val hoverX: Float = 0f,
    val hoverY: Float = 0f,
    val pressure: Float = 0f,
    val tilt: Float = 0f,
    val orientation: Float = 0f,
    val distance: Float = 0f,
    val eraser: Boolean = false,
    val buttons: Int = 0,
    val toolType: Int = 0,
    val deviceId: Int = -1,
    val deviceName: String = "",
    val timestampMs: Long = 0L
)

/** Features that were ever observed live — powers the capability report. */
data class StylusObservations(
    val sawPressure: Boolean = false,
    val sawTilt: Boolean = false,
    val sawOrientation: Boolean = false,
    val sawDistance: Boolean = false,
    val sawHover: Boolean = false,
    val sawEraser: Boolean = false,
    val sawPrimaryButton: Boolean = false,
    val sawSecondaryButton: Boolean = false,
    val sawBarrelRotation: Boolean = false,
    /** Highest stylus pressure ever seen (auto pressure-range learning). */
    val maxPressure: Float = 0f
)

/**
 * Watches the raw Android input events (dispatched through the activity) to
 * read what Compose does not expose: stylus barrel buttons, tilt, orientation,
 * hover position, distance and the eraser end.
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

    // Emission goes through the PRIVATE sources below; the public properties
    // are read-only views. Never cast a view back to MutableSharedFlow —
    // asSharedFlow() wraps the flow in a ReadonlySharedFlow and such a cast
    // throws ClassCastException on the main thread (that is exactly how
    // v2.3.3 crashed on every stylus hover / barrel button / eraser touch).
    private val _buttonEvents = MutableSharedFlow<StylusButtonEvent>(extraBufferCapacity = 16)
    /** Barrel-button events, already de-bounced and classified. */
    val buttonEvents: SharedFlow<StylusButtonEvent> = _buttonEvents.asSharedFlow()

    private val _eventLog = MutableSharedFlow<String>(extraBufferCapacity = 64)
    /** Human-readable event log for the stylus test screen. */
    val eventLog: SharedFlow<String> = _eventLog.asSharedFlow()

    private val _liveState = MutableStateFlow(StylusLiveState())
    /** Live stylus state; recomposes whatever collects it (hover cursor…). */
    val liveState: StateFlow<StylusLiveState> = _liveState.asStateFlow()

    private val _observations = MutableStateFlow(StylusObservations())
    val observations: StateFlow<StylusObservations> = _observations.asStateFlow()

    /** Latest stylus state, kept for quick non-reactive reads. */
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

    private var maxPressureSeen = 0f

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
                    if (buttons and MotionEvent.BUTTON_STYLUS_PRIMARY != 0) {
                        emitPrimary()
                        noteObservation({ it.copy(sawPrimaryButton = true) })
                        logEvent("Barrel button: primary press")
                    }
                    if (buttons and MotionEvent.BUTTON_STYLUS_SECONDARY != 0) {
                        emitSecondary()
                        noteObservation({ it.copy(sawSecondaryButton = true) })
                        logEvent("Barrel button: secondary press")
                    }
                }
                lastButtons = buttons
                _liveState.value = _liveState.value.copy(buttons = buttons)
            }
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val tool = event.getToolType(0)
                if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
                    val p = event.getPressure(0)
                    val t = event.getAxisValue(MotionEvent.AXIS_TILT, 0)
                    val o = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, 0)
                    val d = event.getAxisValue(MotionEvent.AXIS_DISTANCE, 0)
                    val dev = event.device
                    val name = dev?.name ?: ""
                    val id = dev?.id ?: -1
                    val isEraser = tool == MotionEvent.TOOL_TYPE_ERASER
                    if (p > maxPressureSeen) {
                        maxPressureSeen = p
                        noteObservation({ it.copy(maxPressure = maxPressureSeen) })
                    }
                    pressure = p
                    tilt = t
                    eraser = isEraser
                    hover = false
                    lastStylusActivityMs = SystemClock.uptimeMillis()
                    noteObservation {
                        it.copy(
                            sawPressure = it.sawPressure || p > 0.02f,
                            sawTilt = it.sawTilt || t > 0.02f,
                            sawOrientation = it.sawOrientation || o > 0.02f || o < -0.02f,
                            sawDistance = it.sawDistance || d > 0.02f,
                            sawEraser = it.sawEraser || isEraser
                        )
                    }
                    _liveState.value = StylusLiveState(
                        active = true,
                        hover = false,
                        hoverX = event.x,
                        hoverY = event.y,
                        pressure = p,
                        tilt = t,
                        orientation = o,
                        distance = d,
                        eraser = isEraser,
                        buttons = event.buttonState,
                        toolType = tool,
                        deviceId = id,
                        deviceName = name,
                        timestampMs = System.currentTimeMillis()
                    )
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && tool == MotionEvent.TOOL_TYPE_ERASER) {
                        logEvent("Eraser end touch")
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tool = event.getToolType(0)
                if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
                    lastStylusActivityMs = SystemClock.uptimeMillis()
                    // Only the pen lifting ends the pen state — a finger/palm
                    // lifting mid-stroke must not zero the live pressure readouts.
                    pressure = 0f
                    tilt = 0f
                    _liveState.value = _liveState.value.copy(active = false, pressure = 0f, tilt = 0f)
                }
            }
        }
    }

    /**
     * Call from Activity.dispatchGenericMotionEvent (hover). Purely
     * observational — the return value is informational only and must not be
     * used to consume the event.
     */
    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val tool = event.getToolType(0)
        if (tool != MotionEvent.TOOL_TYPE_STYLUS) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                hover = true
                pressure = 0f
                tilt = event.getAxisValue(MotionEvent.AXIS_TILT, 0)
                val dist = event.getAxisValue(MotionEvent.AXIS_DISTANCE, 0)
                val orient = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, 0)
                lastStylusActivityMs = SystemClock.uptimeMillis()
                noteObservation {
                    it.copy(
                        sawHover = true,
                        sawTilt = it.sawTilt || tilt > 0.02f,
                        sawDistance = it.sawDistance || dist > 0.02f,
                        sawOrientation = it.sawOrientation || orient > 0.02f || orient < -0.02f
                    )
                }
                if (event.actionMasked == MotionEvent.ACTION_HOVER_ENTER) logEvent("Hover: pen entered range")
                _liveState.value = StylusLiveState(
                    active = true,
                    hover = true,
                    hoverX = event.x,
                    hoverY = event.y,
                    pressure = 0f,
                    tilt = tilt,
                    orientation = orient,
                    distance = dist,
                    eraser = false,
                    buttons = event.buttonState,
                    toolType = tool,
                    deviceId = event.device?.id ?: -1,
                    deviceName = event.device?.name ?: "",
                    timestampMs = System.currentTimeMillis()
                )
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                hover = false
                logEvent("Hover: pen left range")
                _liveState.value = _liveState.value.copy(active = false, hover = false)
                return true
            }
        }
        return false
    }

    /** Test-screen helper: forget everything observed so far. */
    fun resetObservations() {
        maxPressureSeen = 0f
        _observations.value = StylusObservations()
    }

    private fun noteObservation(block: (StylusObservations) -> StylusObservations) {
        _observations.value = block(_observations.value)
    }

    private fun logEvent(message: String) {
        _eventLog.tryEmit(message)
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
            _buttonEvents.tryEmit(
                StylusButtonEvent(StylusButtonKind.PRIMARY, StylusButtonPressType.DOUBLE)
            )
        } else {
            val pending = Runnable {
                pendingSingle = null
                _buttonEvents.tryEmit(
                    StylusButtonEvent(StylusButtonKind.PRIMARY, StylusButtonPressType.SINGLE)
                )
            }
            pendingSingle = pending
            handler.postDelayed(pending, DOUBLE_WINDOW_MS)
        }
    }

    private fun emitSecondary() {
        _buttonEvents.tryEmit(StylusButtonEvent(StylusButtonKind.SECONDARY, StylusButtonPressType.SINGLE))
    }

    /** Stylus-like input devices visible to the app (for the diagnostics list). */
    fun stylusDevices(): List<InputDevice> {
        val out = ArrayList<InputDevice>()
        for (id in InputDevice.getDeviceIds()) {
            val d = InputDevice.getDevice(id) ?: continue
            val stylusBit: Int = InputDevice.SOURCE_STYLUS
            // v2.3.8: audit fix — every built-in touchscreen also reported the
            // touch source, flooding the diagnostics list with finger
            // digitizers. A touch source now only counts when the device is
            // external (e.g. a USB/BLE drawing tablet).
            val externalTouch = d.sources and InputDevice.SOURCE_TOUCHSCREEN != 0 && d.isExternal
            if (d.sources and stylusBit != 0 || externalTouch) out.add(d)
        }
        return out
    }
}
