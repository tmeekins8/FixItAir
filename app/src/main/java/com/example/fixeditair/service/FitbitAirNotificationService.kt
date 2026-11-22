package com.example.fixeditair.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.fixeditair.ble.BleGattManager
import com.example.fixeditair.data.db.AppDatabase
import com.example.fixeditair.data.repository.AppRepositoryImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FitbitAirNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var notificationProcessor: NotificationProcessor? = null
        private set

    override fun onCreate() {
        super.onCreate()
        getOrInitProcessor()
    }

    private fun getOrInitProcessor(): NotificationProcessor {
        return notificationProcessor ?: synchronized(this) {
            notificationProcessor ?: run {
                val db = AppDatabase.getInstance(applicationContext)
                val repository = AppRepositoryImpl(
                    appSettingsDao = db.appSettingsDao(),
                    alertPatternDao = db.alertPatternDao(),
                    quietHoursRuleDao = db.quietHoursRuleDao(),
                    alarmRuleDao = db.alarmRuleDao()
                )
                val bleGattManager = BleGattManager.getInstance(applicationContext)
                NotificationProcessor(repository, bleGattManager).also {
                    notificationProcessor = it
                }
            }
        }
    }

    fun setNotificationProcessorForTesting(processor: NotificationProcessor) {
        this.notificationProcessor = processor
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val notification = sbn.notification ?: return
        val packageName = sbn.packageName ?: return

        // Ignore notifications posted by our own app
        if (packageName == applicationContext.packageName) return

        // Ignore ongoing, foreground service, and group summary notifications
        if (sbn.isOngoing) return
        if ((notification.flags and IGNORED_NOTIFICATION_FLAGS) != 0) return

        serviceScope.launch {
            try {
                getOrInitProcessor().processNotificationPackage(packageName)
            } catch (e: Exception) {
                Log.e(TAG, "Error processing notification for package: $packageName", e)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "FitbitAirNotifService"
        private const val IGNORED_NOTIFICATION_FLAGS =
            Notification.FLAG_ONGOING_EVENT or
                Notification.FLAG_FOREGROUND_SERVICE or
                Notification.FLAG_GROUP_SUMMARY
    }
}
