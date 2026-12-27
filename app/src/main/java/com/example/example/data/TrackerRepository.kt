package com.example.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.example.notify.LevelUpNotifier
import com.example.example.notify.RestTimerSignal
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.pow

/** Режимы темы: SYSTEM следует за устройством, LIGHT/DARK задают палитру явно. */
object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
}

class TrackerRepository(context: Context) {

    private val appContext = context
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Кэш разобранных записей по дням; инвалидируется единственной точкой записи логов. */
    private val repsCache = HashMap<Int, Map<String, Int>>()

    /** Активная программа: недельный шаблон с коэффициентом или готовый список дней. */
    var program: TrainingProgram = loadProgram()
        private set

    /** Недельный цикл для списка упражнений и редактора: шаблон или первые 7 дней импорта. */
    val cycle: List<ProgramDay>
        get() = when (program.mode) {
            TrainingProgram.Mode.TEMPLATE -> program.week
            TrainingProgram.Mode.DAYS -> program.days.take(7)
        }

    /** Колода на горизонт программы (3 года): дни 1..YEAR_LENGTH с недельным усложнением. */
    var days: List<ProgramDay> = List(YEAR_LENGTH) { dayFor(it + 1) }
        private set

    /** Индекс сегодняшнего дня в колоде, 0-based. */
    val currentPosition: Int get() = (currentDayNumber - 1).coerceIn(0, days.lastIndex)

    /** Сколько дней программы осталось впереди — горизонт пунктирного прогноза. */
    val remainingProgramDays: Int get() = (days.size - currentDayNumber).coerceAtLeast(0)

    fun dayAt(position: Int): ProgramDay = days[position]

    fun dayFor(dayNumber: Int): ProgramDay = when (program.mode) {
        TrainingProgram.Mode.TEMPLATE -> {
            val week = program.week
            val weekIndex = (dayNumber - 1) / week.size
            val scale = program.progression.pow(weekIndex.toDouble())
            // Аддитивное усложнение накапливается со второй недели: неделя 1 — базовая
            val extra = program.weeklyAdd * weekIndex
            scaleDay(week[(dayNumber - 1) % week.size], dayNumber, scale, extra)
        }
        TrainingProgram.Mode.DAYS ->
            scaleDay(program.days[(dayNumber - 1) % program.days.size], dayNumber, 1.0, 0)
    }

    /** Копия дня с абсолютным номером; подходы масштабируются (минимум 1), затем к сумме прибавляется extra. */
    private fun scaleDay(
        day: ProgramDay,
        dayNumber: Int,
        scale: Double,
        extra: Int,
    ): ProgramDay = when (day) {
        is ProgramDay.Rest -> ProgramDay.Rest(dayNumber)
        is ProgramDay.Workout -> {
            val scaled = if (scale == 1.0) day.sets
            else day.sets.map { max(1, kotlin.math.round(it * scale).toInt()) }
            day.copy(dayNumber = dayNumber, sets = spreadReps(scaled, extra))
        }
    }

    /**
     * Прибавка к сумме дня раскладывается по подходам по одному по кругу, начиная
     * с первого: пирамида постепенно выравнивается, подходы сходятся друг к другу.
     */
    private fun spreadReps(sets: List<Int>, extra: Int): List<Int> {
        if (extra <= 0 || sets.isEmpty()) return sets
        val base = extra / sets.size
        val remainder = extra % sets.size
        return sets.mapIndexed { i, reps -> reps + base + if (i < remainder) 1 else 0 }
    }

    /** Сколько дней пользователь тренируется (стрик). */
    var streakDays: Int
        get() = prefs.getInt(KEY_STREAK_DAYS, 0)
        set(value) = prefs.edit().putInt(KEY_STREAK_DAYS, value).apply()

    /** Номер текущего дня программы (1-based). */
    var currentDayNumber: Int
        get() = prefs.getInt(KEY_CURRENT_DAY, 1)
        set(value) = prefs.edit().putInt(KEY_CURRENT_DAY, value).apply()

    /** Эпохальный день календаря устройства, на который активен текущий день программы. */
    private var anchorEpochDay: Long
        get() = prefs.getLong(KEY_ANCHOR_EPOCH_DAY, java.time.LocalDate.now().toEpochDay())
        set(value) = prefs.edit().putLong(KEY_ANCHOR_EPOCH_DAY, value).apply()

    init {
        // Миграция целого веса прошлых версий в дробный ключ
        prefs.getInt(KEY_WEIGHT, -1).takeIf { it in 1..999 }?.let { legacy ->
            prefs.edit().putFloat(KEY_WEIGHT_F, legacy.toFloat()).remove(KEY_WEIGHT).apply()
        }
        syncWithCalendar()
    }

    /**
     * Продвижение программы строго по календарю: один день программы на один
     * календарный день. Прошедший день отдыха засчитывается автоматически —
     * пользователь мог ничего не нажимать. Прошедший тренировочный день без
     * отметок не сбрасывает серию молча, а попадает в вопрос «Тренил?»
     * (см. pendingWorkoutDays / resolvePendingWorkout).
     */
    fun syncWithCalendar() {
        val today = java.time.LocalDate.now().toEpochDay()
        var day = currentDayNumber
        var anchor = anchorEpochDay
        val autoAckedRests = mutableListOf<Int>()
        val missedWorkouts = mutableListOf<Int>()
        val skipped = skippedDaysSet()
        while (anchor < today) {
            val programDay = dayFor(day)
            when {
                programDay is ProgramDay.Rest -> autoAckedRests += day
                // Пропущенный вручную день повторно не спрашиваем
                programDay is ProgramDay.Workout && day !in skipped && repsForDay(day).isEmpty() ->
                    missedWorkouts += day
            }
            day++
            anchor++
        }
        if (day != currentDayNumber) {
            currentDayNumber = day
            anchorEpochDay = anchor
            if (autoAckedRests.isNotEmpty()) saveRestAcked(autoAckedRests)
            if (missedWorkouts.isNotEmpty()) savePendingWorkouts(missedWorkouts)
        }
    }

