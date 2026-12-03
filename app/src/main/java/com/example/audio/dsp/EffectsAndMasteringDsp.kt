package com.example.audio.dsp

import com.example.audio.model.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

object EffectsAndMasteringDsp {

    fun processTrackChain(
        monoOrStereo: FloatArray,
        sampleRate: Int,
        channels: Int,
        track: TrackModel
    ): Pair<FloatArray, FloatArray> {
        // 1. Work on mono/stereo split and apply Noise Removal & Restoration on clean buffer
        var left: FloatArray
        var right: FloatArray
        if (channels == 1) {
            val cleaned = NoiseRestorationDsp.processNoiseRemoval(monoOrStereo, sampleRate, track.noiseSettings)
            val restored = NoiseRestorationDsp.processRestoration(cleaned, sampleRate, track.restorationSettings)
            left = restored.copyOf()
            right = restored.copyOf()
        } else {
            val frames = monoOrStereo.size / 2
            val rawL = FloatArray(frames) { monoOrStereo[it * 2] }
            val rawR = FloatArray(frames) { monoOrStereo[it * 2 + 1] }
            val clnL = NoiseRestorationDsp.processNoiseRemoval(rawL, sampleRate, track.noiseSettings)
            val clnR = NoiseRestorationDsp.processNoiseRemoval(rawR, sampleRate, track.noiseSettings)
            left = NoiseRestorationDsp.processRestoration(clnL, sampleRate, track.restorationSettings)
            right = NoiseRestorationDsp.processRestoration(clnR, sampleRate, track.restorationSettings)
        }

        // 2. Vocal Enhancement Chain (with 14 presets, pitch correction, doubler, harmonizer)
        if (track.vocalSettings.enabled) {
            applyVocalChain(left, right, sampleRate, track.vocalSettings)
        }

        // 3. Instrument Enhancement Chain (21 specialized acoustic & electric profiles)
        if (track.instrumentSettings.enabled) {
            applyInstrumentChain(left, right, sampleRate, track.instrumentSettings)
        }

        // 4. Full Studio Effects Rack (EQ, Dynamics, Character, Delay, Modulation)
        applyEffectsRack(left, right, sampleRate, track.effectsRack)

        // 5. Signature Ultra Realistic Studio Reverb
        StudioReverbProcessor.processStereo(left, right, sampleRate, track.reverbSettings)

        // 6. Track Volume & Constant-Power Pan
        val panAngle = ((track.pan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI)
        val gainL = cos(panAngle).toFloat() * track.volume * 1.414f
        val gainR = sin(panAngle).toFloat() * track.volume * 1.414f
        for (i in left.indices) {
            left[i] = (left[i] * gainL).coerceIn(-1.5f, 1.5f)
            right[i] = (right[i] * gainR).coerceIn(-1.5f, 1.5f)
        }

        return left to right
    }

    fun applyVocalChain(
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        vs: VocalEnhancementSettings
    ) {
        val mudCutDb = -vs.deMud * 4.5f - (if (vs.preset == VocalPreset.RADIO) 1.5f else 0f)
        val warmthDb = vs.warmth * 3.5f + vs.body * 2.5f + (if (vs.preset == VocalPreset.WARM || vs.preset == VocalPreset.DEEP) 2.5f else 0f)
        val clarityDb = vs.clarity * 4.0f + vs.presence * 3.5f + (if (vs.preset == VocalPreset.POP || vs.preset == VocalPreset.ROCK) 1.8f else 0f)
        val airDb = vs.brightness * 4.5f + (if (vs.preset == VocalPreset.AIRY || vs.preset == VocalPreset.STUDIO_FEMALE) 2.2f else 0f)
        val harshCutDb = -vs.harshnessReduction * 4.0f

        val chestFreq = when (vs.preset) {
            VocalPreset.DEEP, VocalPreset.STUDIO_MALE -> 145f
            VocalPreset.STUDIO_FEMALE, VocalPreset.AIRY -> 210f
            else -> 175f
        }

        listOf(left, right).forEach { ch ->
            val f1 = BiquadFilter.lowShelf(sampleRate, chestFreq, warmthDb, 0.7f)
            val f2 = BiquadFilter.peaking(sampleRate, 320f, mudCutDb, 1.1f)
            val f3 = BiquadFilter.peaking(sampleRate, 2600f, clarityDb, 1.2f)
            val f4 = BiquadFilter.peaking(sampleRate, 4100f, harshCutDb, 2.0f)
            val f5 = BiquadFilter.highShelf(sampleRate, 9500f, airDb, 0.7f)
            for (i in ch.indices) {
                ch[i] = f5.process(f4.process(f3.process(f2.process(f1.process(ch[i])))))
            }

            if (vs.sibilanceControl > 0.05f) {
                applyDeEsser(ch, sampleRate, -24f + (1f - vs.sibilanceControl) * 10f, 6500f, vs.sibilanceControl)
            }
            if (vs.autoLeveling > 0.05f) {
                NoiseRestorationDsp.applyAutoLeveler(ch, sampleRate, vs.autoLeveling * 0.7f)
            }
            if (vs.naturalPitchCorrection > 0.05f || vs.autoTuneAmount > 0.05f) {
                val strength = max(vs.naturalPitchCorrection * 0.55f, vs.autoTuneAmount)
                applyScalePitchCorrection(ch, sampleRate, vs.keyScale, strength)
            }
        }

        // Vocal Doubling (micro Haas pitch-modulated stereo layer) & Harmonizer
        if (vs.vocalDoubling > 0.05f) {
            val delaySamples = (0.018f * sampleRate).toInt().coerceAtLeast(1)
            val dblMix = vs.vocalDoubling * 0.35f
            for (i in left.size - 1 downTo delaySamples) {
                val mod = sin(2.0 * PI * 1.4 * i / sampleRate).toFloat() * 0.002f
                right[i] = (right[i] + left[i - delaySamples] * dblMix * (1f + mod)).coerceIn(-1.2f, 1.2f)
            }
        }

        if (vs.harmonization > 0.05f) {
            val thirdShift = pitchShiftArray(left, sampleRate, 4.0f) // Major 3rd harmonic layer
            val harmMix = vs.harmonization * 0.24f
            for (i in left.indices) {
                left[i] = (left[i] + thirdShift[i] * harmMix * 0.8f).coerceIn(-1.2f, 1.2f)
                right[i] = (right[i] + thirdShift[i] * harmMix).coerceIn(-1.2f, 1.2f)
            }
        }

        // Stereo vocal widening (M/S)
        val width = 1f + vs.stereoWidening * 0.65f
        for (i in left.indices) {
            val m = (left[i] + right[i]) * 0.5f
            val s = (left[i] - right[i]) * 0.5f * width
            left[i] = m + s
            right[i] = m - s
        }
    }

    fun applyInstrumentChain(
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        inst: InstrumentEnhancementSettings
    ) {
        val profile = inst.profile
        val hpf = BiquadFilter.highPass(sampleRate, profile.defaultHpfHz, 0.707f)
        val bodyCut = BiquadFilter.peaking(sampleRate, 290f, -inst.resonanceControl * 3.5f, 1.4f)
        val focusBoost = BiquadFilter.peaking(sampleRate, profile.focusHz, inst.clarity * 4.0f + inst.presence * 2.5f, 1.1f)
        val airShelf = BiquadFilter.highShelf(sampleRate, 8500f, inst.harmonicDetail * 3.8f, 0.7f)
        val panBias = inst.stereoPosition.coerceIn(-1f, 1f)

        listOf(left, right).forEach { ch ->
            hpf.reset(); bodyCut.reset(); focusBoost.reset(); airShelf.reset()
            for (i in ch.indices) {
                val x = airShelf.process(focusBoost.process(bodyCut.process(hpf.process(ch[i]))))
                val harm = if (inst.harmonicDetail > 0.1f) {
                    (x + tanh((x * 1.8).toFloat()) * inst.harmonicDetail * 0.12f)
                } else x
                ch[i] = harm
            }
            if (inst.dynamicConsistency > 0.05f) {
                applyCompressor(ch, sampleRate, -19f, 2.5f + inst.dynamicConsistency * 2f, 10f, 90f, 1.5f)
            }
        }

        // Subtle stereo placement for instrument profile
        if (abs(panBias) > 0.02f) {
            val lScale = if (panBias > 0f) 1f - panBias * 0.5f else 1f
            val rScale = if (panBias < 0f) 1f + panBias * 0.5f else 1f
            for (i in left.indices) {
                left[i] *= lScale
                right[i] *= rScale
            }
        }
    }

    fun applyEffectsRack(
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        fx: EffectsRackSettings
    ) {
        // 1. Equalization (HPF, LPF, Notch, Multi-band Graphic/Parametric)
        if (fx.eqEnabled) {
            listOf(left, right).forEach { ch ->
                val hpf = BiquadFilter.highPass(sampleRate, fx.hpfHz, 0.707f)
                val lpf = BiquadFilter.lowPass(sampleRate, fx.lpfHz, 0.707f)
                val notch = if (fx.notchFreqHz > 25f) BiquadFilter.notch(sampleRate, fx.notchFreqHz, 12f) else null
                val resCut = if (fx.resonanceSuppression > 0.05f) {
                    BiquadFilter.peaking(sampleRate, 420f, -fx.resonanceSuppression * 4f, 3.0f)
                } else null
                val bands = fx.eqBandGainsDb.mapIndexed { idx, gainDb ->
                    val freq = BiquadFilter.TEN_BAND_FREQS[idx.coerceIn(0, 9)]
                    BiquadFilter.peaking(sampleRate, freq, gainDb, 1.15f)
                }
                for (i in ch.indices) {
                    var s = lpf.process(hpf.process(ch[i]))
                    if (notch != null) s = notch.process(s)
                    if (resCut != null) s = resCut.process(s)
                    for (b in bands) s = b.process(s)
                    ch[i] = s
                }
            }
        }

        // 2. Dynamics (Noise Gate, Expander, Transient Shaper, De-Esser, Compressor, Multiband, AGC)
        listOf(left, right).forEach { ch ->
            if (fx.noiseGateEnabled) applyGateOrExpander(ch, sampleRate, fx.gateThresholdDb, 10f)
            if (fx.expanderEnabled) applyGateOrExpander(ch, sampleRate, -42f, fx.expanderRatio)
            if (fx.transientShaperEnabled) applyTransientShaper(ch, sampleRate, fx.transientAttack, fx.transientSustain)
            if (fx.deEsserEnabled) applyDeEsser(ch, sampleRate, fx.deEsserThresholdDb, fx.deEsserFreqHz, 0.6f)
            if (fx.compressorEnabled) applyCompressor(ch, sampleRate, fx.compThresholdDb, fx.compRatio, fx.compAttackMs, fx.compReleaseMs, fx.compMakeupDb)
            if (fx.multibandEnabled) applyMultibandCompressor(ch, sampleRate, fx.multibandAmount)
            if (fx.agcEnabled) NoiseRestorationDsp.applyAutoLeveler(ch, sampleRate, 0.65f)
        }

        // 3. Character Effects
        if (fx.characterEnabled) {
            applyCharacterEffect(left, right, fx)
        }

        // 4. Time-Based Delays & Modulation
        if (fx.modulationEnabled && fx.modulationMix > 0.01f) {
            applyModulation(left, right, sampleRate, fx)
        }
        if (fx.delayEnabled && fx.delayMix > 0.01f) {
            applyDelay(left, right, sampleRate, fx)
        }

        // 5. Brickwall Lookahead Safety Limiter
        if (fx.limiterEnabled) {
            val ceilingLin = 10f.pow(fx.brickwallCeilingDb.coerceIn(-6f, -0.1f) / 20f)
            applyBrickwallLimiter(left, right, sampleRate, ceilingLin)
        }
    }

    fun applyMastering(
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        master: MasteringSettings
    ) {
        if (!master.enabled || left.isEmpty()) return

        // Style EQ bias
        val (styleLow, styleMid, styleHigh, styleSat, styleWidth) = when (master.style) {
            MasteringStyle.PREMIUM_POP -> listOf(0.8f, 0.4f, 1.5f, 0.15f, 0.25f)
            MasteringStyle.ACOUSTIC -> listOf(0.2f, 0.3f, 0.9f, 0.08f, 0.15f)
            MasteringStyle.ROCK -> listOf(1.2f, 0.8f, 1.1f, 0.28f, 0.22f)
            MasteringStyle.HIP_HOP -> listOf(2.2f, -0.3f, 1.2f, 0.24f, 0.20f)
            MasteringStyle.CLASSICAL -> listOf(0f, 0f, 0.4f, 0.02f, 0.10f)
            MasteringStyle.CINEMATIC -> listOf(1.4f, 0.2f, 1.0f, 0.14f, 0.38f)
            MasteringStyle.ELECTRONIC -> listOf(1.8f, 0f, 1.6f, 0.22f, 0.35f)
            MasteringStyle.WARM_ANALOG -> listOf(1.1f, 0.4f, -0.2f, 0.32f, 0.18f)
            MasteringStyle.NATURAL_VOCAL -> listOf(-0.2f, 0.9f, 1.0f, 0.08f, 0.15f)
            MasteringStyle.STREAMING -> listOf(0.5f, 0.2f, 0.8f, 0.12f, 0.20f)
        }

        val lowGain = master.masterEqLowDb + styleLow
        val midGain = master.masterEqMidDb + styleMid
        val highGain = master.masterEqHighDb + styleHigh

        listOf(left, right).forEach { ch ->
            val ls = BiquadFilter.lowShelf(sampleRate, 95f, lowGain, 0.7f)
            val pk = BiquadFilter.peaking(sampleRate, 1500f, midGain, 0.9f)
            val hs = BiquadFilter.highShelf(sampleRate, 8000f, highGain, 0.7f)
            for (i in ch.indices) {
                ch[i] = hs.process(pk.process(ls.process(ch[i])))
            }
            if (master.multibandCompAmount > 0.05f) {
                applyMultibandCompressor(ch, sampleRate, master.multibandCompAmount)
            }
            val satAmt = (master.analogSaturation + styleSat * 0.5f).coerceIn(0f, 0.6f)
            if (satAmt > 0.02f) {
                val drive = 1f + satAmt * 1.8f
                val norm = 1f / tanh(drive.toDouble()).toFloat()
                for (i in ch.indices) {
                    val wet = tanh((ch[i] * drive).toDouble()).toFloat() * norm
                    ch[i] = ch[i] * (1f - satAmt) + wet * satAmt
                }
            }
        }

        // Stereo Enhancement or Mono Compatibility Check
        if (master.monoCheckEnabled) {
            for (i in left.indices) {
                val mono = (left[i] + right[i]) * 0.5f
                left[i] = mono
                right[i] = mono
            }
        } else {
            val width = 1f + (master.stereoEnhancement + styleWidth * 0.5f).coerceIn(0f, 0.7f)
            for (i in left.indices) {
                val m = (left[i] + right[i]) * 0.5f
                val s = (left[i] - right[i]) * 0.5f * width
                left[i] = m + s
                right[i] = m - s
            }
        }

        // Loudness Optimization toward Platform Target LUFS + True Peak Ceiling
        val interleaved = FloatArray(left.size * 2)
        for (i in left.indices) {
            interleaved[i * 2] = left[i]
            interleaved[i * 2 + 1] = right[i]
        }
        val preReport = FftAnalyzer.analyzeBuffer(interleaved, sampleRate, 2)
        val deltaDb = (master.targetLufs - preReport.lufsIntegrated).coerceIn(-12f, 16f)
        val gainLin = 10f.pow(deltaDb / 20f)
        for (i in left.indices) {
            left[i] *= gainLin
            right[i] *= gainLin
        }

        val ceilingLin = 10f.pow(master.truePeakCeilingDb.coerceIn(-3f, -0.1f) / 20f)
        applyBrickwallLimiter(left, right, sampleRate, ceilingLin)
    }

    fun applyCompressor(
        samples: FloatArray,
        sampleRate: Int,
        thresholdDb: Float,
        ratio: Float,
        attackMs: Float,
        releaseMs: Float,
        makeupDb: Float
    ) {
        val atk = exp(-1.0 / ((attackMs.coerceIn(0.5f, 100f) / 1000f) * sampleRate)).toFloat()
        val rel = exp(-1.0 / ((releaseMs.coerceIn(10f, 800f) / 1000f) * sampleRate)).toFloat()
        val makeup = 10f.pow(makeupDb / 20f)
        var envDb = -60f

        for (i in samples.indices) {
            val level = abs(samples[i]).coerceAtLeast(1e-6f)
            val levelDb = 20f * log10(level)
            envDb = if (levelDb > envDb) atk * envDb + (1f - atk) * levelDb else rel * envDb + (1f - rel) * levelDb
            val over = envDb - thresholdDb
            val gainReductionDb = if (over > 0f) over * (1f - 1f / ratio.coerceAtLeast(1f)) else 0f
            val gain = 10f.pow(-gainReductionDb / 20f) * makeup
            samples[i] *= gain
        }
    }

    fun applyMultibandCompressor(samples: FloatArray, sampleRate: Int, amount: Float) {
        val lpLow = BiquadFilter.lowPass(sampleRate, 240f, 0.707f)
        val hpMid = BiquadFilter.highPass(sampleRate, 240f, 0.707f)
        val lpMid = BiquadFilter.lowPass(sampleRate, 3200f, 0.707f)
        val hpHigh = BiquadFilter.highPass(sampleRate, 3200f, 0.707f)

        val low = FloatArray(samples.size)
        val mid = FloatArray(samples.size)
        val high = FloatArray(samples.size)
        for (i in samples.indices) {
            val x = samples[i]
            low[i] = lpLow.process(x)
            mid[i] = lpMid.process(hpMid.process(x))
            high[i] = hpHigh.process(x)
        }

        val ratio = 2.0f + amount * 2.5f
        applyCompressor(low, sampleRate, -20f, ratio, 18f, 130f, amount * 1.2f)
        applyCompressor(mid, sampleRate, -18f, ratio, 10f, 95f, amount * 1.5f)
        applyCompressor(high, sampleRate, -22f, ratio, 5f, 75f, amount * 1.2f)

        for (i in samples.indices) {
            samples[i] = low[i] + mid[i] + high[i]
        }
    }

    fun applyBrickwallLimiter(left: FloatArray, right: FloatArray, sampleRate: Int, ceilingLin: Float) {
        val rel = exp(-1.0 / (0.045 * sampleRate)).toFloat()
        var gain = 1f
        for (i in left.indices) {
            val peak = max(abs(left[i]), abs(right[i])).coerceAtLeast(1e-6f)
            val targetGain = if (peak > ceilingLin) ceilingLin / peak else 1f
            gain = if (targetGain < gain) targetGain else rel * gain + (1f - rel) * targetGain
            left[i] = (left[i] * gain).coerceIn(-ceilingLin, ceilingLin)
            right[i] = (right[i] * gain).coerceIn(-ceilingLin, ceilingLin)
        }
    }

    private fun applyGateOrExpander(samples: FloatArray, sampleRate: Int, thresholdDb: Float, ratio: Float) {
        val atk = exp(-1.0 / (0.004 * sampleRate)).toFloat()
        val rel = exp(-1.0 / (0.090 * sampleRate)).toFloat()
        var envDb = -60f
        for (i in samples.indices) {
            val lvlDb = 20f * log10(abs(samples[i]).coerceAtLeast(1e-6f))
            envDb = if (lvlDb > envDb) atk * envDb + (1f - atk) * lvlDb else rel * envDb + (1f - rel) * lvlDb
            if (envDb < thresholdDb) {
                val under = thresholdDb - envDb
                val attenDb = under * (1f - 1f / ratio)
                samples[i] *= 10f.pow((-attenDb).coerceAtLeast(-48f) / 20f)
            }
        }
    }

    private fun applyTransientShaper(samples: FloatArray, sampleRate: Int, attack: Float, sustain: Float) {
        var fast = 0f; var slow = 0f
        val fA = exp(-1.0 / (0.002 * sampleRate)).toFloat()
        val sA = exp(-1.0 / (0.045 * sampleRate)).toFloat()
        val rel = exp(-1.0 / (0.120 * sampleRate)).toFloat()
        for (i in samples.indices) {
            val x = abs(samples[i])
            fast = if (x > fast) fA * fast + (1f - fA) * x else rel * fast + (1f - rel) * x
            slow = if (x > slow) sA * slow + (1f - sA) * x else rel * slow + (1f - rel) * x
            val diff = fast - slow
            val gain = if (diff > 0.01f) 1f + attack * 0.9f else 1f + sustain * 0.5f
            samples[i] = (samples[i] * gain.coerceIn(0.3f, 2.0f))
        }
    }

    private fun applyDeEsser(samples: FloatArray, sampleRate: Int, thresholdDb: Float, freqHz: Float, strength: Float) {
        val bp = BiquadFilter.bandPass(sampleRate, freqHz, 2.4f)
        var envDb = -60f
        val atk = exp(-1.0 / (0.002 * sampleRate)).toFloat()
        val rel = exp(-1.0 / (0.040 * sampleRate)).toFloat()
        for (i in samples.indices) {
            val sib = bp.process(samples[i])
            val lvlDb = 20f * log10(abs(sib).coerceAtLeast(1e-6f))
            envDb = if (lvlDb > envDb) atk * envDb + (1f - atk) * lvlDb else rel * envDb + (1f - rel) * lvlDb
            if (envDb > thresholdDb) {
                val redDb = (envDb - thresholdDb) * 0.7f * strength
                val gain = 10f.pow(-redDb / 20f)
                samples[i] -= sib * (1f - gain)
            }
        }
    }

    private fun applyCharacterEffect(left: FloatArray, right: FloatArray, fx: EffectsRackSettings) {
        val drive = 1f + fx.saturationDrive.coerceIn(0f, 1f) * 4.5f
        when (fx.characterType) {
            CharacterType.ANALOG_SAT, CharacterType.TAPE_SAT, CharacterType.TUBE_WARMTH,
            CharacterType.DISTORTION, CharacterType.OVERDRIVE -> {
                val asym = if (fx.characterType == CharacterType.TUBE_WARMTH) 0.12f else 0.04f
                val norm = 1f / tanh(drive.toDouble()).toFloat()
                listOf(left, right).forEach { ch ->
                    for (i in ch.indices) {
                        val wet = (tanh((ch[i] * drive + asym).toDouble()).toFloat() - tanh(asym.toDouble()).toFloat()) * norm
                        ch[i] = ch[i] * (1f - fx.saturationDrive) + wet * fx.saturationDrive
                    }
                }
            }
            CharacterType.HARMONIC_EXCITER -> {
                val mix = fx.exciterMix.coerceIn(0f, 0.5f)
                listOf(left, right).forEach { ch ->
                    val hpf = BiquadFilter.highPass(48000, 3200f, 0.707f)
                    for (i in ch.indices) {
                        val hi = hpf.process(ch[i])
                        ch[i] += tanh((hi * 3.0).toDouble()).toFloat() * mix
                    }
                }
            }
            CharacterType.BIT_CRUSHER -> {
                val levels = (1 shl fx.bitCrushDepth.coerceIn(4, 16)).toFloat()
                listOf(left, right).forEach { ch ->
                    for (i in ch.indices) {
                        ch[i] = (ch[i] * levels).roundToInt() / levels
                    }
                }
            }
            CharacterType.STEREO_ENHANCER, CharacterType.STEREO_IMAGER -> {
                val w = fx.stereoWidth.coerceIn(0f, 1.8f)
                for (i in left.indices) {
                    val m = (left[i] + right[i]) * 0.5f
                    val s = (left[i] - right[i]) * 0.5f * w
                    left[i] = m + s
                    right[i] = m - s
                }
            }
        }
    }

    private fun applyDelay(left: FloatArray, right: FloatArray, sampleRate: Int, fx: EffectsRackSettings) {
        val delaySamplesL = ((fx.delayTimeMs / 1000f) * sampleRate).toInt().coerceIn(64, sampleRate * 2)
        val delaySamplesR = when (fx.delayType) {
            DelayType.SLAPBACK -> delaySamplesL
            DelayType.PING_PONG -> (delaySamplesL * 1.5f).toInt()
            else -> (delaySamplesL * 1.08f).toInt()
        }
        val fb = if (fx.delayType == DelayType.SLAPBACK) 0.05f else fx.delayFeedback.coerceIn(0f, 0.75f)
        val mix = fx.delayMix.coerceIn(0f, 0.65f)
        val bufL = FloatArray(left.size)
        val bufR = FloatArray(right.size)
        val lpfL = BiquadFilter.lowPass(sampleRate, if (fx.delayType == DelayType.TAPE_ECHO) 3200f else 9000f)
        val lpfR = BiquadFilter.lowPass(sampleRate, if (fx.delayType == DelayType.TAPE_ECHO) 3200f else 9000f)

        for (i in left.indices) {
            val tapL = if (i >= delaySamplesL) lpfL.process(bufL[i - delaySamplesL]) else 0f
            val tapR = if (i >= delaySamplesR) lpfR.process(bufR[i - delaySamplesR]) else 0f
            if (fx.delayType == DelayType.PING_PONG) {
                bufL[i] = left[i] + tapR * fb
                bufR[i] = right[i] + tapL * fb
            } else {
                bufL[i] = left[i] + tapL * fb
                bufR[i] = right[i] + tapR * fb
            }
            left[i] += tapL * mix
            right[i] += tapR * mix
        }
    }

    private fun applyModulation(left: FloatArray, right: FloatArray, sampleRate: Int, fx: EffectsRackSettings) {
        val rate = fx.modulationRateHz.coerceIn(0.1f, 6f)
        val depthSamples = when (fx.modulationType) {
            ModulationType.CHORUS -> (0.008f * sampleRate * fx.modulationDepth).toInt().coerceAtLeast(8)
            ModulationType.FLANGER -> (0.003f * sampleRate * fx.modulationDepth).toInt().coerceAtLeast(4)
            ModulationType.PHASER -> (0.002f * sampleRate * fx.modulationDepth).toInt().coerceAtLeast(3)
        }
        val baseDelay = depthSamples + 32
        val mix = fx.modulationMix.coerceIn(0f, 0.6f)
        val origL = left.copyOf()
        val origR = right.copyOf()

        for (i in baseDelay + depthSamples until left.size) {
            val lfoL = (sin(2.0 * PI * rate * i / sampleRate) * depthSamples).toInt()
            val lfoR = (cos(2.0 * PI * rate * i / sampleRate) * depthSamples).toInt()
            val sign = if (fx.modulationType == ModulationType.PHASER) -1f else 1f
            left[i] = origL[i] * (1f - mix * 0.5f) + origL[i - baseDelay - lfoL] * mix * sign
            right[i] = origR[i] * (1f - mix * 0.5f) + origR[i - baseDelay - lfoR] * mix * sign
        }
    }

    private fun applyScalePitchCorrection(
        samples: FloatArray,
        sampleRate: Int,
        scale: KeyScale,
        strength: Float
    ) {
        if (strength <= 0.05f || samples.size < 2048) return
        val frameSize = 1024
        val hop = 512
        val minLag = max(20, sampleRate / 650)
        val maxLag = min(frameSize - 1, sampleRate / 70)

        val out = FloatArray(samples.size)
        val winSum = FloatArray(samples.size)
        val win = FloatArray(frameSize) { i -> 0.5f * (1f - cos(2.0 * PI * i / frameSize)).toFloat() }

        var pos = 0
        while (pos + frameSize <= samples.size) {
            // Autocorrelation pitch estimate
            var bestLag = 0
            var bestCorr = 0f
            var energy = 0f
            for (k in 0 until frameSize) energy += samples[pos + k] * samples[pos + k]
            if (energy > 0.005f) {
                for (lag in minLag until maxLag) {
                    var num = 0f
                    for (k in 0 until frameSize - lag) {
                        num += samples[pos + k] * samples[pos + k + lag]
                    }
                    val normCorr = num / energy
                    if (normCorr > bestCorr) {
                        bestCorr = normCorr
                        bestLag = lag
                    }
                }
            }

            var ratio = 1.0f
            if (bestCorr > 0.55f && bestLag > 0) {
                val f0 = sampleRate.toFloat() / bestLag
                val midi = 69.0 + 12.0 * ln(f0 / 440.0) / ln(2.0)
                val nearest = quantizeMidiToScale(midi, scale.semitones)
                val correctedMidi = midi + (nearest - midi) * strength.coerceIn(0f, 1f)
                val targetF0 = 440.0 * 2.0.pow((correctedMidi - 69.0) / 12.0)
                ratio = (targetF0 / f0).toFloat().coerceIn(0.85f, 1.18f)
            }

            for (i in 0 until frameSize) {
                val srcIdx = (i * ratio).toInt().coerceIn(0, frameSize - 1)
                out[pos + i] += samples[pos + srcIdx] * win[i]
                winSum[pos + i] += win[i]
            }
            pos += hop
        }

        for (i in samples.indices) {
            if (winSum[i] > 1e-4f) {
                samples[i] = out[i] / winSum[i]
            }
        }
    }

    private fun quantizeMidiToScale(midi: Double, allowedSemitones: List<Int>): Double {
        val base = midi.roundToInt()
        var bestNote = base
        var bestDist = 999.0
        for (offset in -3..3) {
            val candidate = base + offset
            val pc = ((candidate % 12) + 12) % 12
            if (pc in allowedSemitones) {
                val d = abs(candidate - midi)
                if (d < bestDist) {
                    bestDist = d
                    bestNote = candidate
                }
            }
        }
        return bestNote.toDouble()
    }

    fun pitchShiftArray(samples: FloatArray, sampleRate: Int, semitones: Float): FloatArray {
        if (abs(semitones) < 0.05f || samples.size < 2048) return samples.copyOf()
        val ratio = 2.0.pow(semitones / 12.0).toFloat().coerceIn(0.5f, 2.0f)
        val stretched = timeStretchArray(samples, ratio)
        // Resample back to original length
        val out = FloatArray(samples.size)
        val step = stretched.size.toDouble() / samples.size
        for (i in out.indices) {
            val src = i * step
            val i0 = src.toInt().coerceIn(0, stretched.size - 2)
            val frac = (src - i0).toFloat()
            out[i] = stretched[i0] + (stretched[i0 + 1] - stretched[i0]) * frac
        }
        return out
    }

    fun timeStretchArray(samples: FloatArray, ratio: Float): FloatArray {
        val safeRatio = ratio.coerceIn(0.5f, 2.0f)
        if (abs(safeRatio - 1f) < 0.01f || samples.size < 2048) return samples.copyOf()
        val winSize = 1024
        val synHop = 256
        val anaHop = (synHop / safeRatio).toInt().coerceAtLeast(64)
        val targetLen = (samples.size * safeRatio).toInt().coerceAtLeast(winSize)
        val out = FloatArray(targetLen)
        val norm = FloatArray(targetLen)
        val win = FloatArray(winSize) { i -> 0.5f * (1f - cos(2.0 * PI * i / winSize)).toFloat() }

        var inPos = 0
        var outPos = 0
        while (inPos + winSize <= samples.size && outPos + winSize <= targetLen) {
            for (i in 0 until winSize) {
                out[outPos + i] += samples[inPos + i] * win[i]
                norm[outPos + i] += win[i]
            }
            inPos += anaHop
            outPos += synHop
        }
        for (i in out.indices) {
            if (norm[i] > 1e-4f) out[i] /= norm[i]
        }
        return out
    }
}
