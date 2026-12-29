package com.fitdev.workout.data

import android.content.Context

/**
 * Пользовательский список достижений: загрузка, импорт, экспорт и сброс
 * к встроенному списку. Расчёт прогресса ([AchievementStats]) остаётся
 * в репозитории — стор только хранит определения достижений.
 */
internal class AchievementStore(context: Context) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Пользовательский список достижений; null — использовать встроенный. Битый JSON считается отсутствием. */
    fun custom(): List<AchievementDef>? = try {
        val stored = prefs.getString(KEY_CUSTOM_ACHIEVEMENTS, null) ?: return null
        parseAchievements(stored)
    } catch (e: Exception) {
        null
    }

    /** Активный список достижений: пользовательский, если загружен, иначе встроенный. */
    fun defs(): List<AchievementDef> = custom() ?: DEFAULT_ACHIEVEMENTS

    /**
     * Загрузить пользовательский список достижений из JSON: {"achievements":[…]}
     * или просто […] массив достижений. Бросает IllegalArgumentException при ошибке —
     * текущий список при этом не меняется.
     */
    fun import(json: String) {
        val defs = parseAchievements(json)
        val arr = org.json.JSONArray()
        defs.forEach { def -> arr.put(defToJson(def)) }
        prefs.edit().putString(KEY_CUSTOM_ACHIEVEMENTS, arr.toString()).apply()
    }

    /** Убрать пользовательский список — вернуть встроенные достижения. */
    fun reset() {
        prefs.edit().remove(KEY_CUSTOM_ACHIEVEMENTS).apply()
    }

    /**
     * JSON текущего списка достижений: описания, текущий прогресс в "current"
     * и инструкция формата в поле "instruction" — образец для другой ИИ;
     * тот же JSON можно загрузить обратно через [import].
     */
    fun exportJson(stats: AchievementStats): String {
        val arr = org.json.JSONArray()
        defs().forEach { def ->
            arr.put(defToJson(def).put("current", def.current(stats)))
        }
        val obj = org.json.JSONObject()
        obj.put("achievements", arr)
        obj.put("instruction", ACHIEVEMENT_INSTRUCTION)
        return obj.toString(2)
    }

    private companion object {
        /** Пользовательский список достижений; отсутствует — используются встроенные. */
        const val KEY_CUSTOM_ACHIEVEMENTS = "custom_achievements"
    }
}