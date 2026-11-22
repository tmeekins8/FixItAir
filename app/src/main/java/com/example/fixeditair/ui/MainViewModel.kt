package com.example.fixeditair.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.fixeditair.ble.BleConnectionState
import com.example.fixeditair.ble.BleDevice
import com.example.fixeditair.ble.BleGattManager
import com.example.fixeditair.ble.BlePermissionHelper
import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.AppSettings
import com.example.fixeditair.data.entity.QuietHoursRule
import com.example.fixeditair.data.repository.AppRepository
import com.example.fixeditair.service.ActiveAlarmState
import com.example.fixeditair.service.AlarmScheduler
import com.example.fixeditair.service.AlarmStateHolder
import com.example.fixeditair.service.AlarmTimeCalculator
import com.example.fixeditair.service.NotificationListenerHelper
import com.example.fixeditair.service.QuietHoursEvaluator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val masterToggleEnabled: Boolean = true,
    val targetDeviceAddress: String? = null,
    val targetDeviceName: String? = null,
    val connectionState: BleConnectionState = BleConnectionState.Disconnected,
    val isScanning: Boolean = false,
    val scannedDevices: List<BleDevice> = emptyList(),
    val knownDevices: List<BleDevice> = emptyList(),
    val hasBluetoothPermissions: Boolean = false,
    val hasPostNotificationsPermission: Boolean = true,
    val canScheduleExactAlarms: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = true,
    val isNotificationListenerGranted: Boolean = false,
    val alertPatterns: List<AlertPattern> = emptyList(),
    val quietHoursRules: List<QuietHoursRule> = emptyList(),
    val alarmRules: List<AlarmRule> = emptyList(),
    val activeAlarm: ActiveAlarmState? = null,
    val isSendingVibration: Boolean = false,
    val snackbarMessage: String? = null
)

