package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.example.data.local.AuthorizedCameraEntity
import com.example.data.local.CamGuardDatabase
import com.example.data.local.CameraStatusValues
import com.example.data.local.DetectedCameraEntity
import com.example.data.local.DetectedCameraRepository
import com.example.data.settings.BackgroundScanStatus
import com.example.data.settings.SettingsDataStore
import com.example.data.worker.PeriodicScanScheduler
import com.example.domain.TransportType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DetectedSourceFilter(val label: String) {
    ALL("All Sources"),
    WIFI_AND_LAN("Wi-Fi / LAN"),
    BLUETOOTH("Bluetooth LE")
}

enum class DetectedStatusFilter(val label: String) {
    ALL("All Status"),
    ACTIVE("Active"),
    FLAGGED("Flagged"),
    OFFLINE("Offline")
}

data class DetectedCamerasUiState(
    val allCameras: List<DetectedCameraEntity> = emptyList(),
    val filteredCameras: List<DetectedCameraEntity> = emptyList(),
    val sourceFilter: DetectedSourceFilter = DetectedSourceFilter.ALL,
    val statusFilter: DetectedStatusFilter = DetectedStatusFilter.ALL,
    val searchQuery: String = "",
    val totalCount: Int = 0,
    val activeCount: Int = 0,
    val inRangeCount: Int = 0,
    val offlineCount: Int = 0,
    val backgroundScanStatus: BackgroundScanStatus = BackgroundScanStatus(),
    val periodicWorkState: WorkInfo.State? = null
)

class DetectedCamerasViewModel(application: Application) : AndroidViewModel(application) {

    private val db = CamGuardDatabase.getInstance(application)
    private val repository = DetectedCameraRepository(db.detectedCameraDao())
    private val authorizedCameraDao = db.authorizedCameraDao()
    private val settingsStore = SettingsDataStore(application)

    private val sourceFilterFlow = MutableStateFlow(DetectedSourceFilter.ALL)
    private val statusFilterFlow = MutableStateFlow(DetectedStatusFilter.ALL)
    private val searchQueryFlow = MutableStateFlow("")

    private val filterBundleFlow = combine(
        repository.allDetectedCameras,
        sourceFilterFlow,
        statusFilterFlow,
        searchQueryFlow
    ) { cameras, sourceFilter, statusFilter, query ->
        val trimmedQuery = query.trim().lowercase()

        val filtered = cameras.filter { cam ->
            val matchesSource = when (sourceFilter) {
                DetectedSourceFilter.ALL -> true
                DetectedSourceFilter.WIFI_AND_LAN ->
                    cam.discoverySource == TransportType.WIFI_AP.name ||
                        cam.discoverySource == TransportType.LAN_HOST.name
                DetectedSourceFilter.BLUETOOTH ->
                    cam.discoverySource == TransportType.BLE.name
            }
            val matchesStatus = when (statusFilter) {
                DetectedStatusFilter.ALL -> true
                DetectedStatusFilter.ACTIVE ->
                    cam.status == CameraStatusValues.ACTIVE_IN_RANGE ||
                        cam.status == CameraStatusValues.ACTIVE_OUT_OF_RANGE
                DetectedStatusFilter.FLAGGED ->
                    cam.status == CameraStatusValues.BLOCKED_FLAGGED
                DetectedStatusFilter.OFFLINE ->
                    cam.status == CameraStatusValues.OFFLINE_STALE
            }
            val matchesQuery = trimmedQuery.isEmpty() ||
                cam.displayName.lowercase().contains(trimmedQuery) ||
                cam.address.lowercase().contains(trimmedQuery) ||
                cam.vendor.lowercase().contains(trimmedQuery)
            matchesSource && matchesStatus && matchesQuery
        }

        DetectedCamerasUiState(
            allCameras = cameras,
            filteredCameras = filtered,
            sourceFilter = sourceFilter,
            statusFilter = statusFilter,
            searchQuery = query,
            totalCount = cameras.size,
            activeCount = cameras.count {
                it.status == CameraStatusValues.ACTIVE_IN_RANGE ||
                    it.status == CameraStatusValues.ACTIVE_OUT_OF_RANGE
            },
            inRangeCount = cameras.count { it.status == CameraStatusValues.ACTIVE_IN_RANGE },
            offlineCount = cameras.count { it.status == CameraStatusValues.OFFLINE_STALE }
        )
    }

