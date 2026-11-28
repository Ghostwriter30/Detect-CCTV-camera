package com.example.domain

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

data class SignatureEvaluation(
    val threatLevel: ThreatLevel,
    val vendor: String,
    val reason: String
)

object CameraSignatureCatalog {

    // Real IEEE OUI prefixes (XX:XX:XX) associated with IP cameras, action cams, smart home cams, or embedded camera modules
    private val cameraOuiMap: Map<String, Pair<String, Boolean>> = mapOf(
        // Dedicated Surveillance & IP Camera Vendors (true = high-confidence camera vendor)
        "00:12:12" to ("Hikvision" to true),
        "28:57:BE" to ("Hikvision" to true),
        "44:19:B6" to ("Hikvision" to true),
        "54:C4:15" to ("Hikvision" to true),
        "68:6D:BC" to ("Hikvision" to true),
        "A4:14:37" to ("Hikvision" to true),
        "B4:A3:82" to ("Hikvision" to true),
        "C0:56:E3" to ("Hikvision" to true),
        "BC:AD:28" to ("Hikvision" to true),
        "14:A7:8B" to ("Dahua" to true),
        "3C:EF:8C" to ("Dahua" to true),
        "4C:11:BF" to ("Dahua" to true),
        "90:02:A9" to ("Dahua" to true),
        "A0:BD:1D" to ("Dahua" to true),
        "E0:50:8B" to ("Dahua" to true),
        "00:40:8C" to ("Axis Comm." to true),
        "AC:CC:8E" to ("Axis Comm." to true),
        "B8:A4:4F" to ("Axis Comm." to true),
        "2C:AA:8E" to ("Wyze Cam" to true),
        "D0:3F:27" to ("Wyze Cam" to true),
        "7C:78:B2" to ("Wyze Cam" to true),
        "EC:71:DB" to ("Reolink" to true),
        "B8:27:EB" to ("Raspberry Pi / Cam" to false),
        "DC:A6:32" to ("Raspberry Pi / Cam" to false),
        "E4:5F:01" to ("Raspberry Pi / Cam" to false),
        "30:AE:A4" to ("Espressif (ESP32-CAM)" to false),
        "24:0A:C4" to ("Espressif (ESP32-CAM)" to false),
        "24:6F:28" to ("Espressif (ESP32-CAM)" to false),
        "7C:9E:BD" to ("Espressif (ESP32-CAM)" to false),
        "84:CC:A8" to ("Espressif (ESP32-CAM)" to false),
        "94:B9:7E" to ("Espressif (ESP32-CAM)" to false),
        "08:3A:F2" to ("Espressif (ESP32-CAM)" to false),
        "48:3F:DA" to ("Espressif (ESP8266/IoT)" to false),
        "18:FE:34" to ("Espressif IoT" to false),
        "D4:D9:19" to ("GoPro" to true),
        "F4:DD:9E" to ("GoPro" to true),
        "04:41:69" to ("GoPro" to true),
        "60:60:1F" to ("DJI Camera/Drone" to true),
        "34:D2:62" to ("DJI Camera/Drone" to true),
        "48:1C:B9" to ("DJI Camera/Drone" to true),
        "78:A5:DD" to ("Ring" to true),
        "34:3E:A4" to ("Ring" to true),
        "50:14:79" to ("Ring" to true),
        "9C:76:13" to ("Ring" to true),
        "F4:B8:5E" to ("Blink / Amazon" to true),
        "70:AD:43" to ("Blink / Amazon" to true),
        "A4:08:01" to ("Arlo" to true),
        "9C:D3:6D" to ("Arlo" to true),
        "8C:85:80" to ("Eufy / Anker" to false),
        "98:8E:79" to ("Eufy / Anker" to false),
        "54:AF:97" to ("TP-Link / Tapo" to false),
        "B0:A7:B9" to ("TP-Link / Tapo" to false),
        "1C:61:B4" to ("TP-Link / Tapo" to false),
        "68:FF:7B" to ("TP-Link / Tapo" to false),
        "78:11:DC" to ("Xiaomi / Yi" to false),
        "64:90:C1" to ("Xiaomi / Yi" to false),
        "50:EC:50" to ("Xiaomi / Yi" to false),
        "D8:5D:E2" to ("Tuya Smart IoT" to false),
        "10:D5:61" to ("Tuya Smart IoT" to false),
        "70:89:76" to ("Tuya Smart IoT" to false),
        "68:57:2D" to ("Tuya Smart IoT" to false),
        "F0:9F:C2" to ("Ubiquiti UniFi" to false),
        "74:83:C2" to ("Ubiquiti UniFi" to false),
        "18:B4:30" to ("Google Nest" to false),
        "64:16:66" to ("Google Nest" to false),
        "00:0F:7C" to ("Foscam" to true),
        "C0:56:27" to ("Belkin / NetCam" to false),
        "00:62:6E" to ("Amcrest / Foscam" to true),
        "9C:8E:CD" to ("Amcrest" to true),
        "00:09:18" to ("Hanwha / Wisenet" to true),
        "00:16:6C" to ("Samsung SmartCam" to true),
        "E8:AB:FA" to ("Shenzhen IPC / V380" to true),
        "A0:9F:10" to ("EZVIZ" to true),
        "C8:02:8F" to ("EZVIZ / Hikvision" to true)
    )

