@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.settings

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.input.CapabilityStatus
import com.nanote.app.input.InputEventLogger
import com.nanote.app.input.StylusCapabilities
import com.nanote.app.input.StylusInputMonitor

/**
 * Pen Test screen — everything the digitizer + pen actually report, live:
 * pressure with a rolling graph, tilt, orientation, distance, hover position,
 * buttons, eraser, plus the honest compatibility report (Supported /
 * Not detected / Requires vendor SDK). The report is based on real events,
 * never on pen names.
 */
@Composable
fun StylusTestScreen(onBack: () -> Unit) {
    val live by StylusInputMonitor.liveState.collectAsState()
    val observations by StylusInputMonitor.observations.collectAsState()
    val logLines = rememberLogLines()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stylus_test_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                },
                actions = {
                    // v2.3.8: reset also clears the event log and diagnostics buffer.
                    IconButton(onClick = {
                        StylusInputMonitor.resetObservations()
                        logLines.clear()
                        InputEventLogger.clear()
                    }) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.stylus_test_reset))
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- live pen state ----
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        live.deviceName.ifBlank { stringResource(R.string.stylus_test_waiting) },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (live.active) stringResource(R.string.stylus_test_active)
                        else stringResource(R.string.stylus_test_inactive),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        stringResource(R.string.stylus_test_tool) + ": " +
                            when (live.toolType) {
                                android.view.MotionEvent.TOOL_TYPE_STYLUS -> stringResource(R.string.stylus_test_tool_pen)
                                android.view.MotionEvent.TOOL_TYPE_ERASER -> stringResource(R.string.stylus_test_tool_eraser)
                                android.view.MotionEvent.TOOL_TYPE_FINGER -> stringResource(R.string.stylus_test_tool_finger)
                                else -> "—"
                            },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // ---- readouts ----
            ReadoutBar(stringResource(R.string.stylus_pressure), live.pressure)
            InfoRow(stringResource(R.string.stylus_test_tilt), "%.2f rad (%.0f°)".format(live.tilt, Math.toDegrees(live.tilt.toDouble())))
            InfoRow(stringResource(R.string.stylus_test_orientation), "%.2f rad".format(live.orientation))
            InfoRow(stringResource(R.string.stylus_test_distance), "%.2f".format(live.distance))
            InfoRow(
                stringResource(R.string.stylus_test_hover),
                if (live.hover) stringResource(R.string.stylus_test_hover_in_range) else stringResource(R.string.stylus_test_hover_out)
            )
            InfoRow(
                stringResource(R.string.stylus_test_buttons),
                buildString {
                    if (live.buttons and android.view.MotionEvent.BUTTON_STYLUS_PRIMARY != 0) append(stringResource(R.string.stylus_test_button_primary))
                    if (live.buttons and android.view.MotionEvent.BUTTON_STYLUS_SECONDARY != 0) {
                        if (isNotEmpty()) append(" + ")
                        append(stringResource(R.string.stylus_test_button_secondary))
                    }
                    if (isEmpty()) append("—")
                }
            )
            InfoRow(stringResource(R.string.stylus_test_observed_max), "%.0f%%".format(observations.maxPressure * 100))

            HorizontalDivider()

            // ---- compatibility report ----
            Text(stringResource(R.string.stylus_test_report), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            // v2.3.8: scan the digitizer once — the device list cannot change while the screen is open.
            val devices = remember { StylusCapabilities.detectStyli() }
            val activeDevice = devices.firstOrNull { it.deviceId == live.deviceId } ?: devices.firstOrNull()
            StylusCapabilities.report(activeDevice, observations).forEach { row ->
                val (label, color) = capabilityStatusLabel(row.status)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                ) {
                    Text(row.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            label,
                            color = color,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (row.detail.isNotEmpty()) {
                    Text(
                        row.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider()

            // ---- event log ----
            Text(stringResource(R.string.stylus_test_log), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (logLines.isEmpty()) {
                Text(
                    stringResource(R.string.stylus_test_log_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        logLines.takeLast(12).reversed().forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
            HorizontalDivider()

            // ---- input diagnostics (v2.3.7) ----
            // Temporary diagnostic mode: while ON, the canvas gesture handler
            // records every pen event + anomalies (MOVE gaps, cancellations,
            // pointer-id changes) into an in-memory ring buffer. Off by default
            // — logging costs a single volatile read per event when disabled.
            Text(
                "Input Diagnostics · تشخيص الإدخال",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            val ctx = androidx.compose.ui.platform.LocalContext.current
            var diagOn by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(InputEventLogger.enabled) }
            // Periodic refresh while recording so the log tail stays live.
            var diagTick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(diagOn) {
                while (diagOn) {
                    kotlinx.coroutines.delay(250)
                    diagTick++
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (diagOn) "Recording — write in the editor, then come back\nيعمل — اكتب في المحرر ثم ارجع هنا"
                    else "Off — enable while reproducing an issue\nمعطّل — فعّله عند تكرار المشكلة",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Switch(
                    checked = diagOn,
                    onCheckedChange = {
                        diagOn = it
                        InputEventLogger.enabled = it
                        if (it) InputEventLogger.clear()
                    }
                )
            }
            // Re-read the buffer only when refreshed / toggled.
            val diagLines = androidx.compose.runtime.remember(diagTick, diagOn) { InputEventLogger.snapshot() }
            Text(
                InputEventLogger.summary(),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    InputEventLogger.clear()
                    diagTick++
                }) { Text("Clear") }
                Button(onClick = {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "NaNote input diagnostics")
                        putExtra(
                            android.content.Intent.EXTRA_TEXT,
                            buildString {
                                appendLine("NaNote input diagnostics")
                                appendLine(InputEventLogger.summary())
                                appendLine()
                                InputEventLogger.snapshot().forEach { appendLine(it) }
                            }
                        )
                    }
                    runCatching { ctx.startActivity(android.content.Intent.createChooser(send, null)) }
                }) { Text("Share") }
            }
            if (diagLines.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        diagLines.takeLast(40).reversed().forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun rememberLogLines(): SnapshotStateList<String> {
    // remember: without it a brand-new list is created on every recomposition
    // while the LaunchedEffect keeps appending to the original orphaned one —
    // the log would never display anything.
    // v2.3.8: return the SnapshotStateList itself so callers can clear() it.
    val lines = remember { mutableStateListOf<String>() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        StylusInputMonitor.eventLog.collect { msg ->
            lines.add(msg)
            if (lines.size > 40) lines.removeAt(0)
        }
    }
    return lines
}

@Composable
private fun ReadoutBar(label: String, value: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("%.0f%%".format(value.coerceIn(0f, 1f) * 100), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { value.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp)
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}
