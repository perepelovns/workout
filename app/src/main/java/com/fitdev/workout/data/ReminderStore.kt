package com.fitdev.workout.data

import android.content.Context
import com.fitdev.workout.notify.RestTimerSignal

/** Времена напоминаний о тренировке: главный переключатель и расписание "HH:mm". */
internal class ReminderStore(context: Context) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Главный переключатель напоминаний: выключен — будильники не ставятся. */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_REMINDERS_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_REMINDERS_ENABLED, value).apply()

    /** Времена напоминаний в формате "HH:mm", отсортированные и без дублей. */
    fun times(): List<String> =
        (prefs.getString(KEY_REMINDER_TIMES, "") ?: "")
            .split(',')
            .map { it.trim() }
            // Строгая проверка: часы 00–23, минуты 00–59 — мусор в prefs
            // не должен доходить до LocalTime.parse в планировщике и ProfileScreen
            .filter { it.matches(Regex("([01][0-9]|2[0-3]):[0-5][0-9]")) }
            .sorted()

    fun setTimes(times: List<String>) {
        prefs.edit()
            .putString(KEY_REMINDER_TIMES, times.distinct().sorted().joinToString(","))
            .apply()
    }

    private companion object {
        const val KEY_REMINDERS_ENABLED = "reminders_enabled"
        const val KEY_REMINDER_TIMES = "reminder_times"
    }
}

/** Таймер отдыха между подходами: наличие паузы, её длительность и сигнал окончания. */
internal class RestTimerStore(context: Context) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Есть ли пауза между подходами; по умолчанию таймер включён. */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_REST_TIMER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_REST_TIMER_ENABLED, value).apply()

    /** Длительность паузы между подходами в секундах; 0 — пауза мгновенная. */
    var seconds: Int
        get() = prefs.getInt(KEY_REST_TIMER_SECONDS, 90)
        set(value) = prefs.edit().putInt(KEY_REST_TIMER_SECONDS, value.coerceIn(0, 600)).apply()

    /** Сигнал по окончании паузы: звук / вибрация / тишина. */
    var endSignal: String
        get() = prefs.getString(KEY_REST_TIMER_SIGNAL, RestTimerSignal.MODE_VIBRATE)
            ?: RestTimerSignal.MODE_VIBRATE
        set(value) = prefs.edit().putString(KEY_REST_TIMER_SIGNAL, value).apply()

    private companion object {
        const val KEY_REST_TIMER_ENABLED = "rest_timer_enabled"
        const val KEY_REST_TIMER_SECONDS = "rest_timer_seconds"
        const val KEY_REST_TIMER_SIGNAL = "rest_timer_signal"
    }
}