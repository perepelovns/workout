package com.fitdev.workout

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.fitdev.workout.data.ProgramDay
import com.fitdev.workout.data.ThemeMode
import com.fitdev.workout.data.TrackerRepository
import com.fitdev.workout.ui.AdhocWorkoutScreen
import com.fitdev.workout.ui.FullStatsScreen
import com.fitdev.workout.ui.HomeScreen
import com.fitdev.workout.ui.OnboardingDialog
import com.fitdev.workout.ui.ProgramEditorScreen
import com.fitdev.workout.ui.ProfileScreen
import com.fitdev.workout.ui.ThemeEditorScreen
import com.fitdev.workout.ui.WorkoutScreen
import com.fitdev.workout.ui.theme.ExampleTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        removeSplashBackgroundAfterFirstFrame()
        val repository = TrackerRepository(applicationContext)
        setContent {
            TrackerApp(repository)
        }
    }

    /**
     * Стартовый экран (windowBackground) снимается на первом кадре: иначе он просвечивал бы
     * сквозь UI при пользовательской прозрачности темы ниже 100%. Восстанавливается цвет
     * дефолтного светлого фона фреймворк-темы — как было до появления стартового экрана.
     */
    private fun removeSplashBackgroundAfterFirstFrame() {
        window.decorView.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                window.setBackgroundDrawable(ColorDrawable(Color.rgb(0xFA, 0xFA, 0xFA)))
                // Обсервер берём заново: setContent добавляет ComposeView, и старый observer
                // мог быть слит ViewRootImpl-ом в новый — удаление из мёртвого бросит исключение
                window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }
}

private enum class Screen { HOME, WORKOUT, ADHOC_WORKOUT, PROFILE, FULL_STATS, PROGRAM_EDIT, THEME_EDIT }

