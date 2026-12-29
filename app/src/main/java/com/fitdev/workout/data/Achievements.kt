package com.fitdev.workout.data

/**
 * Достижение: эмодзи, название, условие и текущий прогресс к цели.
 * Вычисляется из данных (максимумы, стрик, число тренировок) и не хранится,
 * поэтому сбрасывается вместе с остальными данными при «Сбросить всё».
 */
data class Achievement(
    val emoji: String,
    val title: String,
    val description: String,
    val current: Int,
    val target: Int,
) {
    val unlocked: Boolean get() = current >= target
    val progress: Float
        get() = if (target <= 0) 1f else (current.toFloat() / target).coerceIn(0f, 1f)
}

/**
 * Метрика прогресса кастомного достижения: из какой статистики берётся текущее значение.
 * jsonName — значение поля "metric" в импортируемом JSON.
 */
enum class AchievementMetric(val jsonName: String) {
    WORKOUTS("workouts"),
    ADHOC_WORKOUTS("adhoc_workouts"),
    STREAK("streak"),
    LEVEL("level"),
    BEST_MAX("best_max"),
    MAX_EXERCISE("max_exercise"),
    MAX_EXERCISES("max_exercises"),
}

/**
 * Статистика для расчёта прогресса достижений — снимается в момент отрисовки профиля.
 * [maxes] — рекорды по ключам упражнений (источник метрики max_exercise).
 */
data class AchievementStats(
    val workoutsCount: Int,
    val streakDays: Int,
    val adhocWorkoutsCount: Int,
    val level: Int,
    val bestMax: Int,
    val exercisesWithMax: Int,
    val maxes: Map<String, Int>,
)

/**
 * Описание достижения: то, что можно загрузить из JSON и сохранить.
 * Прогресс (current) вычисляется из [AchievementStats] и не хранится в описании.
 * [exerciseKey] — ключ упражнения для метрики max_exercise (у остальных метрик null).
 */
data class AchievementDef(
    val emoji: String,
    val title: String,
    val description: String,
    val metric: AchievementMetric,
    val target: Int,
    val exerciseKey: String? = null,
) {
    fun current(stats: AchievementStats): Int = when (metric) {
        AchievementMetric.WORKOUTS -> stats.workoutsCount
        AchievementMetric.ADHOC_WORKOUTS -> stats.adhocWorkoutsCount
        AchievementMetric.STREAK -> stats.streakDays
        AchievementMetric.LEVEL -> stats.level
        AchievementMetric.BEST_MAX -> stats.bestMax
        AchievementMetric.MAX_EXERCISE -> stats.maxes[exerciseKey] ?: 0
        AchievementMetric.MAX_EXERCISES -> stats.exercisesWithMax
    }

    fun toAchievement(stats: AchievementStats): Achievement =
        Achievement(emoji, title, description, current(stats), target)
}

/** Максимальная длина названия и условия кастомного достижения. */
const val MAX_ACHIEVEMENT_TITLE = 60
const val MAX_ACHIEVEMENT_DESCRIPTION = 140

