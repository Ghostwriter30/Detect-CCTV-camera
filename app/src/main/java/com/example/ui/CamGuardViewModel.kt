package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.alert.DeterrentManager
import com.example.data.control.CameraController
import com.example.data.local.AuthorizedCameraEntity
import com.example.data.local.CamGuardDatabase
import com.example.data.local.DetectedCameraRepository
import com.example.data.local.DetectionLogEntity
import com.example.data.scanner.BlePermissionHelper
import com.example.data.scanner.BleScanStateHolder
import com.example.data.scanner.BleScanningService
import com.example.data.scanner.BleServiceState
import com.example.data.scanner.WifiCameraScanner
import com.example.data.scanner.WifiPermissionHelper
import com.example.data.scanner.WifiScanState
import com.example.data.sensor.CompassHeadingProvider
import com.example.data.settings.SettingsDataStore
import com.example.data.worker.PeriodicScanScheduler
import com.example.domain.AlertSettings
import com.example.domain.CameraSignatureCatalog
import com.example.domain.DetectedSignal
import com.example.domain.HardwareDiagnostics
import com.example.domain.PathLossEnvironment
import com.example.domain.SignalFilter
import com.example.domain.ThreatLevel
import com.example.domain.TransportType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class CamGuardUiState(
    val isShieldActive: Boolean = false,
    val bleServiceState: BleServiceState = BleServiceState.Idle,
    val wifiScanState: WifiScanState = WifiScanState.Idle,
    val isLanSweepRunning: Boolean = false,
    val headingDegrees: Float? = null,
    val signals: List<DetectedSignal> = emptyList(),
    val filteredSignals: List<DetectedSignal> = emptyList(),
    val selectedFilter: SignalFilter = SignalFilter.ALL,
    val inspectedSignal: DetectedSignal? = null,
    val activeBreachSignal: DetectedSignal? = null,
    val settings: AlertSettings = AlertSettings(),
    val diagnostics: HardwareDiagnostics = HardwareDiagnostics(),
    val authorizedCameras: List<AuthorizedCameraEntity> = emptyList(),
    val detectionLogs: List<DetectionLogEntity> = emptyList(),
    val statusMessage: String? = null
)

class CamGuardViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val wifiScanner = WifiCameraScanner(application)
    private val compassHeadingProvider = CompassHeadingProvider(application)
    private val cameraController = CameraController()
    private val deterrentManager = DeterrentManager(application)
    private val settingsStore = SettingsDataStore(application)
    private val db = CamGuardDatabase.getInstance(application)
    private val cameraDao = db.authorizedCameraDao()
    private val logDao = db.detectionLogDao()
    private val detectedCameraRepository = DetectedCameraRepository(db.detectedCameraDao())

    private val isShieldActiveFlow = MutableStateFlow(false)
    private val isLanSweepRunningFlow = MutableStateFlow(false)
    private val rawSignalsMapFlow = MutableStateFlow<Map<String, DetectedSignal>>(emptyMap())
    private val selectedFilterFlow = MutableStateFlow(SignalFilter.ALL)
    private val inspectedSignalFlow = MutableStateFlow<DetectedSignal?>(null)
    private val diagnosticsFlow = MutableStateFlow(buildDiagnostics())
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    private var scanJob: Job? = null
    private var pruneJob: Job? = null
    private val recentlyLoggedKeys = mutableMapOf<String, Long>()

    init {
        // Observe live BLE observations emitted by BleScanningService
        viewModelScope.launch {
            BleScanStateHolder.observations.collect { bleMap ->
                bleMap.values.forEach { obs ->
                    val eval = CameraSignatureCatalog.evaluateSignal(
                        name = obs.name,
                        macOrHost = obs.address,
                        manufacturerIds = obs.manufacturerIds,
                        serviceUuids = obs.serviceUuids
                    )
                    val distance = CameraSignatureCatalog.estimateBleDistanceMeters(
                        rssiDbm = obs.rssi,
                        txPowerDbm = obs.txPowerDbm,
                        environment = uiState.value.settings.environment
                    )
                    val id = "BLE_${obs.address}"
                    val signal = DetectedSignal(
                        id = id,
                        displayName = obs.name?.takeIf { it.isNotBlank() } ?: "BLE ${obs.address.takeLast(5)}",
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
                    upsertSignal(signal)
                }
            }
        }

        // Ensure 15-minute periodic WorkManager scan is registered when enabled in settings
        viewModelScope.launch {
            val enabled = settingsStore.settingsFlow.first().backgroundPeriodicScanEnabled
            if (enabled) {
                PeriodicScanScheduler.schedulePeriodicScan(appContext)
            }
        }
    }

    private val coreScanStateFlow = combine(
        combine(
            isShieldActiveFlow,
            BleScanStateHolder.serviceState,
            wifiScanner.scanState,
            isLanSweepRunningFlow
        ) { shield, bleState, wifiState, sweeping ->
            QuadScanStatus(shield, bleState, wifiState, sweeping)
        },
        rawSignalsMapFlow,
        selectedFilterFlow,
        inspectedSignalFlow
    ) { status, signalsMap, filter, inspected ->
        CoreScanBundle(
            shieldActive = status.shieldActive,
            bleServiceState = status.bleServiceState,
            wifiScanState = status.wifiState,
            lanSweepRunning = status.lanSweepRunning,
            signalsMap = signalsMap,
            selectedFilter = filter,
            inspectedSignal = inspected
        )
    }

    private val persistedBundleFlow = combine(
        settingsStore.settingsFlow,
        diagnosticsFlow,
        cameraDao.observeAll(),
        logDao.observeRecent(),
        statusMessageFlow,
        compassHeadingProvider.observeHeadingDegrees()
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        PersistedBundle(
            settings = values[0] as AlertSettings,
            diagnostics = values[1] as HardwareDiagnostics,
            cameras = values[2] as List<AuthorizedCameraEntity>,
            logs = values[3] as List<DetectionLogEntity>,
            statusMessage = values[4] as String?,
            headingDegrees = values[5] as Float?
        )
    }

    val uiState: StateFlow<CamGuardUiState> = combine(
        coreScanStateFlow,
        persistedBundleFlow
    ) { scan, persisted ->
        val settings = persisted.settings
        val allSignals = scan.signalsMap.values
            .map { signal ->
                val recalibrated = when (signal.transport) {
                    TransportType.BLE -> CameraSignatureCatalog.estimateBleDistanceMeters(
                        rssiDbm = signal.rssiDbm,
                        txPowerDbm = signal.txPowerDbm,
                        environment = settings.environment
                    )
                    TransportType.WIFI_AP -> CameraSignatureCatalog.estimateWifiDistanceMeters(
                        rssiDbm = signal.rssiDbm,
                        frequencyMhz = signal.frequencyMhz ?: 2437,
                        environment = settings.environment
                    )
                    TransportType.LAN_HOST -> signal.distanceMeters
                }
                signal.copy(distanceMeters = recalibrated)
            }
            .sortedWith(
                compareBy<DetectedSignal> { it.threatLevel.ordinal }
                    .thenBy { it.distanceMeters }
            )

        val filtered = allSignals.filter { signal ->
            when (scan.selectedFilter) {
                SignalFilter.ALL -> true
                SignalFilter.CAMERAS_ONLY -> signal.isCameraThreat()
                SignalFilter.WITHIN_PERIMETER -> signal.distanceMeters <= settings.perimeterMeters
                SignalFilter.BLE_ONLY -> signal.transport == TransportType.BLE
                SignalFilter.WIFI_LAN_ONLY ->
                    signal.transport == TransportType.WIFI_AP || signal.transport == TransportType.LAN_HOST
            }
        }

        val breach = allSignals.firstOrNull {
            it.isCameraThreat() && it.distanceMeters <= settings.perimeterMeters
        }

        CamGuardUiState(
            isShieldActive = scan.shieldActive || scan.bleServiceState is BleServiceState.Scanning,
            bleServiceState = scan.bleServiceState,
            wifiScanState = scan.wifiScanState,
            isLanSweepRunning = scan.lanSweepRunning,
            headingDegrees = persisted.headingDegrees,
            signals = allSignals,
            filteredSignals = filtered,
            selectedFilter = scan.selectedFilter,
            inspectedSignal = scan.inspectedSignal,
            activeBreachSignal = breach,
            settings = settings,
            diagnostics = persisted.diagnostics,
            authorizedCameras = persisted.cameras,
            detectionLogs = persisted.logs,
            statusMessage = persisted.statusMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CamGuardUiState(diagnostics = buildDiagnostics())
    )

    fun refreshDiagnostics() {
        diagnosticsFlow.value = buildDiagnostics()
    }

    private fun buildDiagnostics(): HardwareDiagnostics {
        val bleStatus = BlePermissionHelper.getStatus(appContext)
        val wifiStatus = WifiPermissionHelper.getStatus(appContext)
        return HardwareDiagnostics(
            bluetoothSupported = bleStatus.bleHardwareSupported,
            bluetoothEnabled = bleStatus.bluetoothEnabled,
            hasBleScanPermission = bleStatus.hasScanPermission,
            hasBleConnectPermission = bleStatus.hasConnectPermission,
            missingBlePermissions = bleStatus.missingPermissions,
            wifiSupported = wifiStatus.wifiHardwareSupported,
            wifiEnabled = wifiStatus.wifiEnabled,
            wifiConnected = wifiStatus.wifiConnected,
            hasFineLocationPermission = wifiStatus.hasFineLocationPermission,
            hasNearbyWifiPermission = wifiStatus.hasNearbyWifiPermission,
            isLocationServicesEnabled = wifiStatus.isLocationServicesEnabled,
            isWifiScanThrottled = wifiStatus.isScanThrottleEnabled,
            missingWifiPermissions = wifiStatus.missingPermissions,
            hasScanPermissions = bleStatus.allBlePermissionsGranted || wifiStatus.canScanWifiNetworks,
            hasNotificationPermission = bleStatus.hasNotificationPermission,
            hasFlashUnit = deterrentManager.hasFlashUnit(),
            localSubnet = wifiScanner.getLocalIpv4SubnetPrefix()?.let { "$it.0/24" }
        )
    }

    fun toggleShield(enable: Boolean) {
        refreshDiagnostics()
        if (!enable) {
            stopScanning()
            BleScanningService.stop(appContext)
            wifiScanner.resetState()
            isShieldActiveFlow.value = false
            deterrentManager.stopTorchStrobe()
            return
        }

        val diag = diagnosticsFlow.value
        val bleStatus = BlePermissionHelper.getStatus(appContext)
        val wifiStatus = WifiPermissionHelper.getStatus(appContext)
        if (!bleStatus.allBlePermissionsGranted && !wifiStatus.hasFineLocationPermission) {
            statusMessageFlow.value = "Grant Location, Nearby Wi-Fi, and Bluetooth permissions first."
            return
        }

        isShieldActiveFlow.value = true
        if (bleStatus.canStartForegroundBleService) {
            BleScanningService.start(appContext)
        } else if (diag.bluetoothSupported && !diag.bluetoothEnabled) {
            statusMessageFlow.value = "Bluetooth is off; scanning Wi-Fi & local network cameras."
        }
        if (wifiStatus.wifiEnabled && !wifiStatus.isLocationServicesEnabled) {
            statusMessageFlow.value = "Enable Location Services to scan nearby Wi-Fi camera SSIDs."
        }
        startWifiAndLanScanning()
    }

    fun startBleServiceOnly() {
        refreshDiagnostics()
        val started = BleScanningService.start(appContext)
        if (!started) {
            val status = BlePermissionHelper.getStatus(appContext)
            statusMessageFlow.value = when {
                !status.bleHardwareSupported -> "Bluetooth LE hardware is not supported on this device."
                !status.allBlePermissionsGranted -> "Missing BLE permissions: ${status.missingPermissions.joinToString { it.substringAfterLast('.') }}"
                !status.bluetoothEnabled -> "Turn on Bluetooth to start BLE discovery service."
                else -> "Unable to start BLE scanning service."
            }
        } else {
            isShieldActiveFlow.value = true
        }
    }

    private fun startWifiAndLanScanning() {
        scanJob?.cancel()
        pruneJob?.cancel()

        scanJob = viewModelScope.launch {
            if (wifiScanner.isSupported() && wifiScanner.hasWifiScanPermission()) {
                launch {
                    wifiScanner.observeWifiAccessPoints().collect { aps ->
                        aps.forEach { ap ->
                            val eval = CameraSignatureCatalog.evaluateSignal(
                                name = ap.ssid,
                                macOrHost = ap.bssid
                            )
                            val distance = CameraSignatureCatalog.estimateWifiDistanceMeters(
                                rssiDbm = ap.rssi,
                                frequencyMhz = ap.frequencyMhz,
                                environment = uiState.value.settings.environment
                            )
                            val id = "WIFI_${ap.bssid}"
                            val signal = DetectedSignal(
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
                            upsertSignal(signal)
                        }
                    }
                }
            }

            if (wifiScanner.isWifiConnected()) {
                launch {
                    wifiScanner.observeLanServices().collect { host ->
                        val eval = CameraSignatureCatalog.evaluateSignal(
                            name = host.serviceName,
                            macOrHost = host.ipAddress,
                            openPorts = host.openPorts
                        )
                        val id = "LAN_${host.ipAddress}"
                        val signal = DetectedSignal(
                            id = id,
                            displayName = host.serviceName,
                            macOrHost = host.ipAddress,
                            vendor = eval.vendor,
                            transport = TransportType.LAN_HOST,
                            threatLevel = eval.threatLevel,
                            matchReason = eval.reason,
                            rssiDbm = host.estimatedRssi,
                            distanceMeters = 12f,
                            bearingDegrees = CameraSignatureCatalog.bearingFromId(id),
                            openPorts = host.openPorts,
                            lastSeenMs = host.timestampMs
                        )
                        upsertSignal(signal)
                    }
                }

                launch {
                    runLanSweepInternal()
                }
            }
        }

        pruneJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000L)
                val cutoff = System.currentTimeMillis() - 35_000L
                BleScanStateHolder.pruneOlderThan(cutoff)
                rawSignalsMapFlow.update { map ->
                    map.filterValues { it.transport == TransportType.LAN_HOST || it.lastSeenMs >= cutoff }
                }
                detectedCameraRepository.markStaleCamerasOffline(cutoff)
                refreshDiagnostics()
            }
        }
    }

    private fun stopScanning() {
        scanJob?.cancel()
        scanJob = null
        pruneJob?.cancel()
        pruneJob = null
        isLanSweepRunningFlow.value = false
    }

    fun runManualLanSweep() {
        refreshDiagnostics()
        if (!wifiScanner.isWifiConnected()) {
            statusMessageFlow.value = "Connect to a Wi-Fi network to scan LAN IP cameras."
            return
        }
        viewModelScope.launch {
            runLanSweepInternal()
        }
    }

    private suspend fun runLanSweepInternal() {
        if (isLanSweepRunningFlow.value) return
        isLanSweepRunningFlow.value = true
        try {
            val hosts = wifiScanner.sweepLocalSubnetForCameras()
            hosts.forEach { host ->
                val eval = CameraSignatureCatalog.evaluateSignal(
                    name = host.serviceName,
                    macOrHost = host.ipAddress,
                    openPorts = host.openPorts
                )
                val id = "LAN_${host.ipAddress}"
                val signal = DetectedSignal(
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
                upsertSignal(signal)
            }
            if (hosts.isEmpty()) {
                statusMessageFlow.value = "LAN sweep complete: no open camera ports (554/8000/8899) found on subnet."
            }
        } finally {
            isLanSweepRunningFlow.value = false
        }
    }

    private fun upsertSignal(signal: DetectedSignal) {
        rawSignalsMapFlow.update { current ->
            val updated = current.toMutableMap()
            updated[signal.id] = signal
            updated
        }

        val currentSettings = uiState.value.settings
        if (signal.isCameraThreat()) {
            viewModelScope.launch {
                detectedCameraRepository.recordDetection(signal, currentSettings.perimeterMeters)
            }
        }

        if (signal.isCameraThreat() && signal.distanceMeters <= currentSettings.perimeterMeters) {
            val now = System.currentTimeMillis()
            val lastLogged = recentlyLoggedKeys[signal.id] ?: 0L
            val triggered = if (currentSettings.autoDeterrentEnabled) {
                deterrentManager.triggerProximityAlert(signal, currentSettings)
            } else {
                false
            }
            if (now - lastLogged >= 30_000L) {
                recentlyLoggedKeys[signal.id] = now
                viewModelScope.launch {
                    logDao.insert(
                        DetectionLogEntity(
                            deviceName = signal.displayName,
                            macOrHost = signal.macOrHost,
                            vendor = signal.vendor,
                            transport = signal.transport.label,
                            threatLevel = signal.threatLevel.label,
                            distanceMeters = signal.distanceMeters,
                            rssiDbm = signal.rssiDbm,
                            deterrentTriggered = triggered,
                            timestampMs = now
                        )
                    )
                }
            }
        }
    }

    fun setFilter(filter: SignalFilter) {
        selectedFilterFlow.value = filter
    }

    fun inspectSignal(signal: DetectedSignal?) {
        inspectedSignalFlow.value = signal
    }

    fun updatePerimeterMeters(meters: Float) {
        viewModelScope.launch { settingsStore.updatePerimeterMeters(meters) }
    }

    fun setAutoDeterrent(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoDeterrent(enabled) }
    }

    fun setSoundAlert(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setSoundAlert(enabled) }
    }

    fun setVibration(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setVibration(enabled) }
    }

    fun setTorchStrobe(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setTorchStrobe(enabled)
            if (!enabled) deterrentManager.stopTorchStrobe()
        }
    }

    fun setEnvironment(environment: PathLossEnvironment) {
        viewModelScope.launch { settingsStore.setEnvironment(environment) }
    }

    fun triggerManualDeterrent() {
        val s = uiState.value.settings
        deterrentManager.triggerManualDeterrent(
            sound = s.soundAlertEnabled,
            vibrate = s.vibrationEnabled,
            strobe = s.torchStrobeEnabled
        )
        statusMessageFlow.value = "Active deterrent alert triggered."
    }

    fun deterSpecificSignal(signal: DetectedSignal) {
        deterrentManager.triggerProximityAlert(
            signal = signal,
            settings = uiState.value.settings,
            forceImmediate = true
        )
        statusMessageFlow.value = "Alert dispatched for ${signal.displayName}."
    }

    fun saveAuthorizedCamera(
        existingId: Long?,
        name: String,
        hostIp: String,
        port: Int,
        onEndpointUrl: String,
        offEndpointUrl: String
    ) {
        val cleanName = name.trim().ifBlank { "Local Camera" }
        val cleanIp = hostIp.trim()
        if (cleanIp.isEmpty()) {
            statusMessageFlow.value = "Camera IP or hostname is required."
            return
        }
        viewModelScope.launch {
            val ping = cameraController.pingHost(cleanIp, port)
            val entity = AuthorizedCameraEntity(
                id = existingId ?: 0L,
                name = cleanName,
                hostIp = cleanIp,
                port = port,
                onEndpointUrl = onEndpointUrl.trim(),
                offEndpointUrl = offEndpointUrl.trim(),
                isPoweredOn = ping.reachable,
                lastReachable = ping.reachable,
                lastStatusMessage = ping.message,
                lastCheckedMs = System.currentTimeMillis()
            )
            cameraDao.insert(entity)
            statusMessageFlow.value = "$cleanName saved (${ping.message})"
        }
    }

    fun importSignalAsAuthorizedCamera(signal: DetectedSignal) {
        viewModelScope.launch {
            val existing = cameraDao.findByHost(signal.macOrHost)
            if (existing != null) {
                statusMessageFlow.value = "${signal.displayName} is already in your Control list."
                return@launch
            }
            val defaultPort = signal.openPorts.firstOrNull { it == 80 || it == 8080 }
                ?: signal.openPorts.firstOrNull()
                ?: 80
            val host = signal.macOrHost
            val isIp = host.count { it == '.' } == 3
            val entity = AuthorizedCameraEntity(
                name = signal.displayName,
                hostIp = host,
                port = defaultPort,
                onEndpointUrl = if (isIp) "http://$host:$defaultPort/control?power=on" else "",
                offEndpointUrl = if (isIp) "http://$host:$defaultPort/control?power=off" else "",
                isPoweredOn = true,
                lastReachable = isIp,
                lastStatusMessage = if (isIp) "Imported from LAN scan (edit On/Off URLs if needed)" else "Imported from radio scan",
                lastCheckedMs = System.currentTimeMillis()
            )
            cameraDao.insert(entity)
            statusMessageFlow.value = "Added ${signal.displayName} to Authorized Control."
        }
    }

    fun toggleAuthorizedCameraPower(camera: AuthorizedCameraEntity, targetOn: Boolean) {
        viewModelScope.launch {
            val result = cameraController.setCameraPower(
                hostIp = camera.hostIp,
                port = camera.port,
                targetOn = targetOn,
                onEndpointUrl = camera.onEndpointUrl,
                offEndpointUrl = camera.offEndpointUrl
            )
            cameraDao.update(
                camera.copy(
                    isPoweredOn = if (result.success) targetOn else camera.isPoweredOn,
                    lastReachable = result.reachable,
                    lastStatusMessage = result.message,
                    lastCheckedMs = System.currentTimeMillis()
                )
            )
            statusMessageFlow.value = result.message
        }
    }

    fun pingAuthorizedCamera(camera: AuthorizedCameraEntity) {
        viewModelScope.launch {
            val result = cameraController.pingHost(camera.hostIp, camera.port)
            cameraDao.update(
                camera.copy(
                    lastReachable = result.reachable,
                    lastStatusMessage = result.message,
                    lastCheckedMs = System.currentTimeMillis()
                )
            )
            statusMessageFlow.value = result.message
        }
    }

    fun deleteAuthorizedCamera(camera: AuthorizedCameraEntity) {
        viewModelScope.launch {
            cameraDao.delete(camera)
            statusMessageFlow.value = "Removed ${camera.name}"
        }
    }

    fun clearDetectionLogs() {
        viewModelScope.launch {
            logDao.clearAll()
            statusMessageFlow.value = "Detection log history cleared."
        }
    }

    fun dismissStatusMessage() {
        statusMessageFlow.value = null
    }

    override fun onCleared() {
        super.onCleared()
        stopScanning()
        deterrentManager.stopTorchStrobe()
    }

    private data class QuadScanStatus(
        val shieldActive: Boolean,
        val bleServiceState: BleServiceState,
        val wifiState: WifiScanState,
        val lanSweepRunning: Boolean
    )

    private data class CoreScanBundle(
        val shieldActive: Boolean,
        val bleServiceState: BleServiceState,
        val wifiScanState: WifiScanState,
        val lanSweepRunning: Boolean,
        val signalsMap: Map<String, DetectedSignal>,
        val selectedFilter: SignalFilter,
        val inspectedSignal: DetectedSignal?
    )

    private data class PersistedBundle(
        val settings: AlertSettings,
        val diagnostics: HardwareDiagnostics,
        val cameras: List<AuthorizedCameraEntity>,
        val logs: List<DetectionLogEntity>,
        val statusMessage: String?,
        val headingDegrees: Float?
    )
}
