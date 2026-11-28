package com.example

import android.Manifest
import android.os.Build
import com.example.data.scanner.BlePermissionHelper
import com.example.data.scanner.WifiPermissionHelper
import com.example.domain.CameraSignatureCatalog
import com.example.domain.ThreatLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiPermissionHelperTest {

    @Test
    fun wifiAndLocationPermissionsCoverAndroidVersions() {
        val android10 = WifiPermissionHelper.requiredWifiAndLocationPermissions(sdkInt = Build.VERSION_CODES.Q)
        assertTrue(android10.contains(Manifest.permission.ACCESS_FINE_LOCATION))
        assertTrue(android10.contains(Manifest.permission.ACCESS_COARSE_LOCATION))

        val android13 = WifiPermissionHelper.requiredWifiAndLocationPermissions(sdkInt = Build.VERSION_CODES.TIRAMISU)
        assertTrue(android13.contains(Manifest.permission.ACCESS_FINE_LOCATION))
        assertTrue(android13.contains(Manifest.permission.NEARBY_WIFI_DEVICES))

        val unified = BlePermissionHelper.requiredRuntimePermissions(sdkInt = Build.VERSION_CODES.TIRAMISU)
        assertTrue(unified.contains(Manifest.permission.ACCESS_FINE_LOCATION))
        assertTrue(unified.contains(Manifest.permission.NEARBY_WIFI_DEVICES))
        assertTrue(unified.contains(Manifest.permission.BLUETOOTH_SCAN))
    }

    @Test
    fun detectsSurveillanceEquipmentByOnvifAndNvrPorts() {
        val xmeyeEval = CameraSignatureCatalog.evaluateSignal(
            name = "LAN Host (192.168.1.90)",
            macOrHost = "192.168.1.90",
            openPorts = listOf(34567, 80)
        )
        assertEquals(ThreatLevel.CAMERA_MATCH, xmeyeEval.threatLevel)

        val onvifEval = CameraSignatureCatalog.evaluateSignal(
            name = "ONVIF Camera (192.168.1.55)",
            macOrHost = "192.168.1.55",
            openPorts = listOf(8899, 554)
        )
        assertEquals(ThreatLevel.CAMERA_MATCH, onvifEval.threatLevel)
    }
}
