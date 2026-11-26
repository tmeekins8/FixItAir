package com.example.fixeditair.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowWidthSizeClass
import com.example.fixeditair.R
import com.example.fixeditair.ble.BleConnectionState
import com.example.fixeditair.ble.BleDevice
import com.example.fixeditair.ble.BlePermissionHelper
import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.QuietHoursRule
import com.example.fixeditair.service.ActiveAlarmState
import com.example.fixeditair.ui.components.AlarmsScreen
import com.example.fixeditair.ui.components.AlertPatternsScreen
import com.example.fixeditair.ui.components.AppTopHeader
import com.example.fixeditair.ui.components.DashboardScreen
import com.example.fixeditair.ui.components.QuietHoursScreen
import com.example.fixeditair.ui.navigation.AppRoute
import com.example.fixeditair.ui.theme.FixedItAirTheme

private val ActiveAlarmBannerShape = RoundedCornerShape(16.dp)

@Composable
fun MainAppContent(
    state: MainUiState,
    onToggleMasterSwitch: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestPostNotificationsPermission: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onPairDevice: (BleDevice) -> Unit,
    onReconnectDevice: () -> Unit,
    onDisconnectDevice: () -> Unit,
    onTestVibration: (String?) -> Unit,
    onAddAlertPattern: (AlertPattern) -> Unit,
    onUpdateAlertPattern: (AlertPattern) -> Unit,
    onDeleteAlertPattern: (AlertPattern) -> Unit,
    onToggleAlertPatternEnabled: (AlertPattern) -> Unit,
    onAddQuietHoursRule: (QuietHoursRule) -> Unit,
    onUpdateQuietHoursRule: (QuietHoursRule) -> Unit,
    onDeleteQuietHoursRule: (QuietHoursRule) -> Unit,
    onToggleQuietHoursRuleEnabled: (QuietHoursRule) -> Unit,
    onAddAlarmRule: (AlarmRule) -> Unit,
    onUpdateAlarmRule: (AlarmRule) -> Unit,
    onDeleteAlarmRule: (AlarmRule) -> Unit,
    onToggleAlarmRuleEnabled: (AlarmRule) -> Unit,
    onStartQuickNap: (Int, Boolean) -> Unit,
    onTestAlarmRule: (AlarmRule) -> Unit,
    onDismissActiveAlarm: () -> Unit,
    onSnoozeActiveAlarm: () -> Unit,
    onClearSnackbarMessage: () -> Unit,
    modifier: Modifier = Modifier,
    initialRoute: AppRoute = AppRoute.Dashboard
) {
    val windowAdaptiveInfo = currentWindowAdaptiveInfo()
    val isExpandedWidth = windowAdaptiveInfo.windowSizeClass.windowWidthSizeClass != WindowWidthSizeClass.COMPACT

    var currentRouteId by rememberSaveable { mutableStateOf(initialRoute.routeId) }
    val currentRoute = AppRoute.fromRouteId(currentRouteId)
    val snackbarHostState = remember { SnackbarHostState() }
    val latestOnClearSnackbar by rememberUpdatedState(onClearSnackbarMessage)

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            latestOnClearSnackbar()
        }
    }

    if (isExpandedWidth) {
        // Tablet / Wide view: Navigation Rail on left + Screen content on right
        Row(modifier = modifier.fillMaxSize()) {
            NavigationRail(
                modifier = Modifier.fillMaxHeight(),
                header = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 16.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_app_logo),
                            contentDescription = "FixIt Air Logo",
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "FixIt Air",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            ) {
                Spacer(modifier = Modifier.weight(1f))
                AppRoute.entries.forEach { route ->
                    NavigationRailItem(
                        selected = currentRoute == route,
                        onClick = { currentRouteId = route.routeId },
                        icon = { Icon(route.icon, contentDescription = route.title) },
                        label = { Text(route.title) }
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    Text(
                        text = "Imagination",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                    Text(
                        text = "Labs",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }

            Scaffold(
                topBar = { AppTopHeader() },
                snackbarHost = { SnackbarHost(snackbarHostState) },
                modifier = Modifier.weight(1f)
            ) { innerPadding ->
                MainScreenHost(
                    currentRoute = currentRoute,
                    state = state,
                    isExpandedScreen = true,
                    onToggleMasterSwitch = onToggleMasterSwitch,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                    onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                    onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                    onRequestPostNotificationsPermission = onRequestPostNotificationsPermission,
                    onStartScan = onStartScan,
                    onStopScan = onStopScan,
                    onPairDevice = onPairDevice,
                    onReconnectDevice = onReconnectDevice,
                    onDisconnectDevice = onDisconnectDevice,
                    onTestVibration = onTestVibration,
                    onAddAlertPattern = onAddAlertPattern,
                    onUpdateAlertPattern = onUpdateAlertPattern,
                    onDeleteAlertPattern = onDeleteAlertPattern,
                    onToggleAlertPatternEnabled = onToggleAlertPatternEnabled,
                    onAddQuietHoursRule = onAddQuietHoursRule,
                    onUpdateQuietHoursRule = onUpdateQuietHoursRule,
                    onDeleteQuietHoursRule = onDeleteQuietHoursRule,
                    onToggleQuietHoursRuleEnabled = onToggleQuietHoursRuleEnabled,
                    onAddAlarmRule = onAddAlarmRule,
                    onUpdateAlarmRule = onUpdateAlarmRule,
                    onDeleteAlarmRule = onDeleteAlarmRule,
                    onToggleAlarmRuleEnabled = onToggleAlarmRuleEnabled,
                    onStartQuickNap = onStartQuickNap,
                    onTestAlarmRule = onTestAlarmRule,
                    onDismissActiveAlarm = onDismissActiveAlarm,
                    onSnoozeActiveAlarm = onSnoozeActiveAlarm,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }
    } else {
        // Compact Mobile view: Bottom Navigation Bar
        Scaffold(
            modifier = modifier.fillMaxSize(),
            topBar = { AppTopHeader() },
            bottomBar = {
                NavigationBar {
                    AppRoute.entries.forEach { route ->
                        NavigationBarItem(
                            selected = currentRoute == route,
                            onClick = { currentRouteId = route.routeId },
                            icon = { Icon(route.icon, contentDescription = route.title) },
                            label = { Text(route.title) }
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            MainScreenHost(
                currentRoute = currentRoute,
                state = state,
                isExpandedScreen = false,
                onToggleMasterSwitch = onToggleMasterSwitch,
                onOpenNotificationSettings = onOpenNotificationSettings,
                onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                onRequestPostNotificationsPermission = onRequestPostNotificationsPermission,
                onStartScan = onStartScan,
                onStopScan = onStopScan,
                onPairDevice = onPairDevice,
                onReconnectDevice = onReconnectDevice,
                onDisconnectDevice = onDisconnectDevice,
                onTestVibration = onTestVibration,
                onAddAlertPattern = onAddAlertPattern,
                onUpdateAlertPattern = onUpdateAlertPattern,
                onDeleteAlertPattern = onDeleteAlertPattern,
                onToggleAlertPatternEnabled = onToggleAlertPatternEnabled,
                onAddQuietHoursRule = onAddQuietHoursRule,
                onUpdateQuietHoursRule = onUpdateQuietHoursRule,
                onDeleteQuietHoursRule = onDeleteQuietHoursRule,
                onToggleQuietHoursRuleEnabled = onToggleQuietHoursRuleEnabled,
                onAddAlarmRule = onAddAlarmRule,
                onUpdateAlarmRule = onUpdateAlarmRule,
                onDeleteAlarmRule = onDeleteAlarmRule,
                onToggleAlarmRuleEnabled = onToggleAlarmRuleEnabled,
                onStartQuickNap = onStartQuickNap,
                onTestAlarmRule = onTestAlarmRule,
                onDismissActiveAlarm = onDismissActiveAlarm,
                onSnoozeActiveAlarm = onSnoozeActiveAlarm,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }
}

@Composable
private fun ActiveAlarmBanner(
    activeAlarm: ActiveAlarmState,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = ActiveAlarmBannerShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AlarmOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeAlarm.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = activeAlarm.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Snooze ${activeAlarm.snoozeMinutes}m",
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Dismiss")
                }
            }
        }
    }
}

@Composable
private fun MainScreenHost(
    currentRoute: AppRoute,
    state: MainUiState,
    isExpandedScreen: Boolean,
    onToggleMasterSwitch: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestPostNotificationsPermission: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onPairDevice: (BleDevice) -> Unit,
    onReconnectDevice: () -> Unit,
    onDisconnectDevice: () -> Unit,
    onTestVibration: (String?) -> Unit,
    onAddAlertPattern: (AlertPattern) -> Unit,
    onUpdateAlertPattern: (AlertPattern) -> Unit,
    onDeleteAlertPattern: (AlertPattern) -> Unit,
    onToggleAlertPatternEnabled: (AlertPattern) -> Unit,
    onAddQuietHoursRule: (QuietHoursRule) -> Unit,
    onUpdateQuietHoursRule: (QuietHoursRule) -> Unit,
    onDeleteQuietHoursRule: (QuietHoursRule) -> Unit,
    onToggleQuietHoursRuleEnabled: (QuietHoursRule) -> Unit,
    onAddAlarmRule: (AlarmRule) -> Unit,
    onUpdateAlarmRule: (AlarmRule) -> Unit,
    onDeleteAlarmRule: (AlarmRule) -> Unit,
    onToggleAlarmRuleEnabled: (AlarmRule) -> Unit,
    onStartQuickNap: (Int, Boolean) -> Unit,
    onTestAlarmRule: (AlarmRule) -> Unit,
    onDismissActiveAlarm: () -> Unit,
    onSnoozeActiveAlarm: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        val activeAlarm = state.activeAlarm
        if (activeAlarm != null) {
            ActiveAlarmBanner(
                activeAlarm = activeAlarm,
                onSnooze = onSnoozeActiveAlarm,
                onDismiss = onDismissActiveAlarm
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            Crossfade(targetState = currentRoute, label = "ScreenTransition") { route ->
                when (route) {
                    AppRoute.Dashboard -> DashboardScreen(
                        state = state,
                        onToggleMasterSwitch = onToggleMasterSwitch,
                        onOpenNotificationSettings = onOpenNotificationSettings,
                        onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                        onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                        onStartScan = onStartScan,
                        onStopScan = onStopScan,
                        onPairDevice = onPairDevice,
                        onReconnectDevice = onReconnectDevice,
                        onDisconnectDevice = onDisconnectDevice,
                        onTestVibration = onTestVibration,
                        isExpandedScreen = isExpandedScreen
                    )
                    AppRoute.AlertPatterns -> AlertPatternsScreen(
                        patterns = state.alertPatterns,
                        onAddPattern = onAddAlertPattern,
                        onUpdatePattern = onUpdateAlertPattern,
                        onDeletePattern = onDeleteAlertPattern,
                        onTogglePatternEnabled = onToggleAlertPatternEnabled,
                        onTestPatternVibration = onTestVibration,
                        isExpandedScreen = isExpandedScreen
                    )
                    AppRoute.Alarms -> AlarmsScreen(
                        alarms = state.alarmRules,
                        hasPostNotificationsPermission = state.hasPostNotificationsPermission,
                        canScheduleExactAlarms = state.canScheduleExactAlarms,
                        isPairedDeviceAvailable = !state.targetDeviceAddress.isNullOrBlank(),
                        onRequestPostNotificationsPermission = onRequestPostNotificationsPermission,
                        onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                        onAddAlarm = onAddAlarmRule,
                        onUpdateAlarm = onUpdateAlarmRule,
                        onDeleteAlarm = onDeleteAlarmRule,
                        onToggleAlarmEnabled = onToggleAlarmRuleEnabled,
                        onStartQuickNap = onStartQuickNap,
                        onTestAlarm = onTestAlarmRule
                    )
                    AppRoute.QuietHours -> QuietHoursScreen(
                        rules = state.quietHoursRules,
                        onAddRule = onAddQuietHoursRule,
                        onUpdateRule = onUpdateQuietHoursRule,
                        onDeleteRule = onDeleteQuietHoursRule,
                        onToggleRuleEnabled = onToggleQuietHoursRuleEnabled,
                        isExpandedScreen = isExpandedScreen
                    )
                }
            }
        }
    }
}

@Composable
fun MainAppScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingScanAfterPermission by remember { mutableStateOf(false) }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.isNotEmpty() && results.values.all { it }
        val shouldScan = pendingScanAfterPermission
        pendingScanAfterPermission = false
        viewModel.onBluetoothPermissionsResult(
            context = context,
            granted = allGranted,
            startScanOnGrant = shouldScan
        )
    }

    val postNotificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPostNotificationsPermissionResult(context = context, granted = granted)
    }

    MainAppContent(
        state = state,
        onToggleMasterSwitch = viewModel::toggleMasterSwitch,
        onOpenNotificationSettings = { viewModel.openNotificationListenerSettings(context) },
        onOpenExactAlarmSettings = { viewModel.openExactAlarmSettings(context) },
        onOpenBatteryOptimizationSettings = { viewModel.openBatteryOptimizationSettings(context) },
        onRequestBluetoothPermissions = {
            pendingScanAfterPermission = false
            bluetoothPermissionLauncher.launch(BlePermissionHelper.requiredPermissions())
        },
        onRequestPostNotificationsPermission = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onStartScan = {
            if (BlePermissionHelper.hasRequiredPermissions(context)) {
                viewModel.startBleScan()
            } else {
                pendingScanAfterPermission = true
                bluetoothPermissionLauncher.launch(BlePermissionHelper.requiredPermissions())
            }
        },
        onStopScan = viewModel::stopBleScan,
        onPairDevice = viewModel::pairAndConnectDevice,
        onReconnectDevice = viewModel::reconnectPairedDevice,
        onDisconnectDevice = viewModel::disconnectDevice,
        onTestVibration = viewModel::triggerTestVibration,
        onAddAlertPattern = viewModel::addAlertPattern,
        onUpdateAlertPattern = viewModel::updateAlertPattern,
        onDeleteAlertPattern = viewModel::deleteAlertPattern,
        onToggleAlertPatternEnabled = viewModel::toggleAlertPatternEnabled,
        onAddQuietHoursRule = viewModel::addQuietHoursRule,
        onUpdateQuietHoursRule = viewModel::updateQuietHoursRule,
        onDeleteQuietHoursRule = viewModel::deleteQuietHoursRule,
        onToggleQuietHoursRuleEnabled = viewModel::toggleQuietHoursRuleEnabled,
        onAddAlarmRule = viewModel::addAlarmRule,
        onUpdateAlarmRule = viewModel::updateAlarmRule,
        onDeleteAlarmRule = viewModel::deleteAlarmRule,
        onToggleAlarmRuleEnabled = viewModel::toggleAlarmRuleEnabled,
        onStartQuickNap = viewModel::startQuickNapTimer,
        onTestAlarmRule = viewModel::testAlarmRule,
        onDismissActiveAlarm = viewModel::dismissActiveAlarm,
        onSnoozeActiveAlarm = viewModel::snoozeActiveAlarm,
        onClearSnackbarMessage = viewModel::clearSnackbarMessage,
        modifier = modifier
    )
}

private fun samplePlayStoreUiState(): MainUiState = MainUiState(
    masterToggleEnabled = true,
    hasBluetoothPermissions = true,
    hasPostNotificationsPermission = true,
    canScheduleExactAlarms = true,
    isIgnoringBatteryOptimizations = true,
    isNotificationListenerGranted = true,
    targetDeviceName = "Fitbit Air",
    targetDeviceAddress = "AA:BB:CC:DD:EE:FF",
    connectionState = BleConnectionState.ConnectedViaSystem,
    alertPatterns = listOf(
        AlertPattern(
            id = 1,
            packageName = "com.google.android.apps.messaging",
            appName = "Messages",
            patternName = "Double Pulse",
            vibrationBytesHex = "010A05",
            isEnabled = true
        ),
        AlertPattern(
            id = 2,
            packageName = "com.google.android.gm",
            appName = "Gmail",
            patternName = "Triple Pulse",
            vibrationBytesHex = "011400",
            isEnabled = true
        ),
        AlertPattern(
            id = 3,
            packageName = "com.google.android.calendar",
            appName = "Calendar",
            patternName = "Single Tap",
            vibrationBytesHex = "010500",
            isEnabled = true
        ),
        AlertPattern(
            id = 4,
            packageName = "*",
            appName = "All Other Apps (Default)",
            patternName = "Single Tap",
            vibrationBytesHex = "010500",
            isEnabled = true
        )
    ),
    quietHoursRules = listOf(
        QuietHoursRule(id = 1, startTimeMinutes = 22 * 60, endTimeMinutes = 7 * 60, isEnabled = true),
        QuietHoursRule(id = 2, startTimeMinutes = 12 * 60, endTimeMinutes = 13 * 60, isEnabled = false)
    ),
    alarmRules = listOf(
        AlarmRule(
            id = 1,
            label = "Morning Wake-Up",
            timeMinutes = 6 * 60 + 30,
            daysOfWeekMask = com.example.fixeditair.service.AlarmTimeCalculator.DAYS_WEEKDAYS,
            snoozeMinutes = 5,
            fallbackToPhone = true,
            isEnabled = true
        ),
        AlarmRule(
            id = 2,
            label = "Weekend Sleep-In",
            timeMinutes = 8 * 60 + 45,
            daysOfWeekMask = com.example.fixeditair.service.AlarmTimeCalculator.DAYS_WEEKENDS,
            snoozeMinutes = 10,
            fallbackToPhone = true,
            isEnabled = true
        ),
        AlarmRule(
            id = 3,
            label = "Gym Reminder",
            timeMinutes = 17 * 60 + 30,
            daysOfWeekMask = com.example.fixeditair.service.AlarmTimeCalculator.DAYS_WEEKDAYS,
            snoozeMinutes = 5,
            fallbackToPhone = false,
            isEnabled = false
        )
    )
)

@Composable
private fun PlayStorePreviewHost(initialRoute: AppRoute) {
    FixedItAirTheme {
        MainAppContent(
            state = samplePlayStoreUiState(),
            initialRoute = initialRoute,
            onToggleMasterSwitch = {},
            onOpenNotificationSettings = {},
            onOpenExactAlarmSettings = {},
            onOpenBatteryOptimizationSettings = {},
            onRequestBluetoothPermissions = {},
            onRequestPostNotificationsPermission = {},
            onStartScan = {},
            onStopScan = {},
            onPairDevice = {},
            onReconnectDevice = {},
            onDisconnectDevice = {},
            onTestVibration = {},
            onAddAlertPattern = {},
            onUpdateAlertPattern = {},
            onDeleteAlertPattern = {},
            onToggleAlertPatternEnabled = {},
            onAddQuietHoursRule = {},
            onUpdateQuietHoursRule = {},
            onDeleteQuietHoursRule = {},
            onToggleQuietHoursRuleEnabled = {},
            onAddAlarmRule = {},
            onUpdateAlarmRule = {},
            onDeleteAlarmRule = {},
            onToggleAlarmRuleEnabled = {},
            onStartQuickNap = { _, _ -> },
            onTestAlarmRule = {},
            onDismissActiveAlarm = {},
            onSnoozeActiveAlarm = {},
            onClearSnackbarMessage = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 732)
@Composable
fun MainAppContentPreview() {
    PlayStorePreviewHost(AppRoute.Dashboard)
}

@Preview(showBackground = true, widthDp = 412, heightDp = 732)
@Composable
fun MainAppAlertsPreview() {
    PlayStorePreviewHost(AppRoute.AlertPatterns)
}

@Preview(showBackground = true, widthDp = 412, heightDp = 732)
@Composable
fun MainAppAlarmsPreview() {
    PlayStorePreviewHost(AppRoute.Alarms)
}

@Preview(showBackground = true, widthDp = 412, heightDp = 732)
@Composable
fun MainAppQuietHoursPreview() {
    PlayStorePreviewHost(AppRoute.QuietHours)
}
