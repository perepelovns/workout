package com.example.example.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.example.MainActivity
import com.example.example.R
import com.example.example.data.TrackerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Сработал будильник напоминания: показать уведомление и поставить его на завтра. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REMIND) return
        val code = intent.getIntExtra(EXTRA_CODE, -1)
        if (code < 0) return

        // Init репозитория и пересчёт серии тяжелеют с ростом истории:
        // goAsync держит broadcast alive, пока работа не завершится в фоне
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                ReminderScheduler.ensureChannel(context)
                val repository = TrackerRepository(context)
                val details = if (repository.streakDays > 0) {
                    "День ${repository.currentDayNumber} · серия ${repository.streakDays} дн."
                } else {
                    "День ${repository.currentDayNumber} · программа ждёт"
                }

                val openApp = PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_reminder)
                    .setContentTitle("Пора тренироваться!")
                    .setContentText(details)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(details))
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(context).notify(code, notification)

                // Следующее напоминание — то же время, но уже завтра
                ReminderScheduler.scheduleOne(context, code)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_REMIND = "com.example.example.REMIND_WORKOUT"
        const val EXTRA_CODE = "reminder_code"
    }
}