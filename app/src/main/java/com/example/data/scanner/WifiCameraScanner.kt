package com.example.data.scanner

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

data class WifiApObservation(
    val bssid: String,
    val ssid: String,
    val rssi: Int,
    val frequencyMhz: Int,
    val timestampMs: Long
)

data class LanHostObservation(
    val ipAddress: String,
    val serviceName: String,
    val openPorts: List<Int>,
    val estimatedRssi: Int,
    val timestampMs: Long
)

sealed interface WifiScanState {
    data object Idle : WifiScanState
    data class Active(val apCount: Int, val lanHostsFound: Int, val freshResults: Boolean) : WifiScanState
    data class PermissionRequired(val missingPermissions: List<String>) : WifiScanState
    data object LocationServicesDisabled : WifiScanState
    data object WifiDisabled : WifiScanState
    data class ThrottledCached(val apCount: Int) : WifiScanState
}

class WifiCameraScanner(private val context: Context) {

    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _scanState = MutableStateFlow<WifiScanState>(WifiScanState.Idle)
    val scanState: StateFlow<WifiScanState> = _scanState.asStateFlow()

    fun isSupported(): Boolean = WifiPermissionHelper.getStatus(context).wifiHardwareSupported

    fun isEnabled(): Boolean = WifiPermissionHelper.getStatus(context).wifiEnabled

    fun isWifiConnected(): Boolean = WifiPermissionHelper.getStatus(context).wifiConnected

    fun hasWifiScanPermission(): Boolean = WifiPermissionHelper.getStatus(context).canScanWifiNetworks

    fun resetState() {
        _scanState.value = WifiScanState.Idle
    }

    fun getLocalIpv4SubnetPrefix(): String? {
        val cm = connectivityManager ?: return null
        val active = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(active) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val linkProps = cm.getLinkProperties(active) ?: return null
        val ipv4 = linkProps.linkAddresses
            .mapNotNull { it.address as? Inet4Address }
            .firstOrNull { !it.isLoopbackAddress }
            ?.hostAddress ?: return null
        val parts = ipv4.split(".")
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else null
    }

