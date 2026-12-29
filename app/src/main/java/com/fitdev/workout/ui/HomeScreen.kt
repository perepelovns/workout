package com.fitdev.workout.ui

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.ExerciseDef
import com.fitdev.workout.data.ProgramDay
import com.fitdev.workout.ui.theme.ExampleTheme
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
                    // key по номеру дня: 365 элементов не должны терять identity при скролле;
                    // contentType различает карточки тренировки и отдыха — при скролле
                    // переиспользуются слоты одного визуального типа
                    items(
                        count = days.size,
                        key = { days[it].dayNumber },
                        contentType = { index ->
                            if (days[index] is ProgramDay.Workout) "workout" else "rest"
                        }
                    ) { index ->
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
        RestDayChoiceDialog(
            onRested = {
                showRestDialog = false
                onRestedDay()
            },
            onAdhocWorkout = {
                showRestDialog = false
                onAdhocWorkout()
            },
            onDismiss = { showRestDialog = false }
        )
    }

    // Выбор действия для сегодняшнего тренировочного дня: Старт / Выполнил / Пропустить
    actionDay?.let { dayNumber ->
        val day = days.getOrNull(dayNumber - 1)
        if (day is ProgramDay.Workout) {
            DayActionDialog(
                day = day,
                onStart = {
                    actionDay = null
                    onStart()
                },
                onDone = {
                    actionDay = null
                    doneDay = dayNumber
                },
                onSkip = {
                    actionDay = null
                    markDaySkipped(dayNumber)
                },
                onDismiss = { actionDay = null }
            )
        }
    }

    // «Выполнил»: спросить, сколько повторений получилось — план карточки или своё число
    doneDay?.let { dayNumber ->
        val day = days.getOrNull(dayNumber - 1)
        if (day is ProgramDay.Workout) {
            WorkoutDoneConfirmDialog(
                day = day,
                onAsPlanned = {
                    markWorkoutDone(day, day.totalReps)
                    doneDay = null
                },
                onCustom = {
                    doneDay = null
                    repsInputDay = dayNumber
                },
                onDismiss = { doneDay = null }
            )
        }
    }

    // Ввод своего числа повторений: предзаполнен планом карточки
    repsInputDay?.let { dayNumber ->
        val day = days.getOrNull(dayNumber - 1)
        if (day is ProgramDay.Workout) {
            RepsInputDialog(
                plannedReps = day.totalReps,
                onConfirm = { value ->
                    markWorkoutDone(day, value)
                    repsInputDay = null
                },
                onDismiss = { repsInputDay = null }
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