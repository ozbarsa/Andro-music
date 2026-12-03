package com.example.ai

import com.example.audio.dsp.AudioAnalysisReport
import com.example.audio.dsp.StudioReverbProcessor
import com.example.audio.model.*
import kotlin.math.abs

data class AiAdvisoryReport(
    val headline: String,
    val isPlaceholderSample: Boolean,
    val firebaseNotice: String,
    val detectedSourceSummary: String,
    val stepsApplied: List<String>,
    val recommendations: List<String>
)

data class OneClickResultBundle(
    val naturalTrack: TrackModel,
    val premiumTrack: TrackModel,
    val ultraTrack: TrackModel,
    val advisoryReport: AiAdvisoryReport
)

data class ReferenceComparisonResult(
    val referenceFileName: String,
    val userLufs: Float,
    val refLufs: Float,
    val userDynamicRangeDb: Float,
    val refDynamicRangeDb: Float,
    val lowDeltaDb: Float,
    val midDeltaDb: Float,
    val highDeltaDb: Float,
    val stereoWidthComparison: String,
    val advisoryReport: AiAdvisoryReport
)

/**
 * Single AI advisory abstraction. When Firebase is declined, backed by LocalPlaceholderAiAdvisor
 * returning clearly labeled sample responses alongside real on-device DSP telemetry.
 */
interface AiStudioAdvisor {
    suspend fun generateOneClickSummary(
        analysis: AudioAnalysisReport,
        tier: OneClickTier
    ): AiAdvisoryReport

    suspend fun generateSmartMixReport(
        tracks: List<TrackModel>,
        personality: MixPersonality
    ): AiAdvisoryReport

    suspend fun generateReferenceMixAdvice(
        userReport: AudioAnalysisReport,
        refReport: AudioAnalysisReport,
        refName: String
    ): AiAdvisoryReport
}

class LocalPlaceholderAiAdvisor : AiStudioAdvisor {
    private val notice =
        "AI Studio Advisor requires Firebase AI Logic (not enabled). Displaying clearly labeled sample producer notes derived from real on-device FFT & LUFS DSP measurements."

    override suspend fun generateOneClickSummary(
        analysis: AudioAnalysisReport,
        tier: OneClickTier
    ): AiAdvisoryReport {
        val noiseLabel = when {
            analysis.noiseFloorDb > -42f -> "Elevated ambient noise (${analysis.noiseFloorDb.toInt()} dBFS)"
            analysis.noiseFloorDb > -54f -> "Moderate room floor (${analysis.noiseFloorDb.toInt()} dBFS)"
            else -> "Clean studio floor (${analysis.noiseFloorDb.toInt()} dBFS)"
        }
        return AiAdvisoryReport(
            headline = "[Sample AI Insight] ${tier.label} Chain Applied",
            isPlaceholderSample = true,
            firebaseNotice = notice,
            detectedSourceSummary = "${analysis.detectedSource} • ${analysis.lufsIntegrated.toInt()} LUFS • Centroid ${analysis.spectralCentroidHz.toInt()} Hz",
            stepsApplied = listOf(
                "1. Acoustic Profile: ${analysis.detectedSource} identified via spectral centroid & crest factor",
                "2. Noise & Room Scan: $noiseLabel — spectral Wiener suppression & 60Hz de-hum engaged",
                "3. Restoration: ${if (analysis.clippingSamplesCount > 0) "${analysis.clippingSamplesCount} clipped samples softened" else "Zero clipping detected; de-click & de-plosive active"}",
                "4. Tonal Sculpting: Mud attenuation around 320 Hz + presence boost tailored for ${tier.label}",
                "5. Dynamics & Space: Auto-leveler + studio compressor + ${if (tier == OneClickTier.NATURAL_STUDIO) "subtle room air" else "studio plate/hall reverb"}",
                "6. Master Headroom: True-Peak brickwall limiter at -1.0 dBTP"
            ),
            recommendations = listOf(
                "Compare Natural, Premium, and Ultra Studio tabs in real time without altering your original WAV.",
                "Connect Firebase AI Logic in AI Studio to unlock live Gemini cloud mastering critiques."
            )
        )
    }

    override suspend fun generateSmartMixReport(
        tracks: List<TrackModel>,
        personality: MixPersonality
    ): AiAdvisoryReport {
        val vocalCount = tracks.count { it.vocalSettings.enabled || it.detectedSource.contains("Vocal", true) }
        val instCount = tracks.size - vocalCount
        return AiAdvisoryReport(
            headline = "[Sample AI Mix Notes] ${personality.label}",
            isPlaceholderSample = true,
            firebaseNotice = notice,
            detectedSourceSummary = "${tracks.size} Tracks ($vocalCount Vocal, $instCount Instrument)",
            stepsApplied = listOf(
                "Balanced relative track faders using per-track RMS & LUFS weighting",
                "Carved 280–350 Hz masking pocket on accompaniment tracks to clear lead vocal space",
                "Spread stereo panorama symmetrically for supporting instruments while anchoring vocals & bass center",
                "Applied ${personality.label} compression ratios and coordinated shared studio reverb depth"
            ),
            recommendations = listOf(
                "Fine-tune individual track faders, pan knobs, or EQ bands below — every AI adjustment stays editable."
            )
        )
    }

    override suspend fun generateReferenceMixAdvice(
        userReport: AudioAnalysisReport,
        refReport: AudioAnalysisReport,
        refName: String
    ): AiAdvisoryReport {
        val lufsDiff = refReport.lufsIntegrated - userReport.lufsIntegrated
        val lowDiff = ((userReport.lowEndEnergyRatio - refReport.lowEndEnergyRatio) * 18f)
        val highDiff = ((userReport.highEnergyRatio - refReport.highEnergyRatio) * 18f)
        return AiAdvisoryReport(
            headline = "[Sample Reference Match] vs. $refName",
            isPlaceholderSample = true,
            firebaseNotice = notice,
            detectedSourceSummary = "User ${String.format("%.1f", userReport.lufsIntegrated)} LUFS vs Reference ${String.format("%.1f", refReport.lufsIntegrated)} LUFS",
            stepsApplied = listOf(
                "Spectral tilt analyzed across Sub/Low (<250 Hz), Mid (250–3.5 kHz), and Air (>3.5 kHz)",
                "Loudness & Crest Factor delta computed without copying or cloning copyrighted audio"
            ),
            recommendations = listOf(
                if (lufsDiff > 1.5f) "Your mix is ${String.format("%.1f", lufsDiff)} LU quieter — raise Mastering Target LUFS or multiband makeup."
                else if (lufsDiff < -1.5f) "Your mix is ${String.format("%.1f", -lufsDiff)} LU hotter than the reference — ease the limiter drive to restore punch."
                else "Integrated loudness closely matches your target reference window.",
                if (lowDiff < -1.2f) "Low-end energy is lighter than reference — try +1.5 dB Low Shelf around 90 Hz."
                else if (lowDiff > 1.2f) "Low-end is heavier than reference — apply a 30–80 Hz tighten cut or mud dip at 250 Hz."
                else "Bass weight is well-balanced relative to reference.",
                if (highDiff < -1.2f) "Top-end air is slightly recessed — add +1.5 dB High Shelf at 9 kHz or Harmonic Exciter."
                else "High-frequency clarity & presence align cleanly with the reference tonal curve."
            )
        )
    }
}

object StudioAiDspEngine {

    fun buildOneClickVersions(
        baseTrack: TrackModel,
        analysis: AudioAnalysisReport
    ): Triple<TrackModel, TrackModel, TrackModel> {
        val noisyEnvironment = analysis.noiseFloorDb > -48f
        val baseNoiseIntensity = when {
            analysis.noiseFloorDb > -40f -> 0.80f
            analysis.noiseFloorDb > -50f -> 0.55f
            else -> 0.35f
        }
        val isVocal = analysis.isLikelyVocal
        val detectedInst = analysis.suggestedInstrument ?: InstrumentProfile.ACOUSTIC_GUITAR

        val naturalNoise = NoiseRemovalSettings(
            enabled = true,
            mode = if (noisyEnvironment) NoiseRemovalMode.STUDIO_CLEAN else NoiseRemovalMode.NATURAL,
            intensity = (baseNoiseIntensity * 0.75f).coerceIn(0.25f, 0.85f),
            deReverb = 0.25f,
            deHum = true,
            deClick = 0.25f,
            dePlosive = 0.30f,
            transientPreservation = 0.92f
        )

        val natural = baseTrack.copy(
            detectedSource = analysis.detectedSource,
            noiseSettings = naturalNoise,
            vocalSettings = if (isVocal) VocalEnhancementSettings(
                enabled = true,
                preset = VocalPreset.NATURAL,
                clarity = 0.35f,
                presence = 0.30f,
                warmth = 0.28f,
                deMud = 0.35f,
                sibilanceControl = 0.40f,
                autoLeveling = 0.45f,
                naturalPitchCorrection = 0.15f
            ) else VocalEnhancementSettings(enabled = false),
            instrumentSettings = if (!isVocal) InstrumentEnhancementSettings(
                enabled = true,
                profile = detectedInst,
                tonalBalance = 0.40f,
                clarity = 0.38f,
                harmonicDetail = 0.25f,
                dynamicConsistency = 0.35f
            ) else InstrumentEnhancementSettings(enabled = false),
            reverbSettings = StudioReverbProcessor.presetForEnvironment(ReverbEnvironment.ACOUSTIC_ROOM).copy(wetDryMix = 0.11f),
            effectsRack = baseTrack.effectsRack.copy(
                compressorEnabled = true,
                compThresholdDb = -19f,
                compRatio = 2.4f,
                characterEnabled = false,
                limiterEnabled = true,
                brickwallCeilingDb = -1.0f
            ),
            restorationSettings = RestorationSettings(
                repairClipping = if (analysis.clippingSamplesCount > 0) 0.7f else 0.2f,
                removeClicks = 0.3f,
                repairVolumeConsistency = 0.45f
            )
        )

        val premium = natural.copy(
            noiseSettings = naturalNoise.copy(
                mode = NoiseRemovalMode.STUDIO_CLEAN,
                intensity = (baseNoiseIntensity * 0.95f).coerceIn(0.4f, 0.92f),
                deReverb = 0.40f
            ),
            vocalSettings = if (isVocal) VocalEnhancementSettings(
                enabled = true,
                preset = VocalPreset.STUDIO_MALE,
                clarity = 0.62f,
                presence = 0.58f,
                warmth = 0.48f,
                brightness = 0.42f,
                deMud = 0.55f,
                harshnessReduction = 0.42f,
                sibilanceControl = 0.58f,
                autoLeveling = 0.68f,
                naturalPitchCorrection = 0.25f,
                stereoWidening = 0.25f
            ) else VocalEnhancementSettings(enabled = false),
            instrumentSettings = if (!isVocal) InstrumentEnhancementSettings(
                enabled = true,
                profile = detectedInst,
                tonalBalance = 0.62f,
                clarity = 0.60f,
                presence = 0.52f,
                harmonicDetail = 0.45f,
                resonanceControl = 0.50f,
                dynamicConsistency = 0.55f
            ) else InstrumentEnhancementSettings(enabled = false),
            reverbSettings = StudioReverbProcessor.presetForEnvironment(ReverbEnvironment.PLATE_STUDIO).copy(wetDryMix = 0.18f),
            effectsRack = baseTrack.effectsRack.copy(
                compressorEnabled = true,
                compThresholdDb = -17f,
                compRatio = 3.2f,
                compMakeupDb = 2.2f,
                characterEnabled = true,
                characterType = CharacterType.TAPE_SAT,
                saturationDrive = 0.18f,
                limiterEnabled = true,
                brickwallCeilingDb = -1.0f
            )
        )

        val ultra = premium.copy(
            noiseSettings = naturalNoise.copy(
                mode = if (noisyEnvironment) NoiseRemovalMode.EXTREME else NoiseRemovalMode.STUDIO_CLEAN,
                intensity = (baseNoiseIntensity * 1.05f).coerceIn(0.5f, 0.98f),
                vocalIsolation = if (isVocal) 0.45f else 0f,
                instrumentIsolation = if (!isVocal) 0.45f else 0f,
                deReverb = 0.52f
            ),
            vocalSettings = if (isVocal) VocalEnhancementSettings(
                enabled = true,
                preset = VocalPreset.POP,
                clarity = 0.78f,
                presence = 0.75f,
                warmth = 0.58f,
                brightness = 0.65f,
                body = 0.55f,
                deMud = 0.65f,
                harshnessReduction = 0.55f,
                sibilanceControl = 0.68f,
                autoLeveling = 0.80f,
                naturalPitchCorrection = 0.35f,
                vocalDoubling = 0.22f,
                stereoWidening = 0.42f
            ) else VocalEnhancementSettings(enabled = false),
            instrumentSettings = if (!isVocal) InstrumentEnhancementSettings(
                enabled = true,
                profile = detectedInst,
                tonalBalance = 0.78f,
                clarity = 0.75f,
                presence = 0.70f,
                harmonicDetail = 0.65f,
                resonanceControl = 0.60f,
                dynamicConsistency = 0.72f
            ) else InstrumentEnhancementSettings(enabled = false),
            reverbSettings = StudioReverbProcessor.presetForEnvironment(ReverbEnvironment.LUXURY_STUDIO).copy(wetDryMix = 0.24f),
            effectsRack = baseTrack.effectsRack.copy(
                compressorEnabled = true,
                compThresholdDb = -16f,
                compRatio = 3.8f,
                compMakeupDb = 3.0f,
                multibandEnabled = true,
                multibandAmount = 0.45f,
                characterEnabled = true,
                characterType = CharacterType.TUBE_WARMTH,
                saturationDrive = 0.26f,
                exciterMix = 0.22f,
                stereoWidth = 1.24f,
                limiterEnabled = true,
                brickwallCeilingDb = -1.0f
            )
        )

        return Triple(natural, premium, ultra)
    }

    fun applySmartMix(
        tracks: List<TrackModel>,
        personality: MixPersonality,
        analyses: Map<String, AudioAnalysisReport>
    ): List<TrackModel> {
        if (tracks.isEmpty()) return tracks
        val nonVocalTracks = tracks.filter { t ->
            val rep = analyses[t.id]
            !(rep?.isLikelyVocal ?: t.vocalSettings.enabled)
        }
        var panIdx = 0
        val panSpread = listOf(-0.35f, 0.35f, -0.55f, 0.55f, -0.2f, 0.2f)

        return tracks.map { track ->
            val rep = analyses[track.id]
            val isVocal = rep?.isLikelyVocal ?: track.vocalSettings.enabled
            val autoGain = if (rep != null && rep.rmsDb < -26f) 1.25f else if (rep != null && rep.rmsDb > -12f) 0.82f else 1.0f

            val pan = if (isVocal || rep?.suggestedInstrument == InstrumentProfile.BASS_GUITAR || rep?.suggestedInstrument == InstrumentProfile.DRUMS) {
                0.0f
            } else {
                val p = panSpread[panIdx % panSpread.size]
                panIdx++
                p
            }

            // Masking EQ: dip 320 Hz slightly on non-vocals if vocals exist in project
            val hasVocals = nonVocalTracks.size < tracks.size
            val eqBands = track.effectsRack.eqBandGainsDb.toMutableList()
            if (!isVocal && hasVocals && eqBands.size >= 5) {
                eqBands[3] = -2.2f // 250 Hz pocket for vocal body
                eqBands[6] = -1.5f // 2 kHz pocket for vocal presence
            }

            val reverbEnv = when (personality) {
                MixPersonality.NATURAL_STUDIO -> ReverbEnvironment.ACOUSTIC_ROOM
                MixPersonality.COMMERCIAL_PRO -> ReverbEnvironment.PLATE_STUDIO
                MixPersonality.PREMIUM_CINEMATIC -> ReverbEnvironment.CINEMATIC_SPACE
            }
            val wetMix = when (personality) {
                MixPersonality.NATURAL_STUDIO -> if (isVocal) 0.14f else 0.10f
                MixPersonality.COMMERCIAL_PRO -> if (isVocal) 0.20f else 0.14f
                MixPersonality.PREMIUM_CINEMATIC -> if (isVocal) 0.28f else 0.22f
            }

            track.copy(
                volume = (autoGain * if (isVocal) 1.05f else 0.88f).coerceIn(0.4f, 1.4f),
                pan = pan,
                reverbSettings = StudioReverbProcessor.presetForEnvironment(reverbEnv).copy(wetDryMix = wetMix),
                effectsRack = track.effectsRack.copy(
                    eqEnabled = true,
                    eqBandGainsDb = eqBands,
                    compressorEnabled = true,
                    compRatio = when (personality) {
                        MixPersonality.NATURAL_STUDIO -> 2.4f
                        MixPersonality.COMMERCIAL_PRO -> 3.6f
                        MixPersonality.PREMIUM_CINEMATIC -> 3.0f
                    }
                )
            )
        }
    }

