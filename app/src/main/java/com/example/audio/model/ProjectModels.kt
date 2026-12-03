package com.example.audio.model

data class AutomationPoint(
    val timeMs: Long,
    val value: Float
)

data class TrackModel(
    val id: String,
    val projectId: String,
    val name: String,
    val sourceFilePath: String,
    val originalBackupPath: String,
    val detectedSource: String = "Vocal",
    val durationMs: Long = 0L,
    val timelineOffsetMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val fadeInMs: Long = 20L,
    val fadeOutMs: Long = 40L,
    val crossfadeMs: Long = 0L,
    val timeStretchRatio: Float = 1.0f,
    val pitchShiftSemitones: Float = 0.0f,
    val loopRegionEnabled: Boolean = false,
    val loopStartMs: Long = 0L,
    val loopEndMs: Long = 0L,
    val volume: Float = 1.0f,
    val pan: Float = 0.0f,
    val isMuted: Boolean = false,
    val isSolo: Boolean = false,
    val groupName: String = "Main",
    val colorHex: Long = 0xFF22D3EE,
    val waveformPeaks: List<Float> = emptyList(),
    val volumeAutomation: List<AutomationPoint> = emptyList(),
    val panAutomation: List<AutomationPoint> = emptyList(),
    val fxAutomation: List<AutomationPoint> = emptyList(),
    val noiseSettings: NoiseRemovalSettings = NoiseRemovalSettings(),
    val vocalSettings: VocalEnhancementSettings = VocalEnhancementSettings(enabled = true),
    val instrumentSettings: InstrumentEnhancementSettings = InstrumentEnhancementSettings(),
    val reverbSettings: ReverbSettings = ReverbSettings(),
    val effectsRack: EffectsRackSettings = EffectsRackSettings(),
    val restorationSettings: RestorationSettings = RestorationSettings()
)

data class StudioProject(
    val id: String,
    val name: String,
    val bpm: Int = 120,
    val timeSigNumerator: Int = 4,
    val timeSigDenominator: Int = 4,
    val sampleRateHz: Int = 48000,
    val bitDepth: BitDepth = BitDepth.FLOAT_32,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val tracks: List<TrackModel> = emptyList(),
    val mastering: MasteringSettings = MasteringSettings(),
    val mixPersonality: MixPersonality = MixPersonality.NATURAL_STUDIO,
    val selectedOneClickTier: OneClickTier = OneClickTier.PREMIUM_STUDIO
)

data class ProjectVersionSnapshot(
    val id: String,
    val projectId: String,
    val label: String,
    val createdAtMs: Long,
    val isAutoBackup: Boolean,
    val serializedStateJson: String
)

data class StudioPresetItem(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val isFactory: Boolean,
    val serializedChainJson: String
)
