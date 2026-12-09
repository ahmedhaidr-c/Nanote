@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.learning.Difficulty
import com.nanote.app.learning.FactType
import com.nanote.app.learning.FocusMode
import com.nanote.app.learning.GeneratePhase
import com.nanote.app.learning.GenerateViewModel
import com.nanote.app.learning.LanguageMode
import com.nanote.app.learning.QuestionKind
import com.nanote.app.learning.SourceTab
import com.nanote.app.ui.study.factTypeLabel

/**
 * "Generate Study Materials" — pick a source (NaNote notebook, PDF, imported
 * file or pasted text), analyze it fully offline, review the extracted facts,
 * then generate editable MCQs / flashcards and save them as a deck.
 * v2.3.0: optional Enhanced Online mode adds scientific verification with
 * authoritative citations (term-level lookups only).
 */
@Composable
fun GenerateStudyMaterialsScreen(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    vm: GenerateViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.loadPendingSelection() }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> vm.setImportedFile(uri, null) }

    var saveDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.study_generate)) },
                navigationIcon = {
                    IconButton(onClick = {
                        when (state.phase) {
                            GeneratePhase.RESULTS, GeneratePhase.SAVING -> vm.backToOptions()
                            GeneratePhase.ANALYZED -> vm.backToSource()
                            else -> onBack()
                        }
                    }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                },
                actions = {
                    if (state.busy) {
                        TextButton(onClick = { vm.cancel() }) { Text(stringResource(R.string.study_cancel)) }
                    }
                }
            )
        }
    ) { padding ->
        when (state.phase) {
            GeneratePhase.SOURCE, GeneratePhase.ANALYZING ->
                SourcePhase(vm, state, onPickFile = {
                    filePicker.launch(
                        arrayOf(
                            "application/pdf",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            "text/plain",
                            "text/*"
                        )
                    )
                })
            GeneratePhase.ANALYZED, GeneratePhase.GENERATING -> OptionsPhase(vm, state)
            GeneratePhase.RESULTS, GeneratePhase.SAVING -> ResultsPhase(vm, state, onSave = { saveDialog = true })
        }
        if (saveDialog) {
            var title by remember { mutableStateOf(state.extracted?.sourceName ?: "") }
            AlertDialog(
                onDismissRequest = { saveDialog = false },
                title = { Text(stringResource(R.string.study_save_deck)) },
                text = {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.study_deck_title)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        saveDialog = false
                        vm.saveDeck(title) { onSaved(it) }
                    }) { Text(stringResource(R.string.study_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { saveDialog = false }) { Text(stringResource(R.string.cancel)) }
                }
            )
        }
        Box(Modifier.padding(padding))
    }
}

// ---------------------------------------------------------------------------
// Phase 1 — source
// ---------------------------------------------------------------------------