    private fun getLocalIpv4Host(): String? {
        val cm = connectivityManager ?: return null
        val active = cm.activeNetwork ?: return null
        val linkProps = cm.getLinkProperties(active) ?: return null
        return linkProps.linkAddresses
            .mapNotNull { it.address as? Inet4Address }
            .firstOrNull { !it.isLoopbackAddress }
            ?.hostAddress
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun observeWifiAccessPoints(): Flow<List<WifiApObservation>> = callbackFlow {
        val wm = wifiManager
        val permStatus = WifiPermissionHelper.getStatus(context)
        if (wm == null || !permStatus.wifiHardwareSupported) {
            _scanState.value = WifiScanState.WifiDisabled
            close()
            return@callbackFlow
        }
        if (!permStatus.hasFineLocationPermission) {
            _scanState.value = WifiScanState.PermissionRequired(permStatus.missingPermissions)
            close()
            return@callbackFlow
        }
        if (!permStatus.isLocationServicesEnabled) {
            _scanState.value = WifiScanState.LocationServicesDisabled
            close()
            return@callbackFlow
        }
        if (!permStatus.wifiEnabled) {
            _scanState.value = WifiScanState.WifiDisabled
        }

        fun readAndEmit(fresh: Boolean) {
            try {
                val latestStatus = WifiPermissionHelper.getStatus(context)
                if (!latestStatus.hasFineLocationPermission) {
                    _scanState.value = WifiScanState.PermissionRequired(latestStatus.missingPermissions)
                    return
                }
                if (!latestStatus.isLocationServicesEnabled) {
                    _scanState.value = WifiScanState.LocationServicesDisabled
                    return
                }

                val results: List<ScanResult> = wm.scanResults.orEmpty()
                val now = System.currentTimeMillis()
                val mapped = results.mapNotNull { sr ->
                    val bssid = sr.BSSID ?: return@mapNotNull null
                    val rawSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        sr.wifiSsid?.toString()?.trim('"').orEmpty()
                    } else {
                        sr.SSID.orEmpty()
                    }
                    WifiApObservation(
                        bssid = bssid.uppercase(),
                        ssid = rawSsid.ifBlank { "<Hidden SSID>" },
                        rssi = sr.level,
                        frequencyMhz = sr.frequency,
                        timestampMs = now
                    )
                }
                _scanState.value = if (!fresh && mapped.isNotEmpty()) {
                    WifiScanState.ThrottledCached(mapped.size)
                } else {
                    val prevLan = (_scanState.value as? WifiScanState.Active)?.lanHostsFound ?: 0
                    WifiScanState.Active(apCount = mapped.size, lanHostsFound = prevLan, freshResults = fresh)
                }
                trySend(mapped)
            } catch (_: SecurityException) {
                val missing = WifiPermissionHelper.getStatus(context).missingPermissions
                _scanState.value = WifiScanState.PermissionRequired(missing)
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val updated = intent?.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false) ?: false
                readAndEmit(fresh = updated)
            }
        }

        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }

        // Emit cached results right away and request periodic scans respecting Android throttling
        readAndEmit(fresh = false)
        val scanJob = launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    val latest = WifiPermissionHelper.getStatus(context)
                    if (!latest.isLocationServicesEnabled) {
                        _scanState.value = WifiScanState.LocationServicesDisabled
                    } else if (!wm.isWifiEnabled) {
                        _scanState.value = WifiScanState.WifiDisabled
                    } else {
                        val started = wm.startScan()
                        if (!started) {
                            readAndEmit(fresh = false)
                        }
                    }
                } catch (_: SecurityException) {
                    _scanState.value = WifiScanState.PermissionRequired(
                        WifiPermissionHelper.getStatus(context).missingPermissions
                    )
                } catch (_: Exception) {
                }
                delay(15_000L)
            }
        }

        awaitClose {
            scanJob.cancel()
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    fun observeLanServices(): Flow<LanHostObservation> = callbackFlow {
        val nsd = nsdManager
        if (nsd == null || !isWifiConnected()) {
            close()
            return@callbackFlow
        }

        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        val serviceTypes = listOf(
            "_rtsp._tcp.",
            "_onvif._tcp.",
            "_axis-video._tcp.",
            "_http._tcp."
        )

        for (type in serviceTypes) {
            val discoveryListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    try {
                        @Suppress("DEPRECATION")
                        nsd.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val hostIp = serviceInfo.host?.hostAddress ?: return
                                val port = serviceInfo.port
                                trySend(
                                    LanHostObservation(
                                        ipAddress = hostIp,
                                        serviceName = serviceInfo.serviceName.ifBlank { "mDNS Camera Service" },
                                        openPorts = if (port > 0) listOf(port) else emptyList(),
                                        estimatedRssi = -56,
                                        timestampMs = System.currentTimeMillis()
                                    )
                                )
                            }
                        })
                    } catch (_: Exception) {
                    }
                }

                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }

            try {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
                listeners.add(discoveryListener)
            } catch (_: Exception) {
            }
        }

        awaitClose {
            listeners.forEach { listener ->
                try {
                    nsd.stopServiceDiscovery(listener)
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Sends a real ONVIF WS-Discovery UDP multicast probe (239.255.255.250:3702)
     * to detect IP surveillance cameras and NVRs on the connected Wi-Fi LAN.
     */
    suspend fun discoverOnvifCamerasOnLan(): List<LanHostObservation> = withContext(Dispatchers.IO) {
        if (!isWifiConnected()) return@withContext emptyList()
        val wm = wifiManager ?: return@withContext emptyList()
        val multicastLock = try {
            wm.createMulticastLock("CamGuardOnvifProbe").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            null
        }

        val discovered = mutableMapOf<String, LanHostObservation>()
        try {
            val probeUuid = UUID.randomUUID().toString()
            val soapProbe = """
                <?xml version="1.0" encoding="UTF-8"?>
                <e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope"
                    xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing"
                    xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery"
                    xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
                  <e:Header>
                    <w:MessageID>uuid:$probeUuid</w:MessageID>
                    <w:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>
                    <w:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action>
                  </e:Header>
                  <e:Body>
                    <d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe>
                  </e:Body>
                </e:Envelope>
            """.trimIndent().toByteArray(Charsets.UTF_8)

            DatagramSocket().use { socket ->
                socket.soTimeout = 1400
                socket.broadcast = true
                val multicastAddr = InetAddress.getByName("239.255.255.250")
                val packet = DatagramPacket(soapProbe, soapProbe.size, multicastAddr, 3702)
                socket.send(packet)

                val buffer = ByteArray(4096)
                val deadline = System.currentTimeMillis() + 1800L
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val responsePacket = DatagramPacket(buffer, buffer.size)
                        socket.receive(responsePacket)
                        val ip = responsePacket.address?.hostAddress ?: continue
                        val xml = String(responsePacket.data, 0, responsePacket.length, Charsets.UTF_8)
                        val label = when {
                            xml.contains("NetworkVideoTransmitter", ignoreCase = true) -> "ONVIF Camera ($ip)"
                            xml.contains("onvif", ignoreCase = true) -> "ONVIF Device ($ip)"
                            else -> "WS-Discovery Host ($ip)"
                        }
                        discovered[ip] = LanHostObservation(
                            ipAddress = ip,
                            serviceName = label,
                            openPorts = listOf(8899, 554, 80),
                            estimatedRssi = -52,
                            timestampMs = System.currentTimeMillis()
                        )
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                if (multicastLock?.isHeld == true) {
                    multicastLock.release()
                }
            } catch (_: Exception) {
            }
        }
        discovered.values.toList()
    }

    suspend fun sweepLocalSubnetForCameras(): List<LanHostObservation> = withContext(Dispatchers.IO) {
        val prefix = getLocalIpv4SubnetPrefix() ?: return@withContext emptyList()
        val selfIp = getLocalIpv4Host()
        val cameraPorts = listOf(554, 8554, 8000, 8899, 37777, 34567, 9000, 8080, 80)
        val semaphore = Semaphore(28)

        val onvifDeferred = async { discoverOnvifCamerasOnLan() }

        val tcpHosts = coroutineScope {
            (1..254).map { octet ->
                async {
                    val ip = "$prefix.$octet"
                    if (ip == selfIp) return@async null
                    semaphore.withPermit {
                        val foundPorts = mutableListOf<Int>()
                        for (port in cameraPorts) {
                            if (isPortOpen(ip, port, timeoutMs = 170)) {
                                foundPorts.add(port)
                                if (port != 80 && foundPorts.size >= 2) break
                            }
                        }
                        if (foundPorts.isNotEmpty()) {
                            LanHostObservation(
                                ipAddress = ip,
                                serviceName = "LAN Host ($ip)",
                                openPorts = foundPorts,
                                estimatedRssi = -54,
                                timestampMs = System.currentTimeMillis()
                            )
                        } else {
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }

        val merged = linkedMapOf<String, LanHostObservation>()
        onvifDeferred.await().forEach { merged[it.ipAddress] = it }
        tcpHosts.forEach { host ->
            val existing = merged[host.ipAddress]
            if (existing == null) {
                merged[host.ipAddress] = host
            } else {
                merged[host.ipAddress] = existing.copy(
                    openPorts = (existing.openPorts + host.openPorts).distinct()
                )
            }
        }

        val currentApCount = (_scanState.value as? WifiScanState.Active)?.apCount ?: 0
        _scanState.value = WifiScanState.Active(
            apCount = currentApCount,
            lanHostsFound = merged.size,
            freshResults = true
        )
        merged.values.toList()
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
