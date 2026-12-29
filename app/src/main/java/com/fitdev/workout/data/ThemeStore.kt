package com.fitdev.workout.data

import android.content.Context

/**
 * Тема и пользовательское оформление: режим, переопределения цветов светлой и
 * тёмной темы, глобальная прозрачность и затемнение фонов/контейнеров.
 */
internal class ThemeStore(context: Context) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Режим темы: системная, светлая или тёмная. */
    var mode: String
        get() = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM) ?: ThemeMode.SYSTEM
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value).apply()

    /** Собрать текущее оформление целиком: оверрайды светлой и тёмной темы + прозрачность и затемнение. */
    fun customization(): ThemeCustomization = ThemeCustomization(
        lightOverrides = colorOverrides(dark = false),
        darkOverrides = colorOverrides(dark = true),
        transparency = transparency,
        dimming = dimming,
    )

    private fun colorOverrides(dark: Boolean): Map<String, Int> {
        val json = prefs.getString(overridesKey(dark), null) ?: return emptyMap()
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
    fun setColorOverride(dark: Boolean, roleKey: String, argb: Int) {
        val key = overridesKey(dark)
        val obj = try {
            org.json.JSONObject(prefs.getString(key, null) ?: "{}")
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        obj.put(roleKey, argb)
        prefs.edit().putString(key, obj.toString()).apply()
    }

    /** Убрать все переопределения цвета у одной темы — она возвращается к базовой палитре. */
    fun clearColors(dark: Boolean) {
        prefs.edit().remove(overridesKey(dark)).apply()
    }

    /** Полный сброс оформления: обе темы + прозрачность и затемнение к значениям по умолчанию. */
    fun resetAppearance() {
        prefs.edit()
            .remove(KEY_THEME_OVERRIDES_LIGHT)
            .remove(KEY_THEME_OVERRIDES_DARK)
            .putFloat(KEY_THEME_TRANSPARENCY, 1f)
            .putFloat(KEY_THEME_DIMMING, 0f)
            .apply()
    }

    private fun overridesKey(dark: Boolean): String =
        if (dark) KEY_THEME_OVERRIDES_DARK else KEY_THEME_OVERRIDES_LIGHT

    /** Глобальная прозрачность фонов/контейнеров: 1f — плотные, 0f — прозрачные. */
    var transparency: Float
        get() = prefs.getFloat(KEY_THEME_TRANSPARENCY, 1f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat(KEY_THEME_TRANSPARENCY, value.coerceIn(0f, 1f)).apply()

    /** Глобальное затемнение фонов/контейнеров: 0f — без изменений, 1f — в чёрный. */
    var dimming: Float
        get() = prefs.getFloat(KEY_THEME_DIMMING, 0f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat(KEY_THEME_DIMMING, value.coerceIn(0f, 1f)).apply()

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_THEME_OVERRIDES_LIGHT = "theme_overrides_light"
        const val KEY_THEME_OVERRIDES_DARK = "theme_overrides_dark"
        const val KEY_THEME_TRANSPARENCY = "theme_transparency"
        const val KEY_THEME_DIMMING = "theme_dimming"
    }
}