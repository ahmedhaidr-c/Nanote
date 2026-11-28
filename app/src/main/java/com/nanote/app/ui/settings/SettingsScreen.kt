@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
    private val repo: SettingsRepository
) : ViewModel() {
    val editorPrefs = repo.editorPrefs.stateIn(viewModelScope, SharingStarted.Eagerly, com.nanote.app.data.EditorPrefs())
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { repo.setThemeMode(mode) }
    fun setDynamic(v: Boolean) = viewModelScope.launch { repo.setDynamicColors(v) }
    fun setStylusOnly(v: Boolean) = viewModelScope.launch { repo.setStylusOnly(v) }
    fun setAiApp(pkg: String) = viewModelScope.launch { repo.setAiAppPackage(pkg) }
    fun setPenSize(size: Float) = viewModelScope.launch {
        repo.setDefaultPen(0xFF1E63E0, size)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    sharedSettings: SettingsViewModel = hiltViewModel(),
    vm: SettingsEditorViewModel = hiltViewModel()
) {
    val settings by sharedSettings.settings.collectAsStateWithLifecycle()
    val editorPrefs by vm.editorPrefs.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current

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
                Text("1.2.0", style = MaterialTheme.typography.bodyLarge)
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
