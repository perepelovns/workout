package com.fitdev.workout.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.fitdev.workout.notify.AchievementNotifier
import com.fitdev.workout.notify.LevelUpNotifier

/** Режимы темы: SYSTEM следует за устройством, LIGHT/DARK задают палитру явно. */
object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
}

class TrackerRepository(context: Context) {

    private val appContext = context
    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Дневные записи тренировок; владеет кэшем разобранных записей.
     * Объявлен ПЕРЕД init: Kotlin исполняет инициализацию свойств сверху вниз,
     * а init → syncWithCalendar → repsForDay требует уже созданный стор.
     * Колбэк removeSkippedDay срабатывает только после инициализации календаря.
     */
    private val workoutLogs = WorkoutLogStore(appContext) { day -> calendar.removeSkippedDay(day) }

    /** Хранилище программы: загрузка сохранённой или дефолтной из assets. */
    private val programStore = ProgramStore(appContext)

    /** Активная программа: недельный шаблон с коэффициентом или готовый список дней. */
    var program: TrainingProgram = programStore.load()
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

    fun dayFor(dayNumber: Int): ProgramDay = computeDayFor(program, dayNumber)

    /**
     * Календарь и серия хранятся отдельно; объявлен ПЕРЕД init: init →
     * syncWithCalendar требует уже созданный стор. Колода (dayFor, repsForDay)
     * передаётся лямбдами и вызывается только после полной инициализации.
     */
    private val calendar = CalendarStore(appContext, { day -> dayFor(day) }, { day -> repsForDay(day) })

    /** Сколько дней пользователь тренируется (стрик). */
    var streakDays: Int
        get() = calendar.streakDays
        set(value) { calendar.streakDays = value }

    /** Номер текущего дня программы (1-based). */
    var currentDayNumber: Int
        get() = calendar.currentDayNumber
        set(value) { calendar.currentDayNumber = value }

    /** Эпохальный день календаря устройства, на который активен текущий день программы. */
    private var anchorEpochDay: Long
        get() = calendar.anchorEpochDay
        set(value) { calendar.anchorEpochDay = value }

