package com.fitdev.workout.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.fitdev.workout.MainActivity
import com.fitdev.workout.R

/** Уведомление о повышении уровня: отдельный канал, чтобы не смешивать с напоминаниями. */
object LevelUpNotifier {
    const val CHANNEL_ID = "level_ups"
    private const val NOTIFICATION_ID = 100

    fun notify(context: Context, newLevel: Int) {
        // Без разрешения/включённых уведомлений пост не пройдёт (а на Android 13+
        // без POST_NOTIFICATIONS может бросить SecurityException) — тихо выходим.
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Повышение уровня",
            NotificationManager.IMPORTANCE_HIGH
        )
        manager.createNotificationChannel(channel)

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lvlup)
            .setContentTitle("LVL UP!")
            .setContentText("Достигнут уровень $newLevel. Персонада ждёт новая сила!")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Достигнут уровень $newLevel. Персонажа ждёт новая сила!")
            )
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        // Проверка areNotificationsEnabled выше не спасает от гонки: разрешение
        // могут отозвать между проверкой и постом — notify бросит SecurityException,
        // а уведомление не должно ронять вызывающий код
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Разрешение отозвано — пропускаем уведомление
        }
    }
}