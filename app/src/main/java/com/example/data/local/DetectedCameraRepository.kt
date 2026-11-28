package com.example.data.local

import com.example.domain.DetectedSignal
import kotlinx.coroutines.flow.Flow

class DetectedCameraRepository(
    private val detectedCameraDao: DetectedCameraDao
) {
    val allDetectedCameras: Flow<List<DetectedCameraEntity>> = detectedCameraDao.observeAll()

    val activeCameraCount: Flow<Int> = detectedCameraDao.observeActiveCount()

    fun observeBySource(source: String): Flow<List<DetectedCameraEntity>> =
        detectedCameraDao.observeBySource(source)

    suspend fun recordDetection(signal: DetectedSignal, perimeterMeters: Float) {
        if (!signal.isCameraThreat()) return

        val existing = detectedCameraDao.findByKey(signal.id)
        val computedStatus = when (existing?.status) {
            CameraStatusValues.VERIFIED_SAFE -> CameraStatusValues.VERIFIED_SAFE
            CameraStatusValues.BLOCKED_FLAGGED -> CameraStatusValues.BLOCKED_FLAGGED
            else -> if (signal.distanceMeters <= perimeterMeters) {
                CameraStatusValues.ACTIVE_IN_RANGE
            } else {
                CameraStatusValues.ACTIVE_OUT_OF_RANGE
            }
        }

        val entity = DetectedCameraEntity(
            cameraKey = signal.id,
            displayName = signal.displayName,
            address = signal.macOrHost,
            vendor = signal.vendor,
            discoverySource = signal.transport.name,
            threatLevel = signal.threatLevel.name,
            matchReason = signal.matchReason,
            status = computedStatus,
            rssiDbm = signal.rssiDbm,
            distanceMeters = signal.distanceMeters,
            openPortsCsv = signal.openPorts.joinToString(","),
            firstDetectedMs = existing?.firstDetectedMs ?: signal.lastSeenMs,
            lastSeenMs = signal.lastSeenMs,
            detectionCount = (existing?.detectionCount ?: 0) + 1,
            isAcknowledged = existing?.isAcknowledged ?: false
        )
        detectedCameraDao.upsert(entity)
    }

    suspend fun updateCameraStatus(cameraKey: String, status: String, acknowledged: Boolean) {
        detectedCameraDao.updateStatus(cameraKey, status, acknowledged)
    }

    suspend fun markStaleCamerasOffline(cutoffEpochMs: Long) {
        detectedCameraDao.markStaleAsOffline(cutoffEpochMs)
    }

    suspend fun deleteCamera(cameraKey: String) {
        detectedCameraDao.deleteByKey(cameraKey)
    }

    suspend fun clearAll() {
        detectedCameraDao.clearAll()
    }
}
