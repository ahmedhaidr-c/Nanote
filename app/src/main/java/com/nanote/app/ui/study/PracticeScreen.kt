@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.data.db.StudyCardEntity
import com.nanote.app.learning.PracticeMode
import com.nanote.app.learning.PracticeViewModel
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * MCQ Practice Mode — one question at a time. The correct answer is never
 * shown before the user picks an option; the pick is judged instantly
 * (instant mode), and a wrong pick reveals the correct answer, the original
 * source sentence (small print) and where it came from (file · page).
 * Every question can be edited in place (v2.3.0).
 */
@Composable
fun PracticeScreen(
    deckId: Long,
    onBack: () -> Unit,
    vm: PracticeViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(deckId) { vm.load(deckId) }

    if (state.timerOn && !state.finished && state.queue.isNotEmpty()) {
        LaunchedEffect(Unit) {
            while (true) {
                kotlinx.coroutines.delay(1000)
                vm.tick()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.deck?.title ?: stringResource(R.string.study_practice)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            when {
                state.queue.isEmpty() && !state.finished -> PracticeIntro(vm, state)
                state.finished -> PracticeResults(vm, state, onBack)
                else -> PracticeQuestion(vm, state)
            }
        }
    }
}

@Composable
private fun PracticeIntro(vm: PracticeViewModel, state: com.nanote.app.learning.PracticeUiState) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(R.string.study_practice_mode), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.mode == PracticeMode.INSTANT,
                onClick = { vm.setMode(PracticeMode.INSTANT) },
                label = { Text(stringResource(R.string.study_instant)) }
            )
            FilterChip(
                selected = state.mode == PracticeMode.EXAM,
                onClick = { vm.setMode(PracticeMode.EXAM) },
                label = { Text(stringResource(R.string.study_exam)) }
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Switch(
                checked = state.timerOn,
                onCheckedChange = { vm.setTimer(it) }
            )
            Text(stringResource(R.string.study_timer))
        }
        if (state.deckAccuracy > 0) {
            StudyBadge(stringResource(R.string.study_past_accuracy, state.deckAccuracy))
        }
        Text(
            stringResource(R.string.study_practice_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = { vm.start() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.study_start))
        }
    }
}

@Composable
private fun PracticeQuestion(vm: PracticeViewModel, state: com.nanote.app.learning.PracticeUiState) {
    val card = state.current ?: return
    var editing by remember(card.id) { mutableStateOf<StudyCardEntity?>(null) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(R.string.study_question_of, state.index + 1, state.total),
                style = MaterialTheme.typography.labelLarge
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.timerOn) {
                    Text(
                        formatTime(state.elapsedMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { editing = card }) {
                    Icon(Icons.Rounded.Edit, stringResource(R.string.study_edit))
                }
            }
        }
        LinearProgressIndicator(
            progress = { (state.index + 1f) / state.total },
            modifier = Modifier.fillMaxWidth()
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            when (card.kind) {
                "MATCHING" -> MatchingCard(vm, state, card)
                "SHORT_ANSWER" -> ShortAnswerCard(vm, state, card)
                else -> McqCard(vm, state, card)
            }
        }
        Button(
            onClick = { vm.next() },
            enabled = state.revealed || state.selectedIndex >= 0,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (state.index + 1 >= state.total) stringResource(R.string.study_finish)
                else stringResource(R.string.study_next)
            )
        }
    }
    editing?.let { target ->
        EditSavedCardDialog(
            card = target,
            options = decodeOptionsStatic(target),
            onSave = { edited -> vm.updateCard(edited); editing = null },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun McqCard(vm: PracticeViewModel, state: com.nanote.app.learning.PracticeUiState, card: StudyCardEntity) {
    val options = remember(card) { decodeOptionsStatic(card) }
    QuestionPreviewCard(
        stem = card.front,
        options = options,
        correctIndex = card.correctIndex,
        revealed = state.revealed,
        selectedIndex = state.selectedIndex,
        explanation = card.explanation,
        onOption = { vm.selectOption(it) },
        header = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudyBadge(kindLabel(kindOf(card)))
                if (card.edited) StudyBadge(stringResource(R.string.study_edited_badge))
            }
        },
        footer = {
            if (state.revealed && state.selectedIndex >= 0 && card.correctIndex in options.indices) {
                val correct = state.selectedIndex == card.correctIndex
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(
                            if (correct) R.string.study_verdict_correct else R.string.study_verdict_wrong
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (correct) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    )
                    if (!correct) {
                        Text(
                            stringResource(R.string.study_correct_answer) + ": " + options[card.correctIndex],
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    SourceBadge(card.sourceFile, card.sourcePage)
                }
            }
        }
    )
}

@Composable
private fun ShortAnswerCard(vm: PracticeViewModel, state: com.nanote.app.learning.PracticeUiState, card: StudyCardEntity) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(card.front, style = MaterialTheme.typography.titleMedium)
                if (!state.revealed) {
                    Button(onClick = { vm.revealShortAnswer() }) {
                        Text(stringResource(R.string.study_show_answer))
                    }
                } else {
                    Text(card.back, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    if (card.explanation.isNotBlank()) {
                        Text(
                            stringResource(R.string.study_explanation) + ": " + card.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SourceBadge(card.sourceFile, card.sourcePage)
                }
            }
        }
        if (state.revealed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.selfGrade(false) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.study_didnt_know))
                }
                Button(onClick = { vm.selfGrade(true) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.study_knew_it))
                }
            }
        }
    }
}

