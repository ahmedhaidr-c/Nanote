@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.settings

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nanote.app.R
import com.nanote.app.data.SettingsRepository
import com.nanote.app.data.StylusProfile
import com.nanote.app.data.StylusSettings
import com.nanote.app.data.TwoFingerAction
import com.nanote.app.input.CapabilityStatus
import com.nanote.app.input.StylusCapabilities
import com.nanote.app.input.StylusInputMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class StylusSettingsViewModel @Inject constructor(
    private val repo: SettingsRepository
) : ViewModel() {

    val settings: StateFlow<StylusSettings> = repo.stylusSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, StylusSettings())

    /** Writes without touching the profile label (used by profile functions). */
    private fun raw(transform: (StylusSettings) -> StylusSettings) {
        viewModelScope.launch { repo.setStylusSettings(transform(settings.value)) }
    }

    /**
     * Manual edit: any change to the tunables detaches from the active profile
     * so the profile chips always reflect reality ("custom" after tweaks).
     */
    fun update(transform: (StylusSettings) -> StylusSettings) {
        viewModelScope.launch {
            val current = settings.value
            val next = transform(current)
            if (next == current) return@launch
            val detached = if (next.profile == current.profile && current.profile != "CUSTOM") {
                next.copy(profile = "CUSTOM")
            } else next
            repo.setStylusSettings(detached)
        }
    }

    /** Applies a built-in profile (keeps the stored custom list). */
    fun applyBuiltin(name: String) {
        val preset = StylusSettings.PROFILES.firstOrNull { it.first == name }?.second ?: return
        raw { current -> preset.copy(customProfiles = current.customProfiles, profile = name) }
    }

    /** Applies a custom profile (keeps the stored list intact). */
    fun applyCustom(id: String) {
        raw { current ->
            val p = current.customProfiles.firstOrNull { it.id == id } ?: return@raw current
            p.settings.copy(customProfiles = current.customProfiles, profile = "CUSTOM:${p.id}")
        }
    }

    /** Saves the current settings as a new custom profile. */
    fun saveCustomProfile(name: String) {
        if (name.isBlank()) return
        raw { current ->
            val profile = StylusProfile(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                settings = current.payload()
            )
            current.copy(
                customProfiles = current.customProfiles + profile,
                profile = "CUSTOM:${profile.id}"
            )
        }
    }

    fun renameCustomProfile(id: String, name: String) {
        if (name.isBlank()) return
        raw { current ->
            current.copy(
                customProfiles = current.customProfiles.map {
                    if (it.id == id) it.copy(name = name.trim()) else it
                }
            )
        }
    }

    fun duplicateCustomProfile(id: String) {
        raw { current ->
            val src = current.customProfiles.firstOrNull { it.id == id } ?: return@raw current
            val copy = StylusProfile(
                id = UUID.randomUUID().toString(),
                name = src.name + " 2",
                settings = src.settings
            )
            current.copy(customProfiles = current.customProfiles + copy)
        }
    }

    fun deleteCustomProfile(id: String) {
        raw { current ->
            val wasActive = current.profile == "CUSTOM:$id"
            val remaining = current.customProfiles.filterNot { it.id == id }
            if (wasActive) {
                // Deleting the active profile falls back to the Writing preset.
                StylusSettings.PROFILES.first { it.first == "WRITING" }.second
                    .copy(customProfiles = remaining)
            } else {
                current.copy(customProfiles = remaining)
            }
        }
    }

    fun resetToDefaults() {
        raw { current -> StylusSettings().copy(customProfiles = current.customProfiles) }
    }
}

/**
 * Universal Stylus Settings — one center for every pen feature:
 * detected styluses + capabilities, button mapping, the pressure engine with a
 * live test pad, tilt, hover, eraser, finger behaviour, palm rejection and
 * full profile management. Options that the current pen does not support are
 * hidden, and vendor-SDK-only features are labelled as such.
 */
