package com.example.example.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.example.data.ExerciseDef
import com.example.example.data.ProgramDay
import com.example.example.ui.theme.ExampleTheme
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CardItemHeight = 190.dp

/** Кружков подходов в одном ряду карточки; при переполнении ряды делятся поровну. */
private const val CHIPS_PER_ROW = 5

/** Высота одного дополнительного ряда кружков: сам кружок 40.dp + зазор 6.dp. */
private val ChipRowHeight = 46.dp

/**
 * Разбивка подходов на ряды: до [CHIPS_PER_ROW] в ряду, ряды поровну
 * (6 → 3+3, 7 → 4+3, 9 → 5+4, 20 → 4 ряда по 5). До лимита — один ряд.
 */
private fun chunkSets(sets: List<Int>): List<List<Int>> {
    if (sets.size <= CHIPS_PER_ROW) return listOf(sets)
    val rows = (sets.size + CHIPS_PER_ROW - 1) / CHIPS_PER_ROW
    val base = sets.size / rows
    val extra = sets.size % rows
    var start = 0
    return (0 until rows).map { row ->
        val size = base + if (row < extra) 1 else 0
        sets.subList(start, start + size).also { start += size }
    }
}

/** Через сколько миллисекунд поздравление LVL UP исчезает само. */
private const val LVLUP_AUTO_DISMISS_MS = 10_000L

