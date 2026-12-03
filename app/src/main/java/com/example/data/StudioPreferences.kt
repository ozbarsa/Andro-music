package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "ultra_studio_prefs")

data class StudioUserSettings(
    val defaultSampleRateHz: Int = 48000,
    val defaultBitDepthBits: Int = 32,
    val autoBackupEnabled: Boolean = true,
    val lowLatencyAudioEnabled: Boolean = true,
    val gpuSpectrumEnabled: Boolean = true,
    val thermalSafeMode: Boolean = false,
    val autoGainSafetyLimiter: Boolean = true,
    val defaultCountdownSeconds: Int = 3,
    val defaultInputGainDb: Float = 0f,
    val cloudBackupRequested: Boolean = false
)

class StudioPreferences(private val context: Context) {
    private object Keys {
        val SAMPLE_RATE = intPreferencesKey("sample_rate_hz")
        val BIT_DEPTH = intPreferencesKey("bit_depth_bits")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup_enabled")
        val LOW_LATENCY = booleanPreferencesKey("low_latency_audio")
        val GPU_SPECTRUM = booleanPreferencesKey("gpu_spectrum_enabled")
        val THERMAL_SAFE = booleanPreferencesKey("thermal_safe_mode")
        val AUTO_LIMITER = booleanPreferencesKey("auto_safety_limiter")
        val COUNTDOWN = intPreferencesKey("default_countdown")
        val INPUT_GAIN = floatPreferencesKey("default_input_gain_db")
        val CLOUD_BACKUP = booleanPreferencesKey("cloud_backup_requested")
    }

    val settingsFlow: Flow<StudioUserSettings> = context.studioDataStore.data.map { prefs ->
        StudioUserSettings(
            defaultSampleRateHz = prefs[Keys.SAMPLE_RATE] ?: 48000,
            defaultBitDepthBits = prefs[Keys.BIT_DEPTH] ?: 32,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP] ?: true,
            lowLatencyAudioEnabled = prefs[Keys.LOW_LATENCY] ?: true,
            gpuSpectrumEnabled = prefs[Keys.GPU_SPECTRUM] ?: true,
            thermalSafeMode = prefs[Keys.THERMAL_SAFE] ?: false,
            autoGainSafetyLimiter = prefs[Keys.AUTO_LIMITER] ?: true,
            defaultCountdownSeconds = prefs[Keys.COUNTDOWN] ?: 3,
            defaultInputGainDb = prefs[Keys.INPUT_GAIN] ?: 0f,
            cloudBackupRequested = prefs[Keys.CLOUD_BACKUP] ?: false
        )
    }

    suspend fun updateSettings(transform: (StudioUserSettings) -> StudioUserSettings) {
        context.studioDataStore.edit { prefs ->
            val current = StudioUserSettings(
                defaultSampleRateHz = prefs[Keys.SAMPLE_RATE] ?: 48000,
                defaultBitDepthBits = prefs[Keys.BIT_DEPTH] ?: 32,
                autoBackupEnabled = prefs[Keys.AUTO_BACKUP] ?: true,
                lowLatencyAudioEnabled = prefs[Keys.LOW_LATENCY] ?: true,
                gpuSpectrumEnabled = prefs[Keys.GPU_SPECTRUM] ?: true,
                thermalSafeMode = prefs[Keys.THERMAL_SAFE] ?: false,
                autoGainSafetyLimiter = prefs[Keys.AUTO_LIMITER] ?: true,
                defaultCountdownSeconds = prefs[Keys.COUNTDOWN] ?: 3,
                defaultInputGainDb = prefs[Keys.INPUT_GAIN] ?: 0f,
                cloudBackupRequested = prefs[Keys.CLOUD_BACKUP] ?: false
            )
            val updated = transform(current)
            prefs[Keys.SAMPLE_RATE] = updated.defaultSampleRateHz
            prefs[Keys.BIT_DEPTH] = updated.defaultBitDepthBits
            prefs[Keys.AUTO_BACKUP] = updated.autoBackupEnabled
            prefs[Keys.LOW_LATENCY] = updated.lowLatencyAudioEnabled
            prefs[Keys.GPU_SPECTRUM] = updated.gpuSpectrumEnabled
            prefs[Keys.THERMAL_SAFE] = updated.thermalSafeMode
            prefs[Keys.AUTO_LIMITER] = updated.autoGainSafetyLimiter
            prefs[Keys.COUNTDOWN] = updated.defaultCountdownSeconds
            prefs[Keys.INPUT_GAIN] = updated.defaultInputGainDb
            prefs[Keys.CLOUD_BACKUP] = updated.cloudBackupRequested
        }
    }
}
