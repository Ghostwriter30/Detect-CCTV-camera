package com.example

import com.example.domain.CameraSignatureCatalog
import com.example.domain.PathLossEnvironment
import com.example.domain.ThreatLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSignatureCatalogTest {

    @Test
    fun detectsCameraByKeyword() {
        val eval = CameraSignatureCatalog.evaluateSignal(
            name = "ESP32-CAM-Gate",
            macOrHost = "AA:BB:CC:11:22:33"
        )
        assertEquals(ThreatLevel.CAMERA_MATCH, eval.threatLevel)
        assertEquals("ESP32-CAM", eval.vendor)
    }

    @Test
    fun detectsCameraByOuiPrefix() {
        val eval = CameraSignatureCatalog.evaluateSignal(
            name = "Device-4419",
            macOrHost = "44:19:B6:01:02:03"
        )
        assertEquals(ThreatLevel.CAMERA_MATCH, eval.threatLevel)
        assertEquals("Hikvision", eval.vendor)
    }

    @Test
    fun detectsCameraByOpenRtspPort() {
        val eval = CameraSignatureCatalog.evaluateSignal(
            name = "192.168.1.44",
            macOrHost = "192.168.1.44",
            openPorts = listOf(554, 80)
        )
        assertEquals(ThreatLevel.CAMERA_MATCH, eval.threatLevel)
    }

    @Test
    fun estimatesReasonableBleAndWifiDistancesWithin59Meters() {
        val nearBle = CameraSignatureCatalog.estimateBleDistanceMeters(
            rssiDbm = -62,
            txPowerDbm = -59,
            environment = PathLossEnvironment.MIXED_STANDARD
        )
        val farBle = CameraSignatureCatalog.estimateBleDistanceMeters(
            rssiDbm = -98,
            txPowerDbm = -59,
            environment = PathLossEnvironment.MIXED_STANDARD
        )
        assertTrue(nearBle < 5f)
        assertTrue(farBle in 30f..59f)

        val wifiDist = CameraSignatureCatalog.estimateWifiDistanceMeters(
            rssiDbm = -72,
            frequencyMhz = 2437,
            environment = PathLossEnvironment.MIXED_STANDARD
        )
        assertTrue(wifiDist in 5f..59f)
    }
}