    val uiState: StateFlow<DetectedCamerasUiState> = combine(
        filterBundleFlow,
        settingsStore.backgroundScanStatusFlow,
        PeriodicScanScheduler.observePeriodicWorkState(application)
    ) { baseState, bgStatus, workState ->
        baseState.copy(
            backgroundScanStatus = bgStatus,
            periodicWorkState = workState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DetectedCamerasUiState()
    )

    fun setSourceFilter(filter: DetectedSourceFilter) {
        sourceFilterFlow.value = filter
    }

    fun setStatusFilter(filter: DetectedStatusFilter) {
        statusFilterFlow.value = filter
    }

    fun setSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun markCameraSafe(cameraKey: String) {
        viewModelScope.launch {
            repository.updateCameraStatus(
                cameraKey = cameraKey,
                status = CameraStatusValues.VERIFIED_SAFE,
                acknowledged = true
            )
        }
    }

    fun flagCameraThreat(cameraKey: String) {
        viewModelScope.launch {
            repository.updateCameraStatus(
                cameraKey = cameraKey,
                status = CameraStatusValues.BLOCKED_FLAGGED,
                acknowledged = true
            )
        }
    }

    fun promoteToAuthorizedControl(camera: DetectedCameraEntity) {
        viewModelScope.launch {
            val existing = authorizedCameraDao.findByHost(camera.address)
            if (existing != null) return@launch
            val parsedPorts = camera.openPortsCsv
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
            val defaultPort = parsedPorts.firstOrNull { it == 80 || it == 8080 }
                ?: parsedPorts.firstOrNull()
                ?: 80
            val isIp = camera.address.count { it == '.' } == 3
            authorizedCameraDao.insert(
                AuthorizedCameraEntity(
                    name = camera.displayName,
                    hostIp = camera.address,
                    port = defaultPort,
                    onEndpointUrl = if (isIp) "http://${camera.address}:$defaultPort/control?power=on" else "",
                    offEndpointUrl = if (isIp) "http://${camera.address}:$defaultPort/control?power=off" else "",
                    isPoweredOn = true,
                    lastReachable = isIp,
                    lastStatusMessage = "Added from Room detected camera registry",
                    lastCheckedMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteCamera(cameraKey: String) {
        viewModelScope.launch {
            repository.deleteCamera(cameraKey)
        }
    }

    fun refreshConnectionStatus(staleWindowMs: Long = 35_000L) {
        viewModelScope.launch {
            repository.markStaleCamerasOffline(System.currentTimeMillis() - staleWindowMs)
        }
    }

    fun setDeviceOnlineStatus(cameraKey: String, connected: Boolean) {
        viewModelScope.launch {
            val newStatus = if (connected) {
                CameraStatusValues.ACTIVE_IN_RANGE
            } else {
                CameraStatusValues.OFFLINE_STALE
            }
            repository.updateCameraStatus(
                cameraKey = cameraKey,
                status = newStatus,
                acknowledged = false
            )
        }
    }

    fun setBackgroundPeriodicScanEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setBackgroundScanEnabled(enabled)
            if (enabled) {
                PeriodicScanScheduler.schedulePeriodicScan(getApplication())
            } else {
                PeriodicScanScheduler.cancelPeriodicScan(getApplication())
            }
        }
    }

    fun runBackgroundScanNow() {
        PeriodicScanScheduler.runImmediateScan(getApplication())
    }

    fun clearAllDetectedCameras() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }
}
