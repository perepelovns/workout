package com.fitdev.workout.data

import android.content.Context

/**
 * Дневные записи тренировок: ключ log_day_N хранит карту ключ упражнения → повторения.
 * Владеет кэшем разобранных записей и подписями упражнений для графика.
 */
internal class WorkoutLogStore(
    context: Context,
    private val onWorkoutLogged: (Int) -> Unit,
) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Кэш разобранных записей по дням; инвалидируется точкой записи логов. */
    private val repsCache = HashMap<Int, Map<String, Int>>()

    /** Повторения за день: ключ упражнения — количество. Старый упакованный int мигрирует. */
    fun repsForDay(dayNumber: Int): Map<String, Int> = repsCache.getOrPut(dayNumber) {
        val prefKey = "${TrackerKeys.LOG_PREFIX}$dayNumber"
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
            is Int -> mapOf(TrackerKeys.KEY_PUSH_UPS to stored / TrackerKeys.LOG_PACK,
                TrackerKeys.KEY_PULL_UPS to stored % TrackerKeys.LOG_PACK)
                .filterValues { it > 0 }
            else -> emptyMap()
        }
    }

    /**
     * Тихая запись дневных повторений без проверки уровня — для массовых операций.
     * Тренировка сделана — даже если день ранее был отмечен пропущенным.
     */
    fun writeWorkoutLog(dayNumber: Int, exercise: ExerciseDef, reps: Int) {
        onWorkoutLogged(dayNumber)
        val day = repsForDay(dayNumber).toMutableMap()
        day[exercise.key] = (day[exercise.key] ?: 0) + reps
        val obj = org.json.JSONObject()
        day.forEach { (key, value) -> obj.put(key, value) }
        prefs.edit().putString("${TrackerKeys.LOG_PREFIX}$dayNumber", obj.toString()).apply()
        repsCache.remove(dayNumber)
        // Сохраняем подпись, чтобы график мог подписать кастомное упражнение из «Другого»
        saveExerciseTitle(exercise.key, exercise.title)
    }

    /** В дне [dayNumber] записано хотя бы одно повторение. */
    fun hasLoggedReps(dayNumber: Int): Boolean =
        prefs.contains("${TrackerKeys.LOG_PREFIX}$dayNumber") &&
            repsForDay(dayNumber).values.sum() > 0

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

    /** Убрать все записи повторений: в общий [editor] пользователя и из кэша. */
    fun clearWorkoutLogs(editor: android.content.SharedPreferences.Editor) {
        prefs.all.keys
            .filter { it.startsWith(TrackerKeys.LOG_PREFIX) }
            .forEach { editor.remove(it) }
        repsCache.clear()
    }

    private companion object {
        /** Подписи упражнений, встретившихся в записях: key → title (для кастомных «Другое»). */
        const val KEY_EXERCISE_TITLES = "exercise_titles"
    }
}