package com.fitdev.workout.data

/**
 * Общие ключи SharedPreferences, которые трогает более одного подсистемы
 * репозитория (сброс прогресса, смена программы, миграции максимумов).
 * Ключи одной подсистемы живут в companion-объекте её собственного класса.
 */
internal object TrackerKeys {
    const val PREFS_NAME = "push_pull_tracker"
    const val KEY_STREAK_DAYS = "streak_days"
    const val KEY_CURRENT_DAY = "current_day"
    const val KEY_ANCHOR_EPOCH_DAY = "program_anchor_epoch_day"
    const val KEY_LAST_WORKOUT_DAY = "last_workout_epoch_day"
    const val KEY_REST_ACKED = "rest_days_acked"
    const val KEY_PENDING_WORKOUTS = "pending_workout_days"

    /** Тренировочные дни, отмеченные пользователем как пропущенные. */
    const val KEY_SKIPPED_DAYS = "skipped_workout_days"
    const val KEY_MAXES = "maxes"
    const val KEY_MAX_PUSH = "max_push_ups"
    const val KEY_MAX_PULL = "max_pull_ups"
    /** Целый вес прошлой версии; мигрирует init-блок репозитория в KEY_WEIGHT_F. */
    const val KEY_WEIGHT = "profile_weight_kg"
    const val KEY_WEIGHT_F = "profile_weight_f"

    /** Префикс ключей записей повторений по дням: log_day_1, log_day_2, … */
    const val LOG_PREFIX = "log_day_"

    /** pack = push * LOG_PACK + pull; повторений за день заведомо < 100000 */
    const val LOG_PACK = 100000

    const val KEY_PUSH_UPS = "push_ups"
    const val KEY_PULL_UPS = "pull_ups"
}