package com.example.domain

enum class TransportType(val label: String) {
    BLE("BLE"),
    WIFI_AP("Wi-Fi"),
    LAN_HOST("LAN IP")
}

enum class ThreatLevel(val label: String) {
    CAMERA_MATCH("Camera Match"),
    SUSPICIOUS_IOT("IoT / Cam Candidate"),
    GENERAL_SIGNAL("Nearby Radio")
}

enum class PathLossEnvironment(
    val label: String,
    val subtitle: String,
    val bleExponent: Double,
    val wifiFactor: Double
) {
    OPEN_SPACE("Open Space", "Line of sight / courtyard (n=2.0)", 2.0, 2.0),
    MIXED_STANDARD("Mixed Indoor", "Rooms & corridors (n=2.4)", 2.4, 2.35),
    INDOOR_WALLED("Dense / Walled", "Concrete walls / partitions (n=2.7)", 2.7, 2.7)
}

enum class SignalFilter(val label: String) {
    ALL("All"),
    CAMERAS_ONLY("Cameras"),
    WITHIN_PERIMETER("In Range"),
    BLE_ONLY("Bluetooth"),
    WIFI_LAN_ONLY("Wi-Fi / LAN")
}

data class DetectedSignal(
    val id: String,
    val displayName: String,
    val macOrHost: String,
    val vendor: String,
    val transport: TransportType,
    val threatLevel: ThreatLevel,
    val matchReason: String,
    val rssiDbm: Int,
    val frequencyMhz: Int? = null,
    val txPowerDbm: Int? = null,
    val distanceMeters: Float,
    val bearingDegrees: Float,
    val openPorts: List<Int> = emptyList(),
    val lastSeenMs: Long
) {
    fun isCameraThreat(): Boolean =
        threatLevel == ThreatLevel.CAMERA_MATCH || threatLevel == ThreatLevel.SUSPICIOUS_IOT
}

data class AlertSettings(
    val perimeterMeters: Float = 59f,
    val autoDeterrentEnabled: Boolean = true,
    val soundAlertEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val torchStrobeEnabled: Boolean = false,
    val environment: PathLossEnvironment = PathLossEnvironment.MIXED_STANDARD,
    val backgroundPeriodicScanEnabled: Boolean = true
)

data class HardwareDiagnostics(
    val bluetoothSupported: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val hasBleScanPermission: Boolean = false,
    val hasBleConnectPermission: Boolean = false,
    val missingBlePermissions: List<String> = emptyList(),
    val wifiSupported: Boolean = false,
    val wifiEnabled: Boolean = false,
    val wifiConnected: Boolean = false,
    val hasFineLocationPermission: Boolean = false,
    val hasNearbyWifiPermission: Boolean = false,
    val isLocationServicesEnabled: Boolean = false,
    val isWifiScanThrottled: Boolean = false,
    val missingWifiPermissions: List<String> = emptyList(),
    val hasScanPermissions: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val hasFlashUnit: Boolean = false,
    val localSubnet: String? = null
)
