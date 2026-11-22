package com.example.fixeditair.service

import com.example.fixeditair.ble.BleGattManager
import com.example.fixeditair.data.repository.AppRepository
import java.util.concurrent.ConcurrentHashMap

sealed class NotificationProcessResult {
    object IgnoredMasterToggleDisabled : NotificationProcessResult()
    object SuppressedQuietHoursActive : NotificationProcessResult()
    object SuppressedPatternDisabled : NotificationProcessResult()
    data class SuppressedCooldown(val packageName: String) : NotificationProcessResult()
    data class VibrationTriggered(
        val packageName: String,
        val hexPattern: String,
        val targetAddress: String?
    ) : NotificationProcessResult()
}

class NotificationProcessor(
    private val repository: AppRepository,
    private val bleGattManager: BleGattManager? = null,
    private val currentTimeMinutesProvider: () -> Int = {
        QuietHoursEvaluator.currentLocalTimeMinutes()
    },
    private val nowMillisProvider: () -> Long = {
        System.currentTimeMillis()
    },
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS
) {
    private val lastTriggeredAtByPackage = ConcurrentHashMap<String, Long>()
    private val cooldownLock = Any()

    suspend fun processNotificationPackage(packageName: String): NotificationProcessResult {
        val settings = repository.getAppSettings()
        if (!settings.masterToggleEnabled) {
            return NotificationProcessResult.IgnoredMasterToggleDisabled
        }

        val quietRules = repository.getEnabledQuietHoursRules()
        if (quietRules.isNotEmpty() && QuietHoursEvaluator.isQuietHoursActive(quietRules, currentTimeMinutesProvider())) {
            return NotificationProcessResult.SuppressedQuietHoursActive
        }

        val matchedPattern = repository.getAlertPatternForPackageOrFallback(packageName)
        if (matchedPattern != null && !matchedPattern.isEnabled) {
            return NotificationProcessResult.SuppressedPatternDisabled
        }

        if (cooldownMs > 0L && !tryAcquireCooldownSlot(packageName)) {
            return NotificationProcessResult.SuppressedCooldown(packageName)
        }

        val hexPattern = matchedPattern?.vibrationBytesHex?.ifBlank { DEFAULT_HEX_PATTERN } ?: DEFAULT_HEX_PATTERN
        val targetAddress = settings.targetDeviceAddress

        bleGattManager?.sendVibrationPatternHex(targetAddress, hexPattern)

        return NotificationProcessResult.VibrationTriggered(
            packageName = packageName,
            hexPattern = hexPattern,
            targetAddress = targetAddress
        )
    }

    private fun tryAcquireCooldownSlot(packageName: String): Boolean = synchronized(cooldownLock) {
        val now = nowMillisProvider()
        val last = lastTriggeredAtByPackage[packageName]
        if (last != null && (now - last) in 0L until cooldownMs) {
            return@synchronized false
        }
        lastTriggeredAtByPackage[packageName] = now
        if (lastTriggeredAtByPackage.size > MAX_TRACKED_PACKAGES) {
            val cutoff = now - cooldownMs
            lastTriggeredAtByPackage.entries.removeIf { it.value < cutoff }
        }
        true
    }

    companion object {
        private const val DEFAULT_HEX_PATTERN = "0102"
        const val DEFAULT_COOLDOWN_MS = 8_000L
        private const val MAX_TRACKED_PACKAGES = 128
    }
}
