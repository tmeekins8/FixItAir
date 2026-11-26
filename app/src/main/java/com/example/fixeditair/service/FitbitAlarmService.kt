package com.example.fixeditair.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.fixeditair.MainActivity
import com.example.fixeditair.R
import com.example.fixeditair.ble.BleGattManager
import com.example.fixeditair.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground service that rings a FixIt Air alarm or Quick Nap timer.
 *
 * - Keeps a single Fitbit Air Golden Gate DTLS session open to pulse the wrist every ~1.4 s
 *   until dismissed, snoozed, or auto-stopped after 5 minutes.
 * - If Fitbit Air is unpaired, unreachable, or fails to deliver a pulse within 15 seconds,
 *   automatically engages Phone Fallback (looping alarm sound + phone vibration) when enabled.
 * - Uses `systemExempted` when exact alarms are granted, and degrades safely to `shortService`
 *   otherwise so it never crashes with ForegroundServiceTypeNotAllowedException.
 */
class FitbitAlarmService : Service() {

    companion object {
        private const val TAG = "FitbitAlarmService"
        private const val CHANNEL_ID = "fixit_air_alarms"
        private const val NOTIFICATION_ID = 4201
        private const val AUTO_STOP_TIMEOUT_MS = 5 * 60_000L
        private const val FITBIT_CONNECT_FALLBACK_WATCHDOG_MS = 15_000L

        const val ACTION_START_ALARM = "com.imaginationlabs.fixeditair.action.START_ALARM"
        const val ACTION_DISMISS_ALARM = "com.imaginationlabs.fixeditair.action.DISMISS_ALARM"
        const val ACTION_SNOOZE_ALARM = "com.imaginationlabs.fixeditair.action.SNOOZE_ALARM"

        fun buildStartIntent(
            context: Context,
            alarmId: Int,
            label: String,
            isNapTimer: Boolean,
            snoozeMinutes: Int,
            fallbackToPhone: Boolean,
            isSnooze: Boolean
        ): Intent = Intent(context, FitbitAlarmService::class.java).apply {
            action = ACTION_START_ALARM
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL, label)
            putExtra(AlarmScheduler.EXTRA_IS_NAP_TIMER, isNapTimer)
            putExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
            putExtra(AlarmScheduler.EXTRA_FALLBACK_TO_PHONE, fallbackToPhone)
            putExtra(AlarmScheduler.EXTRA_IS_SNOOZE_TRIGGER, isSnooze)
        }

        fun buildDismissIntent(context: Context): Intent =
            Intent(context, FitbitAlarmService::class.java).apply {
                action = ACTION_DISMISS_ALARM
            }

        fun buildSnoozeIntent(context: Context): Intent =
            Intent(context, FitbitAlarmService::class.java).apply {
                action = ACTION_SNOOZE_ALARM
            }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var alarmLoopJob: Job? = null
    private var autoStopJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var fallbackMediaPlayer: MediaPlayer? = null

    @Volatile
    private var fallbackRingtone: Ringtone? = null

