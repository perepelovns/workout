package com.fitdev.workout.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** После перезагрузки телефона будильники AlarmManager слетают — перепланируем. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // Перепланирование не должно ронять процесс на загрузке устройства:
        // любая ошибка (битые prefs, сбой AlarmManager) — в лог, не в крэш
        runCatching {
            ReminderScheduler.ensureChannel(context)
            ReminderScheduler.scheduleAll(context)
        }.onFailure { Log.w("BootReceiver", "Не удалось перепланировать напоминания", it) }
    }
}