@Composable
fun StylusSettingsScreen(
    onBack: () -> Unit,
    onOpenTest: () -> Unit,
    vm: StylusSettingsViewModel = hiltViewModel()
) {
    val stylus by vm.settings.collectAsStateWithLifecycle()
    val observations by StylusInputMonitor.observations.collectAsStateWithLifecycle()

    var newProfileOpen by remember { mutableStateOf(false) }
    var renameProfile by remember { mutableStateOf<StylusProfile?>(null) }
    var deleteProfile by remember { mutableStateOf<StylusProfile?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stylus_universal_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                },
                actions = {
                    IconButton(onClick = onOpenTest) {
                        Icon(Icons.Rounded.Speed, stringResource(R.string.stylus_test_title))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---- detected styluses + capability summary ----
            val devices = remember { StylusCapabilities.detectStyli() }
            SectionTitle(stringResource(R.string.stylus_detected_pens))
            if (devices.isEmpty()) {
                HintText(stringResource(R.string.stylus_none_detected))
            } else {
                devices.forEach { d ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(d.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                stringResource(R.string.stylus_device_details, d.vendor, d.productId),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                StylusCapabilities.supportedSummary(devices.firstOrNull(), observations),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            TextButton(onClick = onOpenTest) {
                Text(stringResource(R.string.stylus_open_test))
            }
            HorizontalDivider()

            // ---- profiles ----
            SectionTitle(stringResource(R.string.stylus_profile))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                StylusSettings.PROFILES.forEach { (name, _) ->
                    FilterChip(
                        selected = stylus.profile == name,
                        onClick = { vm.applyBuiltin(name) },
                        label = { Text(stringResource(StylusSettings.profileLabelRes(name))) }
                    )
                }
            }
            if (stylus.customProfiles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    stylus.customProfiles.forEach { p ->
                        val active = stylus.profile == "CUSTOM:${p.id}"
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                            ) {
                                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = { vm.applyCustom(p.id) }, enabled = !active) {
                                    Icon(Icons.Rounded.Check, stringResource(R.string.apply), Modifier.size(18.dp))
                                }
                                IconButton(onClick = { renameProfile = p }) {
                                    Icon(Icons.Rounded.Edit, stringResource(R.string.rename), Modifier.size(18.dp))
                                }
                                IconButton(onClick = { vm.duplicateCustomProfile(p.id) }) {
                                    Icon(Icons.Rounded.ContentCopy, stringResource(R.string.duplicate), Modifier.size(18.dp))
                                }
                                IconButton(onClick = { deleteProfile = p }) {
                                    Icon(Icons.Rounded.Delete, stringResource(R.string.delete), Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { newProfileOpen = true }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.stylus_save_profile))
                }
                TextButton(onClick = { vm.resetToDefaults() }) {
                    Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.stylus_reset_defaults))
                }
            }
            HorizontalDivider()

            // ---- buttons ----
            SectionTitle(stringResource(R.string.stylus_buttons))
            StylusActionRow(stringResource(R.string.stylus_primary_button), stylus.primaryAction) { a -> vm.update { it.copy(primaryAction = a) } }
            StylusActionRow(stringResource(R.string.stylus_double_press), stylus.doublePressAction) { a -> vm.update { it.copy(doublePressAction = a) } }
            StylusActionRow(stringResource(R.string.stylus_secondary_button), stylus.secondaryAction) { a -> vm.update { it.copy(secondaryAction = a) } }
            HorizontalDivider()

            // ---- pressure ----
            SectionTitle(stringResource(R.string.stylus_pressure_title))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(
                    "SOFT" to R.string.stylus_curve_soft,
                    "BALANCED" to R.string.stylus_curve_balanced,
                    "FIRM" to R.string.stylus_curve_firm,
                    "LINEAR" to R.string.stylus_curve_linear,
                    "CUSTOM" to R.string.stylus_curve_custom
                ).forEach { (c, label) ->
                    FilterChip(
                        selected = stylus.pressureCurve == c,
                        onClick = { vm.update { it.copy(pressureCurve = c) } },
                        label = { Text(stringResource(label)) }
                    )
                }
            }
            if (stylus.pressureCurve == "CUSTOM") {
                LabelSlider(
                    stringResource(R.string.stylus_custom_gamma),
                    stylus.customCurveGamma, 0.4f..3.5f
                ) { v -> vm.update { it.copy(customCurveGamma = v) } }
            }
            LabelSlider(stringResource(R.string.pressure_strength), stylus.pressureStrength, 0.25f..2f) { v -> vm.update { it.copy(pressureStrength = v) } }
            LabelSlider(stringResource(R.string.stylus_min_pressure), stylus.pressureMin, 0f..0.5f) { v -> vm.update { it.copy(pressureMin = v.coerceAtMost(stylus.pressureMax - 0.1f)) } }
            LabelSlider(stringResource(R.string.stylus_max_pressure), stylus.pressureMax, 0.1f..1f) { v -> vm.update { it.copy(pressureMax = v.coerceAtLeast(stylus.pressureMin + 0.1f)) } }
            LabelSlider(stringResource(R.string.stylus_pressure_threshold), stylus.pressureThreshold, 0f..0.3f) { v -> vm.update { it.copy(pressureThreshold = v) } }
            LabelSlider(stringResource(R.string.stylus_pressure_smoothing), stylus.pressureSmoothing, 0f..0.95f) { v -> vm.update { it.copy(pressureSmoothing = v) } }
            LabelSlider(stringResource(R.string.stylus_width_response), stylus.widthResponse, 0f..2f) { v -> vm.update { it.copy(widthResponse = v) } }
            LabelSlider(stringResource(R.string.stylus_opacity_response), stylus.opacityResponse, 0f..1f) { v -> vm.update { it.copy(opacityResponse = v) } }
            if (observations.maxPressure > 0f) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.stylus_max_seen, (observations.maxPressure * 100).toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        // Learn the pen's real range from what was observed.
                        vm.update { it.copy(pressureMax = (observations.maxPressure * 1.05f).coerceIn(0.15f, 1f)) }
                    }) { Text(stringResource(R.string.stylus_autorange)) }
                }
            }
            // live test pad
            Text(stringResource(R.string.stylus_pressure_test_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PressureTestPad(stylus)
            HorizontalDivider()

            // ---- tilt (only when the pen supports it) ----
            val tiltAvailable = observations.sawTilt || devices.any { it.hasTiltAxis }
            if (tiltAvailable) {
                SectionTitle(stringResource(R.string.stylus_tilt_title))
                SwitchRow(stringResource(R.string.stylus_tilt_width), stylus.tiltWidth) { v -> vm.update { it.copy(tiltWidth = v) } }
                SwitchRow(stringResource(R.string.stylus_tilt_shading), stylus.tiltShading) { v -> vm.update { it.copy(tiltShading = v) } }
                if (stylus.tiltWidth || stylus.tiltShading) {
                    LabelSlider(stringResource(R.string.stylus_tilt_sensitivity), stylus.tiltSensitivity, 0.2f..2f) { v -> vm.update { it.copy(tiltSensitivity = v) } }
                }
                HorizontalDivider()
            }

            // ---- hover ----
            SectionTitle(stringResource(R.string.stylus_hover_title))
            SwitchRow(stringResource(R.string.stylus_hover_cursor), stylus.hoverCursor) { v -> vm.update { it.copy(hoverCursor = v) } }
            if (stylus.hoverCursor) {
                SwitchRow(stringResource(R.string.stylus_hover_preview), stylus.hoverSizePreview) { v -> vm.update { it.copy(hoverSizePreview = v) } }
                LabelSlider(stringResource(R.string.stylus_hover_opacity), stylus.hoverCursorOpacity, 0.05f..1f) { v -> vm.update { it.copy(hoverCursorOpacity = v) } }
            }
            Text(stringResource(R.string.stylus_hover_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()

            // ---- eraser ----
            SectionTitle(stringResource(R.string.stylus_eraser_title))
            LabelSlider(stringResource(R.string.stylus_eraser_size), stylus.eraserSize, 6f..60f) { v -> vm.update { it.copy(eraserSize = v) } }
            Text(stringResource(R.string.stylus_eraser_modes_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()

            // ---- finger + palm rejection ----
            SectionTitle(stringResource(R.string.finger_behaviour))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "DRAW" to R.string.finger_draw,
                    "SCROLL" to R.string.finger_scroll,
                    "IGNORE" to R.string.finger_ignore
                ).forEach { (f, label) ->
                    FilterChip(selected = stylus.fingerAction == f, onClick = { vm.update { it.copy(fingerAction = f) } }, label = { Text(stringResource(label)) })
                }
            }
            SectionTitle(stringResource(R.string.stylus_two_fingers))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TwoFingerAction.ZOOM_PAN to R.string.stylus_two_zoom_pan,
                    TwoFingerAction.ZOOM_ONLY to R.string.stylus_two_zoom,
                    TwoFingerAction.PAN_ONLY to R.string.stylus_two_pan
                ).forEach { (t, label) ->
                    FilterChip(selected = stylus.twoFingerAction == t, onClick = { vm.update { it.copy(twoFingerAction = t) } }, label = { Text(stringResource(label)) })
                }
            }
            SectionTitle(stringResource(R.string.palm_rejection))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(
                    "AUTO" to R.string.palm_auto,
                    "OFF" to R.string.palm_off,
                    "BALANCED" to R.string.palm_balanced,
                    "STRICT" to R.string.palm_strict
                ).forEach { (p, label) ->
                    FilterChip(selected = stylus.palmRejection == p, onClick = { vm.update { it.copy(palmRejection = p) } }, label = { Text(stringResource(label)) })
                }
            }
            Text(stringResource(R.string.finger_palm_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }

    // ---- profile dialogs ----
    if (newProfileOpen) {
        TextEntryDialog(
            title = stringResource(R.string.stylus_save_profile),
            label = stringResource(R.string.profile_name),
            onDismiss = { newProfileOpen = false },
            onConfirm = {
                vm.saveCustomProfile(it)
                newProfileOpen = false
            }
        )
    }
    renameProfile?.let { p ->
        TextEntryDialog(
            title = stringResource(R.string.rename),
            label = stringResource(R.string.profile_name),
            initial = p.name,
            onDismiss = { renameProfile = null },
            onConfirm = {
                vm.renameCustomProfile(p.id, it)
                renameProfile = null
            }
        )
    }
    deleteProfile?.let { p ->
        AlertDialog(
            onDismissRequest = { deleteProfile = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.stylus_delete_profile_confirm, p.name)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteCustomProfile(p.id)
                    deleteProfile = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteProfile = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun HintText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LabelSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                if (value >= 10f) "%.0f".format(value) else "%.2f".format(value),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TextEntryDialog(
    title: String,
    label: String,
    initial: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/**
 * Live pressure test pad: draw here with the pen and see the mapped pressure
 * of the last touch, so every slider's effect is immediately visible.
 */
@Composable
private fun PressureTestPad(stylus: StylusSettings) {
    val history = remember { androidx.compose.runtime.mutableStateListOf<Float>() }
    var lastMapped by remember { mutableStateOf(0f) }
    val points = remember { androidx.compose.runtime.mutableStateListOf<Pair<Float, Float>>() }
    // pointerInput(Unit) below must not capture a stale snapshot of the settings:
    // read the latest value on every gesture event instead.
    val currentStylus by androidx.compose.runtime.rememberUpdatedState(stylus)

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
    ) {
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        points.clear()
                        points.add(down.position.x to down.position.y)
                        lastMapped = com.nanote.app.input.PressureEngine.mapPoint(down.pressure, currentStylus)
                        history.add(down.pressure)
                        if (history.size > 240) history.removeAt(0)
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            points.add(change.position.x to change.position.y)
                            lastMapped = com.nanote.app.input.PressureEngine.mapPoint(change.pressure, currentStylus)
                            history.add(change.pressure)
                            if (history.size > 240) history.removeAt(0)
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            // baseline
            drawLine(Color(0xFFE2E8F0), androidx.compose.ui.geometry.Offset(0f, size.height / 2f), androidx.compose.ui.geometry.Offset(size.width, size.height / 2f), 2f)
            // pressure history graph (raw input)
            if (history.size > 1) {
                val step = size.width / 240f
                history.forEachIndexed { i, p ->
                    val x = size.width - (history.size - i) * step
                    if (x >= 0f) {
                        drawCircle(
                            color = Color(0xFF2563EB).copy(alpha = 0.35f + 0.5f * p),
                            radius = 1.5f + 4f * p,
                            center = androidx.compose.ui.geometry.Offset(x, size.height * (1f - p) + 6f)
                        )
                    }
                }
            }
            // the live stroke, width driven by the mapped pressure
            if (points.size > 1) {
                for (i in 1 until points.size) {
                    val a = points[i - 1]
                    val b = points[i]
                    drawLine(
                        color = Color(0xFF0F172A),
                        start = androidx.compose.ui.geometry.Offset(a.first, a.second),
                        end = androidx.compose.ui.geometry.Offset(b.first, b.second),
                        strokeWidth = 1f + 12f * lastMapped
                    )
                }
            }
        }
        Text(
            "raw ${(history.lastOrNull() ?: 0f).let { p -> "%.0f%%".format(p * 100) }} → mapped " +
                "%.0f%%".format(lastMapped * 100),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF475569),
            modifier = Modifier.padding(8.dp)
        )
    }
}

/** Stylus action picker row (reused by the old settings screen). */
@Composable
fun StylusActionRow(title: String, current: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(stylusActionLabel(current), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.change), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            com.nanote.app.data.StylusAction.ALL.forEach { action ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stylusActionLabel(action)) },
                    trailingIcon = { if (action == current) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) },
                    onClick = {
                        open = false
                        onPick(action)
                    }
                )
            }
        }
    }
}

