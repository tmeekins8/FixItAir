package com.example.fixeditair.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Receives scheduled alarm & quick nap triggers from [android.app.AlarmManager]
 * and immediately launches [FitbitAlarmService].
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL) ?: "FixIt Air Alarm"
        val isNapTimer = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_NAP_TIMER, false)
        val snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, 5)
        val fallbackToPhone = intent.getBooleanExtra(AlarmScheduler.EXTRA_FALLBACK_TO_PHONE, true)
        val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE_TRIGGER, false)

        Log.d("AlarmReceiver", "Alarm triggered: id=$alarmId, label=$label, nap=$isNapTimer")

        val serviceIntent = FitbitAlarmService.buildStartIntent(
            context = context,
            alarmId = alarmId,
            label = label,
            isNapTimer = isNapTimer,
            snoozeMinutes = snoozeMinutes,
            fallbackToPhone = fallbackToPhone,
            isSnooze = isSnooze
        )
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (e: Exception) {
            Log.e("AlarmReceiver", "Failed to start FitbitAlarmService", e)
        }
    }
}