@Composable
private fun MatchingCard(vm: PracticeViewModel, state: com.nanote.app.learning.PracticeUiState, card: StudyCardEntity) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(card.front, style = MaterialTheme.typography.titleMedium)
                val pairs = remember(card) { decodePairsStatic(card) }
                pairs.forEach { (l, r) ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(l, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("→ $r", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (state.revealed) {
                    if (card.explanation.isNotBlank()) {
                        Text(
                            card.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SourceBadge(card.sourceFile, card.sourcePage)
                } else {
                    Text(
                        stringResource(R.string.study_match_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (!state.revealed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.selfGrade(false) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.study_didnt_know))
                }
                Button(onClick = { vm.selfGrade(true) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.study_knew_it))
                }
            }
        }
    }
}

@Composable
private fun PracticeResults(vm: PracticeViewModel, state: com.nanote.app.learning.PracticeUiState, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.study_session_done), style = MaterialTheme.typography.titleLarge)
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    stringResource(R.string.study_results_score, state.scorePercent) + "%",
                    style = MaterialTheme.typography.displaySmall
                )
                Text(
                    stringResource(R.string.study_score_detail, state.correctCount, state.answers.size),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (state.timerOn) {
                    Text(stringResource(R.string.study_time_spent, formatTime(state.elapsedMs)))
                }
            }
        }
        if (state.wrongAnswers.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.study_wrong_review_title, state.wrongAnswers.size),
                    style = MaterialTheme.typography.titleMedium
                )
                state.wrongAnswers.take(10).forEach { a ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(a.card.front, style = MaterialTheme.typography.bodyMedium)
                            val opts = decodeOptionsStatic(a.card)
                            if (a.card.correctIndex in opts.indices) {
                                Text(
                                    stringResource(R.string.study_correct_answer) + ": " + opts[a.card.correctIndex],
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (a.card.explanation.isNotBlank()) {
                                Text(
                                    a.card.explanation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SourceBadge(a.card.sourceFile, a.card.sourcePage)
                        }
                    }
                }
            }
        }
        Button(onClick = { vm.retakeAll() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.study_retake))
        }
        if (state.wrongAnswers.isNotEmpty()) {
            OutlinedButton(onClick = { vm.retakeWrong() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.study_retake_wrong))
            }
        }
        TextButton(onClick = onBack) { Text(stringResource(R.string.study_back_to_deck)) }
        Spacer(Modifier.height(16.dp))
    }
}

private fun kindOf(card: StudyCardEntity): com.nanote.app.learning.QuestionKind =
    runCatching { com.nanote.app.learning.QuestionKind.valueOf(card.kind) }
        .getOrDefault(com.nanote.app.learning.QuestionKind.MCQ)

private val practiceJson = Json { ignoreUnknownKeys = true }

private fun decodeOptionsStatic(card: StudyCardEntity): List<String> =
    if (card.optionsJson.isBlank()) emptyList()
    else runCatching {
        practiceJson.decodeFromString(ListSerializer(String.serializer()), card.optionsJson)
    }.getOrDefault(emptyList())

private fun decodePairsStatic(card: StudyCardEntity): List<Pair<String, String>> =
    if (card.optionsJson.isBlank() || card.kind != "MATCHING") emptyList()
    else runCatching {
        practiceJson.decodeFromString(
            ListSerializer(ListSerializer(String.serializer())),
            card.optionsJson
        ).mapNotNull { p -> if (p.size >= 2) p[0] to p[1] else null }
    }.getOrDefault(emptyList())
