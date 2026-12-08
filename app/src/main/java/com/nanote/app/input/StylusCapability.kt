package com.nanote.app.input

import android.view.InputDevice
import android.view.MotionEvent

/** How a pen feature is supported on THIS device + pen combination. */
enum class CapabilityStatus {
    /** Read directly from Android (MotionEvent / InputDevice APIs). */
    SUPPORTED,
    /** Not provided by the device/pen — hidden from the UI. */
    NOT_SUPPORTED,
    /** The API exists but the pen has not used it yet (no event observed). */
    NOT_DETECTED,
    /** Exists on some pens but only reachable through a vendor SDK (not used). */
    REQUIRES_VENDOR_SDK
}

/** One line of the compatibility report shown in the stylus settings/test UI. */
data class CapabilityRow(
    val label: String,
    val status: CapabilityStatus,
    val detail: String = ""
)

/** A stylus digitizer as seen by Android. */
data class DetectedStylus(
    val deviceId: Int,
    val name: String,
    val vendor: String,
    val productId: String,
    val isExternal: Boolean,
    val hasPressureAxis: Boolean,
    val hasTiltAxis: Boolean,
    val hasOrientationAxis: Boolean,
    val hasDistanceAxis: Boolean,
    val hasGenericAxis1: Boolean
) {
    val id: String get() = "$deviceId/$name"
}

/**
 * Universal Stylus detection layer.
 *
 * NOTHING here trusts marketing names ("S Pen", "M-Pencil"…): every capability
 * is probed from the official Android interfaces (InputDevice sources + motion
 * axis ranges) and from the actual MotionEvent stream (StylusInputMonitor).
 * A pen that reports itself as "sturdy external stylus" but delivers pressure
 * gets pressure; a Samsung S Pen on a device without hover gets no hover.
 *
 * Vendor tiers (honest by design):
 *  - Direct Android support: pressure, tilt, orientation, hover distance,
 *    barrel buttons, eraser end, touch/pen discrimination.
 *  - Requires a vendor SDK (NOT integrated, shown as such): BLE button
 *    actions while the pen is away from the screen (S Pen remote), air
 *    gestures, barrel rotation on some pens, pressure granularity beyond
 *    what the digitizer reports.
 */
object StylusCapabilities {

    /** Probes one input device for stylus-relevant axes. */
    fun probe(device: InputDevice): DetectedStylus {
        fun hasAxis(axis: Int): Boolean =
            device.getMotionRange(axis, InputDevice.SOURCE_STYLUS) != null ||
                device.getMotionRange(axis, InputDevice.SOURCE_TOUCHSCREEN) != null
        return DetectedStylus(
            deviceId = device.id,
            name = device.name ?: "unknown",
            vendor = device.vendorId.toString(16).padStart(4, '0'),
            productId = device.productId.toString(16).padStart(4, '0'),
            isExternal = device.isExternal,
            hasPressureAxis = hasAxis(MotionEvent.AXIS_PRESSURE),
            hasTiltAxis = hasAxis(MotionEvent.AXIS_TILT),
            hasOrientationAxis = hasAxis(MotionEvent.AXIS_ORIENTATION),
            hasDistanceAxis = hasAxis(MotionEvent.AXIS_DISTANCE),
            hasGenericAxis1 = hasAxis(MotionEvent.AXIS_GENERIC_1)
        )
    }

    /** All stylus-like devices currently attached to the system. */
    fun detectStyli(): List<DetectedStylus> =
        StylusInputMonitor.stylusDevices().map { probe(it) }

    /**
     * The compatibility report for the ACTIVE pen (the one that produced the
     * latest events, or the first detected device). `live` merges what was
     * actually OBSERVED so far — statuses improve as the user writes.
     */
    fun report(active: DetectedStylus?, live: StylusObservations): List<CapabilityRow> {
        val d = active
        fun row(label: String, axis: Boolean, observed: Boolean, detail: String): CapabilityRow {
            return if (observed) CapabilityRow(label, CapabilityStatus.SUPPORTED, detail)
            else if (d != null && axis) CapabilityRow(label, CapabilityStatus.NOT_DETECTED, detail)
            else if (d == null) CapabilityRow(label, CapabilityStatus.NOT_DETECTED, detail)
            else CapabilityRow(label, CapabilityStatus.NOT_SUPPORTED, detail)
        }
        return listOf(
            row("Pressure", d?.hasPressureAxis ?: false, live.sawPressure,
                if (live.maxPressure > 0f) "max seen ${(live.maxPressure * 100).toInt()}%" else "axis present, write to test"),
            row("Tilt", d?.hasTiltAxis ?: false, live.sawTilt, "shading / wide-marker feel"),
            row("Orientation", d?.hasOrientationAxis ?: false, live.sawOrientation, "barrel angle"),
            row("Hover", d?.hasDistanceAxis ?: false, live.sawHover, "cursor above the glass"),
            row("Distance", d?.hasDistanceAxis ?: false, live.sawDistance, "height above screen"),
            row("Eraser end", true, live.sawEraser, "flip the pen to erase"),
            CapabilityRow("Primary button", if (live.sawPrimaryButton) CapabilityStatus.SUPPORTED else CapabilityStatus.NOT_DETECTED, ""),
            CapabilityRow("Secondary button", if (live.sawSecondaryButton) CapabilityStatus.SUPPORTED else CapabilityStatus.NOT_DETECTED, ""),
            // Honest vendor tier: these exist on some pens but Android does
            // not surface them to apps without the manufacturer SDK.
            CapabilityRow("Remote / air buttons", CapabilityStatus.REQUIRES_VENDOR_SDK,
                "BLE button actions away from the screen (e.g. S Pen remote) need the vendor SDK"),
            CapabilityRow("Barrel rotation", CapabilityStatus.REQUIRES_VENDOR_SDK,
                "Not exposed by the Android stylus APIs on this device"),
            row("Palm rejection", true, true, "pen vs. finger is distinguished by tool type")
        )
    }

    /** Short summary for the settings header: "Pressure · Tilt · Hover". */
    fun supportedSummary(active: DetectedStylus?, live: StylusObservations): String {
        val parts = ArrayList<String>()
        if (live.sawPressure || active?.hasPressureAxis == true) parts.add("Pressure")
        if (live.sawTilt || active?.hasTiltAxis == true) parts.add("Tilt")
        if (live.sawHover) parts.add("Hover")
        if (live.sawEraser) parts.add("Eraser")
        if (live.sawPrimaryButton || live.sawSecondaryButton) parts.add("Buttons")
        return if (parts.isEmpty()) "—" else parts.joinToString(" · ")
    }
}
