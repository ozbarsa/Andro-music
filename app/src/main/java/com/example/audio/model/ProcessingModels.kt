package com.example.audio.model

enum class NoiseRemovalMode(val label: String, val description: String) {
    NATURAL("Natural", "Preserves air, harmonics, and acoustic room feel while removing hiss & rumble"),
    STUDIO_CLEAN("Studio Clean", "Balanced spectral cleanup for dry, clear studio-grade recordings"),
    EXTREME("Extreme Noise Removal", "Aggressive traffic, wind, HVAC, fan & crowd suppression")
}

data class NoiseRemovalSettings(
    val enabled: Boolean = true,
    val mode: NoiseRemovalMode = NoiseRemovalMode.STUDIO_CLEAN,
    val intensity: Float = 0.55f,
    val speechIsolation: Float = 0.35f,
    val vocalIsolation: Float = 0.30f,
    val instrumentIsolation: Float = 0.0f,
    val deReverb: Float = 0.35f,
    val deHum: Boolean = true,
    val humFreqHz: Float = 60f,
    val deClick: Float = 0.3f,
    val deCrackle: Float = 0.25f,
    val dePlosive: Float = 0.4f,
    val deRustle: Float = 0.25f,
    val lowFreqRumbleCutHz: Float = 75f,
    val transientPreservation: Float = 0.85f
)

enum class VocalPreset(val label: String, val category: String) {
    STUDIO_MALE("Studio Male Vocal", "Studio"),
    STUDIO_FEMALE("Studio Female Vocal", "Studio"),
    WARM("Warm Vocal", "Tone"),
    RICH("Rich Vocal", "Tone"),
    DEEP("Deep Vocal", "Tone"),
    AIRY("Airy Vocal", "Tone"),
    NATURAL("Natural Vocal", "Studio"),
    POP("Pop Vocal", "Genre"),
    ROCK("Rock Vocal", "Genre"),
    RAP("Rap Vocal", "Genre"),
    ACOUSTIC("Acoustic Vocal", "Genre"),
    CINEMATIC("Cinematic Vocal", "Spatial"),
    RADIO("Radio Vocal", "Broadcast"),
    PODCAST("Professional Podcast", "Broadcast")
}

enum class KeyScale(val label: String, val semitones: List<Int>) {
    CHROMATIC("Chromatic", (0..11).toList()),
    C_MAJOR("C Major / A Minor", listOf(0, 2, 4, 5, 7, 9, 11)),
    G_MAJOR("G Major / E Minor", listOf(7, 9, 11, 0, 2, 4, 6)),
    D_MAJOR("D Major / B Minor", listOf(2, 4, 6, 7, 9, 11, 1)),
    A_MAJOR("A Major / F# Minor", listOf(9, 11, 1, 2, 4, 6, 8)),
    F_MAJOR("F Major / D Minor", listOf(5, 7, 9, 10, 0, 2, 4))
}

data class VocalEnhancementSettings(
    val enabled: Boolean = false,
    val preset: VocalPreset = VocalPreset.NATURAL,
    val clarity: Float = 0.45f,
    val presence: Float = 0.40f,
    val warmth: Float = 0.35f,
    val brightness: Float = 0.30f,
    val body: Float = 0.35f,
    val deMud: Float = 0.45f,
    val harshnessReduction: Float = 0.35f,
    val sibilanceControl: Float = 0.45f,
    val breathControl: Float = 0.30f,
    val plosiveRemoval: Float = 0.40f,
    val dynamicControl: Float = 0.45f,
    val tonalBalance: Float = 0.40f,
    val vocalRestoration: Float = 0.25f,
    val resonanceCorrection: Float = 0.35f,
    val autoLeveling: Float = 0.50f,
    val naturalPitchCorrection: Float = 0.20f,
    val autoTuneAmount: Float = 0.0f,
    val keyScale: KeyScale = KeyScale.C_MAJOR,
    val formantPreservation: Boolean = true,
    val vocalDoubling: Float = 0.0f,
    val harmonization: Float = 0.0f,
    val stereoWidening: Float = 0.20f
)

