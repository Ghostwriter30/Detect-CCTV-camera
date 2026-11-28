package com.example

import com.example.data.local.AuthorizedCameraEntity
import com.example.data.local.CameraStatusValues
import com.example.data.local.DetectedCameraEntity
import com.example.domain.TransportType
import com.example.ui.screens.DeviceConnectionStatus
import com.example.ui.screens.DiscoveredDeviceFilter
import com.example.ui.screens.DiscoveredDeviceMapper
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoveredDeviceMapperTest {

    @Test
    fun mapsBleAndWifiRoomRecordsToConnectedAndOfflineAndFilters() {
        val bleConnected = DetectedCameraEntity(
            cameraKey = "BLE_AA:BB:CC:11:22:33",
            displayName = "Wyze Cam BLE",
            address = "AA:BB:CC:11:22:33",
            vendor = "Wyze",
            discoverySource = TransportType.BLE.name,
            threatLevel = "CAMERA_MATCH",
            matchReason = "BLE camera signature",
            status = CameraStatusValues.ACTIVE_IN_RANGE,
            rssiDbm = -62,
            distanceMeters = 9.5f,
            openPortsCsv = "",
            firstDetectedMs = 1_000L,
            lastSeenMs = 5_000L,
            detectionCount = 3
        )
        val wifiOffline = DetectedCameraEntity(
            cameraKey = "WIFI_11:22:33:44:55:66",
            displayName = "Hidden_Cam_AP",
            address = "11:22:33:44:55:66",
            vendor = "Reolink",
            discoverySource = TransportType.WIFI_AP.name,
            threatLevel = "CAMERA_MATCH",
            matchReason = "Wi-Fi SSID signature",
            status = CameraStatusValues.OFFLINE_STALE,
            rssiDbm = -79,
            distanceMeters = 32f,
            openPortsCsv = "",
            firstDetectedMs = 1_000L,
            lastSeenMs = 2_000L,
            detectionCount = 1
        )
        val lanUnreachableAuth = DetectedCameraEntity(
            cameraKey = "LAN_192.168.1.44",
            displayName = "Lobby ONVIF",
            address = "192.168.1.44",
            vendor = "Hikvision",
            discoverySource = TransportType.LAN_HOST.name,
            threatLevel = "CAMERA_MATCH",
            matchReason = "Open RTSP port",
            status = CameraStatusValues.VERIFIED_SAFE,
            rssiDbm = -50,
            distanceMeters = 10f,
            openPortsCsv = "554,8000",
            firstDetectedMs = 1_000L,
            lastSeenMs = 4_000L,
            detectionCount = 2
        )
        val authRecord = AuthorizedCameraEntity(
            id = 1L,
            name = "Lobby ONVIF",
            hostIp = "192.168.1.44",
            lastReachable = false,
            lastCheckedMs = 6_000L
        )

        val mapped = DiscoveredDeviceMapper.map(
            cameras = listOf(bleConnected, wifiOffline, lanUnreachableAuth),
            authorizedCameras = listOf(authRecord)
        )

        assertEquals(3, mapped.size)
        assertEquals(DeviceConnectionStatus.CONNECTED, mapped[0].connectionStatus)
        assertEquals("BLE", mapped[0].transportLabel)

        assertEquals(DeviceConnectionStatus.OFFLINE, mapped[1].connectionStatus)
        assertEquals("Wi-Fi AP", mapped[1].transportLabel)

        assertEquals(DeviceConnectionStatus.OFFLINE, mapped[2].connectionStatus)
        assertEquals("Wi-Fi LAN", mapped[2].transportLabel)

        assertEquals(1, DiscoveredDeviceMapper.filter(mapped, DiscoveredDeviceFilter.BLE).size)
        assertEquals(2, DiscoveredDeviceMapper.filter(mapped, DiscoveredDeviceFilter.WIFI).size)
        assertEquals(1, DiscoveredDeviceMapper.filter(mapped, DiscoveredDeviceFilter.CONNECTED).size)
        assertEquals(2, DiscoveredDeviceMapper.filter(mapped, DiscoveredDeviceFilter.OFFLINE).size)
    }
}
