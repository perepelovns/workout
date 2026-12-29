package com.fitdev.workout.data

import android.content.Context

/**
 * Профиль пользователя: рост, вес, пол, флаг онбординга, история замеров
 * и журнал изменений профиля.
 */
internal class ProfileStore(context: Context) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    var heightCm: Int
        get() = prefs.getInt(KEY_HEIGHT, 0)
        set(value) = prefs.edit().putInt(KEY_HEIGHT, value).apply()

    /** Вес в килограммах, дробный: 74.5. Хранится как строка (double), чтобы не терять точность. */
    var weightKg: Double
        get() {
            if (prefs.contains(KEY_WEIGHT_D)) {
                // Битая запись (мусор вместо числа) не роняет профиль: 0.0 → вес введут заново
                return runCatching { prefs.getString(KEY_WEIGHT_D, "0.0")!!.toDouble() }
                    .getOrDefault(0.0)
            }
            // Миграция: старая float-запись → double (через строку)
            val legacy = prefs.getFloat(TrackerKeys.KEY_WEIGHT_F, 0f).toDouble()
            prefs.edit().putString(KEY_WEIGHT_D, legacy.toString()).remove(TrackerKeys.KEY_WEIGHT_F).apply()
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

    fun updateHeight(value: Int) {
        if (value == heightCm) return
        logChange("Рост", "$heightCm см", "$value см")
        heightCm = value
    }

    fun updateWeight(value: Double) {
        val firstSample = weightHistory().isEmpty()
        if (!firstSample) {
            if (value == weightKg) return
            logChange("Вес", "${formatWeight(weightKg)} кг", "${formatWeight(value)} кг")
        }
        weightKg = value
        // Первый замер — отправная точка; последующие попадают в историю с датой
        val arr = org.json.JSONArray(prefs.getString(KEY_WEIGHT_HISTORY, "[]") ?: "[]")
        arr.put(org.json.JSONObject().put("t", System.currentTimeMillis()).put("w", value))
        prefs.edit().putString(KEY_WEIGHT_HISTORY, arr.toString()).apply()
    }

    fun updateGender(value: Gender) {
        if (value == gender) return
        logChange("Пол", gender.title, value.title)
        gender = value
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

    /** История изменений профиля, свежие сверху. */
    fun changes(): List<ProfileChange> = try {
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

    /** Записать изменение профиля в журнал. */
    fun logChange(field: String, oldValue: String, newValue: String) {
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
     * Удаляет ключи профиля общим редактором сброса прогресса.
     * Флаг онбординга (profileDone) не удаляется — сброс прогресса его не затрагивает.
     */
    fun clear(editor: android.content.SharedPreferences.Editor) {
        editor.remove(KEY_HEIGHT)
        editor.remove(KEY_WEIGHT_D)
        editor.remove(KEY_WEIGHT_HISTORY)
        editor.remove(KEY_GENDER)
        editor.remove(KEY_PROFILE_LOG)
    }

    private companion object {
        const val KEY_HEIGHT = "profile_height_cm"
        const val KEY_WEIGHT_D = "profile_weight_d"
        const val KEY_WEIGHT_HISTORY = "weight_history"
        const val KEY_GENDER = "profile_gender"
        const val KEY_PROFILE_LOG = "profile_changes_log"
        const val KEY_PROFILE_DONE = "profile_done"
    }
}