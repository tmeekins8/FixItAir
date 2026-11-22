package com.example.fixeditair.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.fixeditair.MainActivity
import com.example.fixeditair.data.entity.AlarmRule

open class AlarmScheduler(private val context: Context?) {

    companion object {
        private const val TAG = "AlarmScheduler"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_ALARM_LABEL = "extra_alarm_label"
        const val EXTRA_IS_NAP_TIMER = "extra_is_nap_timer"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
        const val EXTRA_FALLBACK_TO_PHONE = "extra_fallback_to_phone"
        const val EXTRA_IS_SNOOZE_TRIGGER = "extra_is_snooze_trigger"

        private const val SNOOZE_REQUEST_CODE_OFFSET = 100_000
    }

    private val appContext: Context? = context?.applicationContext
    private val alarmManager: AlarmManager? =
        appContext?.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    open fun scheduleAlarm(rule: AlarmRule): Long? {
        val ctx = appContext ?: return null
        val manager = alarmManager ?: return null
        if (!rule.isEnabled || rule.id <= 0) {
            cancelAlarm(rule.id)
            return null
        }

        val triggerAtMillis = AlarmTimeCalculator.nextTriggerTimeMillis(rule)
        val pendingIntent = buildAlarmPendingIntent(
            context = ctx,
            requestCode = rule.id,
            alarmId = rule.id,
            label = rule.label,
            isNapTimer = rule.isNapTimer,
            snoozeMinutes = rule.snoozeMinutes,
            fallbackToPhone = rule.fallbackToPhone,
            isSnooze = false
        )

        scheduleExactOrFallback(ctx, manager, triggerAtMillis, pendingIntent)
        Log.d(TAG, "Scheduled alarm id=${rule.id} ('${rule.label}') for $triggerAtMillis")
        return triggerAtMillis
    }

    open fun scheduleSnooze(
        alarmId: Int,
        label: String,
        isNapTimer: Boolean,
        snoozeMinutes: Int,
        fallbackToPhone: Boolean
    ): Long? {
        val ctx = appContext ?: return null
        val manager = alarmManager ?: return null
        val clampedSnooze = snoozeMinutes.coerceIn(1, 60)
        val triggerAtMillis = System.currentTimeMillis() + clampedSnooze * 60_000L

        val pendingIntent = buildAlarmPendingIntent(
            context = ctx,
            requestCode = SNOOZE_REQUEST_CODE_OFFSET + alarmId,
            alarmId = alarmId,
            label = "$label (Snoozed)",
            isNapTimer = isNapTimer,
            snoozeMinutes = clampedSnooze,
            fallbackToPhone = fallbackToPhone,
            isSnooze = true
        )

        scheduleExactOrFallback(ctx, manager, triggerAtMillis, pendingIntent)
        Log.d(TAG, "Scheduled snooze for alarm id=$alarmId in $clampedSnooze min")
        return triggerAtMillis
    }

    open fun cancelAlarm(alarmId: Int) {
        val ctx = appContext ?: return
        val manager = alarmManager ?: return
        if (alarmId <= 0) return

        val mainPi = buildAlarmPendingIntent(
            context = ctx,
            requestCode = alarmId,
            alarmId = alarmId,
            label = "",
            isNapTimer = false,
            snoozeMinutes = 5,
            fallbackToPhone = true,
            isSnooze = false
        )
        manager.cancel(mainPi)

        val snoozePi = buildAlarmPendingIntent(
            context = ctx,
            requestCode = SNOOZE_REQUEST_CODE_OFFSET + alarmId,
            alarmId = alarmId,
            label = "",
            isNapTimer = false,
            snoozeMinutes = 5,
            fallbackToPhone = true,
            isSnooze = true
        )
        manager.cancel(snoozePi)
    }

    open fun triggerAlarmNow(rule: AlarmRule) {
        val ctx = appContext ?: return
        val intent = FitbitAlarmService.buildStartIntent(
            context = ctx,
            alarmId = rule.id,
            label = "${rule.label} (Test)",
            isNapTimer = rule.isNapTimer,
            snoozeMinutes = rule.snoozeMinutes,
            fallbackToPhone = rule.fallbackToPhone,
            isSnooze = true // Do not disable or reschedule DB rule during a test ring
        )
        ContextCompat.startForegroundService(ctx, intent)
    }

    open fun dismissActiveAlarm() {
        val ctx = appContext ?: return
        ctx.startService(FitbitAlarmService.buildDismissIntent(ctx))
    }

    open fun snoozeActiveAlarm() {
        val ctx = appContext ?: return
        ctx.startService(FitbitAlarmService.buildSnoozeIntent(ctx))
    }

    private fun scheduleExactOrFallback(
        context: Context,
        manager: AlarmManager,
        triggerAtMillis: Long,
        operation: PendingIntent
    ) {
        val showAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val showPendingIntent = PendingIntent.getActivity(
            context,
            0,
            showAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        try {
            if (canUseExact) {
                manager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAtMillis, showPendingIntent),
                    operation
                )
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "Exact alarm permission unavailable; falling back to setAndAllowWhileIdle", se)
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        }
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        requestCode: Int,
        alarmId: Int,
        label: String,
        isNapTimer: Boolean,
        snoozeMinutes: Int,
        fallbackToPhone: Boolean,
        isSnooze: Boolean
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_ALARM_LABEL, label)
            putExtra(EXTRA_IS_NAP_TIMER, isNapTimer)
            putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
            putExtra(EXTRA_FALLBACK_TO_PHONE, fallbackToPhone)
            putExtra(EXTRA_IS_SNOOZE_TRIGGER, isSnooze)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
