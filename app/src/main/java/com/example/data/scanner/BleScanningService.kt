package com.example.data.scanner

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed interface BleServiceState {
    data object Idle : BleServiceState
    data class Scanning(val discoveredCount: Int, val packetsProcessed: Long) : BleServiceState
    data class PermissionRequired(val missingPermissions: List<String>) : BleServiceState
    data object BluetoothDisabled : BleServiceState
    data object HardwareUnsupported : BleServiceState
    data class ScanFailed(val errorCode: Int, val reason: String) : BleServiceState
}

object BleScanStateHolder {
    private val _serviceState = MutableStateFlow<BleServiceState>(BleServiceState.Idle)
    val serviceState: StateFlow<BleServiceState> = _serviceState.asStateFlow()

    private val _observations = MutableStateFlow<Map<String, BleObservation>>(emptyMap())
    val observations: StateFlow<Map<String, BleObservation>> = _observations.asStateFlow()

    private var packetCounter = 0L

    internal fun updateServiceState(state: BleServiceState) {
        _serviceState.value = state
    }

    internal fun recordObservation(observation: BleObservation) {
        packetCounter += 1
        _observations.update { current ->
            val mutable = current.toMutableMap()
            mutable[observation.address] = observation
            mutable
        }
        _serviceState.value = BleServiceState.Scanning(
            discoveredCount = _observations.value.size,
            packetsProcessed = packetCounter
        )
    }

    internal fun pruneOlderThan(cutoffEpochMs: Long) {
        _observations.update { current ->
            current.filterValues { it.timestampMs >= cutoffEpochMs }
        }
    }

    internal fun resetOnStop() {
        packetCounter = 0L
        _serviceState.value = BleServiceState.Idle
    }
}

class BleScanningService : Service() {

    companion object {
        const val ACTION_START_SCAN = "com.example.action.START_BLE_SCAN"
        const val ACTION_STOP_SCAN = "com.example.action.STOP_BLE_SCAN"
        private const val CHANNEL_ID = "camguard_ble_scanner_service"
        private const val NOTIFICATION_ID = 5902

        fun start(context: Context): Boolean {
            val status = BlePermissionHelper.getStatus(context)
            if (!status.bleHardwareSupported) {
                BleScanStateHolder.updateServiceState(BleServiceState.HardwareUnsupported)
                return false
            }
            if (!status.allBlePermissionsGranted) {
                BleScanStateHolder.updateServiceState(
                    BleServiceState.PermissionRequired(status.missingPermissions)
                )
                return false
            }
            if (!status.bluetoothEnabled) {
                BleScanStateHolder.updateServiceState(BleServiceState.BluetoothDisabled)
                return false
            }

            val intent = Intent(context, BleScanningService::class.java).apply {
                action = ACTION_START_SCAN
            }
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun stop(context: Context) {
            val intent = Intent(context, BleScanningService::class.java).apply {
                action = ACTION_STOP_SCAN
            }
            context.stopService(intent)
            BleScanStateHolder.resetOnStop()
        }
    }

    inner class LocalBinder : Binder() {
        fun getService(): BleScanningService = this@BleScanningService
    }

    private val binder = LocalBinder()
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var isScanning = false
    private var receiverRegistered = false
    private var lastNotificationUpdateMs = 0L

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                    stopBleScanInternal()
                    BleScanStateHolder.updateServiceState(BleServiceState.BluetoothDisabled)
                    stopForegroundAndSelf()
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { handleScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            val reason = when (errorCode) {
                SCAN_FAILED_ALREADY_STARTED -> "BLE scan already started"
                SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> "App registration failed; toggle Bluetooth"
                SCAN_FAILED_INTERNAL_ERROR -> "Bluetooth stack internal error"
                SCAN_FAILED_FEATURE_UNSUPPORTED -> "BLE scanning unsupported on this device"
                5 -> "Out of hardware scan resources"
                6 -> "Scanning throttled by system"
                else -> "BLE scan error ($errorCode)"
            }
            BleScanStateHolder.updateServiceState(BleServiceState.ScanFailed(errorCode, reason))
            updateNotification("BLE scan error: $reason")
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bluetoothAdapter = manager?.adapter
        registerBluetoothStateReceiver()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SCAN) {
            stopBleScanInternal()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        val status = BlePermissionHelper.getStatus(this)
        if (!status.bleHardwareSupported) {
            BleScanStateHolder.updateServiceState(BleServiceState.HardwareUnsupported)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!status.allBlePermissionsGranted) {
            BleScanStateHolder.updateServiceState(
                BleServiceState.PermissionRequired(status.missingPermissions)
            )
            stopSelf()
            return START_NOT_STICKY
        }

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification("Scanning nearby BLE devices (59m radius)..."),
                fgsType
            )
        } catch (_: SecurityException) {
            BleScanStateHolder.updateServiceState(
                BleServiceState.PermissionRequired(status.missingPermissions)
            )
            stopSelf()
            return START_NOT_STICKY
        }

