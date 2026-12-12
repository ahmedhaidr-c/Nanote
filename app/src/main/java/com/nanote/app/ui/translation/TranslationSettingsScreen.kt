@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.translation

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanote.app.R
import com.nanote.app.translation.DictionaryEntry
import com.nanote.app.translation.Languages
import com.nanote.app.translation.TranslationEngine
import com.nanote.app.translation.TranslationHistoryItem
import com.nanote.app.translation.TranslationProviderId
import com.nanote.app.translation.TranslationSettings
import com.nanote.app.translation.TranslationStore
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.common.model.RemoteModelManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@HiltViewModel
class TranslationSettingsViewModel @Inject constructor(
    private val store: TranslationStore,
    val engine: TranslationEngine
) : ViewModel() {

    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, TranslationSettings())
    val history = store.history.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val dictionary = store.dictionary.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Language tags with downloaded on-device models. */
    val downloadedPacks = MutableStateFlow<Set<String>>(emptySet())
    val packProgress = MutableStateFlow<Map<String, Int>>(emptyMap())

    init {
        refreshPacks()
        viewModelScope.launch {
            store.settings.collect { s ->
                engine.libreTranslate.instanceUrl = s.libreUrl
                engine.microsoft.region = s.microsoftRegion
                com.nanote.app.translation.providers.MyMemoryEmail.value = s.myMemoryEmail
            }
        }
    }

    fun update(transform: (TranslationSettings) -> TranslationSettings) =
        viewModelScope.launch { store.updateSettings(transform) }

    fun setApiKey(provider: TranslationProviderId, key: String) = store.setApiKey(provider, key)

    fun apiKey(provider: TranslationProviderId): String = store.apiKey(provider)

    fun refreshPacks() {
        viewModelScope.launch {
            val tags = runCatching {
                RemoteModelManager.getInstance()
                    .getDownloadedModels(TranslateRemoteModel::class.java).await()
                    .map { it.language }.toSet()
            }.getOrDefault(emptySet())
            downloadedPacks.value = tags
        }
    }

    /** Downloads the on-device model for [tag] (plus English as pivot). */
    fun downloadPack(tag: String) {
        viewModelScope.launch {
            packProgress.value = packProgress.value + (tag to 10)
            val ok = engine.mlKit.downloadPack("en", tag)
            if (ok) engine.mlKit.downloadPack(tag, "en")
            packProgress.value = packProgress.value - tag
            if (!ok) packProgress.value = packProgress.value + (tag to -1)
            refreshPacks()
        }
    }

    fun deletePack(tag: String) {
        viewModelScope.launch {
            runCatching {
                RemoteModelManager.getInstance().deleteDownloadedModel(
                    TranslateRemoteModel.Builder(tag).build()
                ).await()
            }
            refreshPacks()
        }
    }

    fun toggleFavorite(item: TranslationHistoryItem) = viewModelScope.launch { store.toggleHistoryFavorite(item.id) }
    fun deleteHistory(item: TranslationHistoryItem) = viewModelScope.launch { store.deleteHistoryItem(item.id) }
    fun clearHistory() = viewModelScope.launch { store.clearHistory() }

    fun addDictionaryEntry(entry: DictionaryEntry) = viewModelScope.launch {
        val cur = store.dictionary.first()
        store.setDictionary(cur.filterNot { it.term.equals(entry.term, true) } + entry)
    }

    fun deleteDictionaryEntry(entry: DictionaryEntry) = viewModelScope.launch {
        val cur = store.dictionary.first()
        store.setDictionary(cur - entry)
    }

    fun importDictionary(text: String): Int {
        // Simple line format: term = translation [| note] — count imported lines.
        val lines = text.lineSequence().map { it.trim() }.filter { it.contains('=') }
        var count = 0
        viewModelScope.launch {
            val cur = store.dictionary.first().toMutableList()
            lines.forEach { line ->
                val parts = line.split('|')
                val kv = parts[0].split('=', limit = 2)
                if (kv.size == 2 && kv[0].isNotBlank() && kv[1].isNotBlank()) {
                    cur.add(DictionaryEntry(kv[0].trim(), kv[1].trim(), note = parts.getOrNull(1)?.trim() ?: ""))
                    count++
                }
            }
            store.setDictionary(cur)
        }
        return lines.count()
    }

    fun exportDictionary(): String =
        dictionary.value.joinToString("\n") { "${it.term} = ${it.translation}${if (it.note.isNotBlank()) " | ${it.note}" else ""}" }
}

