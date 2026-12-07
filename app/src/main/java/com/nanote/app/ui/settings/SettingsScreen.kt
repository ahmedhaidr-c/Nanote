@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import java.io.File
import kotlinx.coroutines.withContext
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nanote.app.R
import com.nanote.app.SettingsViewModel
import com.nanote.app.data.AppSettings
import com.nanote.app.data.SettingsRepository
import com.nanote.app.data.ThemeMode
import com.nanote.app.util.AiApps
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsEditorViewModel @Inject constructor(
    private val repo: SettingsRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context
) : ViewModel() {
    val editorPrefs = repo.editorPrefs.stateIn(viewModelScope, SharingStarted.Eagerly, com.nanote.app.data.EditorPrefs())
    val stylus = repo.stylusSettings.stateIn(viewModelScope, SharingStarted.Eagerly, com.nanote.app.data.StylusSettings())

    fun setEditorPref(transform: (com.nanote.app.data.EditorPrefs) -> com.nanote.app.data.EditorPrefs) =
        viewModelScope.launch { repo.setEditorPrefsValue(transform(editorPrefs.value)) }

    fun setStylus(transform: (com.nanote.app.data.StylusSettings) -> com.nanote.app.data.StylusSettings) =
        viewModelScope.launch {
            val next = transform(stylus.value)
            // Manual tweaks detach from the built-in profile — show it as custom
            // so the chip row keeps reflecting reality.
            val detached = if (next.profile != "CUSTOM" &&
                com.nanote.app.data.StylusSettings.PROFILES.none { it.second == next }) next.copy(profile = "CUSTOM") else next
            repo.setStylusSettings(detached)
        }

    fun applyProfile(name: String) {
        val preset = com.nanote.app.data.StylusSettings.PROFILES.firstOrNull { it.first == name }?.second ?: return
        viewModelScope.launch { repo.setStylusSettings(preset) }
    }
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { repo.setThemeMode(mode) }
    fun setDynamic(v: Boolean) = viewModelScope.launch { repo.setDynamicColors(v) }
    fun setStylusOnly(v: Boolean) = viewModelScope.launch { repo.setStylusOnly(v) }
    fun setAccent(a: com.nanote.app.data.AccentColor) = viewModelScope.launch { repo.setAccent(a) }
    fun setDefaultTemplate(t: com.nanote.app.domain.PageTemplate) = viewModelScope.launch { repo.setDefaultTemplate(t.name) }
    fun setReduceMotion(v: Boolean) = viewModelScope.launch { repo.setReduceMotion(v) }
    fun replayIntro() = viewModelScope.launch { repo.setIntroSeen(false) }
    /** Storage used by the notebooks and imported PDFs (computed off the main thread). */
    suspend fun storageBytes(): Long = withContext(kotlinx.coroutines.Dispatchers.IO) {
        listOf(File(context.filesDir, "notes"), File(context.filesDir, "pdf"))
            .filter { it.exists() }
            .sumOf { dir -> dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
    }
    fun setAiApp(pkg: String) = viewModelScope.launch { repo.setAiAppPackage(pkg) }
    fun setPenSize(size: Float) = viewModelScope.launch {
        repo.setDefaultPen(0xFF1E63E0, size)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenTranslationSettings: () -> Unit = {},
    sharedSettings: SettingsViewModel = hiltViewModel(),
    vm: SettingsEditorViewModel = hiltViewModel()
) {
    val settings by sharedSettings.settings.collectAsStateWithLifecycle()
    val editorPrefs by vm.editorPrefs.collectAsStateWithLifecycle()
    val stylus by vm.stylus.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val storageBytes by androidx.compose.runtime.produceState<Long?>(initialValue = null) { value = vm.storageBytes() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                title = { Text(stringResource(R.string.settings)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            // ---- App language (English / Arabic / system) ----
            Text(
                stringResource(R.string.language),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.appLanguage == com.nanote.app.data.AppLanguage.SYSTEM,
                    onClick = {
                        com.nanote.app.util.LocaleController.persist(context, com.nanote.app.data.AppLanguage.SYSTEM)
                        sharedSettings.setAppLanguage(com.nanote.app.data.AppLanguage.SYSTEM)
                        activity?.let { com.nanote.app.util.LocaleController.languageChanged(it) }
                    },
                    label = { Text(stringResource(R.string.language_system)) }
                )
                FilterChip(
                    selected = settings.appLanguage == com.nanote.app.data.AppLanguage.ENGLISH,
                    onClick = {
                        com.nanote.app.util.LocaleController.persist(context, com.nanote.app.data.AppLanguage.ENGLISH)
                        sharedSettings.setAppLanguage(com.nanote.app.data.AppLanguage.ENGLISH)
                        activity?.let { com.nanote.app.util.LocaleController.languageChanged(it) }
                    },
                    label = { Text("English") }
                )
                FilterChip(
                    selected = settings.appLanguage == com.nanote.app.data.AppLanguage.ARABIC,
                    onClick = {
                        com.nanote.app.util.LocaleController.persist(context, com.nanote.app.data.AppLanguage.ARABIC)
                        sharedSettings.setAppLanguage(com.nanote.app.data.AppLanguage.ARABIC)
                        activity?.let { com.nanote.app.util.LocaleController.languageChanged(it) }
                    },
                    label = { Text("العربية") }
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.appearance),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Text(
                stringResource(R.string.theme),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RadioRow(
                label = stringResource(R.string.theme_system),
                selected = settings.themeMode == ThemeMode.SYSTEM,
                onClick = { vm.setTheme(ThemeMode.SYSTEM) }
            )
            RadioRow(
                label = stringResource(R.string.theme_light),
                selected = settings.themeMode == ThemeMode.LIGHT,
                onClick = { vm.setTheme(ThemeMode.LIGHT) }
            )
            RadioRow(
                label = stringResource(R.string.theme_dark),
                selected = settings.themeMode == ThemeMode.DARK,
                onClick = { vm.setTheme(ThemeMode.DARK) }
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SwitchRow(
                title = stringResource(R.string.dynamic_colors),
                subtitle = stringResource(R.string.dynamic_colors_desc),
                checked = settings.dynamicColors,
                enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                onChange = { vm.setDynamic(it) }
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            // Accent colour
            Text(stringResource(R.string.accent_color), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                listOf(
                    com.nanote.app.data.AccentColor.BLUE to 0xFF2563EB,
                    com.nanote.app.data.AccentColor.TEAL to 0xFF0F766E,
                    com.nanote.app.data.AccentColor.VIOLET to 0xFF6D28D9
                ).forEach { (accent, argb) ->
                    val selected = settings.accent == accent
                    Box(
                        modifier = Modifier
                            .size(if (selected) 34.dp else 28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape
                            )
                            .clickable { vm.setAccent(accent) }
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text(
                stringResource(R.string.files),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Text(stringResource(R.string.default_paper), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp)
            ) {
                com.nanote.app.ui.components.ALL_TEMPLATES.take(6).forEach { tpl ->
                    FilterChip(
                        selected = settings.defaultTemplate == tpl.name,
                        onClick = { vm.setDefaultTemplate(tpl) },
                        label = { Text(stringResource(com.nanote.app.ui.components.templateNameRes(tpl))) }
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.storage_used), style = MaterialTheme.typography.bodyLarge)
                Text(
                    storageBytes?.let { bytes ->
                        val mb = bytes / (1024.0 * 1024.0)
                        if (mb >= 1024) "%.1f GB".format(mb / 1024) else "%.1f MB".format(mb)
                    } ?: "…",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SwitchRow(
                title = stringResource(R.string.reduce_motion),
                subtitle = stringResource(R.string.reduce_motion_desc),
                checked = settings.reduceMotion,
                onChange = vm::setReduceMotion
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.replay_intro), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.replay_intro_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = vm::replayIntro) { Text(stringResource(R.string.play)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text(
                stringResource(R.string.writing),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            SwitchRow(
                title = stringResource(R.string.stylus_only),
                subtitle = stringResource(R.string.stylus_only_desc),
                checked = settings.stylusOnly,
                onChange = { vm.setStylusOnly(it) }
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            var penSize by remember(settings.defaultPenSize) {
                mutableStateOf(settings.defaultPenSize)
            }
            Text(
                stringResource(R.string.default_pen_size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Slider(
                    value = penSize,
                    onValueChange = { penSize = it },
                    onValueChangeFinished = { vm.setPenSize(penSize) },
                    valueRange = 0.5f..8f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = String.format("%.1f", penSize),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text(
                stringResource(R.string.ai_assistant),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Text(
                stringResource(R.string.ai_assistant_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AiAppRow(
                label = stringResource(R.string.ai_none),
                installed = true,
                selected = editorPrefs.aiAppPackage.isEmpty(),
                onClick = { vm.setAiApp("") }
            )
            AiApps.KNOWN.forEach { app ->
                val installed = runCatching {
                    context.packageManager.getPackageInfo(app.pkg, 0)
                    true
                }.getOrDefault(false)
                AiAppRow(
                    label = app.label,
                    installed = installed,
                    selected = editorPrefs.aiAppPackage == app.pkg,
                    onClick = { vm.setAiApp(app.pkg) }
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            // ---- Translation engine ----
            Text(
                stringResource(R.string.translation_settings),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Text(
                stringResource(R.string.translation_settings_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onOpenTranslationSettings, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.Rounded.Translate, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.translation_open_settings))
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            // ---- Navigation & transitions ----
            Text(
                stringResource(R.string.nav_settings_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Text(stringResource(R.string.page_layout), style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = editorPrefs.pageMode == "VERTICAL", onClick = { vm.setEditorPref { it.copy(pageMode = "VERTICAL") } }, label = { Text(stringResource(R.string.page_layout_vertical)) })
                FilterChip(selected = editorPrefs.pageMode == "PAGED", onClick = { vm.setEditorPref { it.copy(pageMode = "PAGED") } }, label = { Text(stringResource(R.string.page_layout_paged)) })
            }
            Text(stringResource(R.string.page_transition), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("INSTANT", "SLIDE", "FADE", "FLIP").forEach { t ->
                    FilterChip(selected = editorPrefs.transition == t, onClick = { vm.setEditorPref { it.copy(transition = t) } }, label = { Text(stringResource(when (t) { "INSTANT" -> R.string.transition_instant; "FADE" -> R.string.transition_fade; "FLIP" -> R.string.transition_flip; else -> R.string.transition_slide })) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.transition_duration), Modifier.width(140.dp))
                Slider(
                    value = editorPrefs.transitionMs.toFloat(),
                    onValueChange = { vm.setEditorPref { p -> p.copy(transitionMs = it.toInt()) } },
                    valueRange = 90f..800f
                )
                Text("${editorPrefs.transitionMs}", Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
            }
            SwitchRow(
                title = stringResource(R.string.quick_nav),
                subtitle = stringResource(R.string.quick_nav_desc),
                checked = editorPrefs.quickNav,
                onChange = { vm.setEditorPref { p -> p.copy(quickNav = it) } }
            )
            SwitchRow(
                title = stringResource(R.string.fling_scroll),
                subtitle = stringResource(R.string.fling_scroll_desc),
                checked = editorPrefs.flingEnabled,
                onChange = { vm.setEditorPref { p -> p.copy(flingEnabled = it) } }
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            // ---- Stylus & input ----
            Text(
                stringResource(R.string.stylus_settings),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            val devices = remember { com.nanote.app.input.StylusInputMonitor.stylusDevices() }
            Text(
                if (devices.isEmpty()) stringResource(R.string.no_stylus)
                else devices.joinToString(" · ") { it.name },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(stringResource(R.string.stylus_profile), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                com.nanote.app.data.StylusSettings.PROFILES.forEach { (name, _) ->
                    val labelRes = when (name) {
                        "WRITING" -> R.string.profile_writing
                        "DRAWING" -> R.string.profile_drawing
                        "STUDY" -> R.string.profile_study
                        "PRESENTATION" -> R.string.profile_presentation
                        else -> R.string.profile_custom
                    }
                    FilterChip(selected = stylus.profile == name, onClick = { vm.applyProfile(name) }, label = { Text(stringResource(labelRes)) })
                }
                if (stylus.profile == "CUSTOM") {
                    FilterChip(selected = true, onClick = {}, label = { Text(stringResource(R.string.profile_custom)) })
                }
            }
            StylusActionRow(stringResource(R.string.stylus_primary_button), stylus.primaryAction) { a -> vm.setStylus { it.copy(primaryAction = a) } }
            StylusActionRow(stringResource(R.string.stylus_double_press), stylus.doublePressAction) { a -> vm.setStylus { it.copy(doublePressAction = a) } }
            StylusActionRow(stringResource(R.string.stylus_secondary_button), stylus.secondaryAction) { a -> vm.setStylus { it.copy(secondaryAction = a) } }
            Text(stringResource(R.string.pressure_curve), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(com.nanote.app.data.PressureCurve.SOFT, com.nanote.app.data.PressureCurve.BALANCED, com.nanote.app.data.PressureCurve.FIRM, com.nanote.app.data.PressureCurve.LINEAR).forEach { c ->
                    FilterChip(selected = stylus.pressureCurve == c, onClick = { vm.setStylus { it.copy(pressureCurve = c) } }, label = { Text(c) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.pressure_strength), Modifier.width(140.dp))
                Slider(
                    value = stylus.pressureStrength,
                    onValueChange = { vm.setStylus { st -> st.copy(pressureStrength = it) } },
                    valueRange = 0.25f..2f
                )
                Text("%.1f".format(stylus.pressureStrength), Modifier.width(36.dp), style = MaterialTheme.typography.labelMedium)
            }
            Text(stringResource(R.string.finger_behaviour), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    com.nanote.app.data.FingerAction.DRAW to R.string.finger_draw,
                    com.nanote.app.data.FingerAction.SCROLL to R.string.finger_scroll,
                    com.nanote.app.data.FingerAction.IGNORE to R.string.finger_ignore
                ).forEach { (f, label) ->
                    FilterChip(selected = stylus.fingerAction == f, onClick = { vm.setStylus { it.copy(fingerAction = f) } }, label = { Text(stringResource(label)) })
                }
            }
            Text(stringResource(R.string.palm_rejection), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    com.nanote.app.data.PalmRejection.OFF to R.string.palm_off,
                    com.nanote.app.data.PalmRejection.BALANCED to R.string.palm_balanced,
                    com.nanote.app.data.PalmRejection.STRICT to R.string.palm_strict
                ).forEach { (pr, label) ->
                    FilterChip(selected = stylus.palmRejection == pr, onClick = { vm.setStylus { it.copy(palmRejection = pr) } }, label = { Text(stringResource(label)) })
                }
            }
            Text(
                stringResource(R.string.finger_palm_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Live stylus diagnostics: pressure / tilt / hover while writing here.
            StylusTestPad()
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text(
                stringResource(R.string.about),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.version), style = MaterialTheme.typography.bodyLarge)
                Text(
                    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            Text(
                "Nanote — handwritten notes & PDF annotation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AiAppRow(
    label: String,
    installed: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface
        )
        if (!installed) {
            Text(
                stringResource(R.string.ai_not_installed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** One stylus button row with an action chooser. */
@Composable
private fun StylusActionRow(title: String, current: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val labels = com.nanote.app.data.StylusAction.ALL.associateWith { a ->
        when (a) {
            com.nanote.app.data.StylusAction.TOGGLE_ERASER -> stringResource(R.string.action_toggle_eraser)
            com.nanote.app.data.StylusAction.TOGGLE_PEN -> stringResource(R.string.action_toggle_pen)
            com.nanote.app.data.StylusAction.PREVIOUS_TOOL -> stringResource(R.string.action_previous_tool)
            com.nanote.app.data.StylusAction.LASER -> stringResource(R.string.laser_pointer)
            com.nanote.app.data.StylusAction.LASSO -> stringResource(R.string.lasso)
            com.nanote.app.data.StylusAction.UNDO -> stringResource(R.string.undo)
            com.nanote.app.data.StylusAction.REDO -> stringResource(R.string.redo)
            com.nanote.app.data.StylusAction.NEXT_PAGE -> stringResource(R.string.next_page)
            com.nanote.app.data.StylusAction.PREVIOUS_PAGE -> stringResource(R.string.previous_page)
            else -> stringResource(R.string.action_none)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Box {
            androidx.compose.material3.OutlinedButton(onClick = { open = true }) {
                Text(labels[current] ?: "", maxLines = 1)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                com.nanote.app.data.StylusAction.ALL.forEach { a ->
                    DropdownMenuItem(text = { Text(labels[a] ?: "") }, onClick = { open = false; onPick(a) })
                }
            }
        }
    }
}

/**
 * Interactive stylus diagnostics: draw here with the stylus and watch the
 * live pressure graph. Only values actually reported by the device are shown.
 */
@Composable
private fun StylusTestPad() {
    val history = remember { androidx.compose.runtime.mutableStateListOf<Float>() }
    var live by remember { mutableStateOf("—") }
    // Hover / tilt / eraser change without touches, so they are polled a few
    // times a second while this pad is visible (and only then).
    var hoverInfo by remember { mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val mon = com.nanote.app.input.StylusInputMonitor
        while (true) {
            hoverInfo = "hover: ${if (mon.hover) "yes" else "no"}  " +
                "tilt: %.0f°".format(Math.toDegrees(mon.tilt.toDouble())) +
                "  eraser: ${if (mon.eraser) "yes" else "no"}"
            kotlinx.coroutines.delay(100)
        }
    }
    Column {
        Text(stringResource(R.string.stylus_test), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
        Text(live, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
        ) {
            androidx.compose.foundation.Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            history.clear()
                            history.add(down.pressure)
                            live = "p = %.2f".format(down.pressure)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) break
                                history.add(change.pressure)
                                if (history.size > 400) history.removeAt(0)
                                live = "p = %.2f".format(change.pressure)
                            }
                        }
                    }
            ) {
                if (history.isNotEmpty()) {
                    val step = size.width / 400f
                    var x = size.width - history.size * step
                    val path = androidx.compose.ui.graphics.Path()
                    history.forEachIndexed { i, pr ->
                        val y = size.height * (1f - pr.coerceIn(0f, 1f))
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        x += step
                    }
                    drawPath(path, androidx.compose.ui.graphics.Color(0xFF2563EB), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
                }
            }
            Text(
                hoverInfo,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
            )
        }
    }
}
