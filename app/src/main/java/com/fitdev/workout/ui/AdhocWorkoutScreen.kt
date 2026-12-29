package com.fitdev.workout.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.ExerciseDef
import com.fitdev.workout.data.MAX_EXERCISE_TITLE

/**
 * Дополнительная тренировка: отметь сделанные упражнения из программы кликом,
 * при необходимости добавь своё через «+ Другое». Для каждого укажи походы
 * через запятую («3,1» = два подхода: 3 и 1 повторение); в статистику пишется сумма.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdhocWorkoutScreen(
    dayNumber: Int,
    exercises: List<ExerciseDef>,
    /** Слово в заголовке: «Дополнительная тренировка» для сегодняшнего дня, «Изменить запись» — для правки прошедшего. */
    header: String = "Дополнительная тренировка",
    onBack: () -> Unit,
    onComplete: (entries: List<Pair<ExerciseDef, Int>>) -> Unit,
    modifier: Modifier = Modifier,
    innerPadding: PaddingValues = PaddingValues(0.dp),
) {
    // Направление раскладки — для корректных левого/правого инсетов в ландшафте
    val layoutDir = LocalLayoutDirection.current
    // Выбранные упражнения: из программы и кастомные из «Другого».
    val selected = remember { mutableStateListOf<ExerciseDef>() }
    // Повторы в подходах на упражнение («3,1» = два подхода: 3 и 1), ключ — exercise.key.
    val setsRepsText = remember { mutableStateMapOf<String, String>() }
    var showOtherDialog by remember { mutableStateOf(false) }
    var otherText by remember { mutableStateOf("") }
    // Переименование своего упражнения до записи: ключ сохраняется, походы не теряются
    var renameTarget by remember { mutableStateOf<ExerciseDef?>(null) }
    var renameText by remember { mutableStateOf("") }

    // Отметить/снять упражнение; при снятии чистим его поле.
    fun toggle(exercise: ExerciseDef) {
        if (selected.any { it.key == exercise.key }) {
            selected.removeAll { it.key == exercise.key }
            setsRepsText.remove(exercise.key)
        } else {
            selected.add(exercise)
        }
    }

    // Итого по каждому выбранному: сумма всех подходов.
    val totals = selected.map { ex -> ex to parseSetReps(setsRepsText[ex.key] ?: "").sum() }
    val canRecord = totals.any { it.second > 0 }

    BackHandler(enabled = !showOtherDialog && renameTarget == null) { onBack() }

    Column(
        modifier = modifier
            // Горизонтальные инсеты (ландшафт с вырезом) — на уровне root, шапка и тело получают их автоматически
            .padding(
                start = innerPadding.calculateLeftPadding(layoutDir),
                end = innerPadding.calculateRightPadding(layoutDir)
            )
            .fillMaxSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Верхний инсет на шапке: фиксированная шапка остаётся под статус-баром
                .padding(
                    start = 8.dp,
                    end = 8.dp,
                    top = 8.dp + innerPadding.calculateTopPadding(),
                    bottom = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад"
                )
            }
            Text(
                text = "$header · День $dayNumber",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                // IME-инсеты: поля ввода не уезжают под клавиатуру (edge-to-edge)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Какие упражнения сделал?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                exercises.forEach { exercise ->
                    val isSelected = selected.any { it.key == exercise.key }
                    FilterChip(
                        selected = isSelected,
                        onClick = { toggle(exercise) },
                        label = { Text(exercise.title) }
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { showOtherDialog = true },
                    label = { Text("+ Другое") }
                )
            }

            if (selected.isEmpty()) {
                Text(
                    text = "Отметь упражнения кликом и впиши походы через запятую (например 3,1) — или добавь своё через «+ Другое».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            selected.forEach { exercise ->
                val sets = parseSetReps(setsRepsText[exercise.key] ?: "")
                val total = sets.sum()
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = exercise.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            // Своё упражнение можно переименовать до записи в статистику;
                            // упражнениям программы название не принадлежит — им ✎ не показываем
                            if (exercises.none { it.key == exercise.key }) {
                                IconButton(onClick = {
                                    renameText = exercise.title
                                    renameTarget = exercise
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Переименовать упражнение"
                                    )
                                }
                            }
                            IconButton(onClick = { toggle(exercise) }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Убрать упражнение"
                                )
                            }
                        }
                        OutlinedTextField(
                            value = setsRepsText[exercise.key] ?: "",
                            onValueChange = { input ->
                                setsRepsText[exercise.key] =
                                    input.filter { ch -> ch.isDigit() || ch == ',' }.take(40)
                            },
                            label = { Text("Повторы в подходах") },
                            placeholder = { InputPlaceholder("3,1") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (total > 0) {
                            Text(
                                text = "Итого: $total ${pluralReps(total)} · ${sets.size} ${pluralSets(sets.size)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Button(
                onClick = { onComplete(totals.filter { it.second > 0 }) },
                enabled = canRecord,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 16.dp)
                    .height(56.dp)
            ) {
                Text(
                    text = "Записать в статистику",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            // Прокручиваемый «хвост»: контент уходит под нижнюю панель, но последний элемент поднимается выше неё
            Spacer(Modifier.height(innerPadding.calculateBottomPadding()))
        }
    }

    if (showOtherDialog) {
        AlertDialog(
            onDismissRequest = {
                showOtherDialog = false
                otherText = ""
            },
            title = { Text("Своё упражнение") },
            text = {
                OutlinedTextField(
                    value = otherText,
                    onValueChange = { input ->
                        otherText = input.filter { !it.isISOControl() }.take(MAX_EXERCISE_TITLE)
                    },
                    label = { Text("Название") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = otherText.isNotBlank(),
                    onClick = {
                        val title = otherText.trim()
                        val key = slugifyExerciseKey(title)
                        // Не дублируем: если такое уже отмечено — просто закрываем.
                        if (selected.none { it.key == key }) {
                            selected.add(ExerciseDef(key = key, title = title))
                        }
                        otherText = ""
                        showOtherDialog = false
                    }
                ) { Text("Добавить") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showOtherDialog = false
                    otherText = ""
                }) { Text("Отмена") }
            }
        )
    }

    // Переименование своего упражнения: ключ не меняется, введённые походы остаются
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Переименовать упражнение") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { input ->
                        renameText = input.filter { !it.isISOControl() }.take(MAX_EXERCISE_TITLE)
                    },
                    label = { Text("Название") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        val title = renameText.trim()
                        val idx = selected.indexOfFirst { it.key == target.key }
                        if (idx >= 0) {
                            selected[idx] = selected[idx].copy(title = title)
                        }
                        renameTarget = null
                    }
                ) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Отмена") }
            }
        )
    }
}

/** Ключ из названия: строчные, пробелы → «_», только буквы/цифры/_; fallback «custom». */
private fun slugifyExerciseKey(title: String): String {
    val slug = title.trim().lowercase()
        .replace(Regex("\\s+"), "_")
        .filter { ch -> ch.isLetterOrDigit() || ch == '_' }
    return slug.ifEmpty { "custom" }
}

/** Разбор «3,1» → [3, 1]: числа через запятую = походы; пустые/мусорные отсеиваются. */
private fun parseSetReps(text: String): List<Int> =
    text.split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { it.toIntOrNull() }