/** Localized label for a stylus action id. */
@Composable
fun stylusActionLabel(action: String): String = when (action) {
    com.nanote.app.data.StylusAction.NONE -> stringResource(R.string.action_none)
    com.nanote.app.data.StylusAction.TOGGLE_ERASER -> stringResource(R.string.action_toggle_eraser)
    com.nanote.app.data.StylusAction.TOGGLE_PEN -> stringResource(R.string.action_toggle_pen)
    com.nanote.app.data.StylusAction.PREVIOUS_TOOL -> stringResource(R.string.action_previous_tool)
    com.nanote.app.data.StylusAction.LASER -> stringResource(R.string.action_laser)
    com.nanote.app.data.StylusAction.LASSO -> stringResource(R.string.action_lasso)
    com.nanote.app.data.StylusAction.UNDO -> stringResource(R.string.action_undo)
    com.nanote.app.data.StylusAction.REDO -> stringResource(R.string.action_redo)
    com.nanote.app.data.StylusAction.NEXT_PAGE -> stringResource(R.string.action_next_page)
    com.nanote.app.data.StylusAction.PREVIOUS_PAGE -> stringResource(R.string.action_previous_page)
    com.nanote.app.data.StylusAction.TOOL_PEN -> stringResource(R.string.action_pen_tool)
    com.nanote.app.data.StylusAction.TOOL_PENCIL -> stringResource(R.string.action_pencil_tool)
    com.nanote.app.data.StylusAction.TOOL_FOUNTAIN -> stringResource(R.string.action_fountain_tool)
    com.nanote.app.data.StylusAction.TOOL_BRUSH -> stringResource(R.string.action_brush_tool)
    com.nanote.app.data.StylusAction.TOOL_HIGHLIGHTER -> stringResource(R.string.action_highlighter_tool)
    com.nanote.app.data.StylusAction.TOOL_ERASER -> stringResource(R.string.action_eraser_tool)
    com.nanote.app.data.StylusAction.TOOL_TEXT -> stringResource(R.string.action_text_tool)
    com.nanote.app.data.StylusAction.TOOL_SHAPES -> stringResource(R.string.action_shapes_tool)
    com.nanote.app.data.StylusAction.ZOOM_IN -> stringResource(R.string.action_zoom_in)
    com.nanote.app.data.StylusAction.ZOOM_OUT -> stringResource(R.string.action_zoom_out)
    com.nanote.app.data.StylusAction.TOOL_SETTINGS -> stringResource(R.string.action_tool_settings)
    else -> action
}

/** Capability status label + color. */
@Composable
fun capabilityStatusLabel(status: CapabilityStatus): Pair<String, Color> = when (status) {
    CapabilityStatus.SUPPORTED -> stringResource(R.string.cap_supported) to MaterialTheme.colorScheme.primary
    CapabilityStatus.NOT_SUPPORTED -> stringResource(R.string.cap_not_supported) to MaterialTheme.colorScheme.onSurfaceVariant
    CapabilityStatus.NOT_DETECTED -> stringResource(R.string.cap_not_detected) to Color(0xFFD97706)
    CapabilityStatus.REQUIRES_VENDOR_SDK -> stringResource(R.string.cap_vendor_sdk) to Color(0xFF0E7490)
}
