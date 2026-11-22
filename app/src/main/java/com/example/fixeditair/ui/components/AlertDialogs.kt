package com.example.fixeditair.ui.components

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.fixeditair.ble.fitbit.FitbitHapticProtocol
import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.QuietHoursRule
import com.example.fixeditair.service.AlarmTimeCalculator
import com.example.fixeditair.service.QuietHoursEvaluator
import com.example.fixeditair.ui.theme.FixedItAirTheme
import com.example.fixeditair.util.InstalledAppInfo
import com.example.fixeditair.util.InstalledAppsHelper

private val PickerButtonShape = RoundedCornerShape(12.dp)
private val PickerRowIconShape = RoundedCornerShape(8.dp)
private const val CONTENT_TYPE_INSTALLED_APP = "installed_app"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditAlertPatternDialog(
    initialPattern: AlertPattern? = null,
    onDismiss: () -> Unit,
    onSave: (AlertPattern) -> Unit
) {
    val initialCadence = remember(initialPattern) {
        initialPattern?.vibrationBytesHex?.takeIf { it.isNotBlank() }?.let {
            FitbitHapticProtocol.cadenceFromHexPattern(it)
        } ?: FitbitHapticProtocol.HapticCadence.DOUBLE_PULSE
    }
    var appName by remember(initialPattern) { mutableStateOf(initialPattern?.appName ?: "") }
    var packageName by remember(initialPattern) { mutableStateOf(initialPattern?.packageName ?: "") }
    var selectedCadence by remember(initialPattern) { mutableStateOf(initialCadence) }
    var patternName by remember(initialPattern) {
        mutableStateOf(initialPattern?.patternName ?: initialCadence.displayName)
    }
    var isEnabled by remember(initialPattern) { mutableStateOf(initialPattern?.isEnabled ?: true) }
    var showAppPicker by remember { mutableStateOf(false) }

    val isEditing = initialPattern != null

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null
            )
        },
        title = {
            Text(
                text = if (isEditing) "Edit Alert Pattern" else "Add Alert Pattern",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilledTonalButton(
                    onClick = { showAppPicker = true },
                    shape = PickerButtonShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Installed App")
                }

                OutlinedTextField(
                    value = appName,
                    onValueChange = { appName = it },
                    label = { Text("App Name (e.g., Gmail)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("Package Name (e.g., com.google.android.gm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Quick Package Presets:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = {
                            appName = "Gmail"
                            packageName = "com.google.android.gm"
                        },
                        label = { Text("Gmail") }
                    )
                    AssistChip(
                        onClick = {
                            appName = "Messages"
                            packageName = "com.google.android.apps.messaging"
                        },
                        label = { Text("Messages") }
                    )
                    AssistChip(
                        onClick = {
                            appName = "All Apps"
                            packageName = "*"
                        },
                        label = { Text("All (*)") }
                    )
                }

                OutlinedTextField(
                    value = patternName,
                    onValueChange = { patternName = it },
                    label = { Text("Pattern Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Vibration Type",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FitbitHapticProtocol.HapticCadence.entries.forEach { cadence ->
                            val isSelected = selectedCadence == cadence
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val previousDefault = selectedCadence.displayName
                                    selectedCadence = cadence
                                    if (patternName.isBlank() || patternName == previousDefault ||
                                        patternName in setOf("Short Buzz", "Long Buzz", "Double Pulse", "Single Tap", "Triple Pulse")
                                    ) {
                                        patternName = cadence.displayName
                                    }
                                },
                                label = { Text(text = cadence.displayName) }
                            )
                        }
                    }
                    Text(
                        text = "${selectedCadence.displayName} • ${selectedCadence.shortDescription}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable Alert Mapping")
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val finalAppName = appName.ifBlank { "Custom App" }
                    val finalPackageName = packageName.ifBlank { "*" }
                    val finalPatternName = patternName.ifBlank { selectedCadence.displayName }

                    val newOrUpdated = (initialPattern ?: AlertPattern(
                        packageName = finalPackageName,
                        appName = finalAppName,
                        patternName = finalPatternName
                    )).copy(
                        appName = finalAppName,
                        packageName = finalPackageName,
                        patternName = finalPatternName,
                        vibrationBytesHex = selectedCadence.storageCode,
                        isEnabled = isEnabled
                    )

                    onSave(newOrUpdated)
                }
            ) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showAppPicker) {
        InstalledAppPickerDialog(
            onDismiss = { showAppPicker = false },
            onAppSelected = { selectedApp ->
                appName = selectedApp.appName
                packageName = selectedApp.packageName
                showAppPicker = false
            }
        )
    }
}

