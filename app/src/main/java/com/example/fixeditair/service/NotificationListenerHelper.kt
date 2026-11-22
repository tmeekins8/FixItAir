package com.example.fixeditair.service

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

object NotificationListenerHelper {

    /**
     * Checks if notification listener permission is granted for this application.
     * Uses NotificationManagerCompat which caches the parsed enabled listener packages.
     */
    fun isNotificationListenerGranted(context: Context): Boolean {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
        return enabledPackages.contains(context.packageName)
    }

    /**
     * Returns an Intent to launch the system Notification Listener Settings screen.
     */
    fun getNotificationListenerSettingsIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Helper method to launch Notification Listener Settings.
     */
    fun launchNotificationListenerSettings(context: Context) {
        val intent = getNotificationListenerSettingsIntent()
        context.startActivity(intent)
    }
}