/** Через сколько миллисекунд сообщение «засчитано/пропущено» исчезает само. */
private const val RESULT_BANNER_MS = 6_000L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    level: Int,
    days: List<ProgramDay>,
    todayPosition: Int,
    selectedPosition: Int,
    onSelectDay: (Int) -> Unit,
    onStart: () -> Unit,
    onRestedDay: () -> Unit,
    onAdhocWorkout: () -> Unit,
    onOpenProfile: () -> Unit,
    lvlupLevel: Int = 0,
    onDismissLvlup: () -> Unit = {},
    isDayToday: (Int) -> Boolean = { false },
    dateForDay: (Int) -> java.time.LocalDate = { java.time.LocalDate.now() },
    repsForDay: (Int) -> Map<String, Int> = { emptyMap() },
    isRestAcked: (Int) -> Boolean = { false },
    pendingWorkoutDays: () -> List<Int> = { emptyList() },
    onResolveWorkout: (Int, Boolean) -> Unit = { _, _ -> },
    isDaySkipped: (Int) -> Boolean = { false },
    /** «Выполнил» с главной: день и фактически сделанные повторения. */
    onWorkoutDone: (Int, Int) -> Unit = { _, _ -> },
    /** «Пропустить» с главной: день официально пропущен. */
    onWorkoutSkipped: (Int) -> Unit = {},
    /** «Изменить» на прошедшем выполненном дне: дописать/исправить записи дня. */
    onEditDay: (Int) -> Unit = {},
    /** Название упражнения по ключу — для перечисления добавок на карточках дней. */
    titleFor: (String) -> String = { it },
    themeMode: String = "system",
    onThemeModeChange: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Стартовый индекс — сразу выбранный день: без него LazyColumn рисуется с нулевого
    // дня, и LaunchedEffect успевает показать «день 1» с прыжком к актуальному
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedPosition)
    val coroutineScope = rememberCoroutineScope()
    var showRestDialog by remember { mutableStateOf(false) }
    // Обновление данных после действий с карточками: карточки и «Тренил?» читают свежие значения
    var dataReload by remember { mutableStateOf(0) }
    // Карточка, вызвавшая диалог выбора действия (сегодняшний тренировочный день)
    var actionDay by remember { mutableStateOf<Int?>(null) }
    // Подтверждение «Выполнил»: сколько повторений получилось
    var doneDay by remember { mutableStateOf<Int?>(null) }
    // Ввод произвольного числа повторений (предзаполнен планом карточки)
    var repsInputDay by remember { mutableStateOf<Int?>(null) }
    var repsInputText by remember { mutableStateOf("") }
    // Сообщение об результате: (пропуск?, текст) — зелёный успех или крестик пропуска
    var resultBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    // Индекс карточки, ближайшей к центру вьюпорта
    val centeredPosition by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            if (info.visibleItemsInfo.isEmpty()) return@derivedStateOf 0
            val viewportMid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { item ->
                abs(item.offset + item.size / 2 - viewportMid)
            }?.index ?: 0
        }
    }

    // Выбранный день следует за центром скролла
    LaunchedEffect(centeredPosition) {
        onSelectDay(centeredPosition)
    }

    // При входе на экран фокус — на выбранном дне: после правки прошедшего дня
    // возвращаемся к нему, а не к сегодняшнему. Прыжок к сегодняшнему — только
    // если текущий день сменился, пока экран уже открыт (тренировка засчитана)
    var firstScroll by remember { mutableStateOf(true) }
    LaunchedEffect(todayPosition) {
        if (days.isEmpty()) return@LaunchedEffect
        val target = if (firstScroll) {
            firstScroll = false
            selectedPosition
        } else {
            todayPosition
        }
        listState.scrollToItem(target)
    }

    val selectedDay = days[selectedPosition]
    val isWorkout = selectedDay is ProgramDay.Workout
    val isTodaySelected = isDayToday(selectedDay.dayNumber)
    // Выполнена ли выбранная тренировка: есть фактические повторения за этот день
    val isSelectedDone = isTodaySelected && repsForDay(selectedDay.dayNumber).values.sum() > 0
    // Засчитан ли выбранный день отдыха
    val isRestSelectedAcked = !isWorkout && isRestAcked(selectedDay.dayNumber)

    /** «Выполнил» с карточки: записать повторения, засчитать день и показать успех. */
    fun markWorkoutDone(day: ProgramDay.Workout, reps: Int) {
        onWorkoutDone(day.dayNumber, reps)
        resultBanner = false to "💪 Тренировка засчитана: $reps ${pluralReps(reps)}! Хорошая работа 🔥"
        dataReload++
    }

    /** «Пропустить» с карточки: отметить день пропущенным и показать крестик. */
    fun markDaySkipped(dayNumber: Int) {
        onWorkoutSkipped(dayNumber)
        resultBanner = true to "✗ День $dayNumber пропущен — он учтён в статистике"
        dataReload++
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LevelBadge(level = level, onClick = onOpenProfile)
            Spacer(modifier = Modifier.weight(1f))
            // Одна иконка текущего режима; тап переключает: system → light → dark → system
            val (icon, next) = when (themeMode) {
                "light" -> "☀️" to "dark"
                "dark" -> "🌙" to "system"
                else -> "📱" to "light"
            }
            ThemeIcon(icon = icon, onClick = { onThemeModeChange(next) })
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Поздравление с повышением уровня: само исчезает через 10с, крестик — скрыть вручную
        if (lvlupLevel > 0) {
            LaunchedEffect(lvlupLevel) {
                delay(LVLUP_AUTO_DISMISS_MS)
                onDismissLvlup()
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⬆ LVL UP!",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "уровень $lvlupLevel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    IconButton(onClick = onDismissLvlup) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Скрыть поздравление"
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Сообщение об итоге действия с карточки: ✓ выполнен, ✗ пропущен;
        // само исчезает через несколько секунд, крестик — скрыть вручную
        resultBanner?.let { (skipped, text) ->
            LaunchedEffect(text) {
                delay(RESULT_BANNER_MS)
                resultBanner = null
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = if (skipped) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (skipped) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { resultBanner = null }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Скрыть сообщение"
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // Симметричные отступы, чтобы карточки центрировались по вьюпорту
            val verticalPadding = ((maxHeight - CardItemHeight) / 2).coerceAtLeast(0.dp)

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(vertical = verticalPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    flingBehavior = rememberSnapFlingBehavior(
                        lazyListState = listState,
                        snapPosition = SnapPosition.Center
                    ),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // key по номеру дня: 365 элементов не должны терять identity при скролле
                    items(count = days.size, key = { days[it].dayNumber }) { index ->
                        val day = days[index]
                        val isCentered = day.dayNumber - 1 == centeredPosition
                        val isToday = isDayToday(day.dayNumber)
                        val date = dateForDay(day.dayNumber)
                        // День выполнен, если записаны повторения — кружки подходов
                        // закрашиваются и сегодня, и в уже прошедшие дни;
                        // dataReload пересчитывает карточку после действий с ней
                        val actualReps = remember(day.dayNumber, dataReload) {
                            repsForDay(day.dayNumber)
                        }
                        val isDone = actualReps.values.sum() > 0
                        val restAcked = remember(day.dayNumber, dataReload) {
                            isRestAcked(day.dayNumber)
                        }
                        val skipped = remember(day.dayNumber, dataReload) {
                            isDaySkipped(day.dayNumber)
                        }
                        // Прошедший тренировочный день открывается тапом для правки записи
                        val isPast = day.dayNumber - 1 < todayPosition
                        DayCardItem(
                            day = day,
                            isToday = isToday,
                            isDone = isDone,
                            isCentered = isCentered,
                            date = date,
                            actualReps = actualReps,
                            restAcked = restAcked,
                            skipped = skipped,
                            // Кликабельны сегодняшний день и прошедшие тренировки; будущее — нет
                            enabled = isToday || (isPast && day is ProgramDay.Workout),
                            titleFor = titleFor,
                            onClick = {
                                if (isToday) {
                                    coroutineScope.launch {
                                        listState.animateScrollToItem(day.dayNumber - 1)
                                    }
                                    // Тренировочный день → выбор «Старт/Выполнил/Пропустить»,
                                    // отдых → обычный диалог «Отдохнул/Тренил»
                                    if (day is ProgramDay.Workout && !isDone) {
                                        actionDay = day.dayNumber
                                    } else if (day is ProgramDay.Rest) {
                                        showRestDialog = true
                                    }
                                } else if (isPast && day is ProgramDay.Workout) {
                                    // Прошедший тренировочный день → экран правки записи
                                    onEditDay(day.dayNumber)
                                }
                            }
                        )
                    }
                }

                // Кнопка «вернуться к сегодняшнему дню»: появляется сразу, как только
                // фокус ушёл с актуальной карточки; стрелка указывает сторону скролла
                if (centeredPosition != todayPosition) {
                    val arrow = if (centeredPosition < todayPosition) "↓" else "↑"
                    SmallFloatingActionButton(
                        onClick = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(todayPosition)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Text(
                            text = arrow,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                // Разрешить только если выбран сегодняшний день и отдых ещё не засчитан
                if (isTodaySelected) {
                    when {
                        // Тренировка уже сделана — открываем доп. тренировку (отметить упражнения)
                        isWorkout && isSelectedDone -> onAdhocWorkout()
                        isWorkout -> onStart()
                        !isRestSelectedAcked -> showRestDialog = true
                    }
                }
            },
            // Заблокировать, если день не сегодня или отдых уже засчитан
            enabled = isTodaySelected && !isRestSelectedAcked,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(
                text = when {
                    !isWorkout -> if (isRestSelectedAcked) "Отдых засчитан ✓" else "Отдых"
                    isSelectedDone -> "Ещё тренировка"
                    else -> "Старт"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showRestDialog) {
        AlertDialog(
            onDismissRequest = { showRestDialog = false },
            title = { Text("Сегодня отдых") },
            text = { Text("Как отметить этот день?") },
            confirmButton = {
                TextButton(onClick = {
                    showRestDialog = false
                    onRestedDay()
                }) {
                    Text("Отдохнул")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestDialog = false
                    onAdhocWorkout()
                }) {
                    Text("Тренил")
                }
            }
        )
    }

    // Выбор действия для сегодняшнего тренировочного дня: Старт / Выполнил / Пропустить
    actionDay?.let { dayNumber ->
        val day = days.getOrNull(dayNumber - 1)
        if (day is ProgramDay.Workout) {
            AlertDialog(
                onDismissRequest = { actionDay = null },
                title = { Text("День $dayNumber · ${day.exercise.title}") },
                text = {
                    Column(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Только план дня, без обвязки: размер меньше заголовка диалога
                        Text(
                            text = "${day.sets.size} ${pluralSets(day.sets.size)} · " +
                                "${day.totalReps} ${pluralReps(day.totalReps)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                actionDay = null
                                onStart()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Старт")
                        }
                        Button(
                            onClick = {
                                actionDay = null
                                doneDay = dayNumber
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Выполнил")
                        }
                        TextButton(
                            onClick = {
                                actionDay = null
                                markDaySkipped(dayNumber)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Пропустить день (✗)",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {}
            )
        }
    }

    // «Выполнил»: спросить, сколько повторений получилось — план карточки или своё число
    doneDay?.let { dayNumber ->
        val day = days.getOrNull(dayNumber - 1)
        if (day is ProgramDay.Workout) {
            AlertDialog(
                onDismissRequest = { doneDay = null },
                title = { Text("Тренировка выполнена") },
                text = {
                    Text(
                        text = "Сколько повторений получилось? " +
                            "По карточке — ${day.totalReps} ${pluralReps(day.totalReps)}.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        markWorkoutDone(day, day.totalReps)
                        doneDay = null
                    }) {
                        Text("Как в карточке")
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        doneDay = null
                        repsInputText = day.totalReps.toString()
                        repsInputDay = dayNumber
                    }) {
                        Text("Другое число")
                    }
                }
            )
        }
    }

    // Ввод своего числа повторений: предзаполнен планом карточки
    repsInputDay?.let { dayNumber ->
        val day = days.getOrNull(dayNumber - 1)
        if (day is ProgramDay.Workout) {
            AlertDialog(
                onDismissRequest = { repsInputDay = null },
                title = { Text("Сколько получилось?") },
                text = {
                    OutlinedTextField(
                        value = repsInputText,
                        onValueChange = { input ->
                            repsInputText = input.filter { ch -> ch.isDigit() }.take(3)
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        label = { Text("Повторов (план: ${day.totalReps})") }
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val value = repsInputText.toIntOrNull()
                        if (value != null && value > 0) {
                            markWorkoutDone(day, value)
                            repsInputDay = null
                        }
                    }) {
                        Text("Засчитать")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { repsInputDay = null }) { Text("Отмена") }
                }
            )
        }
    }

    // Прошедшие тренировочные дни без отметок — спросить, тренил ли пользователь
    val pendingDays = remember(dataReload) { pendingWorkoutDays() }
    if (pendingDays.isNotEmpty()) {
        PendingWorkoutDialog(
            pendingDays = pendingDays,
            days = days,
            dateForDay = dateForDay,
            onResolve = { dayNumber, trained ->
                onResolveWorkout(dayNumber, trained)
                dataReload++
            }
        )
    }
}

/** Диалог «Тренил?» по неотмеченным прошедшим тренировкам; один день — вопрос, много — список. */
@Composable
private fun PendingWorkoutDialog(
    pendingDays: List<Int>,
    days: List<ProgramDay>,
    dateForDay: (Int) -> java.time.LocalDate,
    onResolve: (Int, Boolean) -> Unit,
) {
    val single = pendingDays.size == 1
    AlertDialog(
        onDismissRequest = { /* закрыть нельзя — нужно ответить */ },
        title = {
            Text(if (single) "Тренил?" else "Тренировал?")
        },
        text = {
            Column(
                modifier = if (single) Modifier else Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (single) {
                    val dayNumber = pendingDays.first()
                    Text(
                        text = "Прошёл день $dayNumber (${dateForDay(dayNumber)}) без отметки. " +
                            "Ты выполнял тренировку?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Если нет — серия дней прервётся…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Эти дни прошли без отметок. Отметь каждый:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    pendingDays.forEach { dayNumber ->
                        val day = days.getOrNull(dayNumber - 1)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dateForDay(dayNumber).toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (day is ProgramDay.Workout) {
                                        "День $dayNumber · ${day.exercise.title}"
                                    } else {
                                        "День $dayNumber"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            TextButton(onClick = { onResolve(dayNumber, true) }) {
                                Text("Тренил")
                            }
                            TextButton(onClick = { onResolve(dayNumber, false) }) {
                                Text("Нет")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (single) {
                TextButton(onClick = { onResolve(pendingDays.first(), true) }) {
                    Text("Тренил")
                }
            }
        },
        dismissButton = {
            if (single) {
                TextButton(onClick = { onResolve(pendingDays.first(), false) }) {
                    Text("Нет")
                }
            }
        }
    )
}

@Composable
private fun LevelBadge(level: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Уровень $level",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

/** Кликабельная иконка текущего режима темы. */
@Composable
private fun ThemeIcon(
    icon: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(text = icon, fontSize = 18.sp)
        }
    }
}

private val CARD_DATE_FORMAT: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
private fun DayCardItem(
    day: ProgramDay,
    isToday: Boolean,
    isDone: Boolean,
    isCentered: Boolean,
    date: java.time.LocalDate,
    actualReps: Map<String, Int>,
    restAcked: Boolean,
    skipped: Boolean = false,
    /** Карточка кликабельна: сегодня — да, прошедшая тренировка — да, будущее и отдых — нет. */
    enabled: Boolean = true,
    titleFor: (String) -> String = { it },
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (isCentered) 1f else 0.82f,
        label = "cardScale"
    )
    // Заблокированные дни (не сегодня) — более прозрачные
    val alpha by animateFloatAsState(
        targetValue = when {
            !isToday -> 0.6f
            isCentered -> 1f
            else -> 0.55f
        },
        label = "cardAlpha"
    )
    // Ряды кружков: много подходов переносятся, карточка становится выше на каждый доп. ряд.
    // Высота — минимум: длинная строка «Выполнено» с несколькими добавками растягивает карточку
    val chipRows = if (day is ProgramDay.Workout) chunkSets(day.sets) else emptyList()
    val cardHeight =
        CardItemHeight + ChipRowHeight * (chipRows.size - 1).coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = cardHeight),
        contentAlignment = Alignment.Center
    ) {
        Card(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .scale(scale)
                .alpha(alpha),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (day is ProgramDay.Rest) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ),
            elevation = CardDefaults.cardElevation(
                defaultElevation = if (isCentered) 6.dp else 0.dp
            ),
            border = if (isToday) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
            } else {
                null
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Дата дня
                    Text(
                        text = date.format(CARD_DATE_FORMAT),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    when (day) {
                        is ProgramDay.Workout ->
                            WorkoutCardContent(
                                day, isDone, actualReps, skipped, titleFor, chipRows
                            )
                        is ProgramDay.Rest -> RestCardContent(day, restAcked)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutCardContent(
    day: ProgramDay.Workout,
    isDone: Boolean,
    actualReps: Map<String, Int>,
    skipped: Boolean = false,
    titleFor: (String) -> String = { it },
    chipRows: List<List<Int>> = listOf(day.sets),
) {
    // Плановое упражнение отдельно от добавок: суммировать их в одно число некорректно —
    // «30 отжиманий + 10 подтягиваний» это не «40 повторов», а две разные вещи
    val plannedActual = actualReps[day.exercise.key] ?: 0
    val extras = actualReps.filter { it.key != day.exercise.key && it.value > 0 }
    val hasExtraWorkout = extras.isNotEmpty() || plannedActual > day.totalReps

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "День ${day.dayNumber}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = day.exercise.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${day.sets.size} ${pluralSets(day.sets.size)} · ${day.totalReps} ${pluralReps(day.totalReps)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Факт с перечислением добавок: плановое упражнение и каждое дополнительное — отдельно
        if (hasExtraWorkout) {
            val parts = buildList {
                if (plannedActual > 0) add("$plannedActual ${pluralReps(plannedActual)}")
                extras.forEach { (key, reps) -> add("${titleFor(key)} $reps") }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Выполнено: " + parts.joinToString(" + "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        }

        // День отмечен пропущенным: крестик вместо «выполнено»
        if (skipped) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "✗ Пропущено",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(if (hasExtraWorkout || skipped) 12.dp else 18.dp))
        // Кружки — только план дня: добавки показаны строкой «Выполнено:», здесь их нет.
        // Больше CHIPS_PER_ROW подходов — перенос на несколько поровну заполненных рядов
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            chipRows.forEach { rowSets ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rowSets.forEach { reps ->
                        SetChip(reps = reps, done = isDone)
                    }
                }
            }
        }
    }
}

@Composable
private fun RestCardContent(day: ProgramDay.Rest, acked: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "День ${day.dayNumber}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = if (acked) "✅" else "😴", fontSize = 32.sp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Отдых",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (acked) "День засчитан" else "Мышцы восстанавливаются",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SetChip(reps: Int, done: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(40.dp),
        shape = CircleShape,
        color = if (done) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = reps.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (done) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                }
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    ExampleTheme {
        HomeScreen(
            level = 5,
            days = listOf(
                ProgramDay.Workout(5, ExerciseDef("push_ups", "Отжимания"), listOf(7, 8, 6, 6, 5)),
                ProgramDay.Workout(6, ExerciseDef("pull_ups", "Подтягивания"), listOf(3, 3, 2, 2)),
                ProgramDay.Rest(7),
                ProgramDay.Workout(8, ExerciseDef("push_ups", "Отжимания"), listOf(8, 8, 7, 7, 6)),
                ProgramDay.Workout(9, ExerciseDef("pull_ups", "Подтягивания"), listOf(4, 3, 3, 2)),
            ),
            todayPosition = 2,
            selectedPosition = 2,
            onSelectDay = {},
            onStart = {},
            onRestedDay = {},
            onAdhocWorkout = {},
            onOpenProfile = {}
        )
    }
}

internal fun pluralSets(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> "подходов"
        mod10 == 1 -> "подход"
        mod10 in 2..4 -> "подхода"
        else -> "подходов"
    }
}