// -----------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslationSettingsScreen(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDictionary: () -> Unit,
    vm: TranslationSettingsViewModel = hiltViewModel()
) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.translation_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                    }
                }
            )
        }
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // ---- Provider ----
            SectionLabel(stringResource(R.string.translation_provider))
            TranslationProviderId.entries.forEach { pid ->
                val provider = vm.engine.provider(pid)
                val configured = remember(pid) { mutableStateOf(true) }
                androidx.compose.runtime.LaunchedEffect(pid) { configured.value = provider.isConfigured() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RadioButton(
                        selected = settings.provider == pid.name,
                        onClick = { vm.update { it.copy(provider = pid.name) } }
                    )
                    Column(Modifier.weight(1f)) {
                        Text(provider.displayName, style = MaterialTheme.typography.bodyLarge)
                        val status = buildString {
                            append(if (provider.requiresNetwork) stringResource(R.string.translation_online) else stringResource(R.string.translation_offline))
                            if (provider.requiresApiKey) append(" • ").append(stringResource(R.string.translation_api_key_required))
                            if (!configured.value) append(" • ").append(stringResource(R.string.translation_not_configured))
                        }
                        Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 10.dp))

            // ---- Languages ----
            SectionLabel(stringResource(R.string.translation_default_target))
            // Only languages the selected provider actually supports are offered.
            val offeredProvider = runCatching { TranslationProviderId.valueOf(settings.provider) }
                .getOrDefault(TranslationProviderId.MLKIT)
            LanguageDropdown(
                selected = settings.targetLanguage,
                offered = Languages.forProvider(offeredProvider),
                onPick = { tag -> vm.update { it.copy(targetLanguage = tag) } }
            )
            SettingSwitch(
                label = stringResource(R.string.translation_auto_detect),
                checked = settings.autoDetect,
                onChange = { v -> vm.update { it.copy(autoDetect = v) } }
            )
            if (!settings.autoDetect) {
                LanguageDropdown(
                    selected = settings.sourceLanguage,
                    offered = Languages.forProvider(offeredProvider),
                    onPick = { tag -> vm.update { it.copy(sourceLanguage = tag) } }
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 10.dp))

            // ---- Medical mode ----
            SectionLabel(stringResource(R.string.translation_medical_mode))
            Text(
                stringResource(R.string.translation_medical_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SettingSwitch(
                label = stringResource(R.string.translation_medical_enable),
                checked = settings.medicalMode,
                onChange = { v -> vm.update { it.copy(medicalMode = v) } }
            )
            SettingSwitch(
                label = stringResource(R.string.translation_medical_show_terms),
                checked = settings.showOriginalTerms,
                onChange = { v -> vm.update { it.copy(showOriginalTerms = v) } },
                enabled = settings.medicalMode
            )
            Text(
                stringResource(R.string.translation_medical_disclaimer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(Modifier.padding(vertical = 10.dp))

            // ---- Privacy & history ----
            SectionLabel(stringResource(R.string.translation_privacy))
            SettingSwitch(
                label = stringResource(R.string.translation_confirm_online),
                checked = settings.confirmOnline,
                onChange = { v -> vm.update { it.copy(confirmOnline = v) } }
            )
            SettingSwitch(
                label = stringResource(R.string.translation_save_history),
                checked = settings.saveHistory,
                onChange = { v -> vm.update { it.copy(saveHistory = v) } }
            )
            Text(
                stringResource(R.string.translation_privacy_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                AssistChip(onClick = onOpenHistory, label = { Text(stringResource(R.string.translation_history)) })
                AssistChip(onClick = onOpenDictionary, label = { Text(stringResource(R.string.translation_dictionary)) })
            }

            HorizontalDivider(Modifier.padding(vertical = 10.dp))

            // ---- Provider credentials (stored encrypted, never in the repo) ----
            SectionLabel(stringResource(R.string.translation_credentials))
            KeyField(
                label = stringResource(R.string.translation_deepl_key),
                value = vm.apiKey(TranslationProviderId.DEEPL),
                onCommit = { vm.setApiKey(TranslationProviderId.DEEPL, it) }
            )
            KeyField(
                label = stringResource(R.string.translation_microsoft_key),
                value = vm.apiKey(TranslationProviderId.MICROSOFT),
                onCommit = { vm.setApiKey(TranslationProviderId.MICROSOFT, it) }
            )
            // v2.3.8: commit-on-done instead of a DataStore write per keystroke.
            CommitTextField(
                value = settings.microsoftRegion,
                onCommit = { r -> vm.update { it.copy(microsoftRegion = r) } },
                label = { Text(stringResource(R.string.translation_microsoft_region)) }
            )
            CommitTextField(
                value = settings.libreUrl,
                onCommit = { u -> vm.update { it.copy(libreUrl = u) } },
                label = { Text(stringResource(R.string.translation_libre_url)) },
                placeholder = { Text("https://libretranslate.com") }
            )
            CommitTextField(
                value = settings.myMemoryEmail,
                onCommit = { e -> vm.update { it.copy(myMemoryEmail = e) } },
                label = { Text(stringResource(R.string.translation_mymemory_email)) }
            )

            HorizontalDivider(Modifier.padding(vertical = 10.dp))

            // ---- Offline packs ----
            SectionLabel(stringResource(R.string.translation_offline_packs))
            Text(
                stringResource(R.string.translation_offline_packs_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val packs by vm.downloadedPacks.collectAsState()
            val progress by vm.packProgress.collectAsState()
            Languages.ALL.forEach { lang ->
                val mlTag = lang.tag // ML Kit tags match ours for the catalog
                val downloaded = mlTag in packs
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        "${lang.englishName} — ${lang.nativeName}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    when {
                        progress[mlTag] == -1 -> Text(
                            stringResource(R.string.translation_pack_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall
                        )
                        progress[mlTag] != null -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        downloaded -> AssistChip(
                            onClick = { vm.deletePack(mlTag) },
                            label = { Text(stringResource(R.string.translation_pack_delete)) },
                            leadingIcon = { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }
                        )
                        else -> AssistChip(
                            onClick = { vm.downloadPack(mlTag) },
                            label = { Text(stringResource(R.string.translation_pack_download)) },
                            leadingIcon = { Icon(Icons.Rounded.Download, null, Modifier.size(16.dp)) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ---- History screen ----------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslationHistoryScreen(onBack: () -> Unit, vm: TranslationSettingsViewModel = hiltViewModel()) {
    val items by vm.history.collectAsState()
    var query by remember { mutableStateOf("") }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.translation_history)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (items.isNotEmpty()) {
                        IconButton(onClick = {
                            // Export the whole history as shareable text.
                            val text = items.joinToString("\n\n") { item ->
                                "• ${item.original}\n→ ${item.translated}\n(${Languages.nameOf(item.source)} → ${Languages.nameOf(item.target)}, ${item.provider})"
                            }
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        }) { Icon(Icons.Rounded.Share, stringResource(R.string.translation_export)) }
                        IconButton(onClick = vm::clearHistory) { Icon(Icons.Rounded.Delete, stringResource(R.string.translation_clear_all)) }
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.translation_search_history)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true
            )
            val filtered = items.filter {
                query.isBlank() || it.original.contains(query, true) || it.translated.contains(query, true)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(filtered, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(item.original, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                            Text(
                                item.translated,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 3
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                val providerName = remember(item.provider) {
                                    runCatching {
                                        vm.engine.provider(TranslationProviderId.valueOf(item.provider)).displayName
                                    }.getOrDefault(item.provider)
                                }
                                Text(
                                    "${Languages.nameOf(item.source)} → ${Languages.nameOf(item.target)} • $providerName",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { vm.toggleFavorite(item) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        if (item.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        stringResource(R.string.translation_favorite),
                                        modifier = Modifier.size(16.dp),
                                        tint = if (item.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(item.translated))
                                }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        Icons.Rounded.ContentCopy, stringResource(R.string.copy),
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { vm.deleteHistory(item) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        Icons.Rounded.Delete, stringResource(R.string.delete),
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- Dictionary screen -------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionaryScreen(onBack: () -> Unit, vm: TranslationSettingsViewModel = hiltViewModel()) {
    val entries by vm.dictionary.collectAsState()
    val context = LocalContext.current
    var term by remember { mutableStateOf("") }
    var translationValue by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var importOpen by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.translation_dictionary)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, vm.exportDictionary())
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    }) { Icon(Icons.Rounded.Share, stringResource(R.string.translation_export)) }
                    IconButton(onClick = { importOpen = true }) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.translation_import))
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // Add entry form
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = term, onValueChange = { term = it },
                        label = { Text(stringResource(R.string.translation_term)) },
                        modifier = Modifier.weight(1f), singleLine = true
                    )
                    OutlinedTextField(
                        value = translationValue, onValueChange = { translationValue = it },
                        label = { Text(stringResource(R.string.translation_translation)) },
                        modifier = Modifier.weight(1f), singleLine = true
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = note, onValueChange = { note = it },
                        label = { Text(stringResource(R.string.translation_note)) },
                        modifier = Modifier.weight(1f), singleLine = true
                    )
                    TextButton(
                        onClick = {
                            if (term.isNotBlank() && translationValue.isNotBlank()) {
                                vm.addDictionaryEntry(DictionaryEntry(term.trim(), translationValue.trim(), note.trim()))
                                term = ""; translationValue = ""; note = ""
                            }
                        },
                        enabled = term.isNotBlank() && translationValue.isNotBlank()
                    ) { Text(stringResource(R.string.add_item)) }
                }
            }
            HorizontalDivider()
            LazyColumn(Modifier.fillMaxSize()) {
                // v2.3.8: collapse case-variant duplicates and key by the lowercased term.
                items(entries.distinctBy { it.term.lowercase() }, key = { it.term.lowercase() }) { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${entry.term} — ${entry.translation}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (entry.note.isNotBlank()) {
                                Text(entry.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { vm.deleteDictionaryEntry(entry) }) {
                            Icon(Icons.Rounded.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (importOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { importOpen = false },
            title = { Text(stringResource(R.string.translation_import)) },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    label = { Text(stringResource(R.string.translation_import_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.importDictionary(importText)
                    importOpen = false
                    importText = ""
                }) { Text(stringResource(R.string.add_item)) }
            },
            dismissButton = { TextButton(onClick = { importOpen = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

// ---- shared small components --------------------------------------------------

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun LanguageDropdown(selected: String, offered: List<com.nanote.app.translation.TranslationLanguage>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val lang = offered.firstOrNull { it.tag == selected } ?: Languages.byTag(selected)
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text("${lang?.englishName ?: selected} — ${lang?.nativeName ?: ""}") }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            offered.forEach { l ->
                DropdownMenuItem(text = { Text("${l.englishName} — ${l.nativeName}") }, onClick = { open = false; onPick(l.tag) })
            }
        }
    }
}

/**
 * v2.3.8: single-line field that only commits when the user is done — the
 * IME done action or leaving the field — so typing does not persist every
 * keystroke.
 */
@Composable
private fun CommitTextField(
    value: String,
    onCommit: (String) -> Unit,
    label: @Composable () -> Unit,
    placeholder: (@Composable () -> Unit)? = null
) {
    var text by remember(value) { mutableStateOf(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = label,
        placeholder = placeholder,
        singleLine = true,
        keyboardActions = KeyboardActions(onDone = { if (text != value) onCommit(text) }),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { f -> if (!f.isFocused && text != value) onCommit(text) }
    )
}

@Composable
private fun KeyField(label: String, value: String, onCommit: (String) -> Unit) {
    var text by remember(label) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 4.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
        )
        if (text != value) {
            TextButton(onClick = { onCommit(text) }) { Text(stringResource(R.string.translation_save_key)) }
        }
    }
}