    private val phoneFallbackActive = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTimeout(startId: Int) {
        Log.w(TAG, "Short foreground service timeout reached; stopping alarm cleanly")
        stopAlarmAndSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISMISS_ALARM -> {
                Log.d(TAG, "Alarm dismissed by user")
                stopAlarmAndSelf()
                return START_NOT_STICKY
            }

            ACTION_SNOOZE_ALARM -> {
                AlarmStateHolder.activeAlarm.value?.let { active ->
                    AlarmScheduler(applicationContext).scheduleSnooze(
                        alarmId = active.alarmId,
                        label = active.label.removeSuffix(" (Snoozed)"),
                        isNapTimer = active.isNapTimer,
                        snoozeMinutes = active.snoozeMinutes,
                        fallbackToPhone = active.fallbackToPhone
                    )
                }
                Log.d(TAG, "Alarm snoozed by user")
                stopAlarmAndSelf()
                return START_NOT_STICKY
            }

            ACTION_START_ALARM -> {
                val alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
                val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL) ?: "FixIt Air Alarm"
                val isNapTimer = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_NAP_TIMER, false)
                val snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, 5)
                val fallbackToPhone = intent.getBooleanExtra(AlarmScheduler.EXTRA_FALLBACK_TO_PHONE, true)
                val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE_TRIGGER, false)

                startAlarm(
                    alarmId = alarmId,
                    label = label,
                    isNapTimer = isNapTimer,
                    snoozeMinutes = snoozeMinutes,
                    fallbackToPhone = fallbackToPhone,
                    isSnooze = isSnooze
                )
            }
        }
        return START_NOT_STICKY
    }

    private fun startAlarm(
        alarmId: Int,
        label: String,
        isNapTimer: Boolean,
        snoozeMinutes: Int,
        fallbackToPhone: Boolean,
        isSnooze: Boolean
    ) {
        alarmLoopJob?.cancel()
        autoStopJob?.cancel()
        stopPhoneFallback()

        ensureNotificationChannel()
        val initialStatus = "Connecting to Fitbit Air..."
        AlarmStateHolder.update(
            ActiveAlarmState(
                alarmId = alarmId,
                label = label,
                isNapTimer = isNapTimer,
                snoozeMinutes = snoozeMinutes,
                fallbackToPhone = fallbackToPhone,
                statusMessage = initialStatus,
                isUsingPhoneFallback = false
            )
        )

        val notification = buildAlarmNotification(label, initialStatus, snoozeMinutes)
        startForegroundSafely(notification)

        acquireWakeLock()

        autoStopJob = serviceScope.launch {
            delay(AUTO_STOP_TIMEOUT_MS)
            Log.d(TAG, "Auto-stopping alarm after timeout")
            stopAlarmAndSelf()
        }

        if ((!isSnooze) && alarmId > 0) {
            serviceScope.launch {
                handlePostTriggerBookkeeping(alarmId)
            }
        }

        alarmLoopJob = serviceScope.launch {
            val db = AppDatabase.getInstance(applicationContext)
            val targetAddress = db.appSettingsDao().getAppSettingsSync()?.targetDeviceAddress

            if (targetAddress.isNullOrBlank()) {
                if (fallbackToPhone) {
                    engagePhoneFallback(label, snoozeMinutes, "No Fitbit Air paired — ringing on phone")
                } else {
                    updateAlarmStatus(
                        label = label,
                        snoozeMinutes = snoozeMinutes,
                        status = "No Fitbit Air paired",
                        usingFallback = false
                    )
                    delay(4_000L)
                    stopAlarmAndSelf()
                }
                return@launch
            }

            val firstPulseDelivered = AtomicBoolean(false)

            val watchdogJob = launch {
                delay(FITBIT_CONNECT_FALLBACK_WATCHDOG_MS)
                if (!firstPulseDelivered.get() && fallbackToPhone) {
                    engagePhoneFallback(
                        label,
                        snoozeMinutes,
                        "Fitbit Air taking too long — ringing on phone"
                    )
                }
            }

            val bleManager = BleGattManager.getInstance(applicationContext)
            val result = bleManager.runFitbitAirAlarmLoop(
                deviceAddress = targetAddress,
                pulseIntervalMs = 1_400L,
                onConnected = {
                    if (!phoneFallbackActive.get()) {
                        updateAlarmStatus(
                            label = label,
                            snoozeMinutes = snoozeMinutes,
                            status = "Vibrating on Fitbit Air",
                            usingFallback = false
                        )
                    }
                },
                onPulseSent = {
                    if (firstPulseDelivered.compareAndSet(false, true)) {
                        watchdogJob.cancel()
                        if (!phoneFallbackActive.get()) {
                            updateAlarmStatus(
                                label = label,
                                snoozeMinutes = snoozeMinutes,
                                status = "Vibrating on Fitbit Air",
                                usingFallback = false
                            )
                        }
                    }
                }
            )
            watchdogJob.cancel()

            if (result.isFailure && !phoneFallbackActive.get()) {
                val reason = result.exceptionOrNull()?.message ?: "Fitbit Air unreachable"
                Log.w(TAG, "Fitbit Air alarm loop failed: $reason")
                if (fallbackToPhone) {
                    engagePhoneFallback(label, snoozeMinutes, "Fitbit Air unreachable — ringing on phone")
                } else {
                    updateAlarmStatus(
                        label = label,
                        snoozeMinutes = snoozeMinutes,
                        status = "Fitbit Air unreachable ($reason)",
                        usingFallback = false
                    )
                }
            }
        }
    }

    private fun startForegroundSafely(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val am = getSystemService(ALARM_SERVICE) as? AlarmManager
            val hasExactAlarms = am?.canScheduleExactAlarms() == true
            val preferredType = if (hasExactAlarms) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
            }
            try {
                startForeground(NOTIFICATION_ID, notification, preferredType)
            } catch (e: SecurityException) {
                Log.w(TAG, "Falling back to shortService foreground type", e)
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
                )
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private suspend fun handlePostTriggerBookkeeping(alarmId: Int) {
        try {
            val dao = AppDatabase.getInstance(applicationContext).alarmRuleDao()
            val rule = dao.getAlarmRuleById(alarmId) ?: return
            if (rule.isNapTimer) {
                dao.delete(rule)
            } else if (rule.daysOfWeekMask == 0) {
                dao.update(rule.copy(isEnabled = false))
            } else {
                AlarmScheduler(applicationContext).scheduleAlarm(rule)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating alarm rule bookkeeping", e)
        }
    }

    private fun engagePhoneFallback(label: String, snoozeMinutes: Int, reason: String) {
        if (!phoneFallbackActive.compareAndSet(false, true)) return
        Log.d(TAG, "Engaging phone fallback: $reason")
        updateAlarmStatus(label, snoozeMinutes, reason, usingFallback = true)

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        var startedMediaPlayer = false
        if (alarmUri != null) {
            try {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(applicationContext, alarmUri)
                    isLooping = true
                    prepare()
                    start()
                }
                fallbackMediaPlayer = mp
                startedMediaPlayer = true
            } catch (e: Exception) {
                Log.w(TAG, "MediaPlayer fallback failed; trying Ringtone", e)
            }
        }

        if (!startedMediaPlayer && alarmUri != null) {
            try {
                val ringtone = RingtoneManager.getRingtone(applicationContext, alarmUri)
                if (ringtone != null) {
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ringtone.isLooping = true
                    }
                    ringtone.play()
                    fallbackRingtone = ringtone
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to play phone fallback ringtone", e)
            }
        }

        try {
            val vibrator = getVibrator()
            val pattern = longArrayOf(0, 600, 400, 600, 800)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to vibrate phone fallback", e)
        }
    }

    private fun stopPhoneFallback() {
        phoneFallbackActive.set(false)
        try {
            fallbackMediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
        } catch (_: Exception) {
        }
        fallbackMediaPlayer = null

        try {
            fallbackRingtone?.stop()
        } catch (_: Exception) {
        }
        fallbackRingtone = null

        try {
            getVibrator()?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun updateAlarmStatus(
        label: String,
        snoozeMinutes: Int,
        status: String,
        usingFallback: Boolean
    ) {
        AlarmStateHolder.updateStatus(status, usingFallback)
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIFICATION_ID, buildAlarmNotification(label, status, snoozeMinutes))
        } catch (_: Exception) {
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FixIt Air Alarms",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Active wrist alarms and quick nap timers"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildAlarmNotification(
        label: String,
        statusText: String,
        snoozeMinutes: Int
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            10,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissPi = PendingIntent.getService(
            this,
            11,
            buildDismissIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozePi = PendingIntent.getService(
            this,
            12,
            buildSnoozeIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentTitle(label)
            .setContentText(statusText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(contentPi)
            .addAction(0, "Dismiss", dismissPi)
            .addAction(0, "Snooze ${snoozeMinutes}m", snoozePi)
            .build()
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        try {
            val pm = getSystemService(POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "FixItAir::AlarmWakeLock"
            )?.apply {
                setReferenceCounted(false)
                acquire(AUTO_STOP_TIMEOUT_MS + 30_000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to acquire wake lock", e)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun stopAlarmAndSelf() {
        alarmLoopJob?.cancel()
        alarmLoopJob = null
        autoStopJob?.cancel()
        autoStopJob = null
        stopPhoneFallback()
        AlarmStateHolder.update(null)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        alarmLoopJob?.cancel()
        autoStopJob?.cancel()
        stopPhoneFallback()
        AlarmStateHolder.update(null)
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }
}
