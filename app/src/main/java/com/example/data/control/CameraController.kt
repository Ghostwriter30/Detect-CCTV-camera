package com.example.data.control

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

data class CameraCommandResult(
    val success: Boolean,
    val reachable: Boolean,
    val message: String
)

class CameraController {

    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .build()

    suspend fun pingHost(hostIp: String, port: Int): CameraCommandResult = withContext(Dispatchers.IO) {
        val cleanHost = hostIp.trim()
        if (cleanHost.isEmpty()) {
            return@withContext CameraCommandResult(false, false, "No host IP configured")
        }
        return@withContext try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(cleanHost, port), 1500)
            }
            CameraCommandResult(
                success = true,
                reachable = true,
                message = "Online on $cleanHost:$port"
            )
        } catch (e: Exception) {
            CameraCommandResult(
                success = false,
                reachable = false,
                message = "Unreachable ($cleanHost:$port): ${e.localizedMessage ?: "timeout"}"
            )
        }
    }

    suspend fun setCameraPower(
        hostIp: String,
        port: Int,
        targetOn: Boolean,
        onEndpointUrl: String,
        offEndpointUrl: String
    ): CameraCommandResult = withContext(Dispatchers.IO) {
        val targetUrl = (if (targetOn) onEndpointUrl else offEndpointUrl).trim()
        if (targetUrl.isEmpty()) {
            // Fall back to reachability check if user hasn't entered an HTTP control URL yet
            val ping = pingHost(hostIp, port)
            val actionLabel = if (targetOn) "ON" else "OFF"
            return@withContext CameraCommandResult(
                success = false,
                reachable = ping.reachable,
                message = "Add an HTTP $actionLabel endpoint URL in camera settings to send remote $actionLabel commands."
            )
        }

        val normalizedUrl = if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) {
            targetUrl
        } else {
            "http://$targetUrl"
        }

        return@withContext try {
            val request = Request.Builder()
                .url(normalizedUrl)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    CameraCommandResult(
                        success = true,
                        reachable = true,
                        message = "Command ${if (targetOn) "ON" else "OFF"} sent (HTTP ${response.code})"
                    )
                } else {
                    CameraCommandResult(
                        success = false,
                        reachable = true,
                        message = "Camera returned HTTP ${response.code}"
                    )
                }
            }
        } catch (e: Exception) {
            CameraCommandResult(
                success = false,
                reachable = false,
                message = "Command failed: ${e.localizedMessage ?: "Connection error"}"
            )
        }
    }
}
