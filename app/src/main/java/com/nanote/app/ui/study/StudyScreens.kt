@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.study

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.data.db.StudyCardEntity
import com.nanote.app.learning.Difficulty
import com.nanote.app.learning.FactType
import com.nanote.app.learning.GeneratedCard
import com.nanote.app.learning.GeneratedQuestion
import com.nanote.app.learning.LearningScheduler
import com.nanote.app.learning.QuestionKind
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// ---------------------------------------------------------------------------
// Labels & badges
// ---------------------------------------------------------------------------

@Composable
fun factTypeLabel(type: FactType): String = stringResource(
    when (type) {
        FactType.DEFINITION -> R.string.study_type_definition
        FactType.CAUSE -> R.string.study_type_cause
        FactType.RISK_FACTOR -> R.string.study_type_risk
        FactType.SYMPTOM -> R.string.study_type_symptom
        FactType.SIGN -> R.string.study_type_sign
        FactType.COMPLICATION -> R.string.study_type_complication
        FactType.DIAGNOSIS -> R.string.study_type_diagnosis
        FactType.INVESTIGATION -> R.string.study_type_investigation
        FactType.TREATMENT -> R.string.study_type_treatment
        FactType.MECHANISM -> R.string.study_type_mechanism
        FactType.CLASSIFICATION -> R.string.study_type_classification
        FactType.TYPE -> R.string.study_type_type
        FactType.COMPARISON -> R.string.study_type_comparison
        FactType.CHARACTERISTIC -> R.string.study_type_characteristic
        FactType.NUMERIC -> R.string.study_type_numeric
        FactType.STAGE -> R.string.study_type_stage
        FactType.STEP -> R.string.study_type_step
        FactType.EXCEPTION -> R.string.study_type_exception
        FactType.CONTRAINDICATION -> R.string.study_type_contra
    }
)

@Composable
fun kindLabel(kind: QuestionKind): String = when (kind) {
    QuestionKind.MCQ -> stringResource(R.string.study_kinds_mcq)
    QuestionKind.EXCEPT -> stringResource(R.string.study_kinds_except)
    QuestionKind.TRUE_FALSE -> stringResource(R.string.study_kinds_tf)
    QuestionKind.FILL_BLANK -> stringResource(R.string.study_kinds_fill)
    QuestionKind.SHORT_ANSWER -> stringResource(R.string.study_kinds_short)
    QuestionKind.MATCHING -> stringResource(R.string.study_kinds_match)
    QuestionKind.SCENARIO -> stringResource(R.string.study_kinds_scenario)
}

@Composable
fun difficultyLabel(d: Difficulty): String = when (d) {
    Difficulty.EASY -> stringResource(R.string.study_easy)
    Difficulty.MEDIUM -> stringResource(R.string.study_medium)
    Difficulty.HARD -> stringResource(R.string.study_hard)
}

