package com.fitdev.workout.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.ExerciseDef
import com.fitdev.workout.data.MAX_EXERCISE_TITLE
import com.fitdev.workout.data.MAX_SETS_PER_DAY
import com.fitdev.workout.data.MAX_WORKOUT_REPS
import com.fitdev.workout.data.ProgramDay
import com.fitdev.workout.data.TrainingProgram
import com.fitdev.workout.data.TrackerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Карточка дня недели для редактора. */
private data class CardDay(
    val isRest: Boolean,
    val title: String,
    val setsText: String,
)

private val WEEKDAY_NAMES = listOf(
    "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
)

/**
 * Ключ упражнения из названия: строчные; буквы, цифры и подчёркивание сохраняются,
 * остальные символы (включая пробелы) заменяются на _. Пустой результат — "exercise".
 */
private fun exerciseKey(title: String): String {
    val cleaned = title.trim().lowercase()
        .map { ch -> if (ch.isLetterOrDigit() || ch == '_') ch else '_' }
        .joinToString("")
        .replace(Regex("_+"), "_")
        .trim('_')
    return cleaned.ifEmpty { "exercise" }
}

/** Парсит "3, 5, 2" в подходы с проверкой диапазонов; null — ввод невалиден. */
private fun setsOf(text: String): List<Int>? {
    val parts = text.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty() || parts.size > MAX_SETS_PER_DAY) return null
    val sets = parts.map { it.toIntOrNull() ?: return null }
    if (sets.any { it !in 1..MAX_WORKOUT_REPS }) return null
    return sets
}

/** Пусто → 1.0; иначе число > 0 (запятая или точка как разделитель). */
private fun parseProgression(text: String): Double? {
    val trimmed = text.trim().replace(',', '.')
    if (trimmed.isEmpty()) return 1.0
    val value = trimmed.toDoubleOrNull() ?: return null
    return value.takeIf { it > 0.0 && it <= 10.0 }
}

/** Пусто → 0 (без аддитивного роста); иначе целое от 0 до максимального числа подходов. */
private fun parseWeeklyAdd(text: String): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return 0
    val value = trimmed.toIntOrNull() ?: return null
    return value.takeIf { it in 0..MAX_WORKOUT_REPS }
}

/**
 * Редактор программы: ровно 7 карточек по дням недели + коэффициент усложнения
 * от недели к неделе, либо импорт готовой JSON-программы на n дней.
 * Любое применение программы сбрасывает статистику тренировок.
 */
