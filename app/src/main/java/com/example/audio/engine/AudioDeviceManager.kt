package com.example.audio.engine

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import com.example.audio.model.AudioDeviceDescriptor
import com.example.audio.model.AudioDeviceKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AudioDeviceManager(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _inputDevices = MutableStateFlow<List<AudioDeviceDescriptor>>(emptyList())
    val inputDevices: StateFlow<List<AudioDeviceDescriptor>> = _inputDevices.asStateFlow()

    private val _outputDevices = MutableStateFlow<List<AudioDeviceDescriptor>>(emptyList())
    val outputDevices: StateFlow<List<AudioDeviceDescriptor>> = _outputDevices.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }
    }

    init {
        refreshDevices()
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
    }

    fun release() {
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
    }

    fun refreshDevices() {
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .map { mapDevice(it, isInput = true) }
            .distinctBy { "${it.kind}_${it.name}" }
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .map { mapDevice(it, isInput = false) }
            .distinctBy { "${it.kind}_${it.name}" }

        _inputDevices.value = inputs.ifEmpty {
            listOf(
                AudioDeviceDescriptor(
                    id = -1,
                    name = "Internal Studio Microphone",
                    kind = AudioDeviceKind.INTERNAL_MIC,
                    isInput = true,
                    isOutput = false,
                    supportedSampleRates = listOf(44100, 48000),
                    supportsFloat32 = true,
                    estimatedLatencyMs = 14,
                    hasLatencyWarning = false
                )
            )
        }
        _outputDevices.value = outputs
    }

    fun findInputDeviceInfo(deviceId: Int?): AudioDeviceInfo? {
        if (deviceId == null || deviceId < 0) return null
        return audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == deviceId }
    }

    fun isBluetoothOutputActive(): Boolean {
        return _outputDevices.value.any { it.kind == AudioDeviceKind.BLUETOOTH_AUDIO }
    }

    fun isWiredHeadphoneConnected(): Boolean {
        return _outputDevices.value.any {
            it.kind == AudioDeviceKind.WIRED_HEADSET || it.kind == AudioDeviceKind.USB_AUDIO_INTERFACE
        }
    }

    private fun mapDevice(info: AudioDeviceInfo, isInput: Boolean): AudioDeviceDescriptor {
        val kind = when (info.type) {
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> AudioDeviceKind.USB_AUDIO_INTERFACE
            AudioDeviceInfo.TYPE_USB_HEADSET -> AudioDeviceKind.USB_MIC
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioDeviceKind.WIRED_HEADSET
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioDeviceKind.BLUETOOTH_AUDIO
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (info.type == AudioDeviceInfo.TYPE_BLE_HEADSET || info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
            ) {
                AudioDeviceKind.BLUETOOTH_AUDIO
            } else if (isInput) {
                AudioDeviceKind.INTERNAL_MIC
            } else {
                AudioDeviceKind.SPEAKER
            }
        }

        val rates = info.sampleRates.toList().ifEmpty { listOf(44100, 48000) }.sorted()
        val supportsFloat = info.encodings.contains(AudioFormat.ENCODING_PCM_FLOAT) ||
            info.encodings.isEmpty()

        val (latencyMs, warning) = when (kind) {
            AudioDeviceKind.BLUETOOTH_AUDIO -> 145 to true
            AudioDeviceKind.USB_AUDIO_INTERFACE, AudioDeviceKind.USB_MIC -> 8 to false
            AudioDeviceKind.WIRED_HEADSET -> 10 to false
            AudioDeviceKind.INTERNAL_MIC -> 14 to false
            AudioDeviceKind.SPEAKER -> 18 to false
        }

        val rawName = info.productName?.toString()?.trim().orEmpty()
        val displayName = if (rawName.isNotBlank() && !rawName.equals("null", ignoreCase = true)) {
            "$rawName (${kind.label})"
        } else {
            kind.label
        }

        return AudioDeviceDescriptor(
            id = info.id,
            name = displayName,
            kind = kind,
            isInput = isInput,
            isOutput = !isInput,
            supportedSampleRates = rates,
            supportsFloat32 = supportsFloat,
            estimatedLatencyMs = latencyMs,
            hasLatencyWarning = warning
        )
    }
}
