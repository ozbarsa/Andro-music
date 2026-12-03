package com.example.audio.model

enum class BitDepth(val bits: Int, val label: String) {
    PCM_16(16, "16-bit PCM"),
    PCM_24(24, "24-bit PCM"),
    FLOAT_32(32, "32-bit Float")
}

enum class SampleRateOption(val hz: Int, val label: String) {
    SR_44100(44100, "44.1 kHz"),
    SR_48000(48000, "48 kHz"),
    SR_88200(88200, "88.2 kHz"),
    SR_96000(96000, "96 kHz")
}

enum class ChannelMode(val channels: Int, val label: String) {
    MONO(1, "Mono"),
    STEREO(2, "Stereo")
}

enum class AudioDeviceKind(val label: String) {
    INTERNAL_MIC("Built-in Mic"),
    USB_MIC("USB Microphone"),
    USB_AUDIO_INTERFACE("USB Audio Interface"),
    WIRED_HEADSET("Wired Headphones"),
    BLUETOOTH_AUDIO("Bluetooth Audio"),
    SPEAKER("Device Speaker")
}

data class AudioDeviceDescriptor(
    val id: Int,
    val name: String,
    val kind: AudioDeviceKind,
    val isInput: Boolean,
    val isOutput: Boolean,
    val supportedSampleRates: List<Int>,
    val supportsFloat32: Boolean,
    val estimatedLatencyMs: Int,
    val hasLatencyWarning: Boolean
)

data class AudioFormatConfig(
    val bitDepth: BitDepth = BitDepth.FLOAT_32,
    val sampleRate: SampleRateOption = SampleRateOption.SR_48000,
    val channelMode: ChannelMode = ChannelMode.MONO,
    val selectedInputDeviceId: Int? = null,
    val monitoringEnabled: Boolean = false,
    val inputGainDb: Float = 0f,
    val countdownSeconds: Int = 3,
    val metronomeEnabled: Boolean = false,
    val bpm: Int = 120,
    val timeSigNumerator: Int = 4,
    val timeSigDenominator: Int = 4,
    val autoSilenceDetection: Boolean = true,
    val silenceThresholdDb: Float = -52f,
    val punchInEnabled: Boolean = false,
    val punchInStartMs: Long = 0L,
    val punchInEndMs: Long = 16000L,
    val loopRecordingEnabled: Boolean = false,
    val backgroundNoiseMonitor: Boolean = true
)

data class MeterReading(
    val peakLeftDb: Float = -60f,
    val peakRightDb: Float = -60f,
    val rmsLeftDb: Float = -60f,
    val rmsRightDb: Float = -60f,
    val truePeakDb: Float = -60f,
    val lufsMomentary: Float = -60f,
    val lufsShortTerm: Float = -60f,
    val lufsIntegrated: Float = -24f,
    val phaseCorrelation: Float = 1f,
    val clippingDetected: Boolean = false,
    val noiseFloorDb: Float = -58f,
    val dynamicRangeDb: Float = 12f,
    val spectrumBands: List<Float> = List(48) { 0.05f },
    val waveformSamples: List<Float> = emptyList(),
    val vectorscopePoints: List<Pair<Float, Float>> = emptyList()
)

enum class ExportFormat(val extension: String, val label: String) {
    WAV_16("wav", "16-bit WAV"),
    WAV_24("wav", "24-bit WAV"),
    WAV_32F("wav", "32-bit Float WAV"),
    M4A_AAC("m4a", "AAC / M4A (320 kbps)"),
    MP3_COMPAT("mp3", "MP3 Stream (256 kbps)")
}

data class ExportConfig(
    val format: ExportFormat = ExportFormat.WAV_24,
    val sampleRate: SampleRateOption = SampleRateOption.SR_48000,
    val mp3BitrateKbps: Int = 320,
    val exportStems: Boolean = false,
    val normalizeToTargetLufs: Boolean = true
)