@Composable
fun InstalledAppPickerDialog(
    onDismiss: () -> Unit,
    onAppSelected: (InstalledAppInfo) -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val iconSizePx = with(LocalDensity.current) { 36.dp.roundToPx() }
    var searchQuery by remember { mutableStateOf("") }

    val installedApps by produceState<List<InstalledAppInfo>?>(initialValue = null, appContext) {
        value = InstalledAppsHelper.loadInstalledApps(appContext)
    }

    val filteredApps = remember(installedApps, searchQuery) {
        val apps = installedApps ?: return@remember emptyList()
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.appName.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = null
            )
        },
        title = {
            Text(
                text = "Select Installed App",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search apps or packages...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                when {
                    installedApps == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    filteredApps.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No matching apps found",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                        ) {
                            items(
                                items = filteredApps,
                                key = { it.packageName },
                                contentType = { CONTENT_TYPE_INSTALLED_APP }
                            ) { app ->
                                InstalledAppRow(
                                    app = app,
                                    appContext = appContext,
                                    iconSizePx = iconSizePx,
                                    onClick = { onAppSelected(app) }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun InstalledAppRow(
    app: InstalledAppInfo,
    appContext: Context,
    iconSizePx: Int,
    onClick: () -> Unit
) {
    val appIcon by produceState<ImageBitmap?>(initialValue = null, app.packageName, iconSizePx) {
        value = InstalledAppsHelper.loadAppIcon(appContext, app.packageName, iconSizePx)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val iconBitmap = appIcon
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = null,
                modifier = Modifier
                    .size(36.dp)
                    .clip(PickerRowIconShape)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    .padding(8.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.appName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AddEditQuietHoursRuleDialog(
    initialRule: QuietHoursRule? = null,
    timeZoneLabel: String = QuietHoursEvaluator.currentTimeZoneShortName(),
    onDismiss: () -> Unit,
    onSave: (QuietHoursRule) -> Unit
) {
    val initialStart = remember(initialRule) {
        QuietHoursEvaluator.to12HourParts(initialRule?.startTimeMinutes ?: (22 * 60))
    }
    val initialEnd = remember(initialRule) {
        QuietHoursEvaluator.to12HourParts(initialRule?.endTimeMinutes ?: (7 * 60))
    }

    var startHourText by remember(initialRule) { mutableStateOf(initialStart.hour12.toString()) }
    var startMinText by remember(initialRule) { mutableStateOf(initialStart.minute.toString().padStart(2, '0')) }
    var startIsPm by remember(initialRule) { mutableStateOf(initialStart.isPm) }

    var endHourText by remember(initialRule) { mutableStateOf(initialEnd.hour12.toString()) }
    var endMinText by remember(initialRule) { mutableStateOf(initialEnd.minute.toString().padStart(2, '0')) }
    var endIsPm by remember(initialRule) { mutableStateOf(initialEnd.isPm) }

    var isEnabled by remember(initialRule) { mutableStateOf(initialRule?.isEnabled ?: true) }

    val previewStartMinutes = QuietHoursEvaluator.from12HourParts(
        hour12 = startHourText.toIntOrNull() ?: initialStart.hour12,
        minute = startMinText.toIntOrNull() ?: 0,
        isPm = startIsPm
    )
    val previewEndMinutes = QuietHoursEvaluator.from12HourParts(
        hour12 = endHourText.toIntOrNull() ?: initialEnd.hour12,
        minute = endMinText.toIntOrNull() ?: 0,
        isPm = endIsPm
    )

    val isEditing = initialRule != null

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Bedtime,
                contentDescription = null
            )
        },
        title = {
            Text(
                text = if (isEditing) "Edit Quiet Hours" else "Add Quiet Hours",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Mute Fitbit Air vibrations during this window. Automatically uses your device's current timezone ($timeZoneLabel).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Time12HourInputSection(
                    title = "Start Time",
                    hourText = startHourText,
                    onHourChange = { startHourText = it },
                    minuteText = startMinText,
                    onMinuteChange = { startMinText = it },
                    isPm = startIsPm,
                    onIsPmChange = { startIsPm = it }
                )

                Time12HourInputSection(
                    title = "End Time",
                    hourText = endHourText,
                    onHourChange = { endHourText = it },
                    minuteText = endMinText,
                    onMinuteChange = { endMinText = it },
                    isPm = endIsPm,
                    onIsPmChange = { endIsPm = it }
                )

                Text(
                    text = buildString {
                        append("Schedule: ")
                        append(QuietHoursEvaluator.format12Hour(previewStartMinutes))
                        append(" – ")
                        append(QuietHoursEvaluator.format12Hour(previewEndMinutes))
                        if (previewEndMinutes < previewStartMinutes) {
                            append(" (Overnight)")
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable Quiet Hours")
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val startTotal = QuietHoursEvaluator.from12HourParts(
                        hour12 = startHourText.toIntOrNull() ?: initialStart.hour12,
                        minute = startMinText.toIntOrNull() ?: 0,
                        isPm = startIsPm
                    )
                    val endTotal = QuietHoursEvaluator.from12HourParts(
                        hour12 = endHourText.toIntOrNull() ?: initialEnd.hour12,
                        minute = endMinText.toIntOrNull() ?: 0,
                        isPm = endIsPm
                    )

                    val newOrUpdated = (initialRule ?: QuietHoursRule(
                        startTimeMinutes = startTotal,
                        endTimeMinutes = endTotal
                    )).copy(
                        startTimeMinutes = startTotal,
                        endTimeMinutes = endTotal,
                        isEnabled = isEnabled
                    )

                    onSave(newOrUpdated)
                }
            ) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun Time12HourInputSection(
    title: String,
    hourText: String,
    onHourChange: (String) -> Unit,
    minuteText: String,
    onMinuteChange: (String) -> Unit,
    isPm: Boolean,
    onIsPmChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = hourText,
                onValueChange = { input ->
                    if (input.length <= 2 && input.all { it.isDigit() }) {
                        onHourChange(input)
                    }
                },
                label = { Text("Hr") },
                placeholder = { Text("1-12") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            Text(":", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = minuteText,
                onValueChange = { input ->
                    if (input.length <= 2 && input.all { it.isDigit() }) {
                        onMinuteChange(input)
                    }
                },
                label = { Text("Min") },
                placeholder = { Text("00") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = !isPm,
                onClick = { onIsPmChange(false) },
                label = { Text("AM") }
            )
            FilterChip(
                selected = isPm,
                onClick = { onIsPmChange(true) },
                label = { Text("PM") }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditAlarmDialog(
    initialAlarm: AlarmRule? = null,
    timeZoneLabel: String = QuietHoursEvaluator.currentTimeZoneShortName(),
    onDismiss: () -> Unit,
    onSave: (AlarmRule) -> Unit
) {
    val initialTime = remember(initialAlarm) {
        QuietHoursEvaluator.to12HourParts(initialAlarm?.timeMinutes ?: (7 * 60))
    }

    var label by remember(initialAlarm) { mutableStateOf(initialAlarm?.label ?: "Morning Alarm") }
    var hourText by remember(initialAlarm) { mutableStateOf(initialTime.hour12.toString()) }
    var minuteText by remember(initialAlarm) { mutableStateOf(initialTime.minute.toString().padStart(2, '0')) }
    var isPm by remember(initialAlarm) { mutableStateOf(initialTime.isPm) }
    var daysMask by remember(initialAlarm) { mutableIntStateOf(initialAlarm?.daysOfWeekMask ?: 0) }
    var snoozeMinutes by remember(initialAlarm) { mutableIntStateOf(initialAlarm?.snoozeMinutes ?: 5) }
    var fallbackToPhone by remember(initialAlarm) { mutableStateOf(initialAlarm?.fallbackToPhone ?: true) }
    var isEnabled by remember(initialAlarm) { mutableStateOf(initialAlarm?.isEnabled ?: true) }

    val previewMinutes = QuietHoursEvaluator.from12HourParts(
        hour12 = hourText.toIntOrNull() ?: initialTime.hour12,
        minute = minuteText.toIntOrNull() ?: 0,
        isPm = isPm
    )
    val isEditing = initialAlarm != null

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Alarm,
                contentDescription = null
            )
        },
        title = {
            Text(
                text = if (isEditing) "Edit Alarm" else "Add Alarm",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Vibrates your Fitbit Air continuously until dismissed on your phone. Follows your device's timezone ($timeZoneLabel).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Alarm Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Time12HourInputSection(
                    title = "Alarm Time",
                    hourText = hourText,
                    onHourChange = { hourText = it },
                    minuteText = minuteText,
                    onMinuteChange = { minuteText = it },
                    isPm = isPm,
                    onIsPmChange = { isPm = it }
                )

                // Repeat Days
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Repeat (${AlarmTimeCalculator.formatDaysSummary(daysMask, isNapTimer = false)})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AssistChip(
                            onClick = { daysMask = 0 },
                            label = { Text("Once") }
                        )
                        AssistChip(
                            onClick = { daysMask = AlarmTimeCalculator.DAYS_WEEKDAYS },
                            label = { Text("Weekdays") }
                        )
                        AssistChip(
                            onClick = { daysMask = AlarmTimeCalculator.DAYS_EVERY_DAY },
                            label = { Text("Every day") }
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AlarmTimeCalculator.ALL_DAY_BITS.forEach { (bit, letter) ->
                            val selected = (daysMask and bit) != 0
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    daysMask = if (selected) {
                                        daysMask and bit.inv()
                                    } else {
                                        daysMask or bit
                                    }
                                },
                                label = { Text(letter) }
                            )
                        }
                    }
                }

                // Snooze duration
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Snooze Duration",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 15).forEach { mins ->
                            FilterChip(
                                selected = snoozeMinutes == mins,
                                onClick = { snoozeMinutes = mins },
                                label = { Text("$mins min") }
                            )
                        }
                    }
                }

                // Phone fallback switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Phone Fallback",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Ring phone sound & vibrate if Fitbit Air can't be reached",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = fallbackToPhone,
                        onCheckedChange = { fallbackToPhone = it }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable Alarm")
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it }
                    )
                }

                Text(
                    text = "Set for ${QuietHoursEvaluator.format12Hour(previewMinutes)} • ${
                        AlarmTimeCalculator.formatDaysSummary(daysMask, isNapTimer = false)
                    }",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val timeTotal = QuietHoursEvaluator.from12HourParts(
                        hour12 = hourText.toIntOrNull() ?: initialTime.hour12,
                        minute = minuteText.toIntOrNull() ?: 0,
                        isPm = isPm
                    )
                    val finalLabel = label.trim().ifBlank { "Alarm" }
                    val newOrUpdated = (initialAlarm ?: AlarmRule(
                        label = finalLabel,
                        timeMinutes = timeTotal
                    )).copy(
                        label = finalLabel,
                        timeMinutes = timeTotal,
                        daysOfWeekMask = daysMask,
                        isNapTimer = false,
                        napTriggerAtMillis = 0L,
                        snoozeMinutes = snoozeMinutes,
                        fallbackToPhone = fallbackToPhone,
                        isEnabled = isEnabled
                    )
                    onSave(newOrUpdated)
                }
            ) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Preview(showBackground = true)
@Composable
fun AddEditAlertPatternDialogPreview() {
    FixedItAirTheme {
        AddEditAlertPatternDialog(
            onDismiss = {},
            onSave = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
fun AddEditQuietHoursRuleDialogPreview() {
    FixedItAirTheme {
        AddEditQuietHoursRuleDialog(
            onDismiss = {},
            onSave = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
fun AddEditAlarmDialogPreview() {
    FixedItAirTheme {
        AddEditAlarmDialog(
            onDismiss = {},
            onSave = {}
        )
    }
}