@Composable
private fun SourcePhase(
    vm: GenerateViewModel,
    state: com.nanote.app.learning.GenerateUiState,
    onPickFile: () -> Unit
) {
    if (state.busy) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.study_analyzing), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            if (state.progressPercent >= 0) {
                LinearProgressIndicator(
                    progress = { state.progressPercent / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("$state.progressPercent%", style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        val tabs = listOf(
            SourceTab.NOTE to stringResource(R.string.study_source_note),
            SourceTab.PDF to stringResource(R.string.study_source_pdf),
            SourceTab.FILE to stringResource(R.string.study_source_file),
            SourceTab.TEXT to stringResource(R.string.study_source_text)
        )
        TabRow(selectedTabIndex = tabs.indexOfFirst { it.first == state.sourceTab }) {
            tabs.forEach { (tab, label) ->
                Tab(
                    selected = state.sourceTab == tab,
                    onClick = { vm.setTab(tab) },
                    text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (state.sourceTab) {
                SourceTab.NOTE -> {
                    NotebookPicker(
                        emptyText = stringResource(R.string.study_no_notebooks),
                        items = state.notes,
                        selectedId = state.selectedNotebookId,
                        label = stringResource(R.string.study_pick_note),
                        onSelect = { vm.selectNotebook(it) }
                    )
                    ToggleRow(
                        stringResource(R.string.study_handwriting_ocr),
                        stringResource(R.string.study_handwriting_hint),
                        state.includeHandwriting
                    ) { vm.setHandwriting(it) }
                }
                SourceTab.PDF -> {
                    NotebookPicker(
                        emptyText = stringResource(R.string.study_no_pdfs),
                        items = state.pdfs,
                        selectedId = state.selectedNotebookId,
                        label = stringResource(R.string.study_pick_pdf),
                        onSelect = { vm.selectNotebook(it) }
                    )
                    ToggleRow(
                        stringResource(R.string.study_ocr_scanned),
                        stringResource(R.string.study_ocr_hint),
                        state.useOcr
                    ) { vm.setOcr(it) }
                }
                SourceTab.FILE -> {
                    OutlinedButton(onClick = onPickFile, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.School, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            state.importedName
                                ?: state.importedUri?.lastPathSegment
                                ?: stringResource(R.string.study_pick_file),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        stringResource(R.string.study_file_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SourceTab.TEXT -> {
                    OutlinedTextField(
                        value = state.pastedText,
                        onValueChange = { vm.setPastedText(it) },
                        label = { Text(stringResource(R.string.study_paste_hint)) },
                        minLines = 6,
                        maxLines = 14,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (state.error != null) {
                HintCard(
                    when (state.error) {
                        "NO_TEXT", "EMPTY" -> stringResource(R.string.study_no_text)
                        else -> stringResource(R.string.study_extract_failed)
                    }
                )
            }
            Button(
                onClick = { vm.analyze() },
                enabled = when (state.sourceTab) {
                    SourceTab.NOTE, SourceTab.PDF -> state.selectedNotebookId != null
                    SourceTab.FILE -> state.importedUri != null
                    SourceTab.TEXT -> state.pastedText.isNotBlank()
                } && !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.study_analyze)) }
            Text(
                stringResource(R.string.study_engine_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Searchable, scrollable list of the user's notebooks (max-height, custom
 * scrollbar-free) — much more discoverable than a one-line dropdown, and it
 * shows page count + last-modified for every source.
 */
@Composable
private fun NotebookPicker(
    emptyText: String,
    items: List<com.nanote.app.data.db.NotebookEntity>,
    selectedId: String?,
    label: String,
    onSelect: (String?) -> Unit
) {
    if (items.isEmpty()) {
        HintCard(emptyText)
        return
    }
    var query by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (items.size > 5) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.study_filter_sources)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        val filtered = remember(items, query) {
            if (query.isBlank()) items
            else items.filter { it.title.contains(query, ignoreCase = true) }
        }
        if (filtered.isEmpty()) {
            HintCard(emptyText)
            return@Column
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
            ) {
                items(filtered.size) { i ->
                    val nb = filtered[i]
                    val selected = nb.id == selectedId
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        onClick = { onSelect(if (selected) null else nb.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Rounded.Check, null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    nb.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    stringResource(R.string.pages_count, nb.pageCount) + " · " +
                                        java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT)
                                            .format(java.util.Date(nb.updatedAt)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun HintCard(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
    }
}

// ---------------------------------------------------------------------------
// Phase 2 — analysis + options
// ---------------------------------------------------------------------------

@Composable
private fun OptionsPhase(vm: GenerateViewModel, state: com.nanote.app.learning.GenerateUiState) {
    val analysis = state.analysis ?: return
    if (state.busy) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.study_generating))
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // analysis summary
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.study_analysis_header),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        stringResource(
                            R.string.study_analysis_stats,
                            analysis.facts.size, analysis.sentences, analysis.pages
                        )
                    )
                    if (state.scannedDetected) {
                        Text(stringResource(R.string.study_scanned_note), fontWeight = FontWeight.SemiBold)
                    }
                    if (analysis.concepts.isNotEmpty()) {
                        Text(stringResource(R.string.study_top_concepts), style = MaterialTheme.typography.labelMedium)
                        Text(
                            analysis.concepts.take(10).joinToString(" · ") { it.concept },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (analysis.facts.isEmpty()) {
                HintCard(stringResource(R.string.study_no_facts))
            } else {
                // fact types found
                val grouped = analysis.factsByType
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FactType.entries.toList()) { t ->
                        val n = grouped[t]?.size ?: 0
                        if (n > 0) {
                            StudyBadge("${factTypeLabel(t)}: $n")
                        }
                    }
                }
                HorizontalDivider()
                SectionLabel(stringResource(R.string.study_options))
                OptionsBlock(vm, state, analysis)
            }
        }
    }
}

@Composable
private fun OptionsBlock(vm: GenerateViewModel, state: com.nanote.app.learning.GenerateUiState, analysis: com.nanote.app.learning.AnalysisResult) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // question kinds
        Text(stringResource(R.string.study_question_types), style = MaterialTheme.typography.titleSmall)
        val kinds = listOf(
            QuestionKind.MCQ, QuestionKind.EXCEPT, QuestionKind.TRUE_FALSE,
            QuestionKind.FILL_BLANK, QuestionKind.SHORT_ANSWER, QuestionKind.MATCHING, QuestionKind.SCENARIO
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            kinds.take(4).forEach { k ->
                FilterChip(
                    selected = k in state.kinds,
                    onClick = { vm.toggleKind(k) },
                    label = { Text(kindLabel(k), maxLines = 1) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            kinds.drop(4).forEach { k ->
                FilterChip(
                    selected = k in state.kinds,
                    onClick = { vm.toggleKind(k) },
                    label = { Text(kindLabel(k), maxLines = 1) }
                )
            }
        }
        // difficulty
        Text(stringResource(R.string.study_difficulty), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Difficulty.entries.forEach { d ->
                FilterChip(
                    selected = d in state.difficulties,
                    onClick = { vm.toggleDifficulty(d) },
                    label = { Text(difficultyLabel(d)) }
                )
            }
        }
        // count
        Text(
            stringResource(R.string.study_count, state.maxQuestions),
            style = MaterialTheme.typography.titleSmall
        )
        Slider(
            value = state.maxQuestions.toFloat(),
            onValueChange = { vm.setMaxQuestions(it.toInt()) },
            valueRange = 5f..60f,
            steps = 10
        )
        // language
        Text(stringResource(R.string.study_language), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = state.languageMode == LanguageMode.AUTO,
                onClick = { vm.setLanguage(LanguageMode.AUTO) },
                label = { Text(stringResource(R.string.study_auto)) }
            )
            FilterChip(
                selected = state.languageMode == LanguageMode.EN,
                onClick = { vm.setLanguage(LanguageMode.EN) },
                label = { Text("English") }
            )
            FilterChip(
                selected = state.languageMode == LanguageMode.AR,
                onClick = { vm.setLanguage(LanguageMode.AR) },
                label = { Text("العربية") }
            )
        }
        // focus
        Text(stringResource(R.string.study_focus), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = state.focus == FocusMode.ENTIRE,
                onClick = { vm.setFocus(FocusMode.ENTIRE) },
                label = { Text(stringResource(R.string.study_focus_entire)) }
            )
            FilterChip(
                selected = state.focus == FocusMode.IMPORTANT,
                onClick = { vm.setFocus(FocusMode.IMPORTANT) },
                label = { Text(stringResource(R.string.study_focus_important)) }
            )
            FilterChip(
                selected = state.focus == FocusMode.UNREVIEWED,
                onClick = { vm.setFocus(FocusMode.UNREVIEWED) },
                label = { Text(stringResource(R.string.study_focus_unreviewed)) }
            )
        }
        // page selection (multi-page sources)
        if (analysis.pages > 1) {
            Text(stringResource(R.string.study_pages), style = MaterialTheme.typography.titleSmall)
            Text(
                if (state.selectedPages.isEmpty()) stringResource(R.string.study_all_pages)
                else state.selectedPages.sorted().joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items((1..analysis.pages).toList()) { p ->
                    FilterChip(
                        selected = p in state.selectedPages,
                        onClick = { vm.togglePage(p) },
                        label = { Text(p.toString()) }
                    )
                }
            }
        }
        ToggleRow(
            stringResource(R.string.study_include_review_title),
            stringResource(R.string.study_include_review_hint),
            state.includeNeedsReview
        ) { vm.setNeedsReview(it) }
        ToggleRow(
            stringResource(R.string.study_enhanced_online),
            stringResource(R.string.study_enhanced_hint),
            state.enhancedOnline
        ) { vm.setEnhancedOnline(it) }
        Button(
            onClick = { vm.generateQuestions() },
            enabled = state.kinds.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.study_generate_mcqs)) }
        OutlinedButton(
            onClick = { vm.generateFlashcards() },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.study_generate_flashcards)) }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun ResultsPhase(
    vm: GenerateViewModel,
    state: com.nanote.app.learning.GenerateUiState,
    onSave: () -> Unit
) {
    var editQ by remember { mutableStateOf<Pair<Int, com.nanote.app.learning.GeneratedQuestion>?>(null) }
    var editC by remember { mutableStateOf<Pair<Int, com.nanote.app.learning.GeneratedCard>?>(null) }

    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.study_results),
                    style = MaterialTheme.typography.titleLarge
                )
                Button(onClick = onSave) { Text(stringResource(R.string.study_save_deck)) }
            }
        }
        if (state.onlineFallback) {
            item { HintCard(stringResource(R.string.study_offline_fallback)) }
        }
        if (state.questions.isEmpty() && state.cards.isEmpty()) {
            item {
                HintCard(
                    if (state.error != null) stringResource(R.string.study_extract_failed)
                    else stringResource(R.string.study_no_facts)
                )
            }
        }
        items(state.questions.size) { i ->
            val q = state.questions[i]
            val excluded = i in state.excludedQuestions
            Surface(
                color = if (excluded) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudyBadge(kindLabel(q.kind))
                        StudyBadge(difficultyLabel(q.difficulty))
                        QualityBadge(q.quality, q.needsReview)
                        q.verification?.let { VerificationBadge(it) }
                    }
                    Text(q.stem, style = MaterialTheme.typography.titleMedium)
                    q.options.forEachIndexed { oi, opt ->
                        Text(
                            "${'A' + oi}. $opt",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (oi == q.correctIndex) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (oi == q.correctIndex) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (q.kind == com.nanote.app.learning.QuestionKind.MATCHING && q.pairs.isNotEmpty()) {
                        q.pairs.forEach { (l, r) ->
                            Text("• $l → $r", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    SourceBadge(q.fact.source.fileName, q.fact.source.page)
                    if (q.explanation.isNotBlank()) {
                        Text(
                            stringResource(R.string.study_explanation) + ": " + q.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    q.verification?.citations?.take(2)?.forEach { c ->
                        Text(
                            "• " + c.source + ": " + c.snippet.take(110),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { editQ = i to q }) {
                            Icon(Icons.Rounded.Edit, null, Modifier.padding(end = 4.dp))
                            Text(stringResource(R.string.study_edit))
                        }
                        TextButton(onClick = { vm.toggleQuestionExcluded(i) }) {
                            Icon(
                                if (excluded) Icons.Rounded.Delete else Icons.Rounded.Check,
                                null,
                                Modifier.padding(end = 4.dp)
                            )
                            Text(
                                if (excluded) stringResource(R.string.study_excluded)
                                else stringResource(R.string.study_included)
                            )
                        }
                        TextButton(onClick = { vm.removeQuestion(i) }) {
                            Icon(Icons.Rounded.Delete, null)
                        }
                    }
                }
            }
        }
        items(state.cards.size) { i ->
            val c = state.cards[i]
            val excluded = i in state.excludedCards
            Surface(
                color = if (excluded) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StudyBadge(stringResource(R.string.study_flashcard))
                        StudyBadge(factTypeLabel(c.fact.type))
                        QualityBadge(c.quality, c.needsReview)
                        c.verification?.let { VerificationBadge(it) }
                    }
                    Text(c.front, style = MaterialTheme.typography.titleSmall)
                    Text(c.back, style = MaterialTheme.typography.bodyMedium)
                    SourceBadge(c.fact.source.fileName, c.fact.source.page)
                    Row {
                        TextButton(onClick = { editC = i to c }) {
                            Icon(Icons.Rounded.Edit, null, Modifier.padding(end = 4.dp))
                            Text(stringResource(R.string.study_edit))
                        }
                        TextButton(onClick = { vm.toggleCardExcluded(i) }) {
                            Icon(
                                if (excluded) Icons.Rounded.Delete else Icons.Rounded.Check,
                                null,
                                Modifier.padding(end = 4.dp)
                            )
                            Text(
                                if (excluded) stringResource(R.string.study_excluded)
                                else stringResource(R.string.study_included)
                            )
                        }
                        TextButton(onClick = { vm.removeCard(i) }) {
                            Icon(Icons.Rounded.Delete, null)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    editQ?.let { (i, q) ->
        EditGeneratedQuestionDialog(
            question = q,
            onSave = { nq -> vm.updateQuestion(i, nq); editQ = null },
            onDismiss = { editQ = null }
        )
    }
    editC?.let { (i, c) ->
        EditGeneratedCardDialog(
            card = c,
            onSave = { nc -> vm.updateCard(i, nc); editC = null },
            onDismiss = { editC = null }
        )
    }
}
