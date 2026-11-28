package com.example.data.scanner

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class BleObservation(
    val address: String,
    val name: String?,
    val rssi: Int,
    val txPowerDbm: Int?,
    val manufacturerIds: List<Int>,
    val serviceUuids: List<String>,
    val timestampMs: Long
)

class BleCameraScanner(private val context: Context) {

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    fun isSupported(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
            bluetoothManager?.adapter != null

    fun isEnabled(): Boolean = bluetoothManager?.adapter?.isEnabled == true

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun observeBleDevices(): Flow<BleObservation> = callbackFlow {
        val adapter: BluetoothAdapter? = bluetoothManager?.adapter
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null || !hasScanPermission()) {
            close()
            return@callbackFlow
        }

        val canReadConnectName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                emitResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { emitResult(it) }
            }

            private fun emitResult(result: ScanResult) {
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
                    ?: if (canReadConnectName) {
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

                trySend(
                    BleObservation(
                        address = result.device?.address ?: "00:00:00:00:00:00",
                        name = deviceName,
                        rssi = result.rssi,
                        txPowerDbm = txPower,
                        manufacturerIds = mfgIds,
                        serviceUuids = serviceUuids,
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(null, settings, callback)
        } catch (_: SecurityException) {
            close()
            return@callbackFlow
        } catch (_: IllegalStateException) {
            close()
            return@callbackFlow
        }

        awaitClose {
            try {
                if (adapter.isEnabled) {
                    scanner.stopScan(callback)
                }
            } catch (_: Exception) {
            }
        }
    }
}