@Composable
fun StudyBadge(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun QualityBadge(quality: Int, needsReview: Boolean) {
    if (needsReview) {
        StudyBadge(
            stringResource(R.string.study_needs_review),
            container = MaterialTheme.colorScheme.errorContainer,
            content = MaterialTheme.colorScheme.onErrorContainer
        )
    } else {
        StudyBadge(stringResource(R.string.study_quality_arg, quality))
    }
}

/** "lecture.pdf · p. 3" traceability chip. */
@Composable
fun SourceBadge(fileName: String, page: Int) {
    val pageText = if (page > 0) stringResource(R.string.study_page_arg, page) else ""
    val label = if (pageText.isBlank()) fileName else "$fileName · $pageText"
    StudyBadge(
        label,
        container = MaterialTheme.colorScheme.surfaceVariant,
        content = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** v2.3.0: scientific verification badge (Enhanced Online mode results). */
@Composable
fun VerificationBadge(v: com.nanote.app.learning.VerificationResult) {
    val (label, container, content) = when (v.status) {
        com.nanote.app.learning.VerificationStatus.VERIFIED -> Triple(
            stringResource(R.string.study_v_verified),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        com.nanote.app.learning.VerificationStatus.PARTIALLY_VERIFIED -> Triple(
            stringResource(R.string.study_v_partial),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        com.nanote.app.learning.VerificationStatus.CONTRADICTED -> Triple(
            stringResource(R.string.study_v_contradicted),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        com.nanote.app.learning.VerificationStatus.NEEDS_REVIEW -> Triple(
            stringResource(R.string.study_v_review),
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        else -> Triple(
            stringResource(R.string.study_v_unverified),
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    StudyBadge(label, container = container, content = content)
}

fun formatTime(ms: Long): String {
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format(java.util.Locale.US, "%d:%02d", m, s)
}

// ---------------------------------------------------------------------------
// Question preview (results screen + browse deck)
// ---------------------------------------------------------------------------

@Composable
fun QuestionPreviewCard(
    stem: String,
    options: List<String>,
    correctIndex: Int,
    revealed: Boolean,
    selectedIndex: Int,
    explanation: String,
    onOption: ((Int) -> Unit)? = null,
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {}
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            header()
            Text(stem, style = MaterialTheme.typography.titleMedium)
            options.forEachIndexed { i, option ->
                val isCorrect = revealed && i == correctIndex
                val isWrongPick = revealed && i == selectedIndex && i != correctIndex
                val bg = when {
                    isCorrect -> MaterialTheme.colorScheme.primaryContainer
                    isWrongPick -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val fg = when {
                    isCorrect -> MaterialTheme.colorScheme.onPrimaryContainer
                    isWrongPick -> MaterialTheme.colorScheme.onErrorContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = onOption != null) { onOption?.invoke(i) }
                        .background(bg, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    RadioButton(
                        selected = selectedIndex == i,
                        onClick = if (onOption != null) ({ onOption(i) }) else null
                    )
                    Text(
                        option,
                        color = fg,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCorrect) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
            if (revealed && explanation.isNotBlank()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Text(stringResource(R.string.study_explanation), style = MaterialTheme.typography.labelMedium)
                    Text(explanation, style = MaterialTheme.typography.bodySmall)
                }
            }
            footer()
        }
    }
}

// ---------------------------------------------------------------------------
// Edit dialogs (results are editable before AND after saving)
// ---------------------------------------------------------------------------

@Composable
fun EditGeneratedQuestionDialog(
    question: GeneratedQuestion,
    onSave: (GeneratedQuestion) -> Unit,
    onDismiss: () -> Unit
) {
    var stem by remember { mutableStateOf(question.stem) }
    var options by remember { mutableStateOf(question.options) }
    var correct by remember { mutableStateOf(question.correctIndex) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.study_edit_question)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = stem, onValueChange = { stem = it },
                    label = { Text(stringResource(R.string.study_front)) },
                    modifier = Modifier.fillMaxWidth()
                )
                options.forEachIndexed { i, option ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = correct == i, onClick = { correct = i })
                        OutlinedTextField(
                            value = option,
                            onValueChange = { o -> options = options.mapIndexed { j, v -> if (j == i) o else v } },
                            label = { Text(stringResource(R.string.study_option_arg, i + 1)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(question.copy(stem = stem, options = options, correctIndex = correct))
            }) { Text(stringResource(R.string.study_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.study_cancel)) }
        }
    )
}

@Composable
fun EditGeneratedCardDialog(
    card: GeneratedCard,
    onSave: (GeneratedCard) -> Unit,
    onDismiss: () -> Unit
) {
    var front by remember { mutableStateOf(card.front) }
    var back by remember { mutableStateOf(card.back) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.study_edit_card)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = front, onValueChange = { front = it },
                    label = { Text(stringResource(R.string.study_front)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = back, onValueChange = { back = it },
                    label = { Text(stringResource(R.string.study_back)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(card.copy(front = front, back = back)) }) {
                Text(stringResource(R.string.study_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.study_cancel)) }
        }
    )
}

private val editJson = Json { ignoreUnknownKeys = true }

@Composable
fun EditSavedCardDialog(
    card: StudyCardEntity,
    options: List<String>,
    onSave: (StudyCardEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var front by remember { mutableStateOf(card.front) }
    var back by remember { mutableStateOf(card.back) }
    var opts by remember { mutableStateOf(options) }
    var correct by remember { mutableStateOf(card.correctIndex) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.study_edit_card)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = front, onValueChange = { front = it },
                    label = { Text(stringResource(R.string.study_front)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = back, onValueChange = { back = it },
                    label = { Text(stringResource(R.string.study_back)) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (opts.isNotEmpty() && card.kind != "MATCHING") {
                    opts.forEachIndexed { i, option ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = correct == i, onClick = { correct = i })
                            OutlinedTextField(
                                value = option,
                                onValueChange = { o -> opts = opts.mapIndexed { j, v -> if (j == i) o else v } },
                                label = { Text(stringResource(R.string.study_option_arg, i + 1)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val newJson = if (opts.isNotEmpty()) {
                    editJson.encodeToString(ListSerializer(String.serializer()), opts)
                } else card.optionsJson
                onSave(
                    card.copy(
                        front = front,
                        back = back,
                        optionsJson = newJson,
                        correctIndex = if (opts.isEmpty()) card.correctIndex else correct
                    )
                )
            }) { Text(stringResource(R.string.study_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.study_cancel)) }
        }
    )
}

/** SM-2 grade label. */
@Composable
fun gradeLabel(grade: LearningScheduler.Grade): String = when (grade) {
    LearningScheduler.Grade.AGAIN -> stringResource(R.string.study_again)
    LearningScheduler.Grade.HARD -> stringResource(R.string.study_hard)
    LearningScheduler.Grade.GOOD -> stringResource(R.string.study_good)
    LearningScheduler.Grade.EASY -> stringResource(R.string.study_easy)
}
