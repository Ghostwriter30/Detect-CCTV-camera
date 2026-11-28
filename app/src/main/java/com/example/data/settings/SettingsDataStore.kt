package com.example.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.AlertSettings
import com.example.domain.PathLossEnvironment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "camguard_settings")

data class BackgroundScanStatus(
    val enabled: Boolean = true,
    val lastRunMs: Long = 0L,
    val summary: String = "Scheduled to scan BLE & Wi-Fi every 15 min"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val PERIMETER_METERS = floatPreferencesKey("perimeter_meters")
        val AUTO_DETERRENT = booleanPreferencesKey("auto_deterrent")
        val SOUND_ALERT = booleanPreferencesKey("sound_alert")
        val VIBRATION = booleanPreferencesKey("vibration")
        val TORCH_STROBE = booleanPreferencesKey("torch_strobe")
        val ENVIRONMENT = stringPreferencesKey("path_loss_env")
        val BACKGROUND_SCAN_ENABLED = booleanPreferencesKey("background_scan_enabled")
        val LAST_BG_SCAN_MS = longPreferencesKey("last_bg_scan_ms")
        val LAST_BG_SCAN_SUMMARY = stringPreferencesKey("last_bg_scan_summary")
    }

    val settingsFlow: Flow<AlertSettings> = context.dataStore.data.map { prefs ->
        val envName = prefs[Keys.ENVIRONMENT] ?: PathLossEnvironment.MIXED_STANDARD.name
        val env = PathLossEnvironment.entries.firstOrNull { it.name == envName }
            ?: PathLossEnvironment.MIXED_STANDARD
        AlertSettings(
            perimeterMeters = prefs[Keys.PERIMETER_METERS] ?: 59f,
            autoDeterrentEnabled = prefs[Keys.AUTO_DETERRENT] ?: true,
            soundAlertEnabled = prefs[Keys.SOUND_ALERT] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION] ?: true,
            torchStrobeEnabled = prefs[Keys.TORCH_STROBE] ?: false,
            environment = env,
            backgroundPeriodicScanEnabled = prefs[Keys.BACKGROUND_SCAN_ENABLED] ?: true
        )
    }

    val backgroundScanStatusFlow: Flow<BackgroundScanStatus> = context.dataStore.data.map { prefs ->
        BackgroundScanStatus(
            enabled = prefs[Keys.BACKGROUND_SCAN_ENABLED] ?: true,
            lastRunMs = prefs[Keys.LAST_BG_SCAN_MS] ?: 0L,
            summary = prefs[Keys.LAST_BG_SCAN_SUMMARY]
                ?: "Scheduled to scan BLE & Wi-Fi every 15 min"
        )
    }

    suspend fun updatePerimeterMeters(meters: Float) {
        context.dataStore.edit { it[Keys.PERIMETER_METERS] = meters.coerceIn(5f, 100f) }
    }

    suspend fun setAutoDeterrent(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_DETERRENT] = enabled }
    }

    suspend fun setSoundAlert(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOUND_ALERT] = enabled }
    }

    suspend fun setVibration(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIBRATION] = enabled }
    }

    suspend fun setTorchStrobe(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TORCH_STROBE] = enabled }
    }

    suspend fun setEnvironment(environment: PathLossEnvironment) {
        context.dataStore.edit { it[Keys.ENVIRONMENT] = environment.name }
    }

    suspend fun setBackgroundScanEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_SCAN_ENABLED] = enabled }
    }

    suspend fun recordBackgroundScanRun(timestampMs: Long, summary: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_BG_SCAN_MS] = timestampMs
            prefs[Keys.LAST_BG_SCAN_SUMMARY] = summary
        }
    }
}