    /**
     * Отметить тренировку выполненной. День программы не сдвигается: сегодняшний
     * день остаётся сегодняшним, повторения суммируются с основными (см. logWorkout),
     * а серия растёт один раз за календарный день.
     */
    fun completeWorkout() {
        val today = java.time.LocalDate.now().toEpochDay()
        val lastWorkout = prefs.getLong(KEY_LAST_WORKOUT_DAY, -1)
        if (lastWorkout != today) {
            streakDays += 1
            prefs.edit().putLong(KEY_LAST_WORKOUT_DAY, today).apply()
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
        val arr = org.json.JSONArray(prefs.getString(KEY_REST_ACKED, "[]") ?: "[]")
        (0 until arr.length()).mapTo(mutableSetOf()) { arr.getInt(it) }
    } catch (e: Exception) {
        mutableSetOf()
    }

    /** Добавить дни в засчитанные и сохранить одной записью. */
    private fun saveRestAcked(days: Collection<Int>) {
        val set = restAckedSet()
        if (set.addAll(days)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(KEY_REST_ACKED, arr.toString()).apply()
        }
    }

    /** Отметить день отдыха [dayNumber] засчитанным. */
    fun ackRestDay(dayNumber: Int) = saveRestAcked(listOf(dayNumber))

    /** День отдыха [dayNumber] уже засчитан? */
    fun isRestDayAcked(dayNumber: Int): Boolean = dayNumber in restAckedSet()

    // --- Ручной перенос дня программы ---

    /**
     * Перенести текущий день программы на [targetDay] — например, после переустановки
     * или импорта программы посреди процесса. Указанный день становится сегодняшним:
     * при промотке вперёд все дни от текущего до нового считаются пройденными —
     * тренировки заполняются планом, дни отдыха засчитываются, неотвеченные вопросы
     * «Тренил?» закрываются. Дни с реальными записями и явные пропуски не трогаются.
     * Серия и уровень пересчитываются один раз по итогу.
     */
    fun setProgramDay(targetDay: Int) {
        require(targetDay in 1..MAX_PROGRAM_DAYS) {
            "Номер дня — целое число от 1 до $MAX_PROGRAM_DAYS"
        }
        if (targetDay == currentDayNumber) return
        val before = level()
        if (targetDay > currentDayNumber) {
            val skipped = skippedDaysSet()
            val rests = mutableListOf<Int>()
            for (day in currentDayNumber until targetDay) {
                when (val programDay = dayFor(day)) {
                    is ProgramDay.Rest -> rests += day
                    // Явно пропущенные и уже записанные дни остаются как есть
                    is ProgramDay.Workout ->
                        if (day !in skipped && repsForDay(day).isEmpty()) {
                            writeWorkoutLog(day, programDay.exercise, programDay.totalReps)
                        }
                }
            }
            if (rests.isNotEmpty()) saveRestAcked(rests)
            // Все прошедшие дни закрыты промоткой — вопросы «Тренил?» больше не актуальны
            if (pendingWorkoutsSet().isNotEmpty()) {
                prefs.edit().remove(KEY_PENDING_WORKOUTS).apply()
            }
        }
        currentDayNumber = targetDay
        // Инвариант: сегодняшний день программы — сегодняшняя дата календаря
        anchorEpochDay = java.time.LocalDate.now().toEpochDay()
        recalcStreak()
        celebrateLevelUp(before)
    }

    // --- Пропуски тренировочных дней ---

    /** Тренировочные дни, отмеченные пользователем как пропущенные. */
    private fun skippedDaysSet(): MutableSet<Int> = try {
        val arr = org.json.JSONArray(prefs.getString(KEY_SKIPPED_DAYS, "[]") ?: "[]")
        (0 until arr.length()).mapTo(mutableSetOf()) { arr.getInt(it) }
    } catch (e: Exception) {
        mutableSetOf()
    }

    private fun saveSkippedDays(days: Collection<Int>) {
        val set = skippedDaysSet()
        if (set.addAll(days)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(KEY_SKIPPED_DAYS, arr.toString()).apply()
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
    private fun removeSkippedDay(dayNumber: Int) {
        val set = skippedDaysSet()
        if (set.remove(dayNumber)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(KEY_SKIPPED_DAYS, arr.toString()).apply()
        }
    }

    // --- Неотвеченные тренировочные дни («Тренил?» при открытии) ---

    private fun pendingWorkoutsSet(): MutableSet<Int> = try {
        val arr = org.json.JSONArray(prefs.getString(KEY_PENDING_WORKOUTS, "[]") ?: "[]")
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
            prefs.edit().putString(KEY_PENDING_WORKOUTS, arr.toString()).apply()
        }
    }

    /**
     * Ответ пользователя о прошедшем тренировочном дне: «Тренил» — записываем
     * повторения по плану и засчитываем день, «Не тренил» — день пропущен.
     * После ответа серия пересчитывается от истории.
     */
    fun resolvePendingWorkout(dayNumber: Int, trained: Boolean) {
        if (trained) {
            val day = dayFor(dayNumber)
            if (day is ProgramDay.Workout) {
                logWorkout(dayNumber, day.exercise, day.totalReps)
            }
        } else {
            // «Не тренил» — день официально пропущен: метка и пересчёт серии
            saveSkippedDays(listOf(dayNumber))
        }
        val set = pendingWorkoutsSet()
        if (set.remove(dayNumber)) {
            val arr = org.json.JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(KEY_PENDING_WORKOUTS, arr.toString()).apply()
        }
        recalcStreak()
    }

    /**
     * Серия от истории: идём от вчерашнего дня назад, отдых и выполненные
     * тренировки продолжают цепочку, первая же пропущенная тренировка её обрывает.
     * Сегодняшний засчитан, если тренировка уже сделана.
     */
    private fun recalcStreak() {
        val today = java.time.LocalDate.now().toEpochDay()
        var streak = if (prefs.getLong(KEY_LAST_WORKOUT_DAY, -1) == today) 1 else 0
        var day = currentDayNumber - 1
        while (day >= 1) {
            val d = dayFor(day)
            val counted = d is ProgramDay.Rest ||
                (d is ProgramDay.Workout && repsForDay(day).isNotEmpty())
            if (!counted) break
            streak++
            day--
        }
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

    // --- Тема ---

    /** Режим темы: системная, светлая или тёмная. */
    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM) ?: ThemeMode.SYSTEM
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value).apply()

    // --- Пользовательское оформление темы ---

    /** Собрать текущее оформление целиком: оверрайды светлой и тёмной темы + прозрачность и затемнение. */
    fun themeCustomization(): ThemeCustomization = ThemeCustomization(
        lightOverrides = themeColorOverrides(dark = false),
        darkOverrides = themeColorOverrides(dark = true),
        transparency = themeTransparency,
        dimming = themeDimming,
    )

    private fun themeColorOverrides(dark: Boolean): Map<String, Int> {
        val json = prefs.getString(themeOverridesKey(dark), null) ?: return emptyMap()
        return try {
            val obj = org.json.JSONObject(json)
            val names = obj.names() ?: org.json.JSONArray()
            (0 until names.length()).associate { i ->
                val name = names.getString(i)
                name to obj.getInt(name)
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /** Переопределить цвет роли [roleKey] в теме (светлой при [dark]=false, тёмной при true). */
    fun setThemeColorOverride(dark: Boolean, roleKey: String, argb: Int) {
        val key = themeOverridesKey(dark)
        val obj = try {
            org.json.JSONObject(prefs.getString(key, null) ?: "{}")
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        obj.put(roleKey, argb)
        prefs.edit().putString(key, obj.toString()).apply()
    }

    /** Убрать все переопределения цвета у одной темы — она возвращается к базовой палитре. */
    fun clearThemeColors(dark: Boolean) {
        prefs.edit().remove(themeOverridesKey(dark)).apply()
    }

    /** Полный сброс оформления: обе темы + прозрачность и затемнение к значениям по умолчанию. */
    fun resetThemeAppearance() {
        prefs.edit()
            .remove(KEY_THEME_OVERRIDES_LIGHT)
            .remove(KEY_THEME_OVERRIDES_DARK)
            .putFloat(KEY_THEME_TRANSPARENCY, 1f)
            .putFloat(KEY_THEME_DIMMING, 0f)
            .apply()
    }

    private fun themeOverridesKey(dark: Boolean): String =
        if (dark) KEY_THEME_OVERRIDES_DARK else KEY_THEME_OVERRIDES_LIGHT

    /** Глобальная прозрачность фонов/контейнеров: 1f — плотные, 0f — прозрачные. */
    var themeTransparency: Float
        get() = prefs.getFloat(KEY_THEME_TRANSPARENCY, 1f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat(KEY_THEME_TRANSPARENCY, value.coerceIn(0f, 1f)).apply()

    /** Глобальное затемнение фонов/контейнеров: 0f — без изменений, 1f — в чёрный. */
    var themeDimming: Float
        get() = prefs.getFloat(KEY_THEME_DIMMING, 0f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat(KEY_THEME_DIMMING, value.coerceIn(0f, 1f)).apply()

    // --- История тренировок для статистики ---

    /** Записать фактически сделанные повторения за день по ключу упражнения. */
    fun logWorkout(dayNumber: Int, exercise: ExerciseDef, reps: Int) {
        val before = level()
        writeWorkoutLog(dayNumber, exercise, reps)
        // Новый выполненный день даёт +1 силы: проверить, не вырос ли уровень
        celebrateLevelUp(before)
    }

    /** Тихая запись дневных повторений без проверки уровня — для массовых операций. */
    private fun writeWorkoutLog(dayNumber: Int, exercise: ExerciseDef, reps: Int) {
        // Тренировка сделана — даже если день ранее был отмечен пропущенным
        removeSkippedDay(dayNumber)
        val day = repsForDay(dayNumber).toMutableMap()
        day[exercise.key] = (day[exercise.key] ?: 0) + reps
        val obj = org.json.JSONObject()
        day.forEach { (key, value) -> obj.put(key, value) }
        prefs.edit().putString("$LOG_PREFIX$dayNumber", obj.toString()).apply()
        repsCache.remove(dayNumber)
        // Сохраняем подпись, чтобы график мог подписать кастомное упражнение из «Другого»
        saveExerciseTitle(exercise.key, exercise.title)
    }

    /** Если уровень вырос — поставить метку поздравления и отправить уведомление. */
    private fun celebrateLevelUp(before: Int) {
        val after = level()
        if (after > before) {
            lvlupMark = after
            LevelUpNotifier.notify(appContext, after)
        }
    }

    /**
     * Запись в уже прошедший день («Изменить» на карточке): повторения суммируются
     * с записями этого дня, метка пропуска снимается, серия пересчитывается от истории.
     */
    fun logWorkoutToDay(dayNumber: Int, exercise: ExerciseDef, reps: Int) {
        logWorkout(dayNumber, exercise, reps)
        recalcStreak()
    }

    /** Сохранить подпись упражнения (key → title) для подписи на графике. */
    private fun saveExerciseTitle(key: String, title: String) {
        val obj = try {
            org.json.JSONObject(prefs.getString(KEY_EXERCISE_TITLES, null) ?: "{}")
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        obj.put(key, title)
        prefs.edit().putString(KEY_EXERCISE_TITLES, obj.toString()).apply()
    }

    /** Все сохранённые подписи упражнений: key → title (используется графиком для кастомных). */
    fun loggedExerciseTitles(): Map<String, String> = try {
        val obj = org.json.JSONObject(prefs.getString(KEY_EXERCISE_TITLES, null) ?: "{}")
        val names = obj.names() ?: org.json.JSONArray()
        (0 until names.length()).associate { i ->
            val key = names.getString(i)
            key to obj.optString(key)
        }.filterValues { it.isNotBlank() }
    } catch (e: Exception) {
        emptyMap()
    }

    /** Единая карта названий упражнений: программа приоритетнее сохранённых подписей. */
    fun exerciseTitleMap(): Map<String, String> =
        loggedExerciseTitles() + exercises().associate { it.key to it.title }

    /** Повторения за день: ключ упражнения — количество. Старый упакованный int мигрирует. */
    fun repsForDay(dayNumber: Int): Map<String, Int> = repsCache.getOrPut(dayNumber) {
        val prefKey = "$LOG_PREFIX$dayNumber"
        // getString бросает ClassCastException, если записан старый упакованный int:
        // читаем как строку, для legacy-формата падаем в getInt.
        val stored: Any? = try {
            prefs.getString(prefKey, null)
        } catch (e: ClassCastException) {
            runCatching { prefs.getInt(prefKey, 0) }.getOrNull()
        }
        when (stored) {
            null -> emptyMap()
            is String -> try {
                val obj = org.json.JSONObject(stored)
                val names = obj.names() ?: org.json.JSONArray()
                (0 until names.length()).associate { i ->
                    val key = names.getString(i)
                    key to obj.getInt(key)
                }
            } catch (e: Exception) {
                emptyMap()
            }
            is Int -> mapOf(KEY_PUSH_UPS to stored / LOG_PACK, KEY_PULL_UPS to stored % LOG_PACK)
                .filterValues { it > 0 }
            else -> emptyMap()
        }
    }

    /** Упражнения текущей программы, в порядке появления, без повторов. */
    fun exercises(): List<ExerciseDef> {
        val source = when (program.mode) {
            TrainingProgram.Mode.TEMPLATE -> program.week
            TrainingProgram.Mode.DAYS -> program.days
        }
        val seen = linkedMapOf<String, ExerciseDef>()
        source.filterIsInstance<ProgramDay.Workout>().forEach { seen.putIfAbsent(it.exercise.key, it.exercise) }
        return seen.values.toList()
    }

    /**
     * Дни с записями за последние [days] дней программы: сюда попадают и дни
     * отдыха с внеплановой тренировкой. Дни без записей в график не идут,
     * чтобы он не проваливался в нули.
     */
    fun statsFor(days: Int): List<DayStat> {
        val end = currentDayNumber
        val from = max(1, end - days + 1)
        val today = java.time.LocalDate.now()
        val result = mutableListOf<DayStat>()
        var n = end
        while (n >= from) {
            val values = repsForDay(n)
            if (values.isNotEmpty()) {
                result += DayStat(
                    date = today.minusDays((end - n).toLong()),
                    dayNumber = n,
                    values = values
                )
            }
            n--
        }
        return result.reversed()
    }

    /**
     * План программы на ближайшие календарные дни: дата — плановые повторения
     * по ключу упражнения. Текущий день программы соответствует сегодня, каждый
     * следующий календарный день — следующий день программы со своим объёмом
     * подходов; дни отдыха в карту не попадают.
     */
    fun plannedForecast(from: java.time.LocalDate, count: Int): Map<java.time.LocalDate, Map<String, Int>> {
        val today = java.time.LocalDate.now()
        val out = LinkedHashMap<java.time.LocalDate, Map<String, Int>>()
        for (i in 0 until count) {
            val date = from.plusDays(i.toLong())
            val dayNumber = currentDayNumber +
                java.time.temporal.ChronoUnit.DAYS.between(today, date).toInt()
            if (dayNumber < 1 || dayNumber > days.size) continue
            val day = dayFor(dayNumber)
            if (day is ProgramDay.Workout) {
                out[date] = mapOf(day.exercise.key to day.totalReps)
            }
        }
        return out
    }

    /**
     * Выгрузка всей статистики одним JSON: профиль, максимумы, история веса
     * и записи по дням за всю текущую программу. Даты в ISO-формате.
     */
    fun statsExportJson(): String {
        val root = org.json.JSONObject()
        root.put("exportedAt", java.time.LocalDate.now().toString())

        val profile = org.json.JSONObject()
        profile.put("heightCm", heightCm)
        profile.put("weightKg", weightKg)
        profile.put("gender", gender.name)
        profile.put("level", level())
        profile.put("power", power)
        profile.put("streakDays", streakDays)
        root.put("profile", profile)

        root.put("exerciseTitles", org.json.JSONObject(exercises().associate { it.key to it.title }))
        root.put("maxes", org.json.JSONObject(maxes()))

        val weightArr = org.json.JSONArray()
        weightHistory().forEach { (epochDay, kg) ->
            weightArr.put(
                org.json.JSONObject()
                    .put("date", java.time.LocalDate.ofEpochDay(epochDay).toString())
                    .put("kg", kg)
            )
        }
        root.put("weightHistory", weightArr)

        val daysArr = org.json.JSONArray()
        statsFor(currentDayNumber).forEach { day ->
            daysArr.put(
                org.json.JSONObject()
                    .put("date", day.date.toString())
                    .put("dayNumber", day.dayNumber)
                    .put("exercises", org.json.JSONObject(day.values))
            )
        }
        root.put("days", daysArr)
        return root.toString(2)
    }

    /**
     * Выгрузка всей статистики в CSV: секции «profile», «maxes», «weight_history», «days»,
     * разделённые пустой строкой. Значения с запятыми или кавычками заключаются в кавычки.
     */
    fun statsExportCsv(): String {
        val sb = StringBuilder()
        fun row(vararg cells: String) {
            sb.appendLine(cells.joinToString(",") { csvCell(it) })
        }

        row("profile")
        row("height_cm", "weight_kg", "gender", "level", "power", "streak_days")
        row("$heightCm", "$weightKg", gender.name, "${level()}", "$power", "$streakDays")
        sb.appendLine()

        val exDefs = exercises()
        row("maxes")
        row("exercise", "title", "max_reps")
        exDefs.forEach { row(it.key, it.title, "${maxes()[it.key] ?: 0}") }
        sb.appendLine()

        row("weight_history")
        row("date", "kg")
        weightHistory().forEach { (epochDay, kg) ->
            row(java.time.LocalDate.ofEpochDay(epochDay).toString(), "$kg")
        }
        sb.appendLine()

        row("days")
        row("date", "day_number", *exDefs.map { it.key }.toTypedArray())
        statsFor(currentDayNumber).forEach { day ->
            row(
                day.date.toString(),
                "${day.dayNumber}",
                *exDefs.map { "${day.values[it.key] ?: 0}" }.toTypedArray()
            )
        }
        return sb.toString()
    }

    private fun csvCell(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' })
            "\"" + value.replace("\"", "\"\"") + "\""
        else value

    // --- Напоминания о тренировке ---

    /** Главный переключатель напоминаний: выключен — будильники не ставятся. */
    var remindersEnabled: Boolean
        get() = prefs.getBoolean(KEY_REMINDERS_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_REMINDERS_ENABLED, value).apply()

    /** Времена напоминаний в формате "HH:mm", отсортированные и без дублей. */
    fun reminderTimes(): List<String> =
        (prefs.getString(KEY_REMINDER_TIMES, "") ?: "")
            .split(',')
            .map { it.trim() }
            .filter { it.matches(Regex("\\d{2}:\\d{2}")) }
            .sorted()

    fun setReminderTimes(times: List<String>) {
        prefs.edit()
            .putString(KEY_REMINDER_TIMES, times.distinct().sorted().joinToString(","))
            .apply()
    }

    // --- Повышение уровня ---

    /**
     * Уровень, отмеченный для празднования на главном экране; 0 — метки нет.
     * Устаревшая метка (меньше 2 или выше текущего уровня) гасится при первом чтении.
     */
    var lvlupMark: Int
        get() {
            val mark = prefs.getInt(KEY_LVLUP_MARK, 0)
            if (mark < 2 || mark > level()) {
                prefs.edit().putInt(KEY_LVLUP_MARK, 0).apply()
                return 0
            }
            return mark
        }
        set(value) = prefs.edit().putInt(KEY_LVLUP_MARK, value).apply()

    // --- Таймер отдыха между подходами ---

    /** Есть ли пауза между подходами; по умолчанию таймер включён. */
    var restTimerEnabled: Boolean
        get() = prefs.getBoolean(KEY_REST_TIMER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_REST_TIMER_ENABLED, value).apply()

    /** Длительность паузы между подходами в секундах; 0 — пауза мгновенная. */
    var restTimerSeconds: Int
        get() = prefs.getInt(KEY_REST_TIMER_SECONDS, 90)
        set(value) = prefs.edit().putInt(KEY_REST_TIMER_SECONDS, value.coerceIn(0, 600)).apply()

    /** Сигнал по окончании паузы: звук / вибрация / тишина. */
    var restTimerEndSignal: String
        get() = prefs.getString(KEY_REST_TIMER_SIGNAL, RestTimerSignal.MODE_VIBRATE)
            ?: RestTimerSignal.MODE_VIBRATE
        set(value) = prefs.edit().putString(KEY_REST_TIMER_SIGNAL, value).apply()

    // --- Своё фото профиля ---

    /** Файл загруженной фотографии; его наличие и означает, что фото установлено. */
    private fun customAvatarFile(): File = File(appContext.filesDir, "custom_avatar.jpg")

    /** Установлено ли своё фото вместо картинки телосложения. */
    val hasCustomAvatar: Boolean get() = customAvatarFile().exists()

    /**
     * Кэш последней декодированной аватар-картинки: файлы на диске уже ужиманы до 512 px,
     * но remember-ключи аватаров зависят от веса/роста — без кэша тот же файл декодировался
     * бы на main thread при каждом изменении. Инвалидируется при любой записи/очистке.
     */
    private var lastAvatar: Pair<String, Bitmap>? = null

    private fun decodeAvatarCached(file: File): Bitmap? {
        val path = file.absolutePath
        lastAvatar?.let { (cachedPath, bitmap) -> if (cachedPath == path) return bitmap }
        val bitmap = BitmapFactory.decodeFile(path) ?: return null
        lastAvatar = path to bitmap
        return bitmap
    }

    /** Сохранённая фотография как Bitmap для отрисовки; null — если фото нет. */
    fun customAvatarBitmap(): Bitmap? =
        customAvatarFile().takeIf { it.exists() }?.let { decodeAvatarCached(it) }

    /**
     * Сохраняет выбранную фотографию как аватар: ужимает до 512 px по большой стороне
     * и пишет JPEG. После этого вместо картинки телосложения показывается она.
     */
    fun setCustomAvatar(uri: Uri) {
        saveScaledJpeg(uri, customAvatarFile())
    }

    /** Удаляет своё фото: профиль возвращается к картинке телосложения. */
    fun clearCustomAvatar() {
        customAvatarFile().delete()
        lastAvatar = null
    }

    // --- Именованные наборы картинок телосложения (man1..man5 / woman1..woman5) ---

    /** Каталог пользовательских наборов: файлы хранятся как <слот>.jpg. */
    private fun avatarsDir(): File =
        File(appContext.filesDir, "avatars").apply { mkdirs() }

    /**
     * Загружает именованные наборы: имя файла — слот (man3.jpg → man3, woman1.png → woman1).
     * Файлы с другими именами, больше [MAX_AVATAR_FILE_MB] МБ или битые пропускаются —
     * для каждого пропущенного возвращается причина. Картинки ужимаются до 512 px и пишутся JPEG.
     * Повторный импорт слота заменяет предыдущую картинку.
     */
    fun importAvatarSlots(uris: List<Uri>): AvatarSlotImport {
        val imported = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        uris.forEach { uri ->
            val (displayName, _) = queryAvatarMeta(uri)
            if (displayName == null) {
                skipped += "Файл без имени"
                return@forEach
            }
            val base = displayName.substringBeforeLast('.', "").lowercase()
            val ext = displayName.substringAfterLast('.', "").lowercase()
            val slot = base.takeIf {
                it.matches(AVATAR_SLOT_REGEX) && ext in AVATAR_IMAGE_EXTENSIONS
            }
            if (slot == null) {
                skipped += "$displayName — имя должно быть man1–man5 или woman1–woman5"
                return@forEach
            }
            runCatching { saveScaledJpeg(uri, File(avatarsDir(), "$slot.jpg")) }
                .onSuccess { imported += slot }
                .onFailure { e -> skipped += "$displayName — ${e.message ?: "не удалось загрузить"}" }
        }
        return AvatarSlotImport(imported.distinct(), skipped)
    }

    /** Имя файла и размер в байтах из метаданных Uri; элементы могут быть null. */
    private fun queryAvatarMeta(uri: Uri): Pair<String?, Long?> = runCatching {
        appContext.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
            null, null, null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                null to null
            } else {
                val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else null
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else null
                name to size
            }
        }
    }.getOrNull() ?: (null to null)

    /** Загруженные слоты наборов, отсортированные: man1, man2, …, woman5. */
    fun avatarSlots(): List<String> =
        (avatarsDir().listFiles()?.map { it.nameWithoutExtension } ?: emptyList())
            .filter { it.matches(AVATAR_SLOT_REGEX) }
            .sorted()

    /** Картинка слота как Bitmap; null — если слот не загружен или файл повреждён. */
    fun avatarSlotBitmap(slot: String): Bitmap? {
        if (!slot.matches(AVATAR_SLOT_REGEX)) return null
        return File(avatarsDir(), "$slot.jpg")
            .takeIf { it.exists() }
            ?.let { decodeAvatarCached(it) }
    }

    /** Удаляет все именованные наборы: зоны возвращаются к дефолтным картинкам. */
    fun clearAvatarSlots() {
        avatarsDir().listFiles()?.forEach { it.delete() }
        lastAvatar = null
    }

    /**
     * Ужимает изображение до 512 px по большей стороне и пишет JPEG в [target].
     * Декодирование двухпроходное: сначала считываются только габариты без пикселей,
     * затем картинка загружается уже с inSampleSize — снимки камер в десятки мегапикселей
     * не съедают сотни мегабайт кучи. Файл больше [MAX_AVATAR_FILE_MB] МБ отклоняется.
     */
    private fun saveScaledJpeg(uri: Uri, target: File) {
        val resolver = appContext.contentResolver
        val (_, sizeBytes) = queryAvatarMeta(uri)
        if (sizeBytes != null && sizeBytes > MAX_AVATAR_FILE_MB * 1024 * 1024) {
            throw IllegalStateException("файл больше $MAX_AVATAR_FILE_MB МБ")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("фото повреждено или формат не поддерживается")
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) {
            sample *= 2
        }
        val decoded = BitmapFactory.Options().apply { inSampleSize = sample }
            .let { opts -> resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } }
            ?: throw IllegalStateException("фото повреждено или формат не поддерживается")
        val ratio = minOf(512f / decoded.width, 512f / decoded.height, 1f)
        val scaled = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else decoded
        FileOutputStream(target).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        // Файл перезаписан по тому же пути — кэш декодирования устарел
        lastAvatar = null
    }

    /** Пользовательские цвета линий графика: ключ упражнения — индекс в палитре. */
    fun chartColors(): Map<String, Int> {
        val json = prefs.getString(KEY_CHART_COLORS, null) ?: return emptyMap()
        return try {
            val obj = org.json.JSONObject(json)
            val names = obj.names() ?: org.json.JSONArray()
            (0 until names.length()).associate { i ->
                val key = names.getString(i)
                key to obj.getInt(key)
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun setChartColor(exerciseKey: String, paletteIndex: Int) {
        val obj = try {
            org.json.JSONObject(prefs.getString(KEY_CHART_COLORS, null) ?: "{}")
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        obj.put(exerciseKey, paletteIndex)
        prefs.edit().putString(KEY_CHART_COLORS, obj.toString()).apply()
    }

    // --- Настройки отображения графика (общие для маленького и полного экранов) ---

    /** Период графика, дней; общий для маленького и полного экранов статистики. */
    var chartRangeDays: Int
        get() = prefs.getInt(KEY_CHART_RANGE, 7).coerceIn(1, MAX_PROGRAM_DAYS)
        set(value) = prefs.edit()
            .putInt(KEY_CHART_RANGE, value.coerceIn(1, MAX_PROGRAM_DAYS))
            .apply()

    /** Упражнения, скрытые с графика. */
    fun chartHiddenExercises(): Set<String> = try {
        val arr = org.json.JSONArray(prefs.getString(KEY_CHART_HIDDEN, "[]") ?: "[]")
        (0 until arr.length()).map { arr.getString(it) }.toSet()
    } catch (e: Exception) {
        emptySet()
    }

    fun setChartHiddenExercises(keys: Set<String>) {
        val arr = org.json.JSONArray()
        keys.forEach { arr.put(it) }
        prefs.edit().putString(KEY_CHART_HIDDEN, arr.toString()).apply()
    }

    /** Показывать линию веса на графике. */
    var chartWeightVisible: Boolean
        get() = prefs.getBoolean(KEY_CHART_WEIGHT, false)
        set(value) = prefs.edit().putBoolean(KEY_CHART_WEIGHT, value).apply()

    /** Горизонтальная сетка графика. */
    var chartGridH: Boolean
        get() = prefs.getBoolean(KEY_CHART_GRID_H, true)
        set(value) = prefs.edit().putBoolean(KEY_CHART_GRID_H, value).apply()

    /** Вертикальная сетка графика. */
    var chartGridV: Boolean
        get() = prefs.getBoolean(KEY_CHART_GRID_V, false)
        set(value) = prefs.edit().putBoolean(KEY_CHART_GRID_V, value).apply()

    /** Индекс варианта фона графика в CHART_BACKGROUNDS (0 — обычный). */
    var chartBackground: Int
        get() = prefs.getInt(KEY_CHART_BG, 0)
        set(value) = prefs.edit().putInt(KEY_CHART_BG, value).apply()

    /** Замеры веса за последние [days] дней: дата — килограммы. */
    fun weightInRange(days: Int): List<Pair<java.time.LocalDate, Double>> {
        val today = java.time.LocalDate.now()
        val history = weightHistory()
        // Замеров нет (вес перешёл со старой версии или не задавался вручную):
        // текущий вес показываем замером сегодняшнего дня, иначе линия веса пуста
        if (history.isEmpty()) return listOf(today to weightKg)
        val from = today.minusDays((days - 1).toLong())
        val zone = java.time.ZoneId.systemDefault()
        return history.mapNotNull { (t, kg) ->
            val date = runCatching {
                java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
            }.getOrNull()
            date?.takeIf { !it.isBefore(from) }?.let { it to kg }
        }
    }

    // --- RPG-прогресс ---

    /** Кэш максимумов: JSON парсится один раз, инвалидируется всеми точками записи KEY_MAXES. */
    private var maxesCache: Map<String, Int>? = null

    /** Максимумы по всем упражнениям: ключ — значение. */
    fun maxes(): Map<String, Int> = maxesCache ?: parseMaxes().also { maxesCache = it }

    private fun parseMaxes(): Map<String, Int> {
        val json = prefs.getString(KEY_MAXES, null)
        if (json != null) {
            return try {
                val obj = org.json.JSONObject(json)
                val names = obj.names() ?: org.json.JSONArray()
                (0 until names.length()).associate { i ->
                    val key = names.getString(i)
                    key to obj.getInt(key)
                }
            } catch (e: Exception) {
                emptyMap()
            }
        }
        // Миграция старых отдельных ключей рекордов (если были)
        val migrated = mutableMapOf<String, Int>()
        prefs.getInt(KEY_MAX_PUSH, 0).let { if (it > 0) migrated[KEY_PUSH_UPS] = it }
        prefs.getInt(KEY_MAX_PULL, 0).let { if (it > 0) migrated[KEY_PULL_UPS] = it }
        return migrated
    }

    fun maxFor(exerciseKey: String): Int = maxes()[exerciseKey] ?: 0

    /** Число выполненных тренировок: дни, в которых записано хотя бы одно повторение. */
    val workoutsCount: Int
        get() = (1..YEAR_LENGTH).count { day ->
            prefs.contains("$LOG_PREFIX$day") && repsForDay(day).values.sum() > 0
        }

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

    /** Число завершённых дополнительных (вне программы) тренировок — для достижений. */
    val adhocWorkoutsCount: Int
        get() = prefs.getInt(KEY_ADHOC_WORKOUTS, 0)

    /** Засчитать одну завершённую дополнительную тренировку. */
    fun registerAdhocWorkout() {
        prefs.edit().putInt(KEY_ADHOC_WORKOUTS, adhocWorkoutsCount + 1).apply()
    }

    /** RPG-уровень: наибольший уровень, порог силы которого достигнут. */
    fun level(): Int {
        var lvl = 1
        while (power >= powerRequired(lvl + 1)) {
            lvl++
        }
        return lvl
    }

    // --- Профиль ---

    var heightCm: Int
        get() = prefs.getInt(KEY_HEIGHT, 0)
        set(value) = prefs.edit().putInt(KEY_HEIGHT, value).apply()

    /** Вес в килограммах, дробный: 74.5. Хранится как строка (double), чтобы не терять точность. */
    var weightKg: Double
        get() {
            if (prefs.contains(KEY_WEIGHT_D)) {
                return prefs.getString(KEY_WEIGHT_D, "0.0")!!.toDouble()
            }
            // Миграция: старая float-запись → double (через строку)
            val legacy = prefs.getFloat(KEY_WEIGHT_F, 0f).toDouble()
            prefs.edit().putString(KEY_WEIGHT_D, legacy.toString()).remove(KEY_WEIGHT_F).apply()
            return legacy
        }
        set(value) = prefs.edit().putString(KEY_WEIGHT_D, value.toString()).apply()

    var gender: Gender
        get() = runCatching {
            Gender.valueOf(prefs.getString(KEY_GENDER, Gender.MALE.name)!!)
        }.getOrDefault(Gender.MALE)
        set(value) = prefs.edit().putString(KEY_GENDER, value.name).apply()

    /** Онбординг при первом запуске пройден? Пока нет — показываем диалог роста/веса/пола. */
    var profileDone: Boolean
        get() = prefs.getBoolean(KEY_PROFILE_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_PROFILE_DONE, value).apply()

    // --- Изменения профиля ---

    fun updateHeight(value: Int) {
        if (value == heightCm) return
        logProfileChange("Рост", "$heightCm см", "$value см")
        heightCm = value
    }

    fun updateWeight(value: Double) {
        val firstSample = weightHistory().isEmpty()
        if (!firstSample) {
            if (value == weightKg) return
            logProfileChange("Вес", "${formatWeight(weightKg)} кг", "${formatWeight(value)} кг")
        }
        weightKg = value
        // Первый замер — отправная точка; последующие попадают в историю с датой
        val arr = org.json.JSONArray(prefs.getString(KEY_WEIGHT_HISTORY, "[]") ?: "[]")
        arr.put(org.json.JSONObject().put("t", System.currentTimeMillis()).put("w", value))
        prefs.edit().putString(KEY_WEIGHT_HISTORY, arr.toString()).apply()
    }

    /** История замеров веса: момент времени — килограммы, от старых к новым. */
    fun weightHistory(): List<Pair<Long, Double>> = try {
        val arr = org.json.JSONArray(prefs.getString(KEY_WEIGHT_HISTORY, "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            o.getLong("t") to o.getDouble("w")
        }
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Тренд веса к предыдущему замеру: 1 — вес вырос (стрелка вверх),
     * -1 — снизился (стрелка вниз), 0 — замер меньше двух или без изменений.
     */
    fun weightTrend(): Int {
        val history = weightHistory()
        if (history.size < 2) return 0
        val prevKg = history[history.size - 2].second
        val lastKg = history.last().second
        return when {
            lastKg > prevKg -> 1
            lastKg < prevKg -> -1
            else -> 0
        }
    }

    fun updateGender(value: Gender) {
        if (value == gender) return
        logProfileChange("Пол", gender.title, value.title)
        gender = value
    }

    fun updateMax(exercise: ExerciseDef, value: Int) {
        val current = maxFor(exercise.key)
        if (value == current) return
        val before = level()
        logProfileChange("Максимум: ${exercise.title}", "$current", "$value")
        val obj = org.json.JSONObject(prefs.getString(KEY_MAXES, "{}") ?: "{}")
        obj.put(exercise.key, value)
        prefs.edit().putString(KEY_MAXES, obj.toString()).apply()
        maxesCache = null
        val after = level()
        if (after > before) {
            // Уровень вырос: метка для баннера на главном и уведомление
            lvlupMark = after
            LevelUpNotifier.notify(appContext, after)
        }
    }

    /** История изменений профиля, свежие сверху. */
    fun profileChanges(): List<ProfileChange> = try {
        val arr = org.json.JSONArray(prefs.getString(KEY_PROFILE_LOG, "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ProfileChange(
                timestamp = o.getLong("t"),
                field = o.getString("f"),
                oldValue = o.getString("o"),
                newValue = o.getString("n")
            )
        }.sortedByDescending { it.timestamp }
    } catch (e: Exception) {
        emptyList()
    }

    private fun logProfileChange(field: String, oldValue: String, newValue: String) {
        val arr = org.json.JSONArray(prefs.getString(KEY_PROFILE_LOG, "[]") ?: "[]")
        arr.put(
            org.json.JSONObject()
                .put("t", System.currentTimeMillis())
                .put("f", field)
                .put("o", oldValue)
                .put("n", newValue)
        )
        prefs.edit().putString(KEY_PROFILE_LOG, arr.toString()).apply()
    }

    /**
     * Сброс всего: стрик, день программы, якорь даты, уровень, рекорды,
     * история повторений, профиль (вес, рост, пол), история веса и журнал изменений.
     */
    fun resetAllProgress() {
        val editor = prefs.edit()
        editor.remove(KEY_STREAK_DAYS)
        editor.remove(KEY_CURRENT_DAY)
        editor.remove(KEY_ANCHOR_EPOCH_DAY)
        editor.remove(KEY_LAST_WORKOUT_DAY)
        editor.remove(KEY_REST_ACKED)
        editor.remove(KEY_PENDING_WORKOUTS)
        editor.remove(KEY_SKIPPED_DAYS)
        editor.remove(KEY_MAXES)
        editor.remove(KEY_MAX_PUSH)
        editor.remove(KEY_MAX_PULL)
        editor.remove(KEY_ADHOC_WORKOUTS)
        editor.remove(KEY_WEIGHT)
        editor.remove(KEY_WEIGHT_F)
        editor.remove(KEY_WEIGHT_D)
        editor.remove(KEY_WEIGHT_HISTORY)
        editor.remove(KEY_GENDER)
        editor.remove(KEY_HEIGHT)
        editor.remove(KEY_PROFILE_LOG)
        clearWorkoutLogs(editor)
        editor.apply()
        maxesCache = null
    }

    // --- Достижения ---

    /** Снимок статистики для расчёта прогресса достижений. */
    fun achievementStats(): AchievementStats {
        val maxesMap = maxes()
        return AchievementStats(
            workoutsCount = workoutsCount,
            streakDays = streakDays,
            adhocWorkoutsCount = adhocWorkoutsCount,
            level = level(),
            bestMax = maxesMap.values.maxOrNull() ?: 0,
            exercisesWithMax = maxesMap.values.count { it > 0 }
        )
    }

    /** Пользовательский список достижений; null — использовать встроенный. Битый JSON считается отсутствием. */
    fun customAchievements(): List<AchievementDef>? = try {
        val stored = prefs.getString(KEY_CUSTOM_ACHIEVEMENTS, null) ?: return null
        parseAchievements(stored)
    } catch (e: Exception) {
        null
    }

    /** Активный список достижений: пользовательский, если загружен, иначе встроенный. */
    fun achievementDefs(): List<AchievementDef> = customAchievements() ?: DEFAULT_ACHIEVEMENTS

    /**
     * Загрузить пользовательский список достижений из JSON: {"achievements":[…]}
     * или просто […] массив достижений. Бросает IllegalArgumentException при ошибке —
     * текущий список при этом не меняется.
     */
    fun importAchievements(json: String) {
        val defs = parseAchievements(json)
        val arr = org.json.JSONArray()
        defs.forEach { def -> arr.put(defToJson(def)) }
        prefs.edit().putString(KEY_CUSTOM_ACHIEVEMENTS, arr.toString()).apply()
    }

    /** Убрать пользовательский список — вернуть встроенные достижения. */
    fun resetAchievementList() {
        prefs.edit().remove(KEY_CUSTOM_ACHIEVEMENTS).apply()
    }

    /**
     * JSON текущего списка достижений: описания, текущий прогресс в "current"
     * и инструкция формата в поле "instruction" — образец для другой ИИ;
     * тот же JSON можно загрузить обратно через importAchievements.
     */
    fun exportAchievementsJson(): String {
        val stats = achievementStats()
        val arr = org.json.JSONArray()
        achievementDefs().forEach { def ->
            arr.put(defToJson(def).put("current", def.current(stats)))
        }
        val obj = org.json.JSONObject()
        obj.put("achievements", arr)
        obj.put("instruction", ACHIEVEMENT_INSTRUCTION)
        return obj.toString(2)
    }

    private fun defToJson(def: AchievementDef): org.json.JSONObject =
        org.json.JSONObject()
            .put("emoji", def.emoji)
            .put("title", def.title)
            .put("description", def.description)
            .put("metric", def.metric.jsonName)
            .put("target", def.target)

    /** Разбирает и валидирует JSON достижений; кидает IllegalArgumentException при невалидном. */
    private fun parseAchievements(json: String): List<AchievementDef> {
        val trimmed = json.trim()
        require(trimmed.isNotEmpty()) { "Пустой JSON" }
        require(trimmed.length <= MAX_IMPORT_JSON_LENGTH) { "JSON слишком большой" }
        val arr = if (trimmed.startsWith("[")) {
            org.json.JSONArray(trimmed)
        } else {
            org.json.JSONObject(trimmed).getJSONArray("achievements")
        }
        require(arr.length() in 1..MAX_CUSTOM_ACHIEVEMENTS) {
            "Список должен содержать от 1 до $MAX_CUSTOM_ACHIEVEMENTS достижений"
        }
        return (0 until arr.length()).map { i ->
            val o = arr.optJSONObject(i)
            require(o != null) { "Достижение №${i + 1}: ожидался объект JSON" }
            val title = o.optString("title").trim()
            require(title.isNotEmpty()) { "Достижение №${i + 1}: нет обязательного поля \"title\"" }
            require(title.length <= MAX_ACHIEVEMENT_TITLE) {
                "«$title»: название слишком длинное (до $MAX_ACHIEVEMENT_TITLE символов)"
            }
            val description = o.optString("description").trim()
            require(description.isNotEmpty()) {
                "«$title»: нет обязательного поля \"description\""
            }
            require(description.length <= MAX_ACHIEVEMENT_DESCRIPTION) {
                "«$title»: условие слишком длинное (до $MAX_ACHIEVEMENT_DESCRIPTION символов)"
            }
            val metricName = o.optString("metric").trim()
            val metric = AchievementMetric.values().firstOrNull { it.jsonName == metricName }
            require(metric != null) {
                "«$title»: неизвестная метрика \"$metricName\". " +
                    "Доступные: ${AchievementMetric.values().joinToString(", ") { it.jsonName }}"
            }
            val target = o.optInt("target", 0)
            require(target in 1..MAX_ACHIEVEMENT_TARGET) {
                "«$title»: \"target\" должен быть целым числом от 1 до $MAX_ACHIEVEMENT_TARGET"
            }
            val emoji = o.optString("emoji").trim().ifEmpty { "🏅" }
            require(emoji.length <= MAX_ACHIEVEMENT_EMOJI_LENGTH) {
                "«$title»: поле \"emoji\" слишком длинное"
            }
            AchievementDef(emoji, title, description, metric, target)
        }
    }

    // --- Программа тренировок ---

    /**
     * Сохранить недельный шаблон с усложнениями: коэффициент-множитель и
     * прибавку повторов к сумме дня каждую неделю.
     * Статистика тренировок сбрасывается, максимумы удалённых упражнений — стираются,
     * прогресс начинается заново: день 1 и стрик обнуляются.
     */
    fun saveTemplate(week: List<ProgramDay>, progression: Double, weeklyAdd: Int) {
        applyProgram(
            TrainingProgram(TrainingProgram.Mode.TEMPLATE, week, progression, weeklyAdd, week)
        )
    }

    /**
     * Загрузить внешнюю программу из JSON: { "week": [...] }, { "days": [...] }
     * или голый массив дней на n дней. Необязательное поле "maxes" применяется
     * к упражнениям текущей программы. Бросает IllegalArgumentException при ошибке.
     */
    fun importProgram(json: String) {
        // Сначала валидация всего импорта, потом применение: при ошибке программа не меняется
        val next = parseStoredProgram(json)
        val importedMaxes = parseImportedMaxes(json, next)
        applyProgram(next)
        if (importedMaxes.isNotEmpty()) {
            val obj = org.json.JSONObject()
            importedMaxes.forEach { (key, value) -> obj.put(key, value) }
            prefs.edit().putString(KEY_MAXES, obj.toString()).apply()
            maxesCache = null
        }
    }

    /**
     * Вернуть исходную программу из assets; статистика, чужие максимумы
     * и прогресс (день 1, стрик) сбрасываются.
     */
    fun resetProgram() {
        applyProgram(defaultProgram())
    }

    /**
     * JSON текущей программы с инструкцией в поле "instruction" и максимумом в "maxes" —
     * образец для другой ИИ; такой же JSON можно загрузить обратно через importProgram.
     */
    fun exportProgramJson(): String {
        val obj = org.json.JSONObject(program.toJson())
        val maxesObj = org.json.JSONObject()
        maxes().forEach { (key, value) ->
            if (value > 0) maxesObj.put(key, value)
        }
        obj.put("maxes", maxesObj)
        obj.put("instruction", PROGRAM_INSTRUCTION)
        return obj.toString(2)
    }

    private fun applyProgram(next: TrainingProgram) {
        val editor = prefs.edit()
        editor.putString(KEY_PROGRAM, next.toJson())
        editor.remove(KEY_LAST_WORKOUT_DAY)
        editor.remove(KEY_REST_ACKED)
        editor.remove(KEY_PENDING_WORKOUTS)
        editor.remove(KEY_SKIPPED_DAYS)
        clearWorkoutLogs(editor)
        editor.apply()
        // Новая программа — прогресс с нуля: день 1, серии нет, якорь на сегодня
        currentDayNumber = 1
        streakDays = 0
        anchorEpochDay = java.time.LocalDate.now().toEpochDay()
        program = next
        days = List(YEAR_LENGTH) { dayFor(it + 1) }
        pruneMaxes()
    }

    private fun defaultProgram(): TrainingProgram {
        val json = readProgramJson(appContext)
        val week = parseProgram(json)
        // Усложнения базовой программы живут в assets/program.json; битые значения
        // заменяются нейтральными, чтобы кривой ассет не ронял запуск
        val root = org.json.JSONObject(json)
        val progression = root.optDouble("progression", 1.0)
            .takeIf { it.isFinite() && it in 0.1..10.0 } ?: 1.0
        val weeklyAdd = root.optInt("weeklyAdd", 1)
            .takeIf { it in 0..MAX_WORKOUT_REPS } ?: 1
        return TrainingProgram(TrainingProgram.Mode.TEMPLATE, week, progression, weeklyAdd, week)
    }

    private fun loadProgram(): TrainingProgram = try {
        // KEY_CUSTOM_WEEK — старый формат { "week": [...] }, мигрирует в шаблонный режим
        val stored = prefs.getString(KEY_PROGRAM, null) ?: prefs.getString(KEY_CUSTOM_WEEK, null)
        if (stored != null) parseStoredProgram(stored) else defaultProgram()
    } catch (e: Exception) {
        defaultProgram()
    }

    /** Разбирает сохранённую или импортированную программу; кидает при невалидном JSON. */
    private fun parseStoredProgram(json: String): TrainingProgram {
        val trimmed = json.trim()
        require(trimmed.isNotEmpty()) { "Пустой JSON" }
        require(trimmed.length <= MAX_IMPORT_JSON_LENGTH) { "JSON слишком большой" }
        val root = if (trimmed.startsWith("[")) {
            org.json.JSONObject().put("mode", "days").put("days", org.json.JSONArray(trimmed))
        } else {
            org.json.JSONObject(trimmed)
        }
        val mode = root.optString("mode", "")
        return when {
            mode == "days" || (mode.isEmpty() && root.has("days")) -> {
                val daysList = parseProgram("""{"week":${root.getJSONArray("days")}}""")
                TrainingProgram(TrainingProgram.Mode.DAYS, daysList.take(7), 1.0, 0, daysList)
            }
            else -> {
                val week = parseProgram(root.toString())
                val progression = root.optDouble("progression", 1.0)
                require(progression.isFinite() && progression in 0.1..10.0) {
                    "progression: число от 0.1 до 10"
                }
                val weeklyAdd = root.optInt("weeklyAdd", 1)
                require(weeklyAdd in 0..MAX_WORKOUT_REPS) {
                    "weeklyAdd: число от 0 до $MAX_WORKOUT_REPS"
                }
                TrainingProgram(TrainingProgram.Mode.TEMPLATE, week, progression, weeklyAdd, week)
            }
        }
    }

    /** Удалить сохранённые максимумы упражнений, которых нет в текущей программе. */
    private fun pruneMaxes() {
        val json = prefs.getString(KEY_MAXES, null) ?: return
        val obj = try {
            org.json.JSONObject(json)
        } catch (e: Exception) {
            return
        }
        val kept = exercises().map { it.key }.toSet()
        val names = obj.names() ?: org.json.JSONArray()
        val stale = (0 until names.length())
            .map { i -> names.getString(i) }
            .filter { it !in kept }
        if (stale.isEmpty()) return
        stale.forEach { obj.remove(it) }
        prefs.edit().putString(KEY_MAXES, obj.toString()).apply()
        maxesCache = null
    }

    /**
     * Валидирует необязательное поле "maxes" импорта: неизвестные упражнения
     * пропускаются, а нечисловые или вне диапазона 1..MAX_WORKOUT_REPS значения
     * бросают IllegalArgumentException — импорт не применяется целиком.
     */
    private fun parseImportedMaxes(json: String, program: TrainingProgram): Map<String, Int> {
        val root = try {
            org.json.JSONObject(json.trim())
        } catch (e: Exception) {
            return emptyMap()
        }
        val imported = root.optJSONObject("maxes") ?: return emptyMap()
        val kept = exerciseKeysOf(program)
        val result = mutableMapOf<String, Int>()
        val names = imported.names() ?: org.json.JSONArray()
        for (i in 0 until names.length()) {
            val key = names.getString(i)
            if (key !in kept) continue
            val value = imported.optInt(key, 0)
            require(value in 1..MAX_WORKOUT_REPS) {
                "maxes.$key: значение $value — должно быть от 1 до $MAX_WORKOUT_REPS"
            }
            result[key] = value
        }
        return result
    }

    private fun exerciseKeysOf(program: TrainingProgram): Set<String> {
        val source = when (program.mode) {
            TrainingProgram.Mode.TEMPLATE -> program.week
            TrainingProgram.Mode.DAYS -> program.days
        }
        return source.filterIsInstance<ProgramDay.Workout>().map { it.exercise.key }.toSet()
    }

    private fun clearWorkoutLogs(editor: android.content.SharedPreferences.Editor) {
        prefs.all.keys
            .filter { it.startsWith(LOG_PREFIX) }
            .forEach { editor.remove(it) }
        repsCache.clear()
    }

    private fun readProgramJson(context: Context): String = try {
        context.assets.open(ASSET_PROGRAM).bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        throw IllegalStateException("Не удалось прочитать $ASSET_PROGRAM из assets", e)
    }

    private companion object {
        const val PREFS_NAME = "push_pull_tracker"
        const val KEY_STREAK_DAYS = "streak_days"
        const val KEY_CURRENT_DAY = "current_day"
        const val KEY_ANCHOR_EPOCH_DAY = "program_anchor_epoch_day"
        const val KEY_LAST_WORKOUT_DAY = "last_workout_epoch_day"
        const val KEY_REST_ACKED = "rest_days_acked"
        const val KEY_PENDING_WORKOUTS = "pending_workout_days"
        /** Тренировочные дни, отмеченные пользователем как пропущенные. */
        const val KEY_SKIPPED_DAYS = "skipped_workout_days"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_THEME_OVERRIDES_LIGHT = "theme_overrides_light"
        const val KEY_THEME_OVERRIDES_DARK = "theme_overrides_dark"
        const val KEY_THEME_TRANSPARENCY = "theme_transparency"
        const val KEY_THEME_DIMMING = "theme_dimming"
        const val KEY_HEIGHT = "profile_height_cm"
        /** Онбординг профиля пройден: рост/вес/пол введены при первом запуске. */
        const val KEY_PROFILE_DONE = "profile_done"
        const val KEY_WEIGHT = "profile_weight_kg"
        const val KEY_WEIGHT_F = "profile_weight_f"
        const val KEY_WEIGHT_D = "profile_weight_d"
        const val KEY_WEIGHT_HISTORY = "weight_history"
        const val KEY_GENDER = "profile_gender"
        const val KEY_PROFILE_LOG = "profile_changes_log"
        const val KEY_MAXES = "maxes"
        const val KEY_CHART_COLORS = "chart_colors"
        const val KEY_CHART_RANGE = "chart_range_days"
        const val KEY_CHART_HIDDEN = "chart_hidden_exercises"
        /** Подписи упражнений, встретившихся в записях: key → title (для кастомных «Другое»). */
        const val KEY_EXERCISE_TITLES = "exercise_titles"
        const val KEY_CHART_WEIGHT = "chart_weight_visible"
        const val KEY_CHART_GRID_H = "chart_grid_h"
        const val KEY_CHART_GRID_V = "chart_grid_v"
        const val KEY_CHART_BG = "chart_bg"
        const val KEY_REMINDERS_ENABLED = "reminders_enabled"
        const val KEY_REMINDER_TIMES = "reminder_times"
        const val KEY_LVLUP_MARK = "lvlup_mark"
        const val KEY_REST_TIMER_ENABLED = "rest_timer_enabled"
        const val KEY_REST_TIMER_SECONDS = "rest_timer_seconds"
        const val KEY_REST_TIMER_SIGNAL = "rest_timer_signal"
        const val KEY_MAX_PUSH = "max_push_ups"
        const val KEY_MAX_PULL = "max_pull_ups"
        const val KEY_ADHOC_WORKOUTS = "adhoc_workouts_count"
        const val KEY_CUSTOM_WEEK = "custom_program_week"
        const val KEY_PROGRAM = "custom_program"
        const val KEY_PUSH_UPS = "push_ups"
        const val KEY_PULL_UPS = "pull_ups"
        /** Шаг силы между уровнями: требования 5, 10, 15, 20, ... */
        const val LEVEL_POWER_STEP = 5
        const val LOG_PREFIX = "log_day_"
        /** pack = push * LOG_PACK + pull; повторений за день заведомо < 100000 */
        const val LOG_PACK = 100000
        const val ASSET_PROGRAM = "program.json"
        // Горизонт программы: 3 года — тренировки и прогноз не упираются в конец колоды
        const val YEAR_LENGTH = 3 * 365
        /** Пользовательский список достижений; отсутствует — используются встроенные. */
        const val KEY_CUSTOM_ACHIEVEMENTS = "custom_achievements"

        /** Слот именованного набора картинок телосложения: man1..man5 / woman1..woman5. */
        val AVATAR_SLOT_REGEX = Regex("^(man|woman)[1-5]$")

        /** Расширения файлов наборов, принятые при импорте. */
        val AVATAR_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

        /** Максимальный размер импортируемого JSON — защита от случайных гигантских вставок. */
        const val MAX_IMPORT_JSON_LENGTH = 500_000

        /** Ограничения кастомного списка достижений. */
        const val MAX_CUSTOM_ACHIEVEMENTS = 100
        const val MAX_ACHIEVEMENT_TARGET = 1_000_000
        /** Запас на ZWJ-эмодзи (👨‍👩‍👧 — 8 UTF-16 символов) с двойным запасом. */
        const val MAX_ACHIEVEMENT_EMOJI_LENGTH = 16

        /** Инструкция по формату достижений — прилагается к экспорту для другой ИИ. */
        val ACHIEVEMENT_INSTRUCTION = """
            Инструкция по формату списка достижений:
            1. JSON: объект {"achievements":[…]} или просто массив достижений […].
            2. Поля достижения:
               - "title" — название (обязательно, до 60 символов).
               - "description" — условие (обязательно, до 140 символов).
               - "metric" — источник прогресса (обязательно): "workouts" — тренировки по программе;
                 "adhoc_workouts" — дополнительные тренировки; "streak" — дни тренировок подряд;
                 "level" — уровень персонажа; "best_max" — лучший рекорд в упражнении (повторений);
                 "max_exercises" — число упражнений с рекордом.
               - "target" — целевое значение (обязательно, целое от 1 до 1000000).
               - "emoji" — значок (необязательно, по умолчанию 🏅).
            3. Поле "current" (текущий прогресс) и весь блок "instruction" при загрузке игнорируются —
               их можно менять и удалять.
            Пример: {"achievements":[{"emoji":"🔥","title":"Железная стена","description":"Заверши 50 тренировок","metric":"workouts","target":50}]}
        """.trimIndent()

        /** Инструкция по формату программы — прилагается к экспорту для другой ИИ. */
        val PROGRAM_INSTRUCTION = """
            Инструкция по форматам программ тренировок:
            1. Недельный шаблон: {"mode":"template","progression":1.05,"weeklyAdd":1,"week":[7 записей, начиная с понедельника]}.
               progression — необязательный множитель: объём недели k = базовый × progression^(k-1); по умолчанию 1.0 (без роста).
               weeklyAdd — необязательное целое: сколько повторов прибавляется к сумме подходов тренировочного дня
               каждую неделю (неделя k получает +weeklyAdd × (k-1)); прибавка раскладывается по подходам поровну по кругу.
               По умолчанию 1; 0 — без аддитивного роста.
            2. Готовая программа: {"mode":"days","days":[n записей]}. После n-го дня программа повторяется по кругу.
            3. Запись тренировочного дня: {"type":"workout","exercise":"ключ","title":"Название","sets":[повторения по подходам]}.
               exercise — уникальный ключ (латиница, подчёркивания), title — понятное название (можно на русском), sets — список целых чисел.
            4. Запись дня отдыха: {"type":"rest"}.
            5. Поле "maxes" — необязательное: {"ключ_упражнения": максимум_повторений}.
               Применяется при загрузке только к упражнениям, присутствующим в программе; можно менять под новые программы.
            6. Поля "instruction" и отсутствующий "maxes" при загрузке игнорируются — их можно менять и удалять.
            Пример: {"mode":"template","progression":1.1,"week":[{"type":"workout","exercise":"push_ups","title":"Отжимания","sets":[8,8,6]},{"type":"rest"}],"maxes":{"push_ups":15}}
        """.trimIndent()
    }
}

/** Результат импорта именованных наборов: загруженные слоты и пропущенные файлы с причинами. */
data class AvatarSlotImport(val imported: List<String>, val skipped: List<String>)

/** Максимальный размер файла фото профиля и наборов (МБ): снимки камер часто весят >10 МБ. */
const val MAX_AVATAR_FILE_MB = 10