    private val highConfidenceKeywords = listOf(
        "cam", "camera", "ipcam", "ipc_", "ipc-", "rtsp", "onvif", "cctv",
        "v380", "lookcam", "littlestars", "hdwifi", "minidv", "mdv",
        "esp32-cam", "esp32cam", "wyze", "reolink", "hikvision", "dahua",
        "ezviz", "imou", "arlo", "blink", "tapo_c", "eufycam", "foscam",
        "amcrest", "gopro", "insta360", "yi_cam", "ycc365", "nvr", "dvr",
        "spycam", "netcam", "webcamera", "doorbell", "ring-", "xmeye",
        "camhi", "sricam", "annke", "uniview", "wisenet", "surveillance"
    )

    private val mediumConfidenceKeywords = listOf(
        "esp_", "esp32", "tuya", "smartlife", "shelly", "dji", "mavic",
        "nest", "ring", "tapo", "eufy", "xiaomi", "mijia", "aqara",
        "unifi", "protect", "sensor", "ap_", "wifi_ap", "stream"
    )

    // Standard Bluetooth SIG Company Identifiers commonly seen on cameras/action cams/IoT
    private val cameraBleCompanyIds = mapOf(
        0x0822 to "GoPro",
        0x08AA to "DJI",
        0x0171 to "Amazon / Ring / Blink",
        0x00E0 to "Google / Nest",
        0x038F to "Xiaomi / Yi"
    )

    fun evaluateSignal(
        name: String?,
        macOrHost: String,
        openPorts: List<Int> = emptyList(),
        manufacturerIds: List<Int> = emptyList(),
        serviceUuids: List<String> = emptyList()
    ): SignatureEvaluation {
        val cleanName = name?.trim().orEmpty()
        val lower = cleanName.lowercase()
        val oui = extractOui(macOrHost)
        val ouiMatch = oui?.let { cameraOuiMap[it] }

        // 1. Open camera/NVR ports on LAN (RTSP 554/8554, Hikvision 8000, ONVIF 8899, Dahua 37777, XMeye 34567, NVR 9000)
        val cameraPorts = openPorts.intersect(setOf(554, 8554, 8000, 8899, 37777, 34567, 9000))
        if (cameraPorts.isNotEmpty()) {
            val vendor = ouiMatch?.first ?: "IP Camera Host"
            return SignatureEvaluation(
                threatLevel = ThreatLevel.CAMERA_MATCH,
                vendor = vendor,
                reason = "Open camera port(s): ${cameraPorts.joinToString()}"
            )
        }

        // 2. Explicit camera keywords in SSID / BLE name / mDNS service name
        val matchedHigh = highConfidenceKeywords.firstOrNull { lower.contains(it) }
        if (matchedHigh != null) {
            val vendor = ouiMatch?.first ?: inferVendorFromName(lower) ?: "Camera Device"
            return SignatureEvaluation(
                threatLevel = ThreatLevel.CAMERA_MATCH,
                vendor = vendor,
                reason = "Matches camera signature \"$matchedHigh\""
            )
        }

        // 3. OUI matches dedicated camera vendor
        if (ouiMatch != null && ouiMatch.second) {
            return SignatureEvaluation(
                threatLevel = ThreatLevel.CAMERA_MATCH,
                vendor = ouiMatch.first,
                reason = "Hardware OUI belongs to ${ouiMatch.first}"
            )
        }

        // 4. BLE Manufacturer ID matches known camera/action-cam company
        val matchedCompany = manufacturerIds.firstNotNullOfOrNull { cameraBleCompanyIds[it] }
        if (matchedCompany != null && (lower.contains("cam") || lower.contains("gp") || lower.contains("ring") || lower.contains("blink") || lower.contains("dji"))) {
            return SignatureEvaluation(
                threatLevel = ThreatLevel.CAMERA_MATCH,
                vendor = matchedCompany,
                reason = "BLE manufacturer signature: $matchedCompany"
            )
        }

        // 5. Medium confidence IoT / embedded Wi-Fi modules often used in DIY/hidden cameras
        val matchedMedium = mediumConfidenceKeywords.firstOrNull { lower.contains(it) }
        if (matchedMedium != null) {
            return SignatureEvaluation(
                threatLevel = ThreatLevel.SUSPICIOUS_IOT,
                vendor = ouiMatch?.first ?: inferVendorFromName(lower) ?: "Smart IoT Module",
                reason = "IoT/Camera module pattern \"$matchedMedium\""
            )
        }

        if (ouiMatch != null) {
            return SignatureEvaluation(
                threatLevel = ThreatLevel.SUSPICIOUS_IOT,
                vendor = ouiMatch.first,
                reason = "IoT hardware OUI (${ouiMatch.first})"
            )
        }

        if (openPorts.contains(80) || openPorts.contains(8080)) {
            return SignatureEvaluation(
                threatLevel = ThreatLevel.SUSPICIOUS_IOT,
                vendor = "Network Web Endpoint",
                reason = "LAN HTTP port open (${openPorts.joinToString()})"
            )
        }

        // Generic BLE imaging / video service UUID hint (0x181B / 0xFE9F / etc. or generic)
        if (serviceUuids.any { it.contains("180f", ignoreCase = true) && lower.contains("cam") }) {
            return SignatureEvaluation(
                threatLevel = ThreatLevel.SUSPICIOUS_IOT,
                vendor = "BLE Peripheral",
                reason = "BLE camera service profile"
            )
        }

        return SignatureEvaluation(
            threatLevel = ThreatLevel.GENERAL_SIGNAL,
            vendor = oui?.let { "OUI $it" } ?: "Radio Device",
            reason = "Standard nearby radio beacon"
        )
    }

