package com.example

import com.example.data.local.CameraStatusValues
import com.example.data.local.DetectedCameraDao
import com.example.data.local.DetectedCameraEntity
import com.example.data.local.DetectedCameraRepository
import com.example.domain.DetectedSignal
import com.example.domain.ThreatLevel
import com.example.domain.TransportType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DetectedCameraRepositoryTest {

    private class FakeDetectedCameraDao : DetectedCameraDao {
        private val store = MutableStateFlow<Map<String, DetectedCameraEntity>>(emptyMap())

        override fun observeAll(): Flow<List<DetectedCameraEntity>> =
            store.map { it.values.sortedByDescending { cam -> cam.lastSeenMs } }

        override fun observeBySource(source: String): Flow<List<DetectedCameraEntity>> =
            store.map { it.values.filter { cam -> cam.discoverySource == source } }

        override fun observeActiveCount(): Flow<Int> =
            store.map {
                it.values.count { cam ->
                    cam.status == CameraStatusValues.ACTIVE_IN_RANGE ||
                        cam.status == CameraStatusValues.ACTIVE_OUT_OF_RANGE
                }
            }

        override suspend fun findByKey(cameraKey: String): DetectedCameraEntity? =
            store.value[cameraKey]

        override suspend fun upsert(camera: DetectedCameraEntity) {
            store.value = store.value + (camera.cameraKey to camera)
        }

        override suspend fun updateStatus(cameraKey: String, status: String, acknowledged: Boolean) {
            val existing = store.value[cameraKey] ?: return
            store.value = store.value + (
                cameraKey to existing.copy(status = status, isAcknowledged = acknowledged)
                )
        }

        override suspend fun markStaleAsOffline(cutoffMs: Long) {
            store.value = store.value.mapValues { (_, cam) ->
                if (cam.lastSeenMs < cutoffMs &&
                    (cam.status == CameraStatusValues.ACTIVE_IN_RANGE ||
                        cam.status == CameraStatusValues.ACTIVE_OUT_OF_RANGE)
                ) {
                    cam.copy(status = CameraStatusValues.OFFLINE_STALE)
                } else {
                    cam
                }
            }
        }

        override suspend fun deleteByKey(cameraKey: String) {
            store.value = store.value - cameraKey
        }

        override suspend fun clearAll() {
            store.value = emptyMap()
        }
    }

    @Test
    fun recordsWifiAndBluetoothCameraStatusAndMarksStaleOffline() = runTest {
        val dao = FakeDetectedCameraDao()
        val repository = DetectedCameraRepository(dao)

        val wifiCam = DetectedSignal(
            id = "LAN_192.168.1.50",
            displayName = "ONVIF Camera",
            macOrHost = "192.168.1.50",
            vendor = "Hikvision",
            transport = TransportType.LAN_HOST,
            threatLevel = ThreatLevel.CAMERA_MATCH,
            matchReason = "Open camera port(s): 554, 8899",
            rssiDbm = -52,
            distanceMeters = 12f,
            bearingDegrees = 45f,
            openPorts = listOf(554, 8899),
            lastSeenMs = 1_000L
        )
        val bleCam = DetectedSignal(
            id = "BLE_AA:BB:CC:11:22:33",
            displayName = "Wyze Cam v3",
            macOrHost = "AA:BB:CC:11:22:33",
            vendor = "Wyze",
            transport = TransportType.BLE,
            threatLevel = ThreatLevel.CAMERA_MATCH,
            matchReason = "Matches camera signature \"wyze\"",
            rssiDbm = -88,
            distanceMeters = 72f,
            bearingDegrees = 180f,
            lastSeenMs = 2_000L
        )

        repository.recordDetection(wifiCam, perimeterMeters = 59f)
        repository.recordDetection(wifiCam.copy(lastSeenMs = 3_000L), perimeterMeters = 59f)
        repository.recordDetection(bleCam, perimeterMeters = 59f)

        val stored = repository.allDetectedCameras.first()
        assertEquals(2, stored.size)

        val storedBle = stored.first { it.cameraKey == bleCam.id }
        assertEquals(CameraStatusValues.ACTIVE_OUT_OF_RANGE, storedBle.status)
        assertEquals(1, storedBle.detectionCount)

        val storedWifi = stored.first { it.cameraKey == wifiCam.id }
        assertEquals(CameraStatusValues.ACTIVE_IN_RANGE, storedWifi.status)
        assertEquals(2, storedWifi.detectionCount)
        assertEquals("554,8899", storedWifi.openPortsCsv)

        // Preserves user-assigned TRUSTED status across subsequent detections
        repository.updateCameraStatus(wifiCam.id, CameraStatusValues.VERIFIED_SAFE, true)
        repository.recordDetection(wifiCam.copy(lastSeenMs = 4_000L), perimeterMeters = 59f)
        assertEquals(CameraStatusValues.VERIFIED_SAFE, dao.findByKey(wifiCam.id)?.status)

        // Marks stale active cameras as offline
        repository.markStaleCamerasOffline(cutoffEpochMs = 2_500L)
        assertEquals(CameraStatusValues.OFFLINE_STALE, dao.findByKey(bleCam.id)?.status)
        assertEquals(CameraStatusValues.VERIFIED_SAFE, dao.findByKey(wifiCam.id)?.status)
    }
}
