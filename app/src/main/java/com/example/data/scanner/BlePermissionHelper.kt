package com.example.data.scanner

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

data class BlePermissionStatus(
    val bleHardwareSupported: Boolean,
    val bluetoothEnabled: Boolean,
    val hasScanPermission: Boolean,
    val hasConnectPermission: Boolean,
    val hasLocationPermission: Boolean,
    val hasNotificationPermission: Boolean,
    val missingPermissions: List<String>
) {
    val allBlePermissionsGranted: Boolean
        get() = hasScanPermission && hasConnectPermission &&
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || hasLocationPermission)

    val canStartForegroundBleService: Boolean
        get() = bleHardwareSupported && bluetoothEnabled && allBlePermissionsGranted
}

object BlePermissionHelper {

    fun requiredRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        if (sdkInt >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        // ACCESS_FINE_LOCATION is required for WifiManager.startScan()/getScanResults() on Android 10-16, and BLE on <= 11
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun requiredBleOnlyPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        if (sdkInt >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun getStatus(context: Context): BlePermissionStatus {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
        val supported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
            adapter != null
        val enabled = adapter?.isEnabled == true

        val hasScan = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isGranted(context, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
                isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        }

        val hasConnect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isGranted(context, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            true
        }

        val hasLocation = isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
            isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)

        val hasNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }

        val missing = requiredBleOnlyPermissions().filter { !isGranted(context, it) }

        return BlePermissionStatus(
            bleHardwareSupported = supported,
            bluetoothEnabled = enabled,
            hasScanPermission = hasScan,
            hasConnectPermission = hasConnect,
            hasLocationPermission = hasLocation,
            hasNotificationPermission = hasNotifications,
            missingPermissions = missing
        )
    }

    private fun isGranted(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }
}