        if (!status.bluetoothEnabled) {
            BleScanStateHolder.updateServiceState(BleServiceState.BluetoothDisabled)
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        startBleScanInternal(status.hasConnectPermission)
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startBleScanInternal(hasConnectPermission: Boolean) {
        if (isScanning) return
        val adapter = bluetoothAdapter
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null) {
            BleScanStateHolder.updateServiceState(BleServiceState.BluetoothDisabled)
            return
        }
        bleScanner = scanner

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0L)
            .build()

        try {
            scanner.startScan(null, settings, scanCallback)
            isScanning = true
            BleScanStateHolder.updateServiceState(
                BleServiceState.Scanning(
                    discoveredCount = BleScanStateHolder.observations.value.size,
                    packetsProcessed = 0L
                )
            )
        } catch (_: SecurityException) {
            isScanning = false
            val missing = BlePermissionHelper.getStatus(this).missingPermissions
            BleScanStateHolder.updateServiceState(BleServiceState.PermissionRequired(missing))
            stopForegroundAndSelf()
        } catch (e: IllegalStateException) {
            isScanning = false
            BleScanStateHolder.updateServiceState(
                BleServiceState.ScanFailed(-1, e.localizedMessage ?: "Scanner unavailable")
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(result: ScanResult) {
        val status = BlePermissionHelper.getStatus(this)
        val record = result.scanRecord
        val mfgIds = mutableListOf<Int>()
        val mfgData = record?.manufacturerSpecificData
        if (mfgData != null) {
            for (i in 0 until mfgData.size()) {
                mfgIds.add(mfgData.keyAt(i))
            }
        }
        val serviceUuids = record?.serviceUuids?.map { it.uuid.toString() }.orEmpty()

        val deviceName = record?.deviceName
            ?: if (status.hasConnectPermission) {
                try {
                    result.device?.name
                } catch (_: SecurityException) {
                    null
                }
            } else {
                null
            }

        val txPower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            result.txPower != ScanResult.TX_POWER_NOT_PRESENT
        ) {
            result.txPower
        } else {
            record?.txPowerLevel?.takeIf { it != Int.MIN_VALUE }
        }

        val observation = BleObservation(
            address = result.device?.address ?: "00:00:00:00:00:00",
            name = deviceName,
            rssi = result.rssi,
            txPowerDbm = txPower,
            manufacturerIds = mfgIds,
            serviceUuids = serviceUuids,
            timestampMs = System.currentTimeMillis()
        )
        BleScanStateHolder.recordObservation(observation)

        val now = System.currentTimeMillis()
        if (now - lastNotificationUpdateMs >= 4_000L) {
            lastNotificationUpdateMs = now
            val count = BleScanStateHolder.observations.value.size
            updateNotification("Active BLE Shield • $count nearby devices discovered")
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScanInternal() {
        if (!isScanning) return
        isScanning = false
        try {
            if (bluetoothAdapter?.isEnabled == true && BlePermissionHelper.getStatus(this).hasScanPermission) {
                bleScanner?.stopScan(scanCallback)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopForegroundAndSelf() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerBluetoothStateReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(bluetoothStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(bluetoothStateReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, BleScanningService::class.java).apply {
            action = ACTION_STOP_SCAN
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ghost_MPJK BLE Scanner")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Stop Scan", stopPendingIntent)
            .build()
    }

    private fun updateNotification(contentText: String) {
        if (!BlePermissionHelper.getStatus(this).hasNotificationPermission) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "BLE Device Discovery Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status while scanning nearby Bluetooth LE devices."
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopBleScanInternal()
        if (receiverRegistered) {
            try {
                unregisterReceiver(bluetoothStateReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        BleScanStateHolder.resetOnStop()
        super.onDestroy()
    }
}
