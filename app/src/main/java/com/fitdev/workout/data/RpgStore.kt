package com.fitdev.workout.data

import android.content.Context

/**
 * RPG-прогресс: сила, уровень и счётчик дополнительных тренировок.
 * Сила и уровень считаются из данных репозитория (максимумы, упражнения,
 * записи дней), переданных лямбдами; счётчик доп. тренировок владеет стором.
 */
internal class RpgStore(
    context: Context,
    private val maxFor: (String) -> Int,
    private val exercises: () -> List<ExerciseDef>,
    private val hasLoggedReps: (Int) -> Boolean,
    private val yearLength: Int,
) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Число выполненных тренировок: дни, в которых записано хотя бы одно повторение. */
    val workoutsCount: Int
        get() = (1..yearLength).count { day -> hasLoggedReps(day) }

    /**
     * Сила персонажа: сумма максимумов по всем упражнениям текущей программы
     * плюс число выполненных тренировок (по +1 за каждую).
     * Уровень не зависит от конкретного упражнения — пресс и бег равноправны с отжиманиями.
     */
    val power: Int get() = exercises().sumOf { maxFor(it.key) } + workoutsCount

    /**
     * Сколько силы нужно для уровня [level]. Линейная кривая: каждый уровень стоит
     * [LEVEL_POWER_STEP] силы, прогресс ровный и предсказуемый.
     */
    fun powerRequired(level: Int): Int = LEVEL_POWER_STEP * (level - 1)

    /** RPG-уровень: наибольший уровень, порог силы которого достигнут. */
    fun level(): Int {
        // Сила вынесена из условия цикла: геттер пересчитывает её по всем дням
        // года, а в теле цикла меняется только lvl — результат тот же за один проход
        val p = power
        var lvl = 1
        while (p >= powerRequired(lvl + 1)) {
            lvl++
        }
        return lvl
    }

    /** Число завершённых дополнительных (вне программы) тренировок — для достижений. */
    val adhocWorkoutsCount: Int
        get() = prefs.getInt(KEY_ADHOC_WORKOUTS, 0)

    /** Засчитать одну завершённую дополнительную тренировку. */
    fun registerAdhocWorkout() {
        prefs.edit().putInt(KEY_ADHOC_WORKOUTS, adhocWorkoutsCount + 1).apply()
    }

    /** Удалить счётчик доп. тренировок общим редактором (resetAllProgress, без editor.apply()). */
    fun clearAdhoc(editor: android.content.SharedPreferences.Editor) {
        editor.remove(KEY_ADHOC_WORKOUTS)
    }

    private companion object {
        const val KEY_ADHOC_WORKOUTS = "adhoc_workouts_count"

        /** Шаг силы между уровнями: требования 5, 10, 15, 20, ... */
        const val LEVEL_POWER_STEP = 5
    }
}