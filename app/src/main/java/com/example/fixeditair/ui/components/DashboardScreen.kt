package com.example.fixeditair.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.fixeditair.ble.BleConnectionState
import com.example.fixeditair.ble.BleDevice
import com.example.fixeditair.ui.MainUiState
import com.example.fixeditair.ui.theme.FixedItAirTheme

private val CardShape = RoundedCornerShape(20.dp)
private val MediumCornerShape = RoundedCornerShape(12.dp)
private val SmallCornerShape = RoundedCornerShape(8.dp)

@Composable
fun DashboardScreen(
    state: MainUiState,
    onToggleMasterSwitch: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit = {},
    onRequestBluetoothPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onPairDevice: (BleDevice) -> Unit,
    onReconnectDevice: () -> Unit,
    onDisconnectDevice: () -> Unit,
    onTestVibration: (String?) -> Unit,
    isExpandedScreen: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (isExpandedScreen) {
        // Wide screen / tablet layout: Split into 2 scrollable columns
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                MasterToggleCard(
                    enabled = state.masterToggleEnabled,
                    onToggle = onToggleMasterSwitch
                )
                NotificationPermissionCard(
                    isGranted = state.isNotificationListenerGranted,
                    onOpenSettings = onOpenNotificationSettings
                )
                if (state.isNotificationListenerGranted && !state.isIgnoringBatteryOptimizations) {
                    BatteryOptimizationCard(
                        onOpenSettings = onOpenBatteryOptimizationSettings
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                BleDevicePairingCard(
                    targetDeviceAddress = state.targetDeviceAddress,
                    targetDeviceName = state.targetDeviceName,
                    connectionState = state.connectionState,
                    hasBluetoothPermissions = state.hasBluetoothPermissions,
                    isScanning = state.isScanning,
                    knownDevices = state.knownDevices,
                    scannedDevices = state.scannedDevices,
                    onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                    onStartScan = onStartScan,
                    onStopScan = onStopScan,
                    onPairDevice = onPairDevice,
                    onReconnectDevice = onReconnectDevice,
                    onDisconnectDevice = onDisconnectDevice
                )
                TestVibrationCard(
                    isSendingVibration = state.isSendingVibration,
                    onTestVibration = onTestVibration
                )
            }
        }
    } else {
        // Compact screen / mobile layout
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            MasterToggleCard(
                enabled = state.masterToggleEnabled,
                onToggle = onToggleMasterSwitch
            )

            NotificationPermissionCard(
                isGranted = state.isNotificationListenerGranted,
                onOpenSettings = onOpenNotificationSettings
            )

            if (state.isNotificationListenerGranted && !state.isIgnoringBatteryOptimizations) {
                BatteryOptimizationCard(
                    onOpenSettings = onOpenBatteryOptimizationSettings
                )
            }

            BleDevicePairingCard(
                targetDeviceAddress = state.targetDeviceAddress,
                targetDeviceName = state.targetDeviceName,
                connectionState = state.connectionState,
                hasBluetoothPermissions = state.hasBluetoothPermissions,
                isScanning = state.isScanning,
                knownDevices = state.knownDevices,
                scannedDevices = state.scannedDevices,
                onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                onStartScan = onStartScan,
                onStopScan = onStopScan,
                onPairDevice = onPairDevice,
                onReconnectDevice = onReconnectDevice,
                onDisconnectDevice = onDisconnectDevice
            )

            TestVibrationCard(
                isSendingVibration = state.isSendingVibration,
                onTestVibration = onTestVibration
            )

            FooterBranding()
        }
    }
}