/** Встроенный список достижений в духе Warhammer 40,000 — заменяется кастомным из JSON. */
val DEFAULT_ACHIEVEMENTS: List<AchievementDef> = listOf(
    // Тренировки по программе (лестница 1–100)
    AchievementDef("🔥", "Первая кровь", "Заверши первую тренировку.", AchievementMetric.WORKOUTS, 1),
    AchievementDef("⚔️", "Во имя Императора!", "Заверши 10 тренировок.", AchievementMetric.WORKOUTS, 10),
    AchievementDef("🛡️", "Несгибаемая воля", "Заверши 25 тренировок.", AchievementMetric.WORKOUTS, 25),
    AchievementDef("💀", "Смерть еретикам!", "Заверши 50 тренировок.", AchievementMetric.WORKOUTS, 50),
    AchievementDef("👑", "Ангел Императора", "Заверши 100 тренировок.", AchievementMetric.WORKOUTS, 100),
    // Рекорды в подтягиваниях
    AchievementDef("🦅", "Первые крылья", "Выполни первое чистое подтягивание.", AchievementMetric.MAX_EXERCISE, 1, exerciseKey = "pull_ups"),
    AchievementDef("⚡", "Гнев Астартес", "Выполни 5 чистых подтягиваний за подход.", AchievementMetric.MAX_EXERCISE, 5, exerciseKey = "pull_ups"),
    AchievementDef("🏆", "Генетор силы", "Выполни 10 чистых подтягиваний за подход.", AchievementMetric.MAX_EXERCISE, 10, exerciseKey = "pull_ups"),
    // Рекорды в отжиманиях
    AchievementDef("💪", "Кулак Императора", "Выполни 10 чистых отжиманий за подход.", AchievementMetric.MAX_EXERCISE, 10, exerciseKey = "push_ups"),
    AchievementDef("🔥", "Железная грудь", "Выполни 20 чистых отжиманий за подход.", AchievementMetric.MAX_EXERCISE, 20, exerciseKey = "push_ups"),
    AchievementDef("☠️", "Истребитель демонов", "Выполни 30 чистых отжиманий за подход.", AchievementMetric.MAX_EXERCISE, 30, exerciseKey = "push_ups"),
    // Стрик
    AchievementDef("📜", "Кодекс Астартес", "Тренируйся 7 дней по графику, не пропуская запланированные занятия.", AchievementMetric.STREAK, 7),
    // Тренировки по графику (продолжение лестницы)
    AchievementDef("🩸", "Цена дисциплины", "Заверши 30 тренировок по графику.", AchievementMetric.WORKOUTS, 30),
    AchievementDef("🌌", "Защитник Терры", "Заверши 90 тренировок.", AchievementMetric.WORKOUTS, 90),
)

/** Собрать список достижений с текущим прогрессом по описаниям [defs]. */
fun buildAchievements(defs: List<AchievementDef>, stats: AchievementStats): List<Achievement> =
    defs.map { it.toAchievement(stats) }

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
         "max_exercise" — рекорд в конкретном упражнении;
         "max_exercises" — число упражнений с рекордом.
       - "exercise" — ключ упражнения из программы (обязателен для "max_exercise",
         например "pull_ups"; если ключа в программе нет, прогресс всегда 0).
       - "target" — целевое значение (обязательно, целое от 1 до 1000000).
       - "emoji" — значок (необязательно, по умолчанию 🏅).
    3. Поле "current" (текущий прогресс) и весь блок "instruction" при загрузке игнорируются —
       их можно менять и удалять.
    Пример: {"achievements":[{"emoji":"🔥","title":"Железная стена","description":"Заверши 50 тренировок","metric":"workouts","target":50},
    {"emoji":"🦅","title":"Первые крылья","description":"Выполни 5 подтягиваний за подход","metric":"max_exercise","exercise":"pull_ups","target":5}]}
""".trimIndent()

/** [AchievementDef] как JSON-объект для экспорта и повторного импорта. */
internal fun defToJson(def: AchievementDef): org.json.JSONObject =
    org.json.JSONObject()
        .put("emoji", def.emoji)
        .put("title", def.title)
        .put("description", def.description)
        .put("metric", def.metric.jsonName)
        .apply { def.exerciseKey?.let { put("exercise", it) } }
        .put("target", def.target)

/** Разбирает и валидирует JSON достижений; кидает IllegalArgumentException при невалидном. */
internal fun parseAchievements(json: String): List<AchievementDef> {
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
        // Ключ упражнения обязателен только для max_exercise: прогресс берётся
        // из рекорда конкретного упражнения, а не лучшего в любом
        val exerciseKey = if (metric == AchievementMetric.MAX_EXERCISE) {
            val key = o.optString("exercise").trim()
            require(key.isNotEmpty()) {
                "«$title»: для метрики \"max_exercise\" обязательно поле \"exercise\" " +
                    "(ключ упражнения из программы)"
            }
            require(key.matches(EXERCISE_KEY_REGEX)) {
                "«$title»: ключ упражнения «$key» некорректен — " +
                    "буквы, цифры, _ и -, до 40 символов"
            }
            key
        } else null
        val target = o.optInt("target", 0)
        require(target in 1..MAX_ACHIEVEMENT_TARGET) {
            "«$title»: \"target\" должен быть целым числом от 1 до $MAX_ACHIEVEMENT_TARGET"
        }
        val emoji = o.optString("emoji").trim().ifEmpty { "🏅" }
        require(emoji.length <= MAX_ACHIEVEMENT_EMOJI_LENGTH) {
            "«$title»: поле \"emoji\" слишком длинное"
        }
        AchievementDef(emoji, title, description, metric, target, exerciseKey)
    }
}