@Composable
fun ProgramEditorScreen(
    repository: TrackerRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    innerPadding: PaddingValues = PaddingValues(0.dp),
) {
    // Направление раскладки — для корректных левого/правого инсетов в ландшафте
    val layoutDir = LocalLayoutDirection.current
    var cards by remember {
        mutableStateOf(
            List(7) { index ->
                when (val day = repository.cycle.getOrNull(index)) {
                    is ProgramDay.Workout -> CardDay(false, day.exercise.title, day.sets.joinToString(", "))
                    else -> CardDay(true, "", "")
                }
            }
        )
    }
    val progressionInput = rememberPrefilledInput(
        repository.program.progression.takeIf { it != 1.0 }?.toString() ?: ""
    )
    val weeklyAddInput = rememberPrefilledInput(
        repository.program.weeklyAdd.takeIf { it != 0 }?.toString() ?: ""
    )
    var error by remember { mutableStateOf<String?>(null) }
    // Действие, ждущее подтверждения сброса статистики
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Выход с несохранёнными правками ждёт подтверждения
    var pendingExit by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }

    fun snapshot(cards: List<CardDay>, progression: String, weeklyAdd: String): String =
        cards.joinToString("|") { "${it.isRest};${it.title};${it.setsText}" } +
            "#" + progression + "%" + weeklyAdd

    val initialSnapshot = remember { snapshot(cards, progressionInput.text, weeklyAddInput.text) }
    val isDirty = snapshot(cards, progressionInput.text, weeklyAddInput.text) != initialSnapshot

    fun setCard(index: Int, day: CardDay) {
        cards = cards.toMutableList().also { it[index] = day }
        error = null
    }

    fun weekFromCards(): List<ProgramDay> = cards.mapIndexed { index, card ->
        if (card.isRest) {
            ProgramDay.Rest(index + 1)
        } else {
            ProgramDay.Workout(
                dayNumber = index + 1,
                exercise = ExerciseDef(exerciseKey(card.title), card.title.trim()),
                sets = setsOf(card.setsText) ?: emptyList()
            )
        }
    }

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
            IconButton(onClick = {
                if (isDirty) pendingExit = true else onBack()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад"
                )
            }
            Text(
                text = "Правка программы",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (isDirty) {
                Text(
                    text = " • не сохранено",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                // IME-инсеты: поля ввода не уезжают под клавиатуру (edge-to-edge)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = when (repository.program.mode) {
                    TrainingProgram.Mode.TEMPLATE -> "Недельный шаблон: 7 дней + усложнение: множитель и прибавка повторов."
                    TrainingProgram.Mode.DAYS ->
                        "Сейчас активна внешняя программа на ${repository.program.days.size} дней. " +
                            "Сохранение недельного шаблона или другого импорта её заменит."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            WEEKDAY_NAMES.forEachIndexed { index, name ->
                val day = cards[index]
                ProgramDayCard(
                    name = name,
                    day = day,
                    onRestToggle = { setCard(index, day.copy(isRest = !day.isRest)) },
                    onTitleChange = { value -> setCard(index, day.copy(title = value.take(MAX_EXERCISE_TITLE))) },
                    onSetsChange = { value -> setCard(index, day.copy(setsText = value)) }
                )
            }

            ProgressionCard(
                progressionInput = progressionInput,
                weeklyAddInput = weeklyAddInput,
                onInputChanged = { error = null }
            )

            if (error != null) {
                Text(
                    text = error!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = {
                    val badTitle = cards.any { !it.isRest && it.title.isBlank() }
                    val badSets = cards.indices.any { index ->
                        !cards[index].isRest && setsOf(cards[index].setsText) == null
                    }
                    val progression = parseProgression(progressionInput.text)
                    val weeklyAdd = parseWeeklyAdd(weeklyAddInput.text)
                    when {
                        badTitle -> error = "У каждого тренировочного дня должно быть название упражнения"
                        badSets -> error =
                            "Постой, Машина, суставы молят о пощаде: не больше " +
                                "$MAX_SETS_PER_DAY подходов, числа от 1 до $MAX_WORKOUT_REPS"
                        progression == null -> error = "Коэффициент — число больше 0 (например 1.05)"
                        weeklyAdd == null -> error =
                            "Прибавка — целое число от 0 до $MAX_WORKOUT_REPS (пусто — без роста)"
                        else -> pendingAction = {
                            repository.saveTemplate(weekFromCards(), progression, weeklyAdd)
                            onBack()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(56.dp)
            ) {
                Text(
                    text = "Сохранить неделю",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            TextButton(
                onClick = { showImport = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Загрузить программу из JSON")
            }

            TextButton(
                onClick = { showExport = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Выгрузить текущую программу (JSON-образец)")
            }

            TextButton(
                onClick = {
                    pendingAction = {
                        repository.resetProgram()
                        onBack()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "Вернуть исходную программу",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Прокручиваемый «хвост»: контент уходит под нижнюю панель, но последний элемент поднимается выше неё
            Spacer(Modifier.height(innerPadding.calculateBottomPadding()))
        }
    }

    BackHandler(enabled = isDirty && !pendingExit && pendingAction == null) {
        pendingExit = true
    }

    if (pendingExit) {
        ConfirmDialog(
            title = "Правки не сохранены",
            text = "Если выйти сейчас, изменения программы будут удалены. Сохранить неделю перед выходом?",
            confirmLabel = "Остаться",
            onConfirm = { pendingExit = false },
            onDismiss = {
                pendingExit = false
                onBack()
            },
            onRequestDismiss = { pendingExit = false },
            dismissLabel = "Выйти без сохранения",
            dismissError = true
        )
    }

    if (pendingAction != null) {
        val action = pendingAction
        ConfirmDialog(
            title = "Сбросить статистику?",
            text = "Изменение программы сбросит всю статистику тренировок и максимумы удалённых упражнений. Прогресс тоже начнётся заново: день 1, серия дней обнулится. Продолжить?",
            confirmLabel = "Продолжить",
            onConfirm = {
                pendingAction = null
                action?.invoke()
            },
            onDismiss = { pendingAction = null }
        )
    }

    if (showExport) {
        CopyExportDialog(
            title = "JSON текущей программы",
            content = remember { repository.exportProgramJson() },
            description = "Образец для другой ИИ: инструкция — в поле \"instruction\" внутри JSON. " +
                "Этот же файл можно загрузить обратно через «Загрузить программу из JSON».",
            onDismiss = { showExport = false }
        )
    }

    if (showImport) {
        JsonImportDialog(
            title = "Программа из JSON",
            description = "Вставьте JSON: {\"week\":[…]} — недельный шаблон, " +
                "{\"days\":[…]} или просто […] — готовая программа на n дней " +
                "(от ИИ, тренера и т.п.).",
            onImport = { json ->
                // Разбор тяжёлого JSON (программа — до сотен килобайт) не на main
                // thread; диалог на это время блокирует кнопку («Загрузка…»)
                withContext(Dispatchers.IO) {
                    runCatching { repository.importProgram(json) }
                }.fold(
                    onSuccess = {
                        showImport = false
                        onBack()
                        null
                    },
                    onFailure = { e -> e.message ?: "Не удалось разобрать JSON" }
                )
            },
            onDismiss = { showImport = false }
        )
    }
}

/** Карточка дня недели: чип «Отдых» и поля упражнения/подходов для тренировочного дня. */
@Composable
private fun ProgramDayCard(
    name: String,
    day: CardDay,
    onRestToggle: () -> Unit,
    onTitleChange: (String) -> Unit,
    onSetsChange: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = day.isRest,
                    onClick = onRestToggle,
                    label = { Text("Отдых") }
                )
            }
            if (!day.isRest) {
                OutlinedTextField(
                    value = day.title,
                    onValueChange = onTitleChange,
                    label = { Text("Упражнение (например: Пресс, Бег)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = day.setsText,
                    onValueChange = onSetsChange,
                    label = { Text("Подходы через запятую") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Карточка «Усложнение от недели к неделе»: коэффициент и прибавка повторов. */
@Composable
private fun ProgressionCard(
    progressionInput: PrefilledInput,
    weeklyAddInput: PrefilledInput,
    onInputChanged: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Усложнение от недели к неделе",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedTextField(
                value = progressionInput.value,
                onValueChange = { newValue ->
                    progressionInput.onChange(newValue) { s ->
                        s.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }
                    }
                    onInputChanged()
                },
                label = { Text("Коэффициент (например: 1.05)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().onFocusEvent { progressionInput.onFocus(it.isFocused) }
            )
            Text(
                text = "Объём каждой недели умножается на коэффициент: 1.05 → неделя 2 = +5%, " +
                    "неделя 3 = +10%. Пусто или 1.0 — без роста.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = weeklyAddInput.value,
                onValueChange = { newValue ->
                    weeklyAddInput.onChange(newValue) { s -> s.filter { ch -> ch.isDigit() } }
                    onInputChanged()
                },
                label = { Text("Повторов к сумме дня каждую неделю (например: 1)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().onFocusEvent { weeklyAddInput.onFocus(it.isFocused) }
            )
            Text(
                text = "Прибавка к сумме всех подходов тренировочного дня со второй недели: " +
                    "+1 → неделя 2 [7, 6, 5] → [8, 6, 5], неделя 3 → [8, 7, 5]. " +
                    "Прибавка раскладывается по подходам поровну по кругу. Пусто или 0 — без роста.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}