enum class InstrumentProfile(val label: String, val family: String, val defaultHpfHz: Float, val focusHz: Float) {
    ACOUSTIC_GUITAR("Acoustic Guitar", "Plucked", 85f, 3200f),
    ELECTRIC_GUITAR("Electric Guitar", "Plucked", 90f, 2200f),
    CLASSICAL_GUITAR("Classical Guitar", "Plucked", 75f, 1800f),
    BASS_GUITAR("Bass Guitar", "Bass", 35f, 800f),
    PIANO("Piano", "Keys", 40f, 2800f),
    DIGITAL_PIANO("Digital Piano", "Keys", 45f, 2600f),
    VIOLIN("Violin", "Bowed", 180f, 3800f),
    VIOLA("Viola", "Bowed", 130f, 2400f),
    CELLO("Cello", "Bowed", 60f, 1400f),
    FLUTE("Flute", "Woodwind", 220f, 3400f),
    SAXOPHONE("Saxophone", "Reed", 110f, 2100f),
    TRUMPET("Trumpet", "Brass", 140f, 2900f),
    OUD("Oud", "Traditional", 95f, 2300f),
    BAGLAMA("Bağlama", "Traditional", 120f, 2900f),
    SAZ("Saz", "Traditional", 120f, 2800f),
    KANUN("Kanun", "Traditional", 110f, 4200f),
    NEY("Ney", "Traditional", 190f, 2500f),
    PERCUSSION("Percussion", "Rhythm", 65f, 4500f),
    DRUMS("Drums", "Rhythm", 35f, 3800f),
    HANDPAN("Handpan", "Melodic Perc", 90f, 1900f),
    OTHER_ACOUSTIC("Other Acoustic", "Acoustic", 60f, 2400f)
}

data class InstrumentEnhancementSettings(
    val enabled: Boolean = false,
    val profile: InstrumentProfile = InstrumentProfile.ACOUSTIC_GUITAR,
    val tonalBalance: Float = 0.50f,
    val harmonicDetail: Float = 0.40f,
    val clarity: Float = 0.45f,
    val presence: Float = 0.40f,
    val resonanceControl: Float = 0.40f,
    val dynamicConsistency: Float = 0.45f,
    val stereoPosition: Float = 0.0f,
    val backgroundNoiseCleanup: Float = 0.35f
)

enum class ReverbEnvironment(
    val label: String,
    val defaultSize: Float,
    val defaultDecaySec: Float,
    val defaultPreDelayMs: Float,
    val defaultDamping: Float
) {
    VOCAL_BOOTH("Professional Vocal Booth", 0.22f, 0.45f, 8f, 0.72f),
    SMALL_ROOM("Small Recording Room", 0.34f, 0.72f, 12f, 0.62f),
    LARGE_STUDIO("Large Recording Studio", 0.55f, 1.35f, 22f, 0.52f),
    CONCERT_HALL("Concert Hall", 0.82f, 2.35f, 38f, 0.44f),
    CATHEDRAL("Cathedral", 0.96f, 4.10f, 55f, 0.38f),
    THEATER("Theater", 0.68f, 1.75f, 28f, 0.48f),
    PLATE_STUDIO("Plate Studio", 0.58f, 1.60f, 14f, 0.35f),
    VINTAGE_STUDIO("Vintage Studio", 0.46f, 1.15f, 18f, 0.68f),
    WARM_CHAMBER("Warm Chamber", 0.50f, 1.40f, 20f, 0.74f),
    ACOUSTIC_ROOM("Acoustic Room", 0.40f, 0.95f, 15f, 0.58f),
    LUXURY_STUDIO("Luxury Studio", 0.62f, 1.55f, 24f, 0.46f),
    CINEMATIC_SPACE("Cinematic Space", 0.90f, 3.20f, 44f, 0.42f),
    LARGE_AMBIENT_HALL("Large Ambient Hall", 0.88f, 2.85f, 40f, 0.50f)
}

