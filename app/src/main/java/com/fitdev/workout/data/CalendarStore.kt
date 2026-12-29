package com.fitdev.workout.data

import android.content.Context

/**
 * Календарь и серия: текущий день программы, якорная дата, стрик, засчитанные
 * дни отдыха, пропуски тренировок и неотвеченные дни «Тренил?».
 * Продвижение по календарю и пересчёт серии считает [computeCalendarSync] и
 * [computeStreak]; колода программы (dayFor, repsForDay) передаётся репозиторием.
 */
internal class CalendarStore(
    context: Context,
    private val dayFor: (Int) -> ProgramDay,
    private val repsForDay: (Int) -> Map<String, Int>,
) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Сколько дней пользователь тренируется (стрик). */
    var streakDays: Int
        get() = prefs.getInt(TrackerKeys.KEY_STREAK_DAYS, 0)
        set(value) = prefs.edit().putInt(TrackerKeys.KEY_STREAK_DAYS, value).apply()

    /** Номер текущего дня программы (1-based). */
    var currentDayNumber: Int
        get() = prefs.getInt(TrackerKeys.KEY_CURRENT_DAY, 1)
        set(value) = prefs.edit().putInt(TrackerKeys.KEY_CURRENT_DAY, value).apply()

    /** Эпохальный день календаря устройства, на который активен текущий день программы. */
    var anchorEpochDay: Long
        get() = prefs.getLong(TrackerKeys.KEY_ANCHOR_EPOCH_DAY, java.time.LocalDate.now().toEpochDay())
        set(value) = prefs.edit().putLong(TrackerKeys.KEY_ANCHOR_EPOCH_DAY, value).apply()

    /**
     * Продвижение программы строго по календарю: один день программы на один
     * календарный день. Прошедший день отдыха засчитывается автоматически —
     * пользователь мог ничего не нажимать. Прошедший тренировочный день без
     * отметок не сбрасывает серию молча, а попадает в вопрос «Тренил?»
     * (см. pendingWorkoutDays / resolvePendingWorkout).
     */
    fun syncWithCalendar() {
        val today = java.time.LocalDate.now().toEpochDay()
        val result = computeCalendarSync(
            currentDay = currentDayNumber,
            anchorEpochDay = anchorEpochDay,
            todayEpochDay = today,
            dayFor = { day -> dayFor(day) },
            repsForDay = { day -> repsForDay(day) },
            skipped = skippedDaysSet(),
        )
        if (result.newCurrentDay != currentDayNumber) {
            currentDayNumber = result.newCurrentDay
            anchorEpochDay = result.newAnchorEpochDay
            if (result.autoAckedRests.isNotEmpty()) saveRestAcked(result.autoAckedRests)
            if (result.missedWorkouts.isNotEmpty()) savePendingWorkouts(result.missedWorkouts)
        }
    }

    /**
     * Отметить тренировку выполненной. День программы не сдвигается: сегодняшний
     * день остаётся сегодняшним, повторения суммируются с основными (см. logWorkout),
     * а серия растёт один раз за календарный день.
     */
    fun completeWorkout() {
        val today = java.time.LocalDate.now().toEpochDay()
        val lastWorkout = prefs.getLong(TrackerKeys.KEY_LAST_WORKOUT_DAY, -1)
        if (lastWorkout != today) {
            streakDays += 1
            prefs.edit().putLong(TrackerKeys.KEY_LAST_WORKOUT_DAY, today).apply()
        }
    }

    /**
     * День отдыха завершён: помечаем его засчитанным. Программа не сдвигается —
     * завтрашний день станет сегодняшним автоматически при следующем syncWithCalendar.
     */
    fun skipDay() {
        ackRestDay(currentDayNumber)
    }

    /** Дни отдыха, отмеченные как засчитанные (вручную или автоматически по календарю). */
    private fun restAckedSet(): MutableSet<Int> = try {
        val arr = org.json.JSONArray(prefs.getString(TrackerKeys.KEY_REST_ACKED, "[]") ?: "[]")
        (0 until arr.length()).mapTo(mutableSetOf()) { arr.getInt(it) }
    } catch (e: Exception) {
        mutableSetOf()
    }

    /** Добавить дни в засчитанные и сохранить одной записью. */
    fun saveRestAcked(days: Collection<Int>) {
        val set = restAckedSet()
        if (set.addAll(days)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(TrackerKeys.KEY_REST_ACKED, arr.toString()).apply()
        }
    }

    /** Отметить день отдыха [dayNumber] засчитанным. */
    fun ackRestDay(dayNumber: Int) = saveRestAcked(listOf(dayNumber))

    /** День отдыха [dayNumber] уже засчитан? */
    fun isRestDayAcked(dayNumber: Int): Boolean = dayNumber in restAckedSet()

    // --- Пропуски тренировочных дней ---

    /** Тренировочные дни, отмеченные пользователем как пропущенные. */
    fun skippedDaysSet(): MutableSet<Int> = try {
        val arr = org.json.JSONArray(prefs.getString(TrackerKeys.KEY_SKIPPED_DAYS, "[]") ?: "[]")
        (0 until arr.length()).mapTo(mutableSetOf()) { arr.getInt(it) }
    } catch (e: Exception) {
        mutableSetOf()
    }

    fun saveSkippedDays(days: Collection<Int>) {
        val set = skippedDaysSet()
        if (set.addAll(days)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(TrackerKeys.KEY_SKIPPED_DAYS, arr.toString()).apply()
        }
    }

    /** День [dayNumber] отмечен как пропущенный? */
    fun isDaySkipped(dayNumber: Int): Boolean = dayNumber in skippedDaysSet()

    /**
     * Отметить тренировочный день пропущенным: повторения не записываются,
     * день больше не спрашивается в «Тренил?», серия пересчитывается от истории —
     * пропущенная тренировка её обрывает.
     */
    fun skipWorkoutDay(dayNumber: Int) {
        saveSkippedDays(listOf(dayNumber))
        recalcStreak()
    }

    /** Убрать день из пропусков — тренировка фактически сделана. */
    fun removeSkippedDay(dayNumber: Int) {
        val set = skippedDaysSet()
        if (set.remove(dayNumber)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(TrackerKeys.KEY_SKIPPED_DAYS, arr.toString()).apply()
        }
    }

    // --- Неотвеченные тренировочные дни («Тренил?» при открытии) ---

    private fun pendingWorkoutsSet(): MutableSet<Int> = try {
        val arr = org.json.JSONArray(prefs.getString(TrackerKeys.KEY_PENDING_WORKOUTS, "[]") ?: "[]")
        (0 until arr.length()).mapTo(mutableSetOf()) { arr.getInt(it) }
    } catch (e: Exception) {
        mutableSetOf()
    }

    /** Тренировочные дни, прошедшие без отметок: спрашиваем пользователя. */
    fun pendingWorkoutDays(): List<Int> = pendingWorkoutsSet().sorted()

    private fun savePendingWorkouts(days: Collection<Int>) {
        val set = pendingWorkoutsSet()
        if (set.addAll(days)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(TrackerKeys.KEY_PENDING_WORKOUTS, arr.toString()).apply()
        }
    }

    /** Ответ пользователя закрыт — убрать день из неотвеченных. */
    fun removePendingWorkout(dayNumber: Int) {
        val set = pendingWorkoutsSet()
        if (set.remove(dayNumber)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(TrackerKeys.KEY_PENDING_WORKOUTS, arr.toString()).apply()
        }
    }

    /** Закрыть все неотвеченные вопросы «Тренил?» без ответа (промотка дня вперёд). */
    fun closePendingWorkouts() {
        if (pendingWorkoutsSet().isNotEmpty()) {
            prefs.edit().remove(TrackerKeys.KEY_PENDING_WORKOUTS).apply()
        }
    }

    /**
     * Серия от истории: идём от вчерашнего дня назад, отдых и выполненные
     * тренировки продолжают цепочку, первая же пропущенная тренировка её обрывает.
     * Сегодняшний засчитан, если тренировка уже сделана.
     */
    fun recalcStreak() {
        val today = java.time.LocalDate.now().toEpochDay()
        val streak = computeStreak(
            currentDay = currentDayNumber,
            lastWorkoutEpochDay = prefs.getLong(TrackerKeys.KEY_LAST_WORKOUT_DAY, -1),
            todayEpochDay = today,
            dayFor = { day -> dayFor(day) },
            repsForDay = { day -> repsForDay(day) },
        )
        streakDays = streak
    }

    /** Эпохальный день календаря для дня программы [dayNumber] (1-based). */
    private fun epochDayFor(dayNumber: Int): Long {
        val offset = dayNumber - currentDayNumber
        return anchorEpochDay + offset
    }

    /** День программы [dayNumber] (1-based) — сегодняшний? */
    fun isDayToday(dayNumber: Int): Boolean {
        return epochDayFor(dayNumber) == java.time.LocalDate.now().toEpochDay()
    }

    /** Дата календаря устройства для дня программы [dayNumber] (1-based). */
    fun dateFor(dayNumber: Int): java.time.LocalDate {
        return java.time.LocalDate.ofEpochDay(epochDayFor(dayNumber))
    }

    /**
     * Удаляет все ключи календаря и серии общим редактором сброса прогресса
     * или смены программы. editor.apply() не вызывается — делает вызывающий.
     */
    fun clear(editor: android.content.SharedPreferences.Editor) {
        editor.remove(TrackerKeys.KEY_STREAK_DAYS)
        editor.remove(TrackerKeys.KEY_CURRENT_DAY)
        editor.remove(TrackerKeys.KEY_ANCHOR_EPOCH_DAY)
        editor.remove(TrackerKeys.KEY_LAST_WORKOUT_DAY)
        editor.remove(TrackerKeys.KEY_REST_ACKED)
        editor.remove(TrackerKeys.KEY_PENDING_WORKOUTS)
        editor.remove(TrackerKeys.KEY_SKIPPED_DAYS)
    }
}