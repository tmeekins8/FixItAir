package com.example.fixeditair.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveAlarmState(
    val alarmId: Int,
    val label: String,
    val isNapTimer: Boolean,
    val snoozeMinutes: Int,
    val fallbackToPhone: Boolean,
    val statusMessage: String,
    val isUsingPhoneFallback: Boolean = false,
    val startedAtMillis: Long = System.currentTimeMillis()
)

object AlarmStateHolder {
    private val _activeAlarm = MutableStateFlow<ActiveAlarmState?>(null)
    val activeAlarm: StateFlow<ActiveAlarmState?> = _activeAlarm.asStateFlow()

    fun update(state: ActiveAlarmState?) {
        _activeAlarm.value = state
    }

    fun updateStatus(statusMessage: String, isUsingPhoneFallback: Boolean? = null) {
        val current = _activeAlarm.value ?: return
        _activeAlarm.value = current.copy(
            statusMessage = statusMessage,
            isUsingPhoneFallback = isUsingPhoneFallback ?: current.isUsingPhoneFallback
        )
    }
}