    private fun extractOui(mac: String): String? {
        val parts = mac.uppercase().split(":")
        if (parts.size < 3) return null
        return "${parts[0]}:${parts[1]}:${parts[2]}"
    }

    private fun inferVendorFromName(lower: String): String? = when {
        "hik" in lower -> "Hikvision"
        "dahua" in lower -> "Dahua"
        "wyze" in lower -> "Wyze"
        "ring" in lower -> "Ring"
        "arlo" in lower -> "Arlo"
        "blink" in lower -> "Blink"
        "eufy" in lower -> "Eufy"
        "tapo" in lower -> "TP-Link Tapo"
        "reolink" in lower -> "Reolink"
        "ezviz" in lower -> "EZVIZ"
        "imou" in lower -> "Imou"
        "v380" in lower -> "V380 Cam"
        "esp32" in lower -> "ESP32-CAM"
        "gopro" in lower -> "GoPro"
        "dji" in lower -> "DJI"
        "insta360" in lower -> "Insta360"
        "xiaomi" in lower || "yi_" in lower -> "Xiaomi / Yi"
        "foscam" in lower -> "Foscam"
        "amcrest" in lower -> "Amcrest"
        "nest" in lower -> "Google Nest"
        else -> null
    }

    fun estimateBleDistanceMeters(
        rssiDbm: Int,
        txPowerDbm: Int?,
        environment: PathLossEnvironment
    ): Float {
        // Default 1m reference RSSI for BLE is ~ -59 dBm when device doesn't advertise valid TxPower
        val refPower = if (txPowerDbm != null && txPowerDbm in -100..20) txPowerDbm else -59
        val ratio = (refPower - rssiDbm) / (10.0 * environment.bleExponent)
        val meters = 10.0.pow(ratio)
        return meters.toFloat().coerceIn(0.3f, 120f)
    }

    fun estimateWifiDistanceMeters(
        rssiDbm: Int,
        frequencyMhz: Int,
        environment: PathLossEnvironment
    ): Float {
        val safeFreq = frequencyMhz.coerceAtLeast(2400)
        // Free-space path loss modified for indoor path-loss factor
        val exp = (27.55 - (20.0 * log10(safeFreq.toDouble())) + abs(rssiDbm.toDouble())) /
            (10.0 * environment.wifiFactor)
        val meters = 10.0.pow(exp)
        return meters.toFloat().coerceIn(0.5f, 140f)
    }

    fun bearingFromId(id: String): Float {
        val hash = abs(id.hashCode())
        return (hash % 360).toFloat()
    }
}