class MainViewModel(
    private val repository: AppRepository,
    private val bleGattManager: BleGattManager,
    private val alarmScheduler: AlarmScheduler? = null
) : ViewModel() {

    private val _isNotificationListenerGranted = MutableStateFlow(false)
    private val _hasBluetoothPermissions = MutableStateFlow(false)
    private val _hasPostNotificationsPermission = MutableStateFlow(true)
    private val _canScheduleExactAlarms = MutableStateFlow(true)
    private val _isIgnoringBatteryOptimizations = MutableStateFlow(true)
    private val _isSendingVibration = MutableStateFlow(false)
    private val _snackbarMessage = MutableStateFlow<String?>(null)

    private val _permissionSnapshot = combine(
        _hasBluetoothPermissions,
        _hasPostNotificationsPermission,
        _canScheduleExactAlarms,
        _isIgnoringBatteryOptimizations,
        _isNotificationListenerGranted
    ) { hasBt, hasPostNotif, canExact, ignoringBattery, notifListener ->
        PermissionSnapshot(
            hasBluetoothPermissions = hasBt,
            hasPostNotificationsPermission = hasPostNotif,
            canScheduleExactAlarms = canExact,
            isIgnoringBatteryOptimizations = ignoringBattery,
            isNotificationListenerGranted = notifListener
        )
    }

    private data class PermissionSnapshot(
        val hasBluetoothPermissions: Boolean,
        val hasPostNotificationsPermission: Boolean,
        val canScheduleExactAlarms: Boolean,
        val isIgnoringBatteryOptimizations: Boolean,
        val isNotificationListenerGranted: Boolean
    )

    val uiState: StateFlow<MainUiState> = combine(
        repository.appSettings,
        bleGattManager.connectionState,
        bleGattManager.isScanning,
        bleGattManager.scannedDevices,
        bleGattManager.knownDevices,
        _permissionSnapshot,
        repository.alertPatterns,
        repository.quietHoursRules,
        repository.alarmRules,
        AlarmStateHolder.activeAlarm,
        _isSendingVibration,
        _snackbarMessage
    ) { flows: Array<Any?> ->
        val settings = flows[0] as AppSettings
        val connState = flows[1] as BleConnectionState
        val scanning = flows[2] as Boolean
        @Suppress("UNCHECKED_CAST")
        val scanned = flows[3] as List<BleDevice>
        @Suppress("UNCHECKED_CAST")
        val known = flows[4] as List<BleDevice>
        val perms = flows[5] as PermissionSnapshot
        @Suppress("UNCHECKED_CAST")
        val patterns = flows[6] as List<AlertPattern>
        @Suppress("UNCHECKED_CAST")
        val rules = flows[7] as List<QuietHoursRule>
        @Suppress("UNCHECKED_CAST")
        val alarms = flows[8] as List<AlarmRule>
        val activeAlarm = flows[9] as ActiveAlarmState?
        val sending = flows[10] as Boolean
        val msg = flows[11] as String?

        MainUiState(
            masterToggleEnabled = settings.masterToggleEnabled,
            targetDeviceAddress = settings.targetDeviceAddress,
            targetDeviceName = settings.targetDeviceName,
            connectionState = connState,
            isScanning = scanning,
            scannedDevices = scanned,
            knownDevices = known,
            hasBluetoothPermissions = perms.hasBluetoothPermissions,
            hasPostNotificationsPermission = perms.hasPostNotificationsPermission,
            canScheduleExactAlarms = perms.canScheduleExactAlarms,
            isIgnoringBatteryOptimizations = perms.isIgnoringBatteryOptimizations,
            isNotificationListenerGranted = perms.isNotificationListenerGranted,
            alertPatterns = patterns,
            quietHoursRules = rules,
            alarmRules = alarms,
            activeAlarm = activeAlarm,
            isSendingVibration = sending,
            snackbarMessage = msg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    init {
        seedInitialDataIfNeeded()
    }

    private fun seedInitialDataIfNeeded() {
        viewModelScope.launch {
            if (repository.getAlertPatternCount() == 0) {
                repository.insertAlertPatterns(
                    listOf(
                        AlertPattern(
                            packageName = "com.google.android.gm",
                            appName = "Gmail",
                            patternName = "Triple Pulse",
                            patternType = "STANDARD",
                            vibrationBytesHex = "011400",
                            isEnabled = true
                        ),
                        AlertPattern(
                            packageName = "com.google.android.apps.messaging",
                            appName = "Messages",
                            patternName = "Single Tap",
                            patternType = "QUICK",
                            vibrationBytesHex = "010500",
                            isEnabled = true
                        ),
                        AlertPattern(
                            packageName = "*",
                            appName = "System / Default",
                            patternName = "Double Pulse",
                            patternType = "DEFAULT",
                            vibrationBytesHex = "010A05",
                            isEnabled = true
                        )
                    )
                )
            }

            if (repository.getQuietHoursRuleCount() == 0) {
                repository.insertQuietHoursRule(
                    QuietHoursRule(
                        startTimeMinutes = 22 * 60, // 10:00 PM
                        endTimeMinutes = 7 * 60,   // 7:00 AM
                        isEnabled = true
                    )
                )
            }
        }
    }

    fun refreshPermissionStatus(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            val notifGranted = NotificationListenerHelper.isNotificationListenerGranted(appContext)
            val btGranted = BlePermissionHelper.hasRequiredPermissions(appContext)
            val postNotifGranted = BlePermissionHelper.hasPostNotificationsPermission(appContext)
            val exactAlarmsGranted = BlePermissionHelper.canScheduleExactAlarms(appContext)
            val ignoringBattery = BlePermissionHelper.isIgnoringBatteryOptimizations(appContext)
            _isNotificationListenerGranted.value = notifGranted
            _hasBluetoothPermissions.value = btGranted
            _hasPostNotificationsPermission.value = postNotifGranted
            _canScheduleExactAlarms.value = exactAlarmsGranted
            _isIgnoringBatteryOptimizations.value = ignoringBattery

            if (btGranted) {
                val targetAddress = repository.getAppSettings().targetDeviceAddress
                bleGattManager.syncConnectionState(targetAddress)
            }
        }
    }

    fun onBluetoothPermissionsResult(context: Context, granted: Boolean, startScanOnGrant: Boolean = false) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            val btGranted = granted || BlePermissionHelper.hasRequiredPermissions(appContext)
            _hasBluetoothPermissions.value = btGranted
            if (btGranted) {
                val targetAddress = repository.getAppSettings().targetDeviceAddress
                bleGattManager.syncConnectionState(targetAddress)
                if (startScanOnGrant) {
                    bleGattManager.startScan()
                }
            } else {
                _snackbarMessage.value = "Bluetooth permission is required to detect your Fitbit Air"
            }
        }
    }

    fun onPostNotificationsPermissionResult(context: Context, granted: Boolean) {
        val appContext = context.applicationContext
        val hasPerm = granted || BlePermissionHelper.hasPostNotificationsPermission(appContext)
        _hasPostNotificationsPermission.value = hasPerm
        if (!hasPerm) {
            _snackbarMessage.value = "Notification permission lets you Dismiss or Snooze alarms from the lock screen"
        }
    }

    override fun onCleared() {
        super.onCleared()
        bleGattManager.stopScan()
    }

    fun openNotificationListenerSettings(context: Context) {
        NotificationListenerHelper.launchNotificationListenerSettings(context)
    }

    fun openExactAlarmSettings(context: Context) {
        BlePermissionHelper.launchExactAlarmSettings(context)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        BlePermissionHelper.launchBatteryOptimizationSettings(context)
    }

    fun toggleMasterSwitch(enabled: Boolean) {
        viewModelScope.launch {
            repository.setMasterToggle(enabled)
            _snackbarMessage.value = if (enabled) "Master toggle enabled" else "Master toggle disabled"
        }
    }

    fun startBleScan() {
        bleGattManager.startScan()
    }

    fun stopBleScan() {
        bleGattManager.stopScan()
    }

    fun pairAndConnectDevice(device: BleDevice) {
        viewModelScope.launch {
            repository.setTargetDevice(device.address, device.name)
            bleGattManager.stopScan()
            val connected = bleGattManager.connectDevice(device.address)
            _snackbarMessage.value = when {
                connected -> "Connected to ${device.name}"
                bleGattManager.connectionState.value == BleConnectionState.ConnectedViaSystem ->
                    "${device.name} selected (connected via phone Bluetooth)"
                else -> "Selected ${device.name}, connection pending..."
            }
        }
    }

    fun reconnectPairedDevice() {
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            val address = settings.targetDeviceAddress
            if (address.isNullOrBlank()) {
                _snackbarMessage.value = "No paired device to reconnect"
                return@launch
            }
            val connected = bleGattManager.connectDevice(address)
            val name = settings.targetDeviceName ?: "Fitbit Air"
            _snackbarMessage.value = when {
                connected -> "Connected to $name"
                bleGattManager.connectionState.value == BleConnectionState.ConnectedViaSystem ->
                    "$name is connected via phone Bluetooth"
                else -> "Could not connect directly to $name"
            }
        }
    }

    fun disconnectDevice() {
        viewModelScope.launch {
            repository.setTargetDevice(null, null)
            bleGattManager.disconnect()
            _snackbarMessage.value = "Device disconnected"
        }
    }

    fun triggerTestVibration(hexPattern: String? = null) {
        if (_isSendingVibration.value) return
        viewModelScope.launch {
            val address = uiState.value.targetDeviceAddress
            if (address.isNullOrBlank()) {
                _snackbarMessage.value = "No paired device to send vibration test"
                return@launch
            }
            val patternToUse = hexPattern ?: "010A05"
            _isSendingVibration.value = true
            try {
                val result = bleGattManager.sendVibrationPatternHex(address, patternToUse)
                result.onSuccess {
                    _snackbarMessage.value = "Vibration confirmed on Fitbit Air!"
                }.onFailure { ex ->
                    _snackbarMessage.value = "Vibration failed: ${ex.message}"
                }
            } finally {
                _isSendingVibration.value = false
            }
        }
    }

    fun addAlertPattern(pattern: AlertPattern) {
        viewModelScope.launch {
            repository.insertAlertPattern(pattern)
            _snackbarMessage.value = "Alert pattern added for ${pattern.appName}"
        }
    }

    fun updateAlertPattern(pattern: AlertPattern) {
        viewModelScope.launch {
            repository.updateAlertPattern(pattern)
            _snackbarMessage.value = "Alert pattern updated for ${pattern.appName}"
        }
    }

    fun deleteAlertPattern(pattern: AlertPattern) {
        viewModelScope.launch {
            repository.deleteAlertPattern(pattern)
            _snackbarMessage.value = "Alert pattern removed"
        }
    }

    fun toggleAlertPatternEnabled(pattern: AlertPattern) {
        viewModelScope.launch {
            repository.updateAlertPattern(pattern.copy(isEnabled = !pattern.isEnabled))
        }
    }

    fun addQuietHoursRule(rule: QuietHoursRule) {
        viewModelScope.launch {
            repository.insertQuietHoursRule(rule)
            _snackbarMessage.value = "Quiet hours rule added"
        }
    }

    fun updateQuietHoursRule(rule: QuietHoursRule) {
        viewModelScope.launch {
            repository.updateQuietHoursRule(rule)
            _snackbarMessage.value = "Quiet hours rule updated"
        }
    }

    fun deleteQuietHoursRule(rule: QuietHoursRule) {
        viewModelScope.launch {
            repository.deleteQuietHoursRule(rule)
            _snackbarMessage.value = "Quiet hours rule removed"
        }
    }

    fun toggleQuietHoursRuleEnabled(rule: QuietHoursRule) {
        viewModelScope.launch {
            repository.updateQuietHoursRule(rule.copy(isEnabled = !rule.isEnabled))
        }
    }

    // ---- Alarms & Quick Nap Timers ----

    fun addAlarmRule(rule: AlarmRule) {
        viewModelScope.launch {
            val newId = repository.insertAlarmRule(rule).toInt()
            val savedRule = rule.copy(id = newId)
            if (savedRule.isEnabled) {
                val triggerAt = alarmScheduler?.scheduleAlarm(savedRule)
                    ?: AlarmTimeCalculator.nextTriggerTimeMillis(savedRule)
                val timeLabel = QuietHoursEvaluator.format12Hour(savedRule.timeMinutes)
                val until = AlarmTimeCalculator.formatTimeUntil(triggerAt)
                _snackbarMessage.value = "Alarm set for $timeLabel ($until)"
            } else {
                _snackbarMessage.value = "Alarm saved"
            }
        }
    }

    fun updateAlarmRule(rule: AlarmRule) {
        viewModelScope.launch {
            repository.updateAlarmRule(rule)
            if (rule.isEnabled) {
                val triggerAt = alarmScheduler?.scheduleAlarm(rule)
                    ?: AlarmTimeCalculator.nextTriggerTimeMillis(rule)
                val timeLabel = QuietHoursEvaluator.format12Hour(rule.timeMinutes)
                val until = AlarmTimeCalculator.formatTimeUntil(triggerAt)
                _snackbarMessage.value = "Alarm updated for $timeLabel ($until)"
            } else {
                alarmScheduler?.cancelAlarm(rule.id)
                _snackbarMessage.value = "Alarm updated (off)"
            }
        }
    }

    fun deleteAlarmRule(rule: AlarmRule) {
        viewModelScope.launch {
            alarmScheduler?.cancelAlarm(rule.id)
            repository.deleteAlarmRule(rule)
            _snackbarMessage.value = if (rule.isNapTimer) "Nap timer cancelled" else "Alarm deleted"
        }
    }

    fun toggleAlarmRuleEnabled(rule: AlarmRule) {
        viewModelScope.launch {
            val updated = rule.copy(isEnabled = !rule.isEnabled)
            repository.updateAlarmRule(updated)
            if (updated.isEnabled) {
                val triggerAt = alarmScheduler?.scheduleAlarm(updated)
                    ?: AlarmTimeCalculator.nextTriggerTimeMillis(updated)
                val timeLabel = QuietHoursEvaluator.format12Hour(updated.timeMinutes)
                val until = AlarmTimeCalculator.formatTimeUntil(triggerAt)
                _snackbarMessage.value = "Alarm set for $timeLabel ($until)"
            } else {
                alarmScheduler?.cancelAlarm(updated.id)
            }
        }
    }

    fun startQuickNapTimer(durationMinutes: Int, fallbackToPhone: Boolean) {
        viewModelScope.launch {
            val napRule = AlarmTimeCalculator.createNapTimerRule(
                durationMinutes = durationMinutes,
                fallbackToPhone = fallbackToPhone
            )
            val newId = repository.insertAlarmRule(napRule).toInt()
            val savedNap = napRule.copy(id = newId)
            alarmScheduler?.scheduleAlarm(savedNap)
            val wakeLabel = QuietHoursEvaluator.format12Hour(savedNap.timeMinutes)
            _snackbarMessage.value = "$durationMinutes min nap started — wakes at $wakeLabel"
        }
    }

    fun testAlarmRule(rule: AlarmRule) {
        alarmScheduler?.triggerAlarmNow(rule)
        _snackbarMessage.value = "Ringing test alarm '${rule.label}'..."
    }

    fun dismissActiveAlarm() {
        alarmScheduler?.dismissActiveAlarm()
    }

    fun snoozeActiveAlarm() {
        alarmScheduler?.snoozeActiveAlarm()
    }

    fun clearSnackbarMessage() {
        _snackbarMessage.value = null
    }
}

class MainViewModelFactory(
    private val repository: AppRepository,
    private val bleGattManager: BleGattManager,
    private val alarmScheduler: AlarmScheduler? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            return MainViewModel(repository, bleGattManager, alarmScheduler) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
