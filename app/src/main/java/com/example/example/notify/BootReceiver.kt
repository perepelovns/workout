package com.example.example.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** После перезагрузки телефона будильники AlarmManager слетают — перепланируем. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        ReminderScheduler.ensureChannel(context)
        ReminderScheduler.scheduleAll(context)
    }
}
