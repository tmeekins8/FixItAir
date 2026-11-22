package com.example.fixeditair.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.service.AlarmTimeCalculator
import com.example.fixeditair.service.QuietHoursEvaluator
import com.example.fixeditair.ui.theme.FixedItAirTheme
import kotlinx.coroutines.delay

private val AlarmBannerShape = RoundedCornerShape(20.dp)
private val AlarmCardShape = RoundedCornerShape(16.dp)
private val AlarmBadgeShape = RoundedCornerShape(6.dp)
private val NapChipShape = RoundedCornerShape(12.dp)
private val QUICK_NAP_PRESETS = listOf(15, 20, 30, 45, 60)

@Composable
private fun rememberAlarmsTimeZoneLabel(): String {
    val isInPreview = LocalInspectionMode.current
    val context = LocalContext.current
    var tzLabel by remember { mutableStateOf(QuietHoursEvaluator.currentTimeZoneShortName()) }

    if (!isInPreview) {
        DisposableEffect(context) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    tzLabel = QuietHoursEvaluator.currentTimeZoneShortName()
                }
            }
            val filter = IntentFilter(Intent.ACTION_TIMEZONE_CHANGED)
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            tzLabel = QuietHoursEvaluator.currentTimeZoneShortName()
            onDispose {
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: Exception) {
                }
            }
        }
    }
    return tzLabel
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmsScreen(
    alarms: List<AlarmRule>,
    hasPostNotificationsPermission: Boolean,
    canScheduleExactAlarms: Boolean = true,
    isPairedDeviceAvailable: Boolean,
    onRequestPostNotificationsPermission: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit = {},
    onAddAlarm: (AlarmRule) -> Unit,
    onUpdateAlarm: (AlarmRule) -> Unit,
    onDeleteAlarm: (AlarmRule) -> Unit,
    onToggleAlarmEnabled: (AlarmRule) -> Unit,
    onStartQuickNap: (durationMinutes: Int, fallbackToPhone: Boolean) -> Unit,
    onTestAlarm: (AlarmRule) -> Unit,
    modifier: Modifier = Modifier
) {
    val isInPreview = LocalInspectionMode.current
    var showAddEditDialog by remember { mutableStateOf(false) }
    var alarmToEdit by remember { mutableStateOf<AlarmRule?>(null) }
    var napFallbackToPhone by rememberSaveable { mutableStateOf(true) }
    val timeZoneLabel = rememberAlarmsTimeZoneLabel()

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (!isInPreview) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(15_000L)
                nowMillis = System.currentTimeMillis()
            }
        }
    }

    val activeNaps = remember(alarms, nowMillis) {
        alarms.filter { it.isNapTimer && it.isEnabled }
            .sortedBy { it.napTriggerAtMillis }
    }
    val scheduledAlarms = remember(alarms) {
        alarms.filter { !it.isNapTimer }
            .sortedBy { it.timeMinutes }
    }
    val activeScheduledCount = remember(scheduledAlarms) {
        scheduledAlarms.count { it.isEnabled }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header banner
            item(key = "header") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AlarmBannerShape,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            Text(
                                text = "Alarms & Quick Naps",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "$activeScheduledCount alarm${if (activeScheduledCount == 1) "" else "s"} active • Bypasses Quiet Hours ($timeZoneLabel)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            // Exact alarm permission banner on Android 12+
            if (!canScheduleExactAlarms) {
                item(key = "exact_alarm_perm_banner") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AlarmCardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Allow Exact Alarms",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Text(
                                text = "Enable 'Alarms & reminders' so wake-up alarms and quick naps fire on the exact minute.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Button(onClick = onOpenExactAlarmSettings) {
                                Text("Allow Exact Alarms")
                            }
                        }
                    }
                }
            }

            // Notification permission banner on Android 13+
            if (!hasPostNotificationsPermission) {
                item(key = "notif_perm_banner") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AlarmCardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Allow Alarm Notifications",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            Text(
                                text = "Grant notification permission so you can tap Dismiss or Snooze directly from your lock screen when an alarm buzzes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Button(onClick = onRequestPostNotificationsPermission) {
                                Text("Allow Notifications")
                            }
                        }
                    }
                }
            }

            // Quick Nap Timers card
            item(key = "quick_nap_card") {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AlarmCardShape
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Hotel,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Quick Nap Timer",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isPairedDeviceAvailable) {
                                        "One tap to buzz your Fitbit Air after a nap"
                                    } else {
                                        "Pair your Fitbit Air on Dashboard (or use phone fallback)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QUICK_NAP_PRESETS.forEach { minutes ->
                                FilledTonalButton(
                                    onClick = { onStartQuickNap(minutes, napFallbackToPhone) },
                                    shape = NapChipShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "${minutes}m",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Phone Fallback for Naps",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Ring phone sound & vibrate if band can't be reached",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = napFallbackToPhone,
                                onCheckedChange = { napFallbackToPhone = it }
                            )
                        }
                    }
                }
            }

            // Active Nap Timers (if any)
            if (activeNaps.isNotEmpty()) {
                item(key = "active_naps_header") {
                    Text(
                        text = "Active Nap Timers",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(items = activeNaps, key = { "nap_${it.id}" }) { nap ->
                    ActiveNapCard(
                        nap = nap,
                        nowMillis = nowMillis,
                        onCancel = { onDeleteAlarm(nap) }
                    )
                }
            }

            // Scheduled Alarms Header
            item(key = "scheduled_header") {
                Text(
                    text = "Scheduled Alarms",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (scheduledAlarms.isEmpty()) {
                item(key = "empty_alarms") {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AlarmCardShape
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "No alarms scheduled",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Tap 'Add Alarm' below to schedule a morning or recurring wrist alarm.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(items = scheduledAlarms, key = { "alarm_${it.id}" }) { alarm ->
                    AlarmRuleItemCard(
                        alarm = alarm,
                        nowMillis = nowMillis,
                        onToggleEnabled = { onToggleAlarmEnabled(alarm) },
                        onTest = { onTestAlarm(alarm) },
                        onEdit = {
                            alarmToEdit = alarm
                            showAddEditDialog = true
                        },
                        onDelete = { onDeleteAlarm(alarm) }
                    )
                }
            }

            item(key = "footer") {
                FooterBranding()
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                alarmToEdit = null
                showAddEditDialog = true
            },
            icon = { Icon(Icons.Rounded.Add, contentDescription = "Add Alarm") },
            text = { Text("Add Alarm") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showAddEditDialog) {
        AddEditAlarmDialog(
            initialAlarm = alarmToEdit,
            timeZoneLabel = timeZoneLabel,
            onDismiss = {
                showAddEditDialog = false
                alarmToEdit = null
            },
            onSave = { saved ->
                if (alarmToEdit != null) {
                    onUpdateAlarm(saved)
                } else {
                    onAddAlarm(saved)
                }
                showAddEditDialog = false
                alarmToEdit = null
            }
        )
    }
}

@Composable
private fun ActiveNapCard(
    nap: AlarmRule,
    nowMillis: Long,
    onCancel: () -> Unit
) {
    val wakeTime = remember(nap.timeMinutes) { QuietHoursEvaluator.format12Hour(nap.timeMinutes) }
    val countdown = remember(nap.napTriggerAtMillis, nowMillis) {
        if (nap.napTriggerAtMillis > nowMillis) {
            AlarmTimeCalculator.formatTimeUntil(nap.napTriggerAtMillis, nowMillis)
        } else {
            "ringing soon"
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AlarmCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Hotel,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f),
                        CircleShape
                    )
                    .padding(8.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${nap.label} • Wakes $wakeTime",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = buildString {
                        append("Fires $countdown")
                        append(if (nap.fallbackToPhone) " • Phone fallback on" else " • Wrist only")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                )
            }
            IconButton(onClick = onCancel) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cancel Nap Timer",
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmRuleItemCard(
    alarm: AlarmRule,
    nowMillis: Long,
    onToggleEnabled: () -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val timeLabel = remember(alarm.timeMinutes) { QuietHoursEvaluator.format12Hour(alarm.timeMinutes) }
    val daysSummary = remember(alarm.daysOfWeekMask, alarm.isNapTimer) {
        AlarmTimeCalculator.formatDaysSummary(alarm.daysOfWeekMask, alarm.isNapTimer)
    }
    val nextTriggerLabel = remember(alarm, nowMillis) {
        if (alarm.isEnabled) {
            val next = AlarmTimeCalculator.nextTriggerTimeMillis(alarm, nowMillis)
            AlarmTimeCalculator.formatTimeUntil(next, nowMillis)
        } else {
            null
        }
    }

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = AlarmCardShape,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (alarm.isEnabled) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = buildString {
                            append(alarm.label.ifBlank { "Alarm" })
                            append(" • ")
                            append(daysSummary)
                            if (nextTriggerLabel != null) {
                                append(" ($nextTriggerLabel)")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Switch(
                    checked = alarm.isEnabled,
                    onCheckedChange = { onToggleEnabled() }
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AlarmInfoBadge(
                    icon = if (alarm.fallbackToPhone) Icons.Rounded.PhoneAndroid else Icons.Rounded.Watch,
                    label = if (alarm.fallbackToPhone) "Phone fallback on" else "Wrist only"
                )
                AlarmInfoBadge(
                    icon = Icons.Rounded.Alarm,
                    label = "Snooze ${alarm.snoozeMinutes}m"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onTest) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Test Alarm")
                }

                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit Alarm",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete Alarm",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlarmInfoBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, AlarmBadgeShape)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = FontWeight.Medium
        )
    }
}

@Preview(showBackground = true)
@Composable
fun AlarmsScreenPreview() {
    val now = System.currentTimeMillis()
    FixedItAirTheme {
        AlarmsScreen(
            alarms = listOf(
                AlarmRule(
                    id = 1,
                    label = "20 min Nap",
                    timeMinutes = 14 * 60 + 40,
                    isNapTimer = true,
                    napTriggerAtMillis = now + 18 * 60_000L,
                    fallbackToPhone = true,
                    isEnabled = true
                ),
                AlarmRule(
                    id = 2,
                    label = "Morning Wake-Up",
                    timeMinutes = 6 * 60 + 30,
                    daysOfWeekMask = AlarmTimeCalculator.DAYS_WEEKDAYS,
                    snoozeMinutes = 5,
                    fallbackToPhone = true,
                    isEnabled = true
                ),
                AlarmRule(
                    id = 3,
                    label = "Weekend Sleep-In",
                    timeMinutes = 8 * 60 + 45,
                    daysOfWeekMask = AlarmTimeCalculator.DAYS_WEEKENDS,
                    snoozeMinutes = 10,
                    fallbackToPhone = false,
                    isEnabled = false
                )
            ),
            hasPostNotificationsPermission = true,
            isPairedDeviceAvailable = true,
            onRequestPostNotificationsPermission = {},
            onAddAlarm = {},
            onUpdateAlarm = {},
            onDeleteAlarm = {},
            onToggleAlarmEnabled = {},
            onStartQuickNap = { _, _ -> },
            onTestAlarm = {}
        )
    }
}
