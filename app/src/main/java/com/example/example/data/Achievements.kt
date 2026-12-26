package com.example.example.data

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
    MAX_EXERCISES("max_exercises"),
}

/** Статистика для расчёта прогресса достижений — снимается в момент отрисовки профиля. */
data class AchievementStats(
    val workoutsCount: Int,
    val streakDays: Int,
    val adhocWorkoutsCount: Int,
    val level: Int,
    val bestMax: Int,
    val exercisesWithMax: Int,
)

/**
 * Описание достижения: то, что можно загрузить из JSON и сохранить.
 * Прогресс (current) вычисляется из [AchievementStats] и не хранится в описании.
 */
data class AchievementDef(
    val emoji: String,
    val title: String,
    val description: String,
    val metric: AchievementMetric,
    val target: Int,
) {
    fun current(stats: AchievementStats): Int = when (metric) {
        AchievementMetric.WORKOUTS -> stats.workoutsCount
        AchievementMetric.ADHOC_WORKOUTS -> stats.adhocWorkoutsCount
        AchievementMetric.STREAK -> stats.streakDays
        AchievementMetric.LEVEL -> stats.level
        AchievementMetric.BEST_MAX -> stats.bestMax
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
    // Стрик: дни подряд
    AchievementDef("🔥", "Первая кровь", "Заверши первую тренировку", AchievementMetric.WORKOUTS, 1),
    AchievementDef("🔥", "Кадия стоит", "Тренируйся 7 дней подряд", AchievementMetric.STREAK, 7),
    AchievementDef("🔥", "Сталь Армагеддона", "Тренируйся 30 дней подряд", AchievementMetric.STREAK, 30),
    AchievementDef("🔥", "Несокрушимый", "Тренируйся 100 дней подряд", AchievementMetric.STREAK, 100),
    AchievementDef("🔥", "Тысячелетний механизм", "Тренируйся 365 дней подряд", AchievementMetric.STREAK, 365),
    // Тренировки
    AchievementDef("💪", "Отряд скворн", "Заверши 10 тренировок", AchievementMetric.WORKOUTS, 10),
    AchievementDef("💪", "Расходка получена", "Заверши 25 тренировок", AchievementMetric.WORKOUTS, 25),
    AchievementDef("💪", "За Империум!", "Заверши 50 тренировок", AchievementMetric.WORKOUTS, 50),
    AchievementDef("💪", "Гнев Администратума", "Заверши 100 тренировок", AchievementMetric.WORKOUTS, 100),
    AchievementDef("💪", "Железно внутри", "Заверши 250 тренировок", AchievementMetric.WORKOUTS, 250),
    // Дополнительные тренировки
    AchievementDef("🎲", "Добытое снаряжение", "Заверши 1 дополнительную тренировку", AchievementMetric.ADHOC_WORKOUTS, 1),
    AchievementDef("🎲", "Мародёр", "Заверши 10 дополнительных тренировок", AchievementMetric.ADHOC_WORKOUTS, 10),
    AchievementDef("🎲", "Адептус Механикус", "Заверши 25 дополнительных тренировок", AchievementMetric.ADHOC_WORKOUTS, 25),
    AchievementDef("🎲", "Механикус-дебилиус", "Заверши 50 дополнительных тренировок", AchievementMetric.ADHOC_WORKOUTS, 50),
    // Максимумы
    AchievementDef("🏆", "Десятый легион", "Поставь рекорд 10+ повторений в любом упражнении", AchievementMetric.BEST_MAX, 10),
    AchievementDef("🏆", "Ритуал войны", "Поставь рекорд 25+ повторений в любом упражнении", AchievementMetric.BEST_MAX, 25),
    AchievementDef("🏆", "Полсотни легионов", "Поставь рекорд 50+ повторений в любом упражнении", AchievementMetric.BEST_MAX, 50),
    AchievementDef("🏆", "Шаг титана", "Поставь рекорд 100+ повторений в любом упражнении", AchievementMetric.BEST_MAX, 100),
    AchievementDef("🏆", "Мощь богомашины", "Поставь рекорд 200+ повторений в любом упражнении", AchievementMetric.BEST_MAX, 200),
    AchievementDef("🧠", "Мастер-кузнец", "Поставь рекорды в 3 разных упражнениях", AchievementMetric.MAX_EXERCISES, 3),
    AchievementDef("🧠", "Стратегос", "Поставь рекорды в 5 разных упражнениях", AchievementMetric.MAX_EXERCISES, 5),
    // Уровень
    AchievementDef("⭐", "Послушник", "Достигни 3 уровня", AchievementMetric.LEVEL, 3),
    AchievementDef("⭐", "Брат-десантник", "Достигни 5 уровня", AchievementMetric.LEVEL, 5),
    AchievementDef("⭐", "Магистр ордена", "Достигни 10 уровня", AchievementMetric.LEVEL, 10),
    AchievementDef("⭐", "Живой святой", "Достигни 15 уровня", AchievementMetric.LEVEL, 15),
)

/** Собрать список достижений с текущим прогрессом по описаниям [defs]. */
fun buildAchievements(defs: List<AchievementDef>, stats: AchievementStats): List<Achievement> =
    defs.map { it.toAchievement(stats) }
