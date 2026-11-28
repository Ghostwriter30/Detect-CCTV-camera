package com.example.data.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

data class WifiPermissionStatus(
    val wifiHardwareSupported: Boolean,
    val wifiEnabled: Boolean,
    val wifiConnected: Boolean,
    val hasFineLocationPermission: Boolean,
    val hasCoarseLocationPermission: Boolean,
    val hasNearbyWifiPermission: Boolean,
    val isLocationServicesEnabled: Boolean,
    val isScanThrottleEnabled: Boolean,
    val missingPermissions: List<String>
) {
    /**
     * Per Android Wi-Fi scanning requirements (Android 10+ / API 29+):
     * WifiManager.startScan() and WifiManager.getScanResults() require ACCESS_FINE_LOCATION,
     * ACCESS_WIFI_STATE / CHANGE_WIFI_STATE, and system Location Services enabled.
     * Android 13+ also uses NEARBY_WIFI_DEVICES for nearby Wi-Fi device APIs.
     */
    val canScanWifiNetworks: Boolean
        get() = wifiHardwareSupported &&
            hasFineLocationPermission &&
            isLocationServicesEnabled &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasNearbyWifiPermission || hasFineLocationPermission)
}

object WifiPermissionHelper {

    fun requiredWifiAndLocationPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
    }

    fun getStatus(context: Context): WifiPermissionStatus {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

        val supported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI) &&
            wifiManager != null
        val enabled = wifiManager?.isWifiEnabled == true
        val connected = cm?.activeNetwork?.let { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } == true

        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasNearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val locationEnabled = lm != null && LocationManagerCompat.isLocationEnabled(lm)
        val scanThrottled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiManager != null) {
            try {
                wifiManager.isScanThrottleEnabled
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }

        val missing = requiredWifiAndLocationPermissions().filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }

        return WifiPermissionStatus(
            wifiHardwareSupported = supported,
            wifiEnabled = enabled,
            wifiConnected = connected,
            hasFineLocationPermission = hasFine,
            hasCoarseLocationPermission = hasCoarse,
            hasNearbyWifiPermission = hasNearby,
            isLocationServicesEnabled = locationEnabled,
            isScanThrottleEnabled = scanThrottled,
            missingPermissions = missing
        )
    }
}
