package com.example.fixeditair.service

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.fixeditair.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reschedules all enabled alarms and active nap timers after device reboot,
 * timezone change, manual clock adjustment, or exact-alarm permission grant.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isExactAlarmStateChanged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED

        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_TIME_CHANGED &&
            !isExactAlarmStateChanged
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.getInstance(context.applicationContext).alarmRuleDao()
                val scheduler = AlarmScheduler(context.applicationContext)
                val now = System.currentTimeMillis()
                val enabledAlarms = dao.getEnabledAlarmRulesSync()

                for (rule in enabledAlarms) {
                    if (rule.isNapTimer && rule.napTriggerAtMillis <= now) {
                        // Expired nap timer from while device was off -> disable cleanly
                        dao.update(rule.copy(isEnabled = false, napTriggerAtMillis = 0L))
                    } else {
                        scheduler.scheduleAlarm(rule)
                    }
                }
                Log.d("BootReceiver", "Rescheduled ${enabledAlarms.size} alarms on $action")
            } catch (e: Exception) {
                Log.e("BootReceiver", "Failed to reschedule alarms on $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