    init {
        // Миграция целого веса прошлых версий в дробный ключ
        prefs.getInt(TrackerKeys.KEY_WEIGHT, -1).takeIf { it in 1..999 }?.let { legacy ->
            prefs.edit().putFloat(TrackerKeys.KEY_WEIGHT_F, legacy.toFloat()).remove(TrackerKeys.KEY_WEIGHT).apply()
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
    fun syncWithCalendar() = calendar.syncWithCalendar()

    /**
     * Отметить тренировку выполненной. День программы не сдвигается: сегодняшний
     * день остаётся сегодняшним, повторения суммируются с основными (см. logWorkout),
     * а серия растёт один раз за календарный день.
     */
    fun completeWorkout() = calendar.completeWorkout()

    /**
     * День отдыха завершён: помечаем его засчитанным. Программа не сдвигается —
     * завтрашний день станет сегодняшним автоматически при следующем syncWithCalendar.
     */
    fun skipDay() = calendar.skipDay()

    /** Отметить день отдыха [dayNumber] засчитанным. */
    fun ackRestDay(dayNumber: Int) = calendar.ackRestDay(dayNumber)

    /** День отдыха [dayNumber] уже засчитан? */
    fun isRestDayAcked(dayNumber: Int): Boolean = calendar.isRestDayAcked(dayNumber)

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
        val beforeStats = achievementStats()
        val before = level()
        if (targetDay > currentDayNumber) {
            val skipped = calendar.skippedDaysSet()
            val rests = mutableListOf<Int>()
            for (day in currentDayNumber until targetDay) {
                when (val programDay = dayFor(day)) {
                    is ProgramDay.Rest -> rests += day
                    // Явно пропущенные и уже записанные дни остаются как есть
                    is ProgramDay.Workout ->
                        if (day !in skipped && repsForDay(day).isEmpty()) {
                            workoutLogs.writeWorkoutLog(day, programDay.exercise, programDay.totalReps)
                        }
                }
            }
            if (rests.isNotEmpty()) calendar.saveRestAcked(rests)
            // Все прошедшие дни закрыты промоткой — вопросы «Тренил?» больше не актуальны
            calendar.closePendingWorkouts()
        }
        currentDayNumber = targetDay
        // Инвариант: сегодняшний день программы — сегодняшняя дата календаря
        anchorEpochDay = java.time.LocalDate.now().toEpochDay()
        calendar.recalcStreak()
        celebrate(beforeStats, before)
    }

    // --- Пропуски тренировочных дней ---

    /** День [dayNumber] отмечен как пропущенный? */
    fun isDaySkipped(dayNumber: Int): Boolean = calendar.isDaySkipped(dayNumber)

    /**
     * Отметить тренировочный день пропущенным: повторения не записываются,
     * день больше не спрашивается в «Тренил?», серия пересчитывается от истории —
     * пропущенная тренировка её обрывает.
     */
    fun skipWorkoutDay(dayNumber: Int) = calendar.skipWorkoutDay(dayNumber)

    // --- Неотвеченные тренировочные дни («Тренил?» при открытии) ---

    /** Тренировочные дни, прошедшие без отметок: спрашиваем пользователя. */
    fun pendingWorkoutDays(): List<Int> = calendar.pendingWorkoutDays()

    /**
     * Ответ пользователя о прошедшем тренировочном дне: «Тренил» — записываем
     * повторения по плану и засчитываем день, «Не тренил» — день пропущен.
     * После ответа серия пересчитывается от истории.
     */
    fun resolvePendingWorkout(dayNumber: Int, trained: Boolean) {
        val beforeStats = achievementStats()
        val before = level()
        if (trained) {
            val day = dayFor(dayNumber)
            if (day is ProgramDay.Workout) {
                workoutLogs.writeWorkoutLog(dayNumber, day.exercise, day.totalReps)
            }
        } else {
            // «Не тренил» — день официально пропущен: метка и пересчёт серии
            calendar.saveSkippedDays(listOf(dayNumber))
        }
        calendar.removePendingWorkout(dayNumber)
        calendar.recalcStreak()
        celebrate(beforeStats, before)
    }

    /** День программы [dayNumber] (1-based) — сегодняшний? */
    fun isDayToday(dayNumber: Int): Boolean = calendar.isDayToday(dayNumber)

    /** Дата календаря устройства для дня программы [dayNumber] (1-based). */
    fun dateFor(dayNumber: Int): java.time.LocalDate = calendar.dateFor(dayNumber)

    // --- Тема ---

    private val theme = ThemeStore(appContext)

    /** Режим темы: системная, светлая или тёмная. */
    var themeMode: String
        get() = theme.mode
        set(value) { theme.mode = value }

    /** Собрать текущее оформление целиком: оверрайды светлой и тёмной темы + прозрачность и затемнение. */
    fun themeCustomization(): ThemeCustomization = theme.customization()

    /** Переопределить цвет роли [roleKey] в теме (светлой при [dark]=false, тёмной при true). */
    fun setThemeColorOverride(dark: Boolean, roleKey: String, argb: Int) =
        theme.setColorOverride(dark, roleKey, argb)

    /** Убрать все переопределения цвета у одной темы — она возвращается к базовой палитре. */
    fun clearThemeColors(dark: Boolean) = theme.clearColors(dark)

    /** Полный сброс оформления: обе темы + прозрачность и затемнение к значениям по умолчанию. */
    fun resetThemeAppearance() = theme.resetAppearance()

    /** Глобальная прозрачность фонов/контейнеров: 1f — плотные, 0f — прозрачные. */
    var themeTransparency: Float
        get() = theme.transparency
        set(value) { theme.transparency = value }

    /** Глобальное затемнение фонов/контейнеров: 0f — без изменений, 1f — в чёрный. */
    var themeDimming: Float
        get() = theme.dimming
        set(value) { theme.dimming = value }

    // --- История тренировок для статистики ---

    /** Записать фактически сделанные повторения за день по ключу упражнения. */
    fun logWorkout(dayNumber: Int, exercise: ExerciseDef, reps: Int) {
        val beforeStats = achievementStats()
        val before = level()
        workoutLogs.writeWorkoutLog(dayNumber, exercise, reps)
        // Новый выполненный день даёт +1 силы: проверить, не вырос ли уровень
        celebrate(beforeStats, before)
    }

    /**
     * Празднование после изменения статистики: если уровень вырос — ставим метку
     * поздравления и отправляем уведомление; сообщаем о новых достижениях.
     * Оба уведомления отключаются в настройках профиля.
     * [beforeStats]/[beforeLevel] — снимки до изменения.
     */
    private fun celebrate(beforeStats: AchievementStats, beforeLevel: Int) {
        val after = level()
        if (after > beforeLevel) {
            lvlupMark = after
            // Уведомления — best effort: сбой показа не должен отменять
            // уже применённое изменение статистики
            if (levelUpNotificationsEnabled) {
                runCatching { LevelUpNotifier.notify(appContext, after) }
            }
        }
        if (!achievementNotificationsEnabled) return
        val defs = achievementDefs()
        val beforeUnlocked = defs
            .filter { it.current(beforeStats) >= it.target }
            .mapTo(mutableSetOf()) { it.title }
        val afterStats = achievementStats()
        val newly = defs.filter {
            it.current(afterStats) >= it.target && it.title !in beforeUnlocked
        }
        if (newly.isNotEmpty()) {
            runCatching { AchievementNotifier.notify(appContext, newly.map { "${it.emoji} ${it.title}" }) }
        }
    }

    /**
     * Запись в уже прошедший день («Изменить» на карточке): повторения суммируются
     * с записями этого дня, метка пропуска снимается, серия пересчитывается от истории.
     */
    fun logWorkoutToDay(dayNumber: Int, exercise: ExerciseDef, reps: Int) {
        val beforeStats = achievementStats()
        val before = level()
        workoutLogs.writeWorkoutLog(dayNumber, exercise, reps)
        calendar.recalcStreak()
        celebrate(beforeStats, before)
    }

    /** Все сохранённые подписи упражнений: key → title (используется графиком для кастомных). */
    fun loggedExerciseTitles(): Map<String, String> = workoutLogs.loggedExerciseTitles()

    /** Единая карта названий упражнений: программа приоритетнее сохранённых подписей. */
    fun exerciseTitleMap(): Map<String, String> =
        loggedExerciseTitles() + exercises().associate { it.key to it.title }

    /** Повторения за день: ключ упражнения — количество. Старый упакованный int мигрирует. */
    fun repsForDay(dayNumber: Int): Map<String, Int> = workoutLogs.repsForDay(dayNumber)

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

    /** Запросы графиков и выгрузка статистики; состояние читают из репозитория. */
    private val statsReport = StatsReport(this)

    /**
     * Дни с записями за последние [days] дней программы: сюда попадают и дни
     * отдыха с внеплановой тренировкой. Дни без записей в график не идут,
     * чтобы он не проваливался в нули.
     */
    fun statsFor(days: Int): List<DayStat> = statsReport.statsFor(days)

    /**
     * План программы на ближайшие календарные дни: дата — плановые повторения
     * по ключу упражнения. Дни отдыха в карту не попадают.
     */
    fun plannedForecast(from: java.time.LocalDate, count: Int): Map<java.time.LocalDate, Map<String, Int>> =
        statsReport.plannedForecast(from, count)

    /**
     * Выгрузка всей статистики одним JSON: профиль, максимумы, история веса
     * и записи по дням за всю текущую программу. Даты в ISO-формате.
     */
    fun statsExportJson(): String = statsReport.exportJson()

    /**
     * Выгрузка всей статистики в CSV: секции «profile», «maxes», «weight_history», «days»,
     * разделённые пустой строкой. Значения с запятыми или кавычками заключаются в кавычки.
     */
    fun statsExportCsv(): String = statsReport.exportCsv()

    // --- Напоминания о тренировке ---

    private val reminders = ReminderStore(appContext)

    /** Главный переключатель напоминаний: выключен — будильники не ставятся. */
    var remindersEnabled: Boolean
        get() = reminders.enabled
        set(value) { reminders.enabled = value }

    /** Времена напоминаний в формате "HH:mm", отсортированные и без дублей. */
    fun reminderTimes(): List<String> = reminders.times()

    fun setReminderTimes(times: List<String>) = reminders.setTimes(times)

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

    private val restTimer = RestTimerStore(appContext)

    /** Есть ли пауза между подходами; по умолчанию таймер включён. */
    var restTimerEnabled: Boolean
        get() = restTimer.enabled
        set(value) { restTimer.enabled = value }

    /** Длительность паузы между подходами в секундах; 0 — пауза мгновенная. */
    var restTimerSeconds: Int
        get() = restTimer.seconds
        set(value) { restTimer.seconds = value }

    /** Сигнал по окончании паузы: звук / вибрация / тишина. */
    var restTimerEndSignal: String
        get() = restTimer.endSignal
        set(value) { restTimer.endSignal = value }

    // --- Уведомления ---

    /** Уведомления о повышении уровня: вкл/выкл. */
    var levelUpNotificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_LVLUP_NOTIFS, true)
        set(value) = prefs.edit().putBoolean(KEY_LVLUP_NOTIFS, value).apply()

