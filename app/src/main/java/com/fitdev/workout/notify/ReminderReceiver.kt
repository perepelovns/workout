package com.fitdev.workout.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.fitdev.workout.MainActivity
import com.fitdev.workout.R
import com.fitdev.workout.data.TrackerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Сработал будильник напоминания: показать уведомление и поставить его на завтра. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Интент приходит от нашего же планировщика через immutable PendingIntent
        // (receiver закрыт для внешних приложений), но всё равно фильтруем по action
        // и проверяем диапазон extra: код — минуты от полуночи 0..1439.
        if (intent.action != ACTION_REMIND) return
        val code = intent.getIntExtra(EXTRA_CODE, -1)
        if (code !in 0..1439) return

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

                // Если пользователь отключил уведомления приложения, постить бессмысленно
                // (и на Android 13+ без POST_NOTIFICATIONS это может бросить
                // SecurityException) — пропускаем показ, но перепланирование выполняем всегда.
                if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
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
                    // id = code + 2000: зоны id не пересекаются — напоминания 2000..3439,
                    // level-up (100) и достижения (101) остались в своей
                    NotificationManagerCompat.from(context).notify(code + 2000, notification)
                }

                // Следующее напоминание — то же время, но уже завтра
                ReminderScheduler.scheduleOne(context, code)
            } catch (t: Throwable) {
                // Исключение при инициализации репозитория или посте уведомления не должно
                // ронять процесс в бродкасте — логируем и идём дальше; цепочка напоминаний
                // перепланируется при следующем запуске приложения или загрузке устройства
                Log.w("ReminderReceiver", "Не удалось обработать напоминание", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_REMIND = "com.fitdev.workout.REMIND_WORKOUT"
        const val EXTRA_CODE = "reminder_code"
    }
}