package com.example.data.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.alert.DeterrentManager
import com.example.data.local.CamGuardDatabase
import com.example.data.local.DetectedCameraRepository
import com.example.data.local.DetectionLogEntity
import com.example.data.scanner.BleCameraScanner
import com.example.data.scanner.WifiCameraScanner
import com.example.data.settings.SettingsDataStore
import com.example.domain.CameraSignatureCatalog
import com.example.domain.DetectedSignal
import com.example.domain.ThreatLevel
import com.example.domain.TransportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

class PeriodicDeviceScanWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val sweepStartMs = System.currentTimeMillis()
        return try {
            val settingsStore = SettingsDataStore(applicationContext)
            val settings = settingsStore.settingsFlow.first()
            val db = CamGuardDatabase.getInstance(applicationContext)
            val cameraRepo = DetectedCameraRepository(db.detectedCameraDao())
            val logDao = db.detectionLogDao()
            val deterrentManager = DeterrentManager(applicationContext)

            val discoveredSignals = linkedMapOf<String, DetectedSignal>()
            var bleScannedCount = 0
            var wifiApScannedCount = 0
            var lanScannedCount = 0

            // 1. Short Bluetooth LE discovery burst (if hardware, adapter, and permission are ready)
            val bleScanner = BleCameraScanner(applicationContext)
            if (bleScanner.isSupported() && bleScanner.isEnabled() && bleScanner.hasScanPermission()) {
                val seenBleAddresses = mutableSetOf<String>()
                withTimeoutOrNull(BLE_SCAN_WINDOW_MS) {
                    bleScanner.observeBleDevices().collect { obs ->
                        seenBleAddresses.add(obs.address)
                        val eval = CameraSignatureCatalog.evaluateSignal(
                            name = obs.name,
                            macOrHost = obs.address,
                            manufacturerIds = obs.manufacturerIds,
                            serviceUuids = obs.serviceUuids
                        )
                        val distance = CameraSignatureCatalog.estimateBleDistanceMeters(
                            rssiDbm = obs.rssi,
                            txPowerDbm = obs.txPowerDbm,
                            environment = settings.environment
                        )
                        val id = "BLE_${obs.address}"
                        discoveredSignals[id] = DetectedSignal(
                            id = id,
                            displayName = obs.name?.takeIf { it.isNotBlank() }
                                ?: "BLE ${obs.address.takeLast(5)}",
                            macOrHost = obs.address,
                            vendor = eval.vendor,
                            transport = TransportType.BLE,
                            threatLevel = eval.threatLevel,
                            matchReason = eval.reason,
                            rssiDbm = obs.rssi,
                            txPowerDbm = obs.txPowerDbm,
                            distanceMeters = distance,
                            bearingDegrees = CameraSignatureCatalog.bearingFromId(id),
                            lastSeenMs = obs.timestampMs
                        )
                    }
                }
                bleScannedCount = seenBleAddresses.size
            }

            // 2. Wi-Fi AP + LAN ONVIF/RTSP sweep (if Wi-Fi scan permission & hardware ready)
            val wifiScanner = WifiCameraScanner(applicationContext)
            if (wifiScanner.isSupported() && wifiScanner.isEnabled() && wifiScanner.hasWifiScanPermission()) {
                val seenBssids = mutableSetOf<String>()
                withTimeoutOrNull(WIFI_SCAN_WINDOW_MS) {
                    wifiScanner.observeWifiAccessPoints().collect { aps ->
                        aps.forEach { ap ->
                            seenBssids.add(ap.bssid)
                            val eval = CameraSignatureCatalog.evaluateSignal(
                                name = ap.ssid,
                                macOrHost = ap.bssid
                            )
                            val distance = CameraSignatureCatalog.estimateWifiDistanceMeters(
                                rssiDbm = ap.rssi,
                                frequencyMhz = ap.frequencyMhz,
                                environment = settings.environment
                            )
                            val id = "WIFI_${ap.bssid}"
                            discoveredSignals[id] = DetectedSignal(
                                id = id,
                                displayName = ap.ssid,
                                macOrHost = ap.bssid,
                                vendor = eval.vendor,
                                transport = TransportType.WIFI_AP,
                                threatLevel = eval.threatLevel,
                                matchReason = eval.reason,
                                rssiDbm = ap.rssi,
                                frequencyMhz = ap.frequencyMhz,
                                distanceMeters = distance,
                                bearingDegrees = CameraSignatureCatalog.bearingFromId(id),
                                lastSeenMs = ap.timestampMs
                            )
                        }
                    }
                }
                wifiApScannedCount = seenBssids.size
            }

            if (wifiScanner.isWifiConnected()) {
                val lanHosts = wifiScanner.sweepLocalSubnetForCameras()
                lanScannedCount = lanHosts.size
                lanHosts.forEach { host ->
                    val eval = CameraSignatureCatalog.evaluateSignal(
                        name = host.serviceName,
                        macOrHost = host.ipAddress,
                        openPorts = host.openPorts
                    )
                    val id = "LAN_${host.ipAddress}"
                    discoveredSignals[id] = DetectedSignal(
                        id = id,
                        displayName = if (eval.threatLevel == ThreatLevel.CAMERA_MATCH) {
                            "IP Camera (${host.ipAddress})"
                        } else {
                            host.serviceName
                        },
                        macOrHost = host.ipAddress,
                        vendor = eval.vendor,
                        transport = TransportType.LAN_HOST,
                        threatLevel = eval.threatLevel,
                        matchReason = eval.reason,
                        rssiDbm = host.estimatedRssi,
                        distanceMeters = 10f,
                        bearingDegrees = CameraSignatureCatalog.bearingFromId(id),
                        openPorts = host.openPorts,
                        lastSeenMs = host.timestampMs
                    )
                }
            }

            // 3. Persist detected camera devices to Room & mark unseen stale devices offline
            var persistedCameras = 0
            var closestBreach: DetectedSignal? = null
            val finishedMs = System.currentTimeMillis()

            discoveredSignals.values.forEach { signal ->
                if (signal.isCameraThreat()) {
                    cameraRepo.recordDetection(signal, settings.perimeterMeters)
                    persistedCameras += 1

                    if (signal.distanceMeters <= settings.perimeterMeters) {
                        if (closestBreach == null || signal.distanceMeters < closestBreach!!.distanceMeters) {
                            closestBreach = signal
                        }
                        logDao.insert(
                            DetectionLogEntity(
                                deviceName = signal.displayName,
                                macOrHost = signal.macOrHost,
                                vendor = signal.vendor,
                                transport = signal.transport.label,
                                threatLevel = signal.threatLevel.label,
                                distanceMeters = signal.distanceMeters,
                                rssiDbm = signal.rssiDbm,
                                deterrentTriggered = false,
                                timestampMs = finishedMs
                            )
                        )
                    }
                }
            }

            val staleCutoff = PeriodicScanScheduler.computeStaleCutoffMs(sweepStartMs)
            cameraRepo.markStaleCamerasOffline(staleCutoff)

            closestBreach?.let { breach ->
                if (settings.autoDeterrentEnabled) {
                    deterrentManager.postBackgroundBreachNotification(breach)
                }
            }

            val summary = buildString {
                append("$bleScannedCount BLE, ${wifiApScannedCount + lanScannedCount} Wi-Fi/LAN")
                if (persistedCameras > 0) {
                    append(" • $persistedCameras cam record(s) updated")
                }
            }
            settingsStore.recordBackgroundScanRun(finishedMs, summary)

            Result.success(
                workDataOf(
                    KEY_BLE_COUNT to bleScannedCount,
                    KEY_WIFI_COUNT to (wifiApScannedCount + lanScannedCount),
                    KEY_CAMERAS_UPDATED to persistedCameras
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Background scan skipped due to missing permission", e)
            SettingsDataStore(applicationContext).recordBackgroundScanRun(
                System.currentTimeMillis(),
                "Skipped: grant BLE/Wi-Fi scan permissions"
            )
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Periodic scan worker failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "PeriodicScanWorker"
        private const val BLE_SCAN_WINDOW_MS = 5_000L
        private const val WIFI_SCAN_WINDOW_MS = 6_000L

        const val KEY_BLE_COUNT = "ble_count"
        const val KEY_WIFI_COUNT = "wifi_count"
        const val KEY_CAMERAS_UPDATED = "cameras_updated"
    }
}