@Composable
fun TrackerApp(repository: TrackerRepository) {
    var themeMode by rememberSaveable { mutableStateOf(repository.themeMode) }
    // Режим «системная» следует за темой устройства: смена в настройках пересоздаёт activity
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        else -> isSystemInDarkTheme()
    }
    // Пользовательское оформление темы: состояние, чтобы правки в редакторе перерисовывали всё приложение
    var customization by remember { mutableStateOf(repository.themeCustomization()) }

    ExampleTheme(darkTheme = darkTheme, customization = customization) {
        var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
        var selectedPosition by rememberSaveable { mutableIntStateOf(repository.currentPosition) }
        var lvlupMark by rememberSaveable { mutableIntStateOf(repository.lvlupMark) }
        // Правка прошедшего дня («Изменить» на карточке): null — обычная доп. тренировка сегодняшнего дня
        var adhocEditDay by rememberSaveable { mutableStateOf<Int?>(null) }
        // Счётчик смен программы: инвалидирует предвычисленную карту названий упражнений
        var programStamp by rememberSaveable { mutableIntStateOf(0) }
        // Первый запуск: спросить рост/вес/пол, пока профиль не заполнен
        var showOnboarding by remember { mutableStateOf(!repository.profileDone) }

        // Названия упражнений одним снимком: программа приоритетнее сохранённых подписей
        val exerciseTitleMap = remember(repository, programStamp) { repository.exerciseTitleMap() }

        if (showOnboarding) {
            OnboardingDialog(
                repository = repository,
                onDone = {
                    repository.profileDone = true
                    showOnboarding = false
                }
            )
        }

        when (screen) {
            Screen.HOME -> Scaffold { innerPadding ->
                HomeScreen(
                    level = repository.level(),
                    days = repository.days,
                    todayPosition = repository.currentPosition,
                    selectedPosition = selectedPosition,
                    onSelectDay = { selectedPosition = it },
                    onStart = { screen = Screen.WORKOUT },
                    onRestedDay = {
                        repository.skipDay()
                        selectedPosition = repository.currentPosition
                    },
                    onAdhocWorkout = {
                        adhocEditDay = null
                        screen = Screen.ADHOC_WORKOUT
                    },
                    // «Изменить» на прошедшем дне: доп. тренировка с записью в этот день
                    onEditDay = { day ->
                        adhocEditDay = day
                        screen = Screen.ADHOC_WORKOUT
                    },
                    // Название для добавки на карточке: программа → записи → ключ
                    titleFor = { key -> exerciseTitleMap[key] ?: key },
                    onOpenProfile = { screen = Screen.PROFILE },
                    lvlupLevel = lvlupMark,
                    onDismissLvlup = {
                        repository.lvlupMark = 0
                        lvlupMark = 0
                    },
                    isDayToday = { dayNumber -> repository.isDayToday(dayNumber) },
                    dateForDay = { dayNumber -> repository.dateFor(dayNumber) },
                    repsForDay = { dayNumber -> repository.repsForDay(dayNumber) },
                    isRestAcked = { dayNumber -> repository.isRestDayAcked(dayNumber) },
                    pendingWorkoutDays = { repository.pendingWorkoutDays() },
                    onResolveWorkout = { dayNumber, trained ->
                        repository.resolvePendingWorkout(dayNumber, trained)
                        lvlupMark = repository.lvlupMark
                    },
                    isDaySkipped = { dayNumber -> repository.isDaySkipped(dayNumber) },
                    // «Выполнил» прямо с главной: записать повторения и засчитать день
                    onWorkoutDone = { dayNumber, reps ->
                        val day = repository.dayAt(dayNumber - 1)
                        if (day is ProgramDay.Workout) {
                            repository.logWorkout(dayNumber, day.exercise, reps)
                            repository.completeWorkout()
                            selectedPosition = repository.currentPosition
                            lvlupMark = repository.lvlupMark
                        }
                    },
                    onWorkoutSkipped = { dayNumber ->
                        repository.skipWorkoutDay(dayNumber)
                        selectedPosition = repository.currentPosition
                    },
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        repository.themeMode = mode
                        themeMode = mode
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }

            Screen.WORKOUT -> {
                val selectedDay = repository.dayAt(selectedPosition)
                Scaffold { innerPadding ->
                    if (selectedDay is ProgramDay.Workout) {
                        WorkoutScreen(
                            day = selectedDay,
                            restTimerEnabled = repository.restTimerEnabled,
                            restTimerSeconds = repository.restTimerSeconds,
                            restTimerEndSignal = repository.restTimerEndSignal,
                            onBack = { screen = Screen.HOME },
                            onComplete = { completedReps ->
                                repository.logWorkout(
                                    dayNumber = selectedDay.dayNumber,
                                    exercise = selectedDay.exercise,
                                    reps = completedReps
                                )
                                repository.completeWorkout()
                                // Тренировка могла поднять уровень — обновить метку поздравления
                                lvlupMark = repository.lvlupMark
                                screen = Screen.HOME
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }

            Screen.ADHOC_WORKOUT -> Scaffold { innerPadding ->
                AdhocWorkoutScreen(
                    dayNumber = adhocEditDay ?: repository.currentDayNumber,
                    exercises = repository.exercises(),
                    header = if (adhocEditDay != null) "Изменить запись" else "Дополнительная тренировка",
                    onBack = {
                        adhocEditDay = null
                        screen = Screen.HOME
                    },
                    onComplete = { entries ->
                        val editDay = adhocEditDay
                        if (editDay != null) {
                            // Правка прошедшего дня: записываем в него, серия пересчитается
                            entries.forEach { (exercise, reps) ->
                                repository.logWorkoutToDay(editDay, exercise, reps)
                            }
                        } else {
                            entries.forEach { (exercise, reps) ->
                                repository.logWorkout(
                                    dayNumber = repository.currentDayNumber,
                                    exercise = exercise,
                                    reps = reps
                                )
                            }
                            repository.registerAdhocWorkout()
                            repository.completeWorkout()
                            selectedPosition = repository.currentPosition
                        }
                        adhocEditDay = null
                        // Доп. тренировка/правка могла поднять уровень — обновить метку
                        lvlupMark = repository.lvlupMark
                        screen = Screen.HOME
                    },
                    modifier = Modifier,
                    innerPadding = innerPadding
                )
            }

            Screen.PROFILE -> Scaffold { innerPadding ->
                ProfileScreen(
                    repository = repository,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        repository.themeMode = mode
                        themeMode = mode
                    },
                    onOpenFullStats = { screen = Screen.FULL_STATS },
                    onOpenProgramEdit = { screen = Screen.PROGRAM_EDIT },
                    onOpenThemeEditor = { screen = Screen.THEME_EDIT },
                    // Уровень мог вырасти в профиле — обновить метку поздравления
                    onBack = {
                        lvlupMark = repository.lvlupMark
                        screen = Screen.HOME
                    },
                    modifier = Modifier,
                    innerPadding = innerPadding
                )
            }

            Screen.FULL_STATS -> Scaffold { innerPadding ->
                FullStatsScreen(
                    repository = repository,
                    onBack = { screen = Screen.PROFILE },
                    modifier = Modifier,
                    innerPadding = innerPadding
                )
            }

            Screen.PROGRAM_EDIT -> Scaffold { innerPadding ->
                ProgramEditorScreen(
                    repository = repository,
                    onBack = {
                        // Программа могла смениться — сбросить выбранный день и обновить названия
                        selectedPosition = repository.currentPosition
                        programStamp++
                        screen = Screen.PROFILE
                    },
                    modifier = Modifier,
                    innerPadding = innerPadding
                )
            }

            Screen.THEME_EDIT -> Scaffold { innerPadding ->
                ThemeEditorScreen(
                    repository = repository,
                    initialDark = darkTheme,
                    onBack = { screen = Screen.PROFILE },
                    onChanged = { customization = repository.themeCustomization() },
                    modifier = Modifier,
                    innerPadding = innerPadding
                )
            }
        }
    }
}