enum class ReverbEngineMode(val label: String) {
    ALGORITHMIC("Algorithmic FDN"),
    CONVOLUTION("IR Convolution")
}

data class ReverbSettings(
    val enabled: Boolean = true,
    val environment: ReverbEnvironment = ReverbEnvironment.LARGE_STUDIO,
    val engineMode: ReverbEngineMode = ReverbEngineMode.ALGORITHMIC,
    val roomSize: Float = 0.55f,
    val decayTimeSec: Float = 1.35f,
    val preDelayMs: Float = 22f,
    val earlyReflections: Float = 0.45f,
    val diffusion: Float = 0.72f,
    val damping: Float = 0.52f,
    val wetDryMix: Float = 0.18f,
    val width: Float = 0.80f,
    val highFreqDecay: Float = 0.65f,
    val lowFreqDecay: Float = 0.55f,
    val reverbEqLowCutHz: Float = 160f,
    val reverbEqHighCutHz: Float = 8500f
)

enum class EqMode(val label: String) {
    PARAMETRIC("Parametric EQ"),
    BAND_3("3-Band EQ"),
    BAND_7("7-Band EQ"),
    BAND_10("10-Band EQ"),
    GRAPHIC_31("31-Band Graphic EQ"),
    DYNAMIC_EQ("Dynamic EQ"),
    LINEAR_PHASE("Linear Phase EQ")
}

enum class DelayType(val label: String) {
    SLAPBACK("Slapback Delay"),
    STEREO("Stereo Delay"),
    PING_PONG("Ping Pong Delay"),
    TAPE_ECHO("Tape Echo")
}

enum class ModulationType(val label: String) {
    CHORUS("Chorus"),
    FLANGER("Flanger"),
    PHASER("Phaser")
}

enum class CharacterType(val label: String) {
    ANALOG_SAT("Analog Saturation"),
    TAPE_SAT("Tape Saturation"),
    TUBE_WARMTH("Tube Warmth"),
    HARMONIC_EXCITER("Harmonic Exciter"),
    DISTORTION("Distortion"),
    OVERDRIVE("Overdrive"),
    BIT_CRUSHER("Bit Crusher"),
    STEREO_ENHANCER("Stereo Enhancer"),
    STEREO_IMAGER("Stereo Imager")
}

data class EffectsRackSettings(
    // Dynamics
    val compressorEnabled: Boolean = true,
    val compThresholdDb: Float = -18f,
    val compRatio: Float = 3.2f,
    val compAttackMs: Float = 12f,
    val compReleaseMs: Float = 110f,
    val compMakeupDb: Float = 2.0f,
    val multibandEnabled: Boolean = false,
    val multibandAmount: Float = 0.35f,
    val limiterEnabled: Boolean = true,
    val brickwallCeilingDb: Float = -1.0f,
    val expanderEnabled: Boolean = false,
    val expanderRatio: Float = 1.8f,
    val noiseGateEnabled: Boolean = false,
    val gateThresholdDb: Float = -54f,
    val transientShaperEnabled: Boolean = false,
    val transientAttack: Float = 0.15f,
    val transientSustain: Float = 0.0f,
    val deEsserEnabled: Boolean = true,
    val deEsserThresholdDb: Float = -24f,
    val deEsserFreqHz: Float = 6500f,
    val agcEnabled: Boolean = false,

    // Equalization
    val eqEnabled: Boolean = true,
    val eqMode: EqMode = EqMode.PARAMETRIC,
    val hpfHz: Float = 75f,
    val lpfHz: Float = 18500f,
    val notchFreqHz: Float = 0f,
    val resonanceSuppression: Float = 0.25f,
    val eqBandGainsDb: List<Float> = List(10) { 0f },

    // Time-based
    val delayEnabled: Boolean = false,
    val delayType: DelayType = DelayType.STEREO,
    val delayTimeMs: Float = 240f,
    val delayFeedback: Float = 0.28f,
    val delayMix: Float = 0.15f,
    val modulationEnabled: Boolean = false,
    val modulationType: ModulationType = ModulationType.CHORUS,
    val modulationRateHz: Float = 0.8f,
    val modulationDepth: Float = 0.30f,
    val modulationMix: Float = 0.18f,

    // Character
    val characterEnabled: Boolean = true,
    val characterType: CharacterType = CharacterType.TAPE_SAT,
    val saturationDrive: Float = 0.20f,
    val exciterMix: Float = 0.18f,
    val stereoWidth: Float = 1.12f,
    val bitCrushDepth: Int = 16
)

