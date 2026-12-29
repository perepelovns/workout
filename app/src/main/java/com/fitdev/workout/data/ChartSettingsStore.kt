package com.fitdev.workout.data

import android.content.Context

/**
 * Настройки отображения графика, общие для маленького и полного экранов:
 * цвета линий, период, скрытые упражнения, видимость веса и сетки, вариант фона.
 */
internal class ChartSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Пользовательские цвета линий графика: ключ упражнения — индекс в палитре. */
    fun colors(): Map<String, Int> {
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

    fun setColor(exerciseKey: String, paletteIndex: Int) {
        val obj = try {
            org.json.JSONObject(prefs.getString(KEY_CHART_COLORS, null) ?: "{}")
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        obj.put(exerciseKey, paletteIndex)
        prefs.edit().putString(KEY_CHART_COLORS, obj.toString()).apply()
    }

    /** Период графика, дней; общий для маленького и полного экранов статистики. */
    var rangeDays: Int
        get() = prefs.getInt(KEY_CHART_RANGE, 7).coerceIn(1, MAX_PROGRAM_DAYS)
        set(value) = prefs.edit()
            .putInt(KEY_CHART_RANGE, value.coerceIn(1, MAX_PROGRAM_DAYS))
            .apply()

    /** Упражнения, скрытые с графика. */
    fun hiddenExercises(): Set<String> = try {
        val arr = org.json.JSONArray(prefs.getString(KEY_CHART_HIDDEN, "[]") ?: "[]")
        (0 until arr.length()).map { arr.getString(it) }.toSet()
    } catch (e: Exception) {
        emptySet()
    }

    fun setHiddenExercises(keys: Set<String>) {
        val arr = org.json.JSONArray()
        keys.forEach { arr.put(it) }
        prefs.edit().putString(KEY_CHART_HIDDEN, arr.toString()).apply()
    }

    /** Показывать линию веса на графике. */
    var weightVisible: Boolean
        get() = prefs.getBoolean(KEY_CHART_WEIGHT, false)
        set(value) = prefs.edit().putBoolean(KEY_CHART_WEIGHT, value).apply()

    /** Горизонтальная сетка графика. */
    var gridH: Boolean
        get() = prefs.getBoolean(KEY_CHART_GRID_H, true)
        set(value) = prefs.edit().putBoolean(KEY_CHART_GRID_H, value).apply()

    /** Вертикальная сетка графика. */
    var gridV: Boolean
        get() = prefs.getBoolean(KEY_CHART_GRID_V, false)
        set(value) = prefs.edit().putBoolean(KEY_CHART_GRID_V, value).apply()

    /** Индекс варианта фона графика в CHART_BACKGROUNDS (0 — обычный). */
    var background: Int
        get() = prefs.getInt(KEY_CHART_BG, 0)
        set(value) = prefs.edit().putInt(KEY_CHART_BG, value).apply()

    private companion object {
        const val KEY_CHART_COLORS = "chart_colors"
        const val KEY_CHART_RANGE = "chart_range_days"
        const val KEY_CHART_HIDDEN = "chart_hidden_exercises"
        const val KEY_CHART_WEIGHT = "chart_weight_visible"
        const val KEY_CHART_GRID_H = "chart_grid_h"
        const val KEY_CHART_GRID_V = "chart_grid_v"
        const val KEY_CHART_BG = "chart_bg"
    }
}