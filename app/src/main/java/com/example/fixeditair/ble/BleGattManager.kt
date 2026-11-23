package com.example.fixeditair.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.example.fixeditair.ble.fitbit.FitbitGattUuids
import com.example.fixeditair.ble.fitbit.FitbitGoldenGateClient
import com.example.fixeditair.ble.fitbit.FitbitHapticProtocol
import com.example.fixeditair.ble.fitbit.GattlinkSession
import com.example.fixeditair.util.HexUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

open class BleGattManager(context: Context?) {

    companion object {
        private const val TAG = "BleGattManager"

        private const val GATT_CONNECT_TIMEOUT_MS = 8_000L
        private const val GATT_MTU_TIMEOUT_MS = 500L
        private const val GATT_DESCRIPTOR_TIMEOUT_MS = 4_000L
        private const val GATT_WRITE_TIMEOUT_MS = 2_000L
        private const val REQUESTED_ATT_MTU = 247
        private const val SCAN_EMIT_THROTTLE_MS = 500L
        private const val SYSTEM_CONNECTED_RETRY_DELAY_MS = 350L

        @Volatile
        private var INSTANCE: BleGattManager? = null

        fun getInstance(context: Context): BleGattManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: BleGattManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private data class TrackerCharacteristics(
        val tx: BluetoothGattCharacteristic,
        val rx: BluetoothGattCharacteristic
    )

    private val appContext: Context? = context?.applicationContext

    private val bluetoothManager: BluetoothManager? =
        appContext?.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gattMutex = Mutex()
    private val scanLock = Any()
    private val discoveredDevices = LinkedHashMap<String, BleDevice>()
    private var lastScanEmitElapsedMs = 0L

    private val _connectionState = MutableStateFlow<BleConnectionState>(BleConnectionState.Disconnected)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _scannedDevices = MutableStateFlow<List<BleDevice>>(emptyList())
    val scannedDevices: StateFlow<List<BleDevice>> = _scannedDevices.asStateFlow()

    private val _knownDevices = MutableStateFlow<List<BleDevice>>(emptyList())
    val knownDevices: StateFlow<List<BleDevice>> = _knownDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    @Volatile
    private var activeGatt: BluetoothGatt? = null

    @Volatile
    private var connectedDeviceAddress: String? = null

    @Volatile
    private var cachedTrackerChars: TrackerCharacteristics? = null

    @Volatile
    private var negotiatedFragmentSize: Int = GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE

    @Volatile
    private var activeGoldenGateClient: FitbitGoldenGateClient? = null

    private var scanJob: Job? = null

    @Volatile
    private var onConnectedContinuation: ((Boolean) -> Unit)? = null

    @Volatile
    private var onMtuContinuation: ((Int) -> Unit)? = null

    @Volatile
    private var onDescriptorWriteContinuation: ((Boolean) -> Unit)? = null

    @Volatile
    private var onWriteContinuation: ((Boolean) -> Unit)? = null

    /**
     * Refreshes the list of BLE/Bluetooth devices already connected at the Android OS GATT layer
     * (such as a Fitbit connected to Google Health / Fitbit app) and bonded/paired devices.
     */
    @SuppressLint("MissingPermission")
    open fun refreshKnownDevices(): List<BleDevice> {
        val ctx = appContext ?: return emptyList()
        if (!BlePermissionHelper.hasConnectPermission(ctx)) {
            _knownDevices.value = emptyList()
            return emptyList()
        }
        val manager = bluetoothManager ?: return emptyList()
        val adapter = bluetoothAdapter ?: return emptyList()

        val byAddress = LinkedHashMap<String, BleDevice>()

        fun addDevice(device: BluetoothDevice, systemConnected: Boolean, bonded: Boolean) {
            val address = device.address ?: return
            val name = try {
                device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Device"
            } catch (_: SecurityException) {
                "Bluetooth Device"
            }
            val existing = byAddress[address]
            byAddress[address] = if (existing != null) {
                existing.copy(
                    name = if (existing.name == "Bluetooth Device" && name != "Bluetooth Device") name else existing.name,
                    isSystemConnected = existing.isSystemConnected || systemConnected,
                    isBonded = existing.isBonded || bonded
                )
            } else {
                BleDevice(
                    name = name,
                    address = address,
                    rssi = 0,
                    isSystemConnected = systemConnected,
                    isBonded = bonded
                )
            }
        }

        try {
            manager.getConnectedDevices(BluetoothProfile.GATT).forEach { device ->
                addDevice(device, systemConnected = true, bonded = device.bondState == BluetoothDevice.BOND_BONDED)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query connected GATT devices", e)
        }

        try {
            manager.getConnectedDevices(BluetoothProfile.GATT_SERVER).forEach { device ->
                addDevice(device, systemConnected = true, bonded = device.bondState == BluetoothDevice.BOND_BONDED)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query connected GATT_SERVER devices", e)
        }

        try {
            adapter.bondedDevices?.forEach { device ->
                val isGattConnected = try {
                    manager.getConnectionState(device, BluetoothProfile.GATT) == BluetoothProfile.STATE_CONNECTED ||
                        manager.getConnectionState(device, BluetoothProfile.GATT_SERVER) == BluetoothProfile.STATE_CONNECTED
                } catch (_: Exception) {
                    false
                }
                addDevice(device, systemConnected = isGattConnected, bonded = true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query bonded Bluetooth devices", e)
        }

        val sorted = byAddress.values.sortedWith(
            compareByDescending<BleDevice> { it.isSystemConnected }
                .thenByDescending { it.name.contains("fitbit", ignoreCase = true) }
                .thenByDescending { it.isBonded }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
        _knownDevices.value = sorted
        return sorted
    }

    @SuppressLint("MissingPermission")
    open fun isDeviceConnectedToSystem(deviceAddress: String): Boolean {
        val ctx = appContext ?: return false
        if (!BlePermissionHelper.hasConnectPermission(ctx)) return false
        val manager = bluetoothManager ?: return false

        return try {
            val gattMatch = manager.getConnectedDevices(BluetoothProfile.GATT)
                .any { it.address.equals(deviceAddress, ignoreCase = true) }
            if (gattMatch) return true

            val serverMatch = manager.getConnectedDevices(BluetoothProfile.GATT_SERVER)
                .any { it.address.equals(deviceAddress, ignoreCase = true) }
            if (serverMatch) return true

            val remote = bluetoothAdapter?.getRemoteDevice(deviceAddress)
            if (remote != null) {
                manager.getConnectionState(remote, BluetoothProfile.GATT) == BluetoothProfile.STATE_CONNECTED ||
                    manager.getConnectionState(remote, BluetoothProfile.GATT_SERVER) == BluetoothProfile.STATE_CONNECTED
            } else {
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error checking system GATT connection state for $deviceAddress", e)
            false
        }
    }

    /**
     * Synchronizes connection state with Android's system Bluetooth stack.
     * Avoids holding an unnecessary persistent GATT connection when the band is already
     * connected via Google Health; opens GATT on demand when sending haptic alerts.
     */
    open suspend fun syncConnectionState(targetDeviceAddress: String?) = withContext(Dispatchers.IO) {
        refreshKnownDevices()
        if (targetDeviceAddress.isNullOrBlank()) return@withContext

        if (connectedDeviceAddress.equals(targetDeviceAddress, ignoreCase = true) &&
            _connectionState.value == BleConnectionState.Connected &&
            activeGatt != null
        ) {
            return@withContext
        }

        if (isDeviceConnectedToSystem(targetDeviceAddress)) {
            _connectionState.value = BleConnectionState.ConnectedViaSystem
        } else if (_connectionState.value == BleConnectionState.ConnectedViaSystem) {
            _connectionState.value = BleConnectionState.Disconnected
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            val device = result?.device ?: return
            val address = device.address ?: return
            val deviceName = try {
                device.name?.takeIf { it.isNotBlank() }
                    ?: result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
                    ?: "Unknown Device"
            } catch (_: SecurityException) {
                "Unknown Device"
            }
            val rssi = result.rssi
            val newBleDevice = BleDevice(name = deviceName, address = address, rssi = rssi)

            val snapshotToEmit: List<BleDevice>? = synchronized(scanLock) {
                val previous = discoveredDevices[address]
                if (previous == newBleDevice) return@synchronized null

                val isNewDevice = previous == null
                discoveredDevices[address] = newBleDevice

                val now = SystemClock.elapsedRealtime()
                if (isNewDevice || (now - lastScanEmitElapsedMs >= SCAN_EMIT_THROTTLE_MS)) {
                    lastScanEmitElapsedMs = now
                    discoveredDevices.values.toList()
                } else {
                    null
                }
            }

            snapshotToEmit?.let { _scannedDevices.value = it }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "BLE Scan failed with error code: $errorCode")
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    open fun startScan(scanDurationMs: Long = 10000L) {
        refreshKnownDevices()

        val ctx = appContext
        if (ctx != null && !BlePermissionHelper.hasScanPermission(ctx)) {
            Log.w(TAG, "Missing Bluetooth scan permission")
            _connectionState.value = BleConnectionState.Error("Bluetooth permission required")
            _isScanning.value = false
            return
        }

        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            Log.w(TAG, "Bluetooth is disabled or not supported")
            _connectionState.value = BleConnectionState.Error("Bluetooth is turned off")
            return
        }
        val scanner = bluetoothAdapter.bluetoothLeScanner ?: return

        stopScan()
        synchronized(scanLock) {
            discoveredDevices.clear()
            lastScanEmitElapsedMs = 0L
        }
        _scannedDevices.value = emptyList()
        _isScanning.value = true

        try {
            val scanSettings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, scanSettings, scanCallback)
            scanJob = scope.launch {
                delay(scanDurationMs)
                stopScan()
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing permission for BLE scan", e)
            _connectionState.value = BleConnectionState.Error("Bluetooth permission required")
            _isScanning.value = false
        } catch (e: Exception) {
            Log.e(TAG, "Error starting BLE scan", e)
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    open fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        if (_isScanning.value) {
            try {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
            } catch (e: SecurityException) {
                Log.e(TAG, "Missing permission for stopping BLE scan", e)
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping BLE scan", e)
            }
            _isScanning.value = false
            val finalSnapshot = synchronized(scanLock) {
                if (discoveredDevices.isNotEmpty()) discoveredDevices.values.toList() else null
            }
            finalSnapshot?.let { _scannedDevices.value = it }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt?, status: Int, newState: Int) {
            Log.d(TAG, "onConnectionStateChange: status=$status, newState=$newState")
            if (status == BluetoothGatt.GATT_SUCCESS) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        _connectionState.value = BleConnectionState.Connected
                        connectedDeviceAddress = gatt?.device?.address
                        cachedTrackerChars = null
                        negotiatedFragmentSize = GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE
                        try {
                            gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                        } catch (_: Exception) {
                        }
                        if (gatt?.discoverServices() != true) {
                            completeConnect(false)
                        }
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        val addr = gatt?.device?.address
                        closeGattSafely(gatt)
                        cleanupGatt()
                        _connectionState.value = if (addr != null && isDeviceConnectedToSystem(addr)) {
                            BleConnectionState.ConnectedViaSystem
                        } else {
                            BleConnectionState.Disconnected
                        }
                        failAllPendingCallbacks()
                    }
                }
            } else {
                val addr = gatt?.device?.address
                closeGattSafely(gatt)
                cleanupGatt()
                _connectionState.value = if (addr != null && isDeviceConnectedToSystem(addr)) {
                    BleConnectionState.ConnectedViaSystem
                } else {
                    BleConnectionState.Error("GATT operation failed with status $status")
                }
                failAllPendingCallbacks()
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt?, status: Int) {
            Log.d(TAG, "onServicesDiscovered: status=$status")
            val success = status == BluetoothGatt.GATT_SUCCESS
            cachedTrackerChars = if (success && gatt != null) {
                findFitbitTrackerCharacteristics(gatt)
            } else {
                null
            }
            completeConnect(success)
        }

        override fun onMtuChanged(gatt: BluetoothGatt?, mtu: Int, status: Int) {
            Log.d(TAG, "onMtuChanged: mtu=$mtu, status=$status")
            val payloadSize = if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                (mtu - 3).coerceIn(GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE, GattlinkSession.MAX_PACKET_SIZE)
            } else {
                GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE
            }
            negotiatedFragmentSize = payloadSize
            activeGoldenGateClient?.updateFragmentSize(payloadSize)
            completeMtu(payloadSize)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt?,
            descriptor: BluetoothGattDescriptor?,
            status: Int
        ) {
            Log.d(TAG, "onDescriptorWrite: uuid=${descriptor?.uuid}, status=$status")
            completeDescriptorWrite(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt?,
            characteristic: BluetoothGattCharacteristic?,
            status: Int
        ) {
            completeWrite(status == BluetoothGatt.GATT_SUCCESS)
        }

        // Android 13+ (API 33+)
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == FitbitGattUuids.TRACKER_RX_CHAR) {
                activeGoldenGateClient?.onRxNotification(value)
            }
        }

        // Android 12 and below (API < 33)
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                characteristic.uuid == FitbitGattUuids.TRACKER_RX_CHAR
            ) {
                val value = characteristic.value ?: return
                activeGoldenGateClient?.onRxNotification(value.copyOf())
            }
        }
    }

    private fun completeConnect(success: Boolean) {
        val callback = onConnectedContinuation
        onConnectedContinuation = null
        callback?.invoke(success)
    }

    private fun completeMtu(fragmentSize: Int) {
        val callback = onMtuContinuation
        onMtuContinuation = null
        callback?.invoke(fragmentSize)
    }

    private fun completeDescriptorWrite(success: Boolean) {
        val callback = onDescriptorWriteContinuation
        onDescriptorWriteContinuation = null
        callback?.invoke(success)
    }

    private fun completeWrite(success: Boolean) {
        val callback = onWriteContinuation
        onWriteContinuation = null
        callback?.invoke(success)
    }

    private fun failAllPendingCallbacks() {
        completeConnect(false)
        completeMtu(GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE)
        completeDescriptorWrite(false)
        completeWrite(false)
    }

    @SuppressLint("MissingPermission")
    private fun closeGattSafely(gatt: BluetoothGatt?) {
        try {
            gatt?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing GATT", e)
        }
    }

    @SuppressLint("MissingPermission")
    open suspend fun connectDevice(deviceAddress: String): Boolean = withContext(Dispatchers.IO) {
        gattMutex.withLock {
            if (connectedDeviceAddress.equals(deviceAddress, ignoreCase = true) &&
                _connectionState.value == BleConnectionState.Connected &&
                activeGatt != null
            ) {
                return@withContext true
            }
            connectDeviceInternal(deviceAddress)
        }
    }

    @SuppressLint("MissingPermission")
    open fun disconnect() {
        scope.launch {
            gattMutex.withLock {
                disconnectInternal()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun disconnectInternal() {
        activeGoldenGateClient?.close()
        activeGoldenGateClient = null
        val gatt = activeGatt
        if (gatt == null && _connectionState.value == BleConnectionState.Disconnected) {
            return
        }
        _connectionState.value = BleConnectionState.Disconnecting
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting GATT", e)
        } finally {
            cleanupGatt()
            _connectionState.value = BleConnectionState.Disconnected
        }
    }

    private fun cleanupGatt() {
        activeGatt = null
        connectedDeviceAddress = null
        cachedTrackerChars = null
        negotiatedFragmentSize = GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE
    }

    /**
     * Triggers a physical haptic vibration on Fitbit Air using the verified Golden Gate
     * stack (`ABBAFF00` GATT -> Gattlink -> IPv4/UDP -> DTLS 1.2 PSK -> CoAP `/settings`).
     *
     * Never falls back to writing arbitrary bytes to unrelated characteristics, so success
     * is only reported when Fitbit Air actually acknowledges the CoAP haptic command.
     */
    open suspend fun sendVibrationPatternHex(
        deviceAddress: String? = null,
        hexPattern: String
    ): Result<Unit> {
        val bytes = HexUtils.hexToByteArray(hexPattern)
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Vibration pattern cannot be empty"))
        }
        val cadence = FitbitHapticProtocol.cadenceFromHexPattern(hexPattern)
        return sendFitbitAirHaptic(deviceAddress, cadence)
    }

    @SuppressLint("MissingPermission")
    suspend fun sendFitbitAirHaptic(
        deviceAddress: String? = null,
        cadence: FitbitHapticProtocol.HapticCadence
    ): Result<Unit> = withContext(Dispatchers.IO) {
        gattMutex.withLock {
            val address = deviceAddress ?: connectedDeviceAddress
            if (address.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException("No target Fitbit Air address selected"))
            }

            // Connect cleanly if we don't already have an active GATT handle for this device
            if (activeGatt == null ||
                !connectedDeviceAddress.equals(address, ignoreCase = true) ||
                _connectionState.value != BleConnectionState.Connected
            ) {
                val connected = connectDeviceInternal(address)
                if (!connected) {
                    return@withContext Result.failure(
                        IllegalStateException("Could not connect to Fitbit Air ($address)")
                    )
                }
            }

            val gatt = activeGatt
                ?: return@withContext Result.failure(IllegalStateException("Bluetooth GATT handle unavailable"))

            val tracker = cachedTrackerChars
                ?: findFitbitTrackerCharacteristics(gatt)?.also { cachedTrackerChars = it }
                ?: return@withContext Result.failure(
                    IllegalStateException(
                        "Fitbit Air tracker channel (ABBAFF00) not found on this device. " +
                            "Verify you selected your Fitbit Air."
                    )
                )

            try {
                // 0. Request high BLE connection priority up front so MTU, CCCD, Gattlink, and
                //    both DTLS handshakes run at ~11-15ms intervals instead of low-power intervals.
                try {
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                } catch (_: Exception) {
                }

                // 1. Request a larger ATT MTU so DTLS flights use fewer BLE packets
                val fragmentSize = requestAttMtu(gatt)

                // 2. Create Golden Gate client BEFORE enabling notifications so passive monitor
                //    immediately sees any active Google Health traffic on ABBAFF02
                val client = FitbitGoldenGateClient(
                    sendTxPacket = { packet -> writeCharacteristicAwaitingCallback(gatt, tracker.tx, packet) },
                    log = { msg -> Log.d(TAG, "[FitbitAir] $msg") },
                    maxFragmentSize = fragmentSize
                )
                activeGoldenGateClient = client

                // 3. Subscribe to ABBAFF02 notifications
                val subscribed = enableNotifications(gatt, tracker.rx)
                if (!subscribed) {
                    return@withContext Result.failure(
                        IllegalStateException("Failed to enable notifications on Fitbit Air (ABBAFF02)")
                    )
                }

                // 4. Execute Golden Gate Gattlink -> DTLS 1.2 PSK -> CoAP /settings haptic cadence
                client.executeHaptic(cadence)
            } finally {
                activeGoldenGateClient?.close()
                activeGoldenGateClient = null

                try {
                    gatt.setCharacteristicNotification(tracker.rx, false)
                } catch (_: Exception) {
                }
                try {
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                } catch (_: Exception) {
                }

                // Release our transient GATT handle so Google Health keeps an unobstructed link
                disconnectInternal()
                if (isDeviceConnectedToSystem(address)) {
                    _connectionState.value = BleConnectionState.ConnectedViaSystem
                }
            }
        }
    }

    /**
     * Holds a single Fitbit Air Golden Gate session open and continuously pulses wrist vibrations
     * until the calling coroutine is cancelled (user dismisses or snoozes the alarm).
     */
    @SuppressLint("MissingPermission")
    open suspend fun runFitbitAirAlarmLoop(
        deviceAddress: String? = null,
        pulseIntervalMs: Long = 1_400L,
        onConnected: () -> Unit = {},
        onPulseSent: () -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        gattMutex.withLock {
            val address = deviceAddress ?: connectedDeviceAddress
            if (address.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException("No Fitbit Air paired"))
            }

            if (activeGatt == null ||
                !connectedDeviceAddress.equals(address, ignoreCase = true) ||
                _connectionState.value != BleConnectionState.Connected
            ) {
                val connected = connectDeviceInternal(address)
                if (!connected) {
                    return@withContext Result.failure(
                        IllegalStateException("Could not connect to Fitbit Air ($address)")
                    )
                }
            }

            val gatt = activeGatt
                ?: return@withContext Result.failure(IllegalStateException("Bluetooth GATT handle unavailable"))

            val tracker = cachedTrackerChars
                ?: findFitbitTrackerCharacteristics(gatt)?.also { cachedTrackerChars = it }
                ?: return@withContext Result.failure(
                    IllegalStateException("Fitbit Air tracker channel (ABBAFF00) not found")
                )

            try {
                try {
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                } catch (_: Exception) {
                }
                val fragmentSize = requestAttMtu(gatt)
                val client = FitbitGoldenGateClient(
                    sendTxPacket = { packet -> writeCharacteristicAwaitingCallback(gatt, tracker.tx, packet) },
                    log = { msg -> Log.d(TAG, "[FitbitAirAlarm] $msg") },
                    maxFragmentSize = fragmentSize
                )
                activeGoldenGateClient = client

                val subscribed = enableNotifications(gatt, tracker.rx)
                if (!subscribed) {
                    return@withContext Result.failure(
                        IllegalStateException("Failed to enable notifications on Fitbit Air")
                    )
                }

                client.runContinuousAlarm(
                    pulseIntervalMs = pulseIntervalMs,
                    onConnected = onConnected,
                    onPulseSent = onPulseSent
                )
            } finally {
                activeGoldenGateClient?.close()
                activeGoldenGateClient = null
                try {
                    gatt.setCharacteristicNotification(tracker.rx, false)
                } catch (_: Exception) {
                }
                try {
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                } catch (_: Exception) {
                }
                disconnectInternal()
                if (isDeviceConnectedToSystem(address)) {
                    _connectionState.value = BleConnectionState.ConnectedViaSystem
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestAttMtu(gatt: BluetoothGatt): Int {
        return withTimeoutOrNull(GATT_MTU_TIMEOUT_MS) {
            suspendCancellableCoroutine<Int> { continuation ->
                continuation.invokeOnCancellation { onMtuContinuation = null }
                onMtuContinuation = { size ->
                    if (continuation.isActive) continuation.resume(size)
                }
                val requested = try {
                    gatt.requestMtu(REQUESTED_ATT_MTU)
                } catch (_: Exception) {
                    false
                }
                if (!requested) {
                    onMtuContinuation = null
                    if (continuation.isActive) {
                        continuation.resume(GattlinkSession.DEFAULT_MAX_FRAGMENT_SIZE)
                    }
                }
            }
        } ?: negotiatedFragmentSize
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private suspend fun enableNotifications(
        gatt: BluetoothGatt,
        rxCharacteristic: BluetoothGattCharacteristic
    ): Boolean {
        val localEnabled = try {
            gatt.setCharacteristicNotification(rxCharacteristic, true)
        } catch (e: Exception) {
            Log.e(TAG, "setCharacteristicNotification failed", e)
            false
        }
        if (!localEnabled) return false

        val cccd = rxCharacteristic.getDescriptor(FitbitGattUuids.CCCD)
            ?: return true // Some devices have notifications enabled without explicit CCCD

        return withTimeoutOrNull(GATT_DESCRIPTOR_TIMEOUT_MS) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                continuation.invokeOnCancellation { onDescriptorWriteContinuation = null }
                onDescriptorWriteContinuation = { ok ->
                    if (continuation.isActive) continuation.resume(ok)
                }

                val started = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val code = gatt.writeDescriptor(
                            cccd,
                            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        )
                        code == android.bluetooth.BluetoothStatusCodes.SUCCESS
                    } else {
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(cccd)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "writeDescriptor(CCCD) failed", e)
                    false
                }

                if (!started) {
                    onDescriptorWriteContinuation = null
                    if (continuation.isActive) continuation.resume(false)
                }
            }
        } ?: false
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeCharacteristicAwaitingCallback(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ): Boolean {
        return withTimeoutOrNull(GATT_WRITE_TIMEOUT_MS) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                continuation.invokeOnCancellation { onWriteContinuation = null }
                onWriteContinuation = { success ->
                    if (continuation.isActive) continuation.resume(success)
                }
                val started = writeCharacteristicValue(gatt, characteristic, value)
                if (!started) {
                    onWriteContinuation = null
                    if (continuation.isActive) continuation.resume(false)
                }
            }
        } ?: false
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectDeviceInternal(deviceAddress: String): Boolean {
        val ctx = appContext
        if (ctx != null && !BlePermissionHelper.hasConnectPermission(ctx)) {
            _connectionState.value = BleConnectionState.Error("Bluetooth permission required")
            return false
        }

        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            _connectionState.value = BleConnectionState.Error("Bluetooth disabled")
            return false
        }

        val device: BluetoothDevice = try {
            bluetoothAdapter.getRemoteDevice(deviceAddress)
        } catch (e: Exception) {
            Log.e(TAG, "Invalid device address: $deviceAddress", e)
            _connectionState.value = BleConnectionState.Error("Invalid address")
            return false
        }

        val systemConnectedBefore = isDeviceConnectedToSystem(deviceAddress)
        val maxAttempts = if (systemConnectedBefore) 2 else 1

        for (attempt in 1..maxAttempts) {
            disconnectInternal()
            _connectionState.value = BleConnectionState.Connecting

            val connected = withTimeoutOrNull(GATT_CONNECT_TIMEOUT_MS) {
                suspendCancellableCoroutine<Boolean> { continuation ->
                    continuation.invokeOnCancellation {
                        onConnectedContinuation = null
                    }
                    onConnectedContinuation = { result ->
                        if (continuation.isActive) {
                            continuation.resume(result)
                        }
                    }
                    try {
                        val gatt = device.connectGatt(
                            appContext,
                            false,
                            gattCallback,
                            BluetoothDevice.TRANSPORT_LE
                        )
                        activeGatt = gatt
                        if (gatt == null) {
                            onConnectedContinuation = null
                            if (continuation.isActive) {
                                continuation.resume(false)
                            }
                        }
                    } catch (e: SecurityException) {
                        Log.e(TAG, "Missing permission for connectGatt", e)
                        onConnectedContinuation = null
                        if (continuation.isActive) {
                            continuation.resume(false)
                        }
                    }
                }
            } ?: false

            if (connected) {
                return true
            }

            if (attempt < maxAttempts) {
                delay(SYSTEM_CONNECTED_RETRY_DELAY_MS)
            }
        }

        disconnectInternal()
        if (isDeviceConnectedToSystem(deviceAddress)) {
            _connectionState.value = BleConnectionState.ConnectedViaSystem
        } else {
            _connectionState.value = BleConnectionState.Error("Connection timed out")
        }
        return false
    }

    private fun findFitbitTrackerCharacteristics(gatt: BluetoothGatt): TrackerCharacteristics? {
        val trackerService = gatt.getService(FitbitGattUuids.TRACKER_SERVICE) ?: return null
        val tx = trackerService.getCharacteristic(FitbitGattUuids.TRACKER_TX_CHAR) ?: return null
        val rx = trackerService.getCharacteristic(FitbitGattUuids.TRACKER_RX_CHAR) ?: return null
        return TrackerCharacteristics(tx = tx, rx = rx)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun writeCharacteristicValue(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ): Boolean {
        return try {
            val writeType =
                if ((characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val result = gatt.writeCharacteristic(characteristic, value, writeType)
                result == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                characteristic.value = value
                characteristic.writeType = writeType
                gatt.writeCharacteristic(characteristic)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error writing characteristic", e)
            false
        }
    }

    open fun close() {
        stopScan()
        disconnect()
    }
}