data class RestorationSettings(
    val repairClipping: Float = 0.35f,
    val removeClicks: Float = 0.40f,
    val repairCrackling: Float = 0.30f,
    val restoreMuffled: Float = 0.25f,
    val reduceHarshness: Float = 0.35f,
    val speechIntelligibility: Float = 0.40f,
    val reduceRoomReflections: Float = 0.35f,
    val repairVolumeConsistency: Float = 0.45f,
    val harmonicDetailRecovery: Float = 0.25f
)

enum class MasteringStyle(val label: String) {
    PREMIUM_POP("Premium Pop"),
    ACOUSTIC("Acoustic Master"),
    ROCK("Rock Master"),
    HIP_HOP("Hip-Hop Master"),
    CLASSICAL("Classical Master"),
    CINEMATIC("Cinematic Master"),
    ELECTRONIC("Electronic Master"),
    WARM_ANALOG("Warm Analog Master"),
    NATURAL_VOCAL("Natural Vocal Master"),
    STREAMING("Streaming Master")
}

enum class StreamingPlatformTarget(val label: String, val targetLufs: Float, val truePeakCeilingDb: Float) {
    SPOTIFY("Spotify (-14 LUFS)", -14.0f, -1.0f),
    APPLE_MUSIC("Apple Music (-16 LUFS)", -16.0f, -1.0f),
    YOUTUBE("YouTube (-14 LUFS)", -14.0f, -1.0f),
    TIDAL("Tidal / Hi-Res (-14 LUFS)", -14.0f, -1.0f),
    SOUNDCLOUD("SoundCloud (-11 LUFS)", -11.0f, -0.8f),
    CLUB_CD("Club / CD (-9 LUFS)", -9.0f, -0.3f),
    BROADCAST("Broadcast EBU R128 (-23 LUFS)", -23.0f, -1.0f)
}

data class MasteringSettings(
    val enabled: Boolean = true,
    val style: MasteringStyle = MasteringStyle.STREAMING,
    val platformTarget: StreamingPlatformTarget = StreamingPlatformTarget.SPOTIFY,
    val masterEqLowDb: Float = 0.5f,
    val masterEqMidDb: Float = 0.0f,
    val masterEqHighDb: Float = 1.0f,
    val multibandCompAmount: Float = 0.42f,
    val stereoEnhancement: Float = 0.25f,
    val harmonicExciter: Float = 0.20f,
    val analogSaturation: Float = 0.15f,
    val truePeakCeilingDb: Float = -1.0f,
    val targetLufs: Float = -14.0f,
    val monoCheckEnabled: Boolean = false
)

enum class MixPersonality(val label: String, val description: String) {
    NATURAL_STUDIO("Natural Studio Mix", "Transparent dynamics, natural acoustic space, gentle tonal balancing"),
    COMMERCIAL_PRO("Professional Commercial Mix", "Forward vocal presence, punchy low-end, radio-ready polish"),
    PREMIUM_CINEMATIC("Premium Cinematic Mix", "Wide atmospheric depth, lush studio hall, rich harmonic warmth")
}

enum class OneClickTier(val label: String, val summary: String) {
    NATURAL_STUDIO("Natural Studio", "Clean noise floor, gentle leveling, authentic room air"),
    PREMIUM_STUDIO("Premium Studio", "Crisp vocal/instrument presence, studio compressor & plate depth"),
    ULTRA_STUDIO("Ultra Studio", "Full commercial chain with harmonic warmth, stereo width & streaming master")
}
