package com.example.data.alert

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.domain.AlertSettings
import com.example.domain.DetectedSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class DeterrentManager(private val context: Context) {

    companion object {
        private const val CHANNEL_ID = "camguard_perimeter_alerts"
        private const val ALERT_NOTIFICATION_ID = 5901
    }

    private val cameraManager: CameraManager? =
        context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private val scope = CoroutineScope(Dispatchers.Main)
    private var strobeJob: Job? = null
    private var lastAlertTimestampMs = 0L

    init {
        createNotificationChannel()
    }

    fun hasFlashUnit(): Boolean {
        return findFlashCameraId() != null
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun triggerProximityAlert(
        signal: DetectedSignal,
        settings: AlertSettings,
        forceImmediate: Boolean = false
    ): Boolean {
        val now = System.currentTimeMillis()
        // Cooldown of 8 seconds between automatic alert bursts to avoid overwhelming the user
        if (!forceImmediate && now - lastAlertTimestampMs < 8_000L) {
            return false
        }
        lastAlertTimestampMs = now

        postNotification(
            title = "Camera Detected (${String.format(Locale.US, "%.1f", signal.distanceMeters)} m)",
            body = "${signal.displayName} • ${signal.vendor} via ${signal.transport.label} (${signal.rssiDbm} dBm)"
        )

        if (settings.soundAlertEnabled) {
            playAlarmBurst()
        }
        if (settings.vibrationEnabled) {
            vibrateAlert()
        }
        if (settings.torchStrobeEnabled) {
            triggerTorchStrobe(cycles = 4)
        }
        return true
    }

    fun postBackgroundBreachNotification(signal: DetectedSignal) {
        postNotification(
            title = "Background Scan: Camera Nearby (${String.format(Locale.US, "%.1f", signal.distanceMeters)} m)",
            body = "${signal.displayName} • ${signal.vendor} via ${signal.transport.label} (${signal.rssiDbm} dBm)"
        )
    }

    fun triggerManualDeterrent(
        sound: Boolean,
        vibrate: Boolean,
        strobe: Boolean
    ) {
        if (sound) playAlarmBurst()
        if (vibrate) vibrateAlert()
        if (strobe) triggerTorchStrobe(cycles = 6)
    }

    fun stopTorchStrobe() {
        strobeJob?.cancel()
        strobeJob = null
        setTorchSafe(false)
    }

    private fun playAlarmBurst() {
        scope.launch(Dispatchers.IO) {
            var toneGen: ToneGenerator? = null
            try {
                toneGen = ToneGenerator(AudioManager.STREAM_ALARM, 90)
                repeat(3) {
                    toneGen.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 220)
                    delay(290)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    toneGen?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun vibrateAlert() {
        try {
            val pattern = longArrayOf(0, 180, 100, 220, 100, 300)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(pattern, -1)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun triggerTorchStrobe(cycles: Int) {
        val camId = findFlashCameraId() ?: return
        strobeJob?.cancel()
        strobeJob = scope.launch {
            try {
                repeat(cycles) {
                    cameraManager?.setTorchMode(camId, true)
                    delay(140)
                    cameraManager?.setTorchMode(camId, false)
                    delay(140)
                }
            } catch (_: Exception) {
            } finally {
                setTorchSafe(false)
            }
        }
    }

    private fun setTorchSafe(enabled: Boolean) {
        val camId = findFlashCameraId() ?: return
        try {
            cameraManager?.setTorchMode(camId, enabled)
        } catch (_: Exception) {
        }
    }

    private fun findFlashCameraId(): String? {
        val cm = cameraManager ?: return null
        return try {
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun postNotification(title: String, body: String) {
        if (!hasNotificationPermission()) return
        try {
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(ALERT_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "59m Camera Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a nearby camera signal enters your perimeter."
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }
}