    /** Уведомления о новых достижениях: вкл/выкл. */
    var achievementNotificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_ACHIEVEMENT_NOTIFS, true)
        set(value) = prefs.edit().putBoolean(KEY_ACHIEVEMENT_NOTIFS, value).apply()

    // --- Своё фото профиля и именованные наборы картинок (man1..man5 / woman1..woman5) ---

    private val avatars = AvatarStore(appContext)

    /** Установлено ли своё фото вместо картинки телосложения. */
    val hasCustomAvatar: Boolean get() = avatars.hasCustomAvatar

    /** Сохранённая фотография как Bitmap для отрисовки; null — если фото нет. */
    fun customAvatarBitmap(): Bitmap? = avatars.customAvatarBitmap()

    /**
     * Сохраняет выбранную фотографию как аватар: ужимает до 512 px по большой стороне
     * и пишет JPEG. После этого вместо картинки телосложения показывается она.
     */
    fun setCustomAvatar(uri: Uri) = avatars.setCustomAvatar(uri)

    /** Удаляет своё фото: профиль возвращается к картинке телосложения. */
    fun clearCustomAvatar() = avatars.clearCustomAvatar()

    /**
     * Загружает именованные наборы: имя файла — слот (man3.jpg → man3, woman1.png → woman1).
     * Файлы с другими именами, больше [MAX_AVATAR_FILE_MB] МБ или битые пропускаются.
     */
    fun importAvatarSlots(uris: List<Uri>): AvatarSlotImport = avatars.importAvatarSlots(uris)

    /** Загруженные слоты наборов, отсортированные: man1, man2, …, woman5. */
    fun avatarSlots(): List<String> = avatars.avatarSlots()

    /** Картинка слота как Bitmap; null — если слот не загружен или файл повреждён. */
    fun avatarSlotBitmap(slot: String): Bitmap? = avatars.avatarSlotBitmap(slot)

    /** Удаляет все именованные наборы: зоны возвращаются к дефолтным картинкам. */
    fun clearAvatarSlots() = avatars.clearAvatarSlots()

    // --- Настройки отображения графика (общие для маленького и полного экранов) ---

    private val chartSettings = ChartSettingsStore(appContext)

    /** Пользовательские цвета линий графика: ключ упражнения — индекс в палитре. */
    fun chartColors(): Map<String, Int> = chartSettings.colors()

    fun setChartColor(exerciseKey: String, paletteIndex: Int) = chartSettings.setColor(exerciseKey, paletteIndex)

    /** Период графика, дней; общий для маленького и полного экранов статистики. */
    var chartRangeDays: Int
        get() = chartSettings.rangeDays
        set(value) { chartSettings.rangeDays = value }

    /** Упражнения, скрытые с графика. */
    fun chartHiddenExercises(): Set<String> = chartSettings.hiddenExercises()

    fun setChartHiddenExercises(keys: Set<String>) = chartSettings.setHiddenExercises(keys)

    /** Показывать линию веса на графике. */
    var chartWeightVisible: Boolean
        get() = chartSettings.weightVisible
        set(value) { chartSettings.weightVisible = value }

    /** Горизонтальная сетка графика. */
    var chartGridH: Boolean
        get() = chartSettings.gridH
        set(value) { chartSettings.gridH = value }

    /** Вертикальная сетка графика. */
    var chartGridV: Boolean
        get() = chartSettings.gridV
        set(value) { chartSettings.gridV = value }

    /** Индекс варианта фона графика в CHART_BACKGROUNDS (0 — обычный). */
    var chartBackground: Int
        get() = chartSettings.background
        set(value) { chartSettings.background = value }

    /** Замеры веса за последние [days] дней: дата — килограммы. */
    fun weightInRange(days: Int): List<Pair<java.time.LocalDate, Double>> = profile.weightInRange(days)

    // --- RPG-прогресс ---

    /** Хранилище максимумов: владеет кэшем JSON и миграцией старых ключей рекордов. */
    private val maxesStore = MaxesStore(appContext)

    /** Максимумы по всем упражнениям: ключ — значение. */
    fun maxes(): Map<String, Int> = maxesStore.all()

    fun maxFor(exerciseKey: String): Int = maxesStore.get(exerciseKey)

    /** RPG-счётчики: сила и уровень считаются из данных репозитория, доп. тренировки — во сторе. */
    private val rpg = RpgStore(
        appContext,
        { key -> maxFor(key) },
        { exercises() },
        { day -> workoutLogs.hasLoggedReps(day) },
        YEAR_LENGTH
    )

    /** Число выполненных тренировок: дни, в которых записано хотя бы одно повторение. */
    val workoutsCount: Int get() = rpg.workoutsCount

    /** Сила персонажа: сумма максимумов плюс число выполненных тренировок. */
    val power: Int get() = rpg.power

    /** Сколько силы нужно для уровня [level]; каждый уровень стоит фиксированный шаг силы. */
    fun powerRequired(level: Int): Int = rpg.powerRequired(level)

    /** Число завершённых дополнительных (вне программы) тренировок — для достижений. */
    val adhocWorkoutsCount: Int get() = rpg.adhocWorkoutsCount

    /** Засчитать одну завершённую дополнительную тренировку. */
    fun registerAdhocWorkout() {
        val beforeStats = achievementStats()
        val before = level()
        rpg.registerAdhocWorkout()
        celebrate(beforeStats, before)
    }

    /** RPG-уровень: наибольший уровень, порог силы которого достигнут. */
    fun level(): Int = rpg.level()

    // --- Профиль ---

    /** Хранилище профиля: рост/вес/пол, история замеров и журнал изменений. */
    private val profile = ProfileStore(appContext)

    var heightCm: Int
        get() = profile.heightCm
        set(value) { profile.heightCm = value }

    /** Вес в килограммах, дробный: 74.5. Хранится как строка (double), чтобы не терять точность. */
    var weightKg: Double
        get() = profile.weightKg
        set(value) { profile.weightKg = value }

    var gender: Gender
        get() = profile.gender
        set(value) { profile.gender = value }

    /** Онбординг при первом запуске пройден? Пока нет — показываем диалог роста/веса/пола. */
    var profileDone: Boolean
        get() = profile.profileDone
        set(value) { profile.profileDone = value }

    // --- Изменения профиля ---

    fun updateHeight(value: Int) {
        profile.updateHeight(value)
    }

    fun updateWeight(value: Double) {
        profile.updateWeight(value)
    }

    /** История замеров веса: момент времени — килограммы, от старых к новым. */
    fun weightHistory(): List<Pair<Long, Double>> = profile.weightHistory()

    /**
     * Тренд веса к предыдущему замеру: 1 — вес вырос (стрелка вверх),
     * -1 — снизился (стрелка вниз), 0 — замер меньше двух или без изменений.
     */
    fun weightTrend(): Int = profile.weightTrend()

    fun updateGender(value: Gender) {
        profile.updateGender(value)
    }

    fun updateMax(exercise: ExerciseDef, value: Int) {
        val current = maxFor(exercise.key)
        if (value == current) return
        val beforeStats = achievementStats()
        val before = level()
        profile.logChange("Максимум: ${exercise.title}", "$current", "$value")
        maxesStore.set(exercise.key, value)
        celebrate(beforeStats, before)
    }

    /** История изменений профиля, свежие сверху. */
    fun profileChanges(): List<ProfileChange> = profile.changes()

    /**
     * Сброс всего: стрик, день программы, якорь даты, уровень, рекорды,
     * история повторений, профиль (вес, рост, пол), история веса и журнал изменений.
     */
    fun resetAllProgress() {
        val editor = prefs.edit()
        calendar.clear(editor)
        editor.remove(TrackerKeys.KEY_MAXES)
        editor.remove(TrackerKeys.KEY_MAX_PUSH)
        editor.remove(TrackerKeys.KEY_MAX_PULL)
        rpg.clearAdhoc(editor)
        editor.remove(TrackerKeys.KEY_WEIGHT)
        editor.remove(TrackerKeys.KEY_WEIGHT_F)
        profile.clear(editor)
        workoutLogs.clearWorkoutLogs(editor)
        editor.apply()
        maxesStore.invalidate()
    }

    // --- Достижения ---

    /** Хранилище пользовательского списка достижений. */
    private val achievements = AchievementStore(appContext)

    /** Снимок статистики для расчёта прогресса достижений. */
    fun achievementStats(): AchievementStats {
        val maxesMap = maxes()
        return AchievementStats(
            workoutsCount = workoutsCount,
            streakDays = streakDays,
            adhocWorkoutsCount = adhocWorkoutsCount,
            level = level(),
            bestMax = maxesMap.values.maxOrNull() ?: 0,
            exercisesWithMax = maxesMap.values.count { it > 0 },
            maxes = maxesMap
        )
    }

    /** Пользовательский список достижений; null — использовать встроенный. Битый JSON считается отсутствием. */
    fun customAchievements(): List<AchievementDef>? = achievements.custom()

    /** Активный список достижений: пользовательский, если загружен, иначе встроенный. */
    fun achievementDefs(): List<AchievementDef> = achievements.defs()

    /** Загрузить пользовательский список достижений из JSON (см. AchievementStore.import). */
    fun importAchievements(json: String) = achievements.import(json)

    /** Убрать пользовательский список — вернуть встроенные достижения. */
    fun resetAchievementList() = achievements.reset()

    /** JSON текущего списка достижений с прогрессом и инструкцией формата (см. AchievementStore.exportJson). */
    fun exportAchievementsJson(): String = achievements.exportJson(achievementStats())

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
            maxesStore.replace(importedMaxes)
        }
    }

    /**
     * Вернуть исходную программу из assets; статистика, чужие максимумы
     * и прогресс (день 1, стрик) сбрасываются.
     */
    fun resetProgram() {
        applyProgram(programStore.defaultProgram())
    }

    /**
     * JSON текущей программы с инструкцией в поле "instruction" и максимумом в "maxes" —
     * образец для другой ИИ; такой же JSON можно загрузить обратно через importProgram.
     */
    fun exportProgramJson(): String = programExportJson(program, maxes())

    private fun applyProgram(next: TrainingProgram) {
        val editor = prefs.edit()
        programStore.save(editor, next.toJson())
        calendar.clear(editor)
        workoutLogs.clearWorkoutLogs(editor)
        editor.apply()
        // Новая программа — прогресс с нуля: день 1, серии нет, якорь на сегодня
        currentDayNumber = 1
        streakDays = 0
        anchorEpochDay = java.time.LocalDate.now().toEpochDay()
        program = next
        days = List(YEAR_LENGTH) { dayFor(it + 1) }
        pruneMaxes()
    }

    /** Удалить сохранённые максимумы упражнений, которых нет в текущей программе. */
    private fun pruneMaxes() {
        maxesStore.prune(exercises().map { it.key }.toSet())
    }

    private companion object {
        const val KEY_LVLUP_MARK = "lvlup_mark"
        /** Уведомления о повышении уровня; по умолчанию включены. */
        const val KEY_LVLUP_NOTIFS = "lvlup_notifications_enabled"
        /** Уведомления о новых достижениях; по умолчанию включены. */
        const val KEY_ACHIEVEMENT_NOTIFS = "achievement_notifications_enabled"
        // Горизонт программы: 3 года — тренировки и прогноз не упираются в конец колоды
        const val YEAR_LENGTH = 3 * 365
    }
}