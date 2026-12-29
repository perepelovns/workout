package com.fitdev.workout.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.fitdev.workout.data.TrackerRepository
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Планировщик напоминаний о тренировках: каждое время из настроек профиля —
 * отдельный точный будильник AlarmManager. После срабатывания receiver сам
 * перепланирует следующее такое же время.
 */
object ReminderScheduler {
    const val CHANNEL_ID = "workout_reminders"

    private const val PREFS_NAME = "reminder_scheduler"
    private const val KEY_SCHEDULED = "scheduled_codes"

    /** Код будильника = время в минутах от полуночи: 08:30 → 510. */
    fun timeCode(time: LocalTime): Int = time.hour * 60 + time.minute

    fun codeToTime(code: Int): LocalTime = LocalTime.of(code / 60, code % 60)

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Напоминания о тренировке",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)
    }

    /**
     * Перепланировать всё: снять ранее поставленные будильники и поставить новые.
     * Версия с репозиторием — для вызовов из UI: полный init TrackerRepository
     * на main thread не нужен, достаточно уже созданного экземпляра.
     */
    fun scheduleAll(context: Context, repository: TrackerRepository) {
        cancelScheduled(context)
        if (!repository.remindersEnabled) {
            scheduledPrefs(context).edit().putString(KEY_SCHEDULED, "").apply()
            return
        }
        val codes = repository.reminderTimes().map { timeCode(LocalTime.parse(it)) }
        codes.forEach { scheduleOne(context, it) }
        scheduledPrefs(context).edit().putString(KEY_SCHEDULED, codes.joinToString(",")).apply()
    }

    /** Вариант для фоновых получателей (boot), где репозитория под рукой нет. */
    fun scheduleAll(context: Context) = scheduleAll(context, TrackerRepository(context))

    /** Поставить один будильник на ближайшее будущее время с кодом [code]. */
    fun scheduleOne(context: Context, code: Int) {
        val now = LocalDateTime.now()
        var trigger = now.toLocalDate().atTime(codeToTime(code))
        if (!trigger.isAfter(now)) trigger = trigger.plusDays(1)
        val millis = trigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pending = pendingIntent(context, code)
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        } catch (e: SecurityException) {
            // На Android 12+ может не быть разрешения на точные будильники:
            // приблизительный alarm лучше, чем полное отсутствие напоминания
            alarmManager.set(AlarmManager.RTC_WAKEUP, millis, pending)
        }
    }

    /** Снять будильники, записанные в настройках планировщика: они могут отличаться от текущих времён. */
    private fun cancelScheduled(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        scheduledCodes(context).forEach { code ->
            alarmManager.cancel(pendingIntent(context, code))
        }
    }

    private fun scheduledCodes(context: Context): List<Int> =
        (scheduledPrefs(context).getString(KEY_SCHEDULED, "") ?: "")
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }

    private fun scheduledPrefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun pendingIntent(context: Context, code: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_REMIND
            putExtra(ReminderReceiver.EXTRA_CODE, code)
        }
        // Intent явный (наш ReminderReceiver), а флаги неизменяемы: AlarmManager и
        // receivers не могут подменить content(intent). FLAG_IMMUTABLE есть с API 23,
        // minSdk проекта 30 — проверка версии не нужна.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, code, intent, flags)
    }
}