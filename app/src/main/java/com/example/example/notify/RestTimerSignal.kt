package com.example.example.notify

import android.content.Context
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Сигнал по окончании таймера отдыха между подходами.
 * Режим выбирается в профиле: звук, вибрация или тишина.
 */
object RestTimerSignal {
    const val MODE_SOUND = "sound"
    const val MODE_VIBRATE = "vibrate"
    const val MODE_SILENT = "silent"

    fun play(context: Context, mode: String) {
        when (mode) {
            MODE_SOUND -> RingtoneManager.getRingtone(
                context,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            )?.play()

            MODE_VIBRATE -> vibrate(context)
            else -> Unit
        }
    }

    private fun vibrate(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