    fun applyVocalPresetValues(preset: VocalPreset, current: VocalEnhancementSettings): VocalEnhancementSettings {
        return when (preset) {
            VocalPreset.STUDIO_MALE -> current.copy(enabled = true, preset = preset, warmth = 0.55f, body = 0.55f, clarity = 0.62f, presence = 0.55f, brightness = 0.35f, deMud = 0.55f, sibilanceControl = 0.55f)
            VocalPreset.STUDIO_FEMALE -> current.copy(enabled = true, preset = preset, warmth = 0.42f, body = 0.38f, clarity = 0.68f, presence = 0.60f, brightness = 0.62f, deMud = 0.50f, sibilanceControl = 0.65f)
            VocalPreset.WARM -> current.copy(enabled = true, preset = preset, warmth = 0.78f, body = 0.65f, clarity = 0.42f, brightness = 0.20f, harshnessReduction = 0.55f)
            VocalPreset.RICH -> current.copy(enabled = true, preset = preset, warmth = 0.65f, body = 0.68f, tonalBalance = 0.72f, clarity = 0.58f, stereoWidening = 0.35f)
            VocalPreset.DEEP -> current.copy(enabled = true, preset = preset, warmth = 0.82f, body = 0.80f, presence = 0.45f, brightness = 0.22f, deMud = 0.35f)
            VocalPreset.AIRY -> current.copy(enabled = true, preset = preset, warmth = 0.30f, clarity = 0.70f, brightness = 0.85f, sibilanceControl = 0.65f, stereoWidening = 0.42f)
            VocalPreset.NATURAL -> current.copy(enabled = true, preset = preset, warmth = 0.32f, clarity = 0.38f, presence = 0.32f, brightness = 0.28f, deMud = 0.38f, autoLeveling = 0.45f)
            VocalPreset.POP -> current.copy(enabled = true, preset = preset, clarity = 0.76f, presence = 0.75f, brightness = 0.68f, autoLeveling = 0.78f, vocalDoubling = 0.25f, stereoWidening = 0.40f)
            VocalPreset.ROCK -> current.copy(enabled = true, preset = preset, presence = 0.82f, clarity = 0.72f, body = 0.60f, dynamicControl = 0.75f)
            VocalPreset.RAP -> current.copy(enabled = true, preset = preset, clarity = 0.82f, presence = 0.78f, deMud = 0.68f, dynamicControl = 0.82f, breathControl = 0.55f, plosiveRemoval = 0.75f)
            VocalPreset.ACOUSTIC -> current.copy(enabled = true, preset = preset, warmth = 0.58f, clarity = 0.52f, brightness = 0.42f, naturalPitchCorrection = 0.15f)
            VocalPreset.CINEMATIC -> current.copy(enabled = true, preset = preset, warmth = 0.62f, tonalBalance = 0.78f, brightness = 0.62f, vocalDoubling = 0.38f, stereoWidening = 0.58f)
            VocalPreset.RADIO -> current.copy(enabled = true, preset = preset, warmth = 0.72f, body = 0.76f, clarity = 0.65f, autoLeveling = 0.90f, dynamicControl = 0.85f)
            VocalPreset.PODCAST -> current.copy(enabled = true, preset = preset, warmth = 0.62f, clarity = 0.74f, breathControl = 0.70f, plosiveRemoval = 0.75f, autoLeveling = 0.88f, stereoWidening = 0.0f)
        }
    }
}