@Composable
fun MasterToggleCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (enabled) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = CardShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = MediumCornerShape,
                    color = if (enabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = "Master Power Toggle",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column {
                    Text(
                        text = "Master Control",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (enabled) "Vibration Bridge is ACTIVE" else "Vibration Bridge is DISABLED",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }

            Switch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
fun NotificationPermissionCard(
    isGranted: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notification Listener",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isGranted) "Permission Granted • On-device only"
                        else "Action Required • Permission missing",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isGranted) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    )
                }

                if (!isGranted) {
                    Button(
                        onClick = onOpenSettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        shape = MediumCornerShape
                    ) {
                        Text("Grant")
                    }
                }
            }

            if (!isGranted) {
                Text(
                    text = "Privacy note: FixIt Air only checks which app sent a notification so it can buzz your Fitbit Air. Message text is never read, stored, or sent off your device.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BatteryOptimizationCard(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.BatteryChargingFull,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Keep Background Alerts Reliable",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Set FixIt Air to Unrestricted battery so Android doesn't pause alerts overnight.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onOpenSettings,
                shape = SmallCornerShape
            ) {
                Text("Settings", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun BleDevicePairingCard(
    targetDeviceAddress: String?,
    targetDeviceName: String?,
    connectionState: BleConnectionState,
    hasBluetoothPermissions: Boolean,
    isScanning: Boolean,
    knownDevices: List<BleDevice>,
    scannedDevices: List<BleDevice>,
    onRequestBluetoothPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onPairDevice: (BleDevice) -> Unit,
    onReconnectDevice: () -> Unit,
    onDisconnectDevice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPaired = !targetDeviceAddress.isNullOrBlank()
    val isConnected = connectionState == BleConnectionState.Connected ||
        connectionState == BleConnectionState.ConnectedViaSystem

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isConnected || isPaired) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                        contentDescription = "BLE Icon",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Fitbit Air BLE Status",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when (connectionState) {
                                BleConnectionState.Connected -> "Status: Connected"
                                BleConnectionState.ConnectedViaSystem -> "Status: Connected (via phone Bluetooth)"
                                BleConnectionState.Connecting -> "Status: Connecting..."
                                BleConnectionState.Disconnecting -> "Status: Disconnecting..."
                                is BleConnectionState.Error -> "Status: Error (${connectionState.message})"
                                BleConnectionState.Disconnected -> if (isPaired) "Status: Paired (Disconnected)" else "Status: Not Paired"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when (connectionState) {
                                BleConnectionState.Connected,
                                BleConnectionState.ConnectedViaSystem -> MaterialTheme.colorScheme.primary
                                BleConnectionState.Connecting -> MaterialTheme.colorScheme.tertiary
                                is BleConnectionState.Error -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                if (isScanning) {
                    OutlinedButton(
                        onClick = onStopScan,
                        shape = MediumCornerShape
                    ) {
                        Text("Stop")
                    }
                } else {
                    Button(
                        onClick = onStartScan,
                        shape = MediumCornerShape
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.BluetoothSearching,
                            contentDescription = "Scan",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPaired) "Rescan" else "Scan")
                    }
                }
            }

            if (!hasBluetoothPermissions) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = MediumCornerShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Nearby Devices Permission Needed",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Allow Bluetooth access to detect your connected Fitbit Air.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestBluetoothPermissions,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            ),
                            shape = SmallCornerShape
                        ) {
                            Text("Grant", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isPaired) {
                Surface(
                    shape = MediumCornerShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = targetDeviceName ?: "Fitbit Air Device",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "MAC: $targetDeviceAddress",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (connectionState != BleConnectionState.Connected &&
                                connectionState != BleConnectionState.Connecting
                            ) {
                                Button(
                                    onClick = onReconnectDevice,
                                    shape = SmallCornerShape
                                ) {
                                    Text("Connect", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            OutlinedButton(
                                onClick = onDisconnectDevice,
                                shape = SmallCornerShape
                            ) {
                                Text("Unpair", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Collapsible list of phone Bluetooth devices (expanded when unpaired or scanning; collapsed once paired)
            val selectableKnownDevices = remember(knownDevices, targetDeviceAddress, isPaired) {
                knownDevices.filterNot {
                    isPaired && it.address.equals(targetDeviceAddress, ignoreCase = true)
                }
            }
            var showKnownDevices by rememberSaveable(isPaired) { mutableStateOf(!isPaired) }
            LaunchedEffect(isScanning) {
                if (isScanning) showKnownDevices = true
            }

            if (hasBluetoothPermissions && selectableKnownDevices.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SmallCornerShape)
                            .clickable { showKnownDevices = !showKnownDevices }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isPaired) {
                                "Other Phone Bluetooth Devices (${selectableKnownDevices.size})"
                            } else {
                                "Connected & Paired on This Phone (${selectableKnownDevices.size})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = if (showKnownDevices) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (showKnownDevices) "Collapse devices" else "Expand devices",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(visible = showKnownDevices) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            selectableKnownDevices.forEach { device ->
                                key(device.address) {
                                    OutlinedCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MediumCornerShape
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = device.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = buildString {
                                                        append(device.address)
                                                        if (device.isSystemConnected) {
                                                            append(" • Connected on phone")
                                                        } else if (device.isBonded) {
                                                            append(" • Paired")
                                                        }
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (device.isSystemConnected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Button(
                                                onClick = {
                                                    showKnownDevices = false
                                                    onPairDevice(device)
                                                },
                                                shape = SmallCornerShape
                                            ) {
                                                Text("Select", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isScanning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Scanning for nearby BLE devices...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val nearbyOnly = remember(scannedDevices, knownDevices) {
                        val knownAddresses = knownDevices.mapTo(HashSet(knownDevices.size)) { it.address.uppercase() }
                        scannedDevices.filterNot { it.address.uppercase() in knownAddresses }
                    }

                    if (nearbyOnly.isEmpty()) {
                        Text(
                            text = if (knownDevices.isNotEmpty()) {
                                "Searching for additional advertising devices..."
                            } else {
                                "Searching for devices..."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            nearbyOnly.forEach { device ->
                                key(device.address) {
                                    OutlinedCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MediumCornerShape
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = device.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${device.address} • ${device.rssi} dBm",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Button(
                                                onClick = { onPairDevice(device) },
                                                shape = SmallCornerShape
                                            ) {
                                                Text("Pair", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TestVibrationCard(
    isSendingVibration: Boolean = false,
    onTestVibration: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Vibration,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Quick Test Vibration",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (isSendingVibration) {
                    "Handshaking with Fitbit Air over Golden Gate BLE (takes ~2–5 s)..."
                } else {
                    "Send a real Fitbit Air haptic alert while preserving your Google Health settings."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isSendingVibration) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isSendingVibration) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sending haptic command...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onTestVibration("010A05") },
                    enabled = !isSendingVibration,
                    modifier = Modifier.weight(1f),
                    shape = MediumCornerShape
                ) {
                    Text("Double Pulse", style = MaterialTheme.typography.labelSmall)
                }

                OutlinedButton(
                    onClick = { onTestVibration("011400") },
                    enabled = !isSendingVibration,
                    modifier = Modifier.weight(1f),
                    shape = MediumCornerShape
                ) {
                    Text("Triple Pulse", style = MaterialTheme.typography.labelSmall)
                }

                OutlinedButton(
                    onClick = { onTestVibration("010500") },
                    enabled = !isSendingVibration,
                    modifier = Modifier.weight(1f),
                    shape = MediumCornerShape
                ) {
                    Text("Single Tap", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DashboardScreenPreview() {
    FixedItAirTheme {
        DashboardScreen(
            state = MainUiState(
                masterToggleEnabled = true,
                hasBluetoothPermissions = true,
                isNotificationListenerGranted = true,
                targetDeviceName = "Fitbit Air 2",
                targetDeviceAddress = "AA:BB:CC:DD:EE:FF",
                connectionState = BleConnectionState.Connected
            ),
            onToggleMasterSwitch = {},
            onOpenNotificationSettings = {},
            onRequestBluetoothPermissions = {},
            onStartScan = {},
            onStopScan = {},
            onPairDevice = {},
            onReconnectDevice = {},
            onDisconnectDevice = {},
            onTestVibration = {}
        )
    }
}
