package com.example.audio.dsp

import com.example.audio.model.NoiseRemovalMode
import com.example.audio.model.NoiseRemovalSettings
import com.example.audio.model.RestorationSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Real-time / Offline STFT Spectral Noise Reduction & Audio Restoration DSP Engine.
 */
object NoiseRestorationDsp {

    fun processNoiseRemoval(
        samples: FloatArray,
        sampleRate: Int,
        settings: NoiseRemovalSettings
    ): FloatArray {
        if (!settings.enabled || samples.size < 2048) return samples.copyOf()
        val out = samples.copyOf()

        // 1. Low-frequency rumble cut (Wind, handling noise, HVAC rumble)
        val rumbleHz = when (settings.mode) {
            NoiseRemovalMode.NATURAL -> max(45f, settings.lowFreqRumbleCutHz * 0.75f)
            NoiseRemovalMode.STUDIO_CLEAN -> settings.lowFreqRumbleCutHz
            NoiseRemovalMode.EXTREME -> max(95f, settings.lowFreqRumbleCutHz * 1.25f)
        }
        val hpf1 = BiquadFilter.highPass(sampleRate, rumbleHz, 0.707f)
        val hpf2 = BiquadFilter.highPass(sampleRate, rumbleHz, 0.707f)
        for (i in out.indices) {
            out[i] = hpf2.process(hpf1.process(out[i]))
        }

        // 2. De-Hum (50/60 Hz fundamental + 2nd & 3rd harmonics)
        if (settings.deHum) {
            val f0 = settings.humFreqHz.coerceIn(45f, 65f)
            val notch1 = BiquadFilter.notch(sampleRate, f0, 14f)
            val notch2 = BiquadFilter.notch(sampleRate, f0 * 2f, 16f)
            val notch3 = BiquadFilter.notch(sampleRate, f0 * 3f, 18f)
            for (i in out.indices) {
                out[i] = notch3.process(notch2.process(notch1.process(out[i])))
            }
        }

        // 3. De-Click & De-Crackle (impulse slew-rate detector & cubic interpolation)
        val impulseSens = max(settings.deClick, settings.deCrackle)
        if (impulseSens > 0.05f) {
            applyDeClick(out, impulseSens)
        }

        // 4. De-Plosive (dynamic sub-150Hz burst attenuation)
        if (settings.dePlosive > 0.05f) {
            applyDePlosive(out, sampleRate, settings.dePlosive)
        }

        // 5. STFT Wiener-style Spectral Noise Reduction + Speech/Vocal/Instrument Isolation + De-Rustle
        val modeBoost = when (settings.mode) {
            NoiseRemovalMode.NATURAL -> 0.55f
            NoiseRemovalMode.STUDIO_CLEAN -> 1.0f
            NoiseRemovalMode.EXTREME -> 1.55f
        }
        val effectiveStrength = (settings.intensity * modeBoost).coerceIn(0f, 1.4f)
        if (effectiveStrength > 0.02f || settings.speechIsolation > 0.05f || settings.vocalIsolation > 0.05f || settings.instrumentIsolation > 0.05f) {
            applySpectralSuppression(
                samples = out,
                sampleRate = sampleRate,
                strength = effectiveStrength,
                transientPreservation = settings.transientPreservation,
                speechIso = settings.speechIsolation,
                vocalIso = settings.vocalIsolation,
                instIso = settings.instrumentIsolation,
                deRustle = settings.deRustle
            )
        }

        // 6. Envelope-based De-Reverb (attenuates decaying room tail while keeping direct attack transients)
        if (settings.deReverb > 0.05f) {
            applyDeReverb(out, sampleRate, settings.deReverb, settings.transientPreservation)
        }

        return out
    }

    fun processRestoration(
        samples: FloatArray,
        sampleRate: Int,
        settings: RestorationSettings
    ): FloatArray {
        if (samples.size < 256) return samples.copyOf()
        val out = samples.copyOf()

        // 1. Soft-knee De-Clipper (reduces flat-topped clipping harshness without claiming fabricated detail)
        if (settings.repairClipping > 0.05f) {
            applySoftDeClip(out, settings.repairClipping)
        }

        // 2. De-Click & De-Crackle
        val clickStrength = max(settings.removeClicks, settings.repairCrackling)
        if (clickStrength > 0.05f) {
            applyDeClick(out, clickStrength)
        }

        // 3. Muffled Audio & Speech Intelligibility + Harshness Control
        if (settings.restoreMuffled > 0.05f || settings.speechIntelligibility > 0.05f) {
            val presenceBoost = settings.speechIntelligibility * 4.5f + settings.restoreMuffled * 2.5f
            val airBoost = settings.restoreMuffled * 4.0f
            val mudCut = -settings.restoreMuffled * 2.5f
            val mudEq = BiquadFilter.peaking(sampleRate, 320f, mudCut, 1.1f)
            val presEq = BiquadFilter.peaking(sampleRate, 2800f, presenceBoost, 1.2f)
            val airEq = BiquadFilter.highShelf(sampleRate, 7500f, airBoost, 0.7f)
            for (i in out.indices) {
                out[i] = airEq.process(presEq.process(mudEq.process(out[i])))
            }
        }

        if (settings.reduceHarshness > 0.05f) {
            val harshCut = BiquadFilter.peaking(sampleRate, 3800f, -settings.reduceHarshness * 4.5f, 2.2f)
            for (i in out.indices) {
                out[i] = harshCut.process(out[i])
            }
        }

        if (settings.reduceRoomReflections > 0.05f) {
            applyDeReverb(out, sampleRate, settings.reduceRoomReflections, 0.85f)
        }

        if (settings.repairVolumeConsistency > 0.05f) {
            applyAutoLeveler(out, sampleRate, settings.repairVolumeConsistency)
        }

        if (settings.harmonicDetailRecovery > 0.05f) {
            val hpf = BiquadFilter.highPass(sampleRate, 1800f, 0.707f)
            val mix = settings.harmonicDetailRecovery * 0.14f
            for (i in out.indices) {
                val hi = hpf.process(out[i])
                val excited = kotlin.math.tanh((hi * 2.6f).toDouble()).toFloat()
                out[i] = (out[i] + excited * mix).coerceIn(-1f, 1f)
            }
        }

        return out
    }

    private fun applyDeClick(samples: FloatArray, strength: Float) {
        val threshold = (0.42f - strength * 0.28f).coerceIn(0.08f, 0.45f)
        for (i in 2 until samples.size - 2) {
            val localAvg = (abs(samples[i - 2]) + abs(samples[i - 1]) + abs(samples[i + 1]) + abs(samples[i + 2])) * 0.25f
            val diff = abs(samples[i] - (samples[i - 1] + samples[i + 1]) * 0.5f)
            if (diff > threshold && abs(samples[i]) > localAvg * 3.4f) {
                val interp = (samples[i - 1] + samples[i + 1]) * 0.5f
                samples[i] = samples[i] * (1f - strength) + interp * strength
            }
        }
    }

    private fun applyDePlosive(samples: FloatArray, sampleRate: Int, strength: Float) {
        val lowBand = BiquadFilter.lowPass(sampleRate, 140f, 0.707f)
        val highBand = BiquadFilter.highPass(sampleRate, 140f, 0.707f)
        var env = 0f
        val atk = exp(-1.0 / (0.004 * sampleRate)).toFloat()
        val rel = exp(-1.0 / (0.060 * sampleRate)).toFloat()
        for (i in samples.indices) {
            val lo = lowBand.process(samples[i])
            val hi = highBand.process(samples[i])
            val absLo = abs(lo)
            env = if (absLo > env) atk * env + (1f - atk) * absLo else rel * env + (1f - rel) * absLo
            val gain = if (env > 0.22f) {
                val over = (env - 0.22f) / env
                (1f - over * strength * 0.75f).coerceIn(0.25f, 1f)
            } else 1f
            samples[i] = lo * gain + hi
        }
    }

    private fun applySpectralSuppression(
        samples: FloatArray,
        sampleRate: Int,
        strength: Float,
        transientPreservation: Float,
        speechIso: Float,
        vocalIso: Float,
        instIso: Float,
        deRustle: Float
    ) {
        val fftSize = 1024
        val hop = 256
        val half = fftSize / 2
        val window = FloatArray(fftSize) { i ->
            sqrt(0.5f * (1f - cos(2.0 * PI * i / fftSize))).toFloat()
        }

        // Estimate noise profile using minimum statistics across frames
        val noiseMag = FloatArray(half + 1) { Float.MAX_VALUE }
        val re = FloatArray(fftSize)
        val im = FloatArray(fftSize)

        var pos = 0
        var frameCount = 0
        while (pos + fftSize <= samples.size) {
            for (i in 0 until fftSize) {
                re[i] = samples[pos + i] * window[i]
                im[i] = 0f
            }
            FftAnalyzer.fftInPlace(re, im)
            for (k in 0..half) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                if (mag < noiseMag[k]) {
                    noiseMag[k] = mag
                }
            }
            pos += hop
            frameCount++
        }
        if (frameCount == 0) return
        for (k in 0..half) {
            if (noiseMag[k] == Float.MAX_VALUE) noiseMag[k] = 0f
            noiseMag[k] *= (1.4f + strength * 1.3f)
        }

        val out = FloatArray(samples.size)
        val normAcc = FloatArray(samples.size)
        val prevMag = FloatArray(half + 1)
        pos = 0

        while (pos + fftSize <= samples.size) {
            for (i in 0 until fftSize) {
                re[i] = samples[pos + i] * window[i]
                im[i] = 0f
            }
            FftAnalyzer.fftInPlace(re, im)

            for (k in 0..half) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                val freq = k.toFloat() * sampleRate / fftSize
                val flux = max(0f, mag - prevMag[k])
                prevMag[k] = mag * 0.7f + prevMag[k] * 0.3f

                // Transient guard reduces suppression when strong attack flux occurs
                val transientGuard = (flux / (mag + 1e-5f)) * transientPreservation
                val localStrength = (strength * (1f - transientGuard * 0.65f)).coerceIn(0f, 1.4f)

                val snrFloor = 0.08f + (1f - min(1f, strength)) * 0.14f
                val noiseEst = noiseMag[k] * (1f + localStrength)
                var wienerGain = if (mag > 1e-6f) {
                    val ratio = ((mag * mag - noiseEst * noiseEst) / (mag * mag)).coerceIn(snrFloor, 1f)
                    sqrt(ratio)
                } else 0f

                // Band weighting for speech/vocal/instrument isolation & de-rustle
                if (speechIso > 0.05f && (freq < 140f || freq > 6500f)) {
                    wienerGain *= (1f - speechIso * 0.55f)
                }
                if (vocalIso > 0.05f && (freq < 110f || freq > 10500f)) {
                    wienerGain *= (1f - vocalIso * 0.45f)
                }
                if (instIso > 0.05f && freq < 60f) {
                    wienerGain *= (1f - instIso * 0.4f)
                }
                if (deRustle > 0.05f && freq > 4500f && flux < mag * 0.15f) {
                    wienerGain *= (1f - deRustle * 0.45f)
                }

                re[k] *= wienerGain
                im[k] *= wienerGain
                if (k in 1 until half) {
                    re[fftSize - k] *= wienerGain
                    im[fftSize - k] *= wienerGain
                }
            }

            FftAnalyzer.fftInPlace(re, im, inverse = true)
            for (i in 0 until fftSize) {
                out[pos + i] += re[i] * window[i]
                normAcc[pos + i] += window[i] * window[i]
            }
            pos += hop
        }

        for (i in samples.indices) {
            if (normAcc[i] > 1e-4f) {
                samples[i] = out[i] / normAcc[i]
            }
        }
    }

    private fun applyDeReverb(
        samples: FloatArray,
        sampleRate: Int,
        strength: Float,
        transientPreservation: Float
    ) {
        var fastEnv = 0f
        var slowEnv = 0f
        val fastAtk = exp(-1.0 / (0.005 * sampleRate)).toFloat()
        val fastRel = exp(-1.0 / (0.035 * sampleRate)).toFloat()
        val slowAtk = exp(-1.0 / (0.015 * sampleRate)).toFloat()
        val slowRel = exp(-1.0 / (0.280 * sampleRate)).toFloat()

        for (i in samples.indices) {
            val x = abs(samples[i])
            fastEnv = if (x > fastEnv) fastAtk * fastEnv + (1f - fastAtk) * x else fastRel * fastEnv + (1f - fastRel) * x
            slowEnv = if (x > slowEnv) slowAtk * slowEnv + (1f - slowAtk) * x else slowRel * slowEnv + (1f - slowRel) * x

            // When slowEnv dominates fastEnv, we're in a decaying reverberant tail
            val ratio = (fastEnv / (slowEnv + 1e-5f)).coerceIn(0f, 1.5f)
            val tailFactor = (1f - ratio).coerceIn(0f, 1f)
            val attenuation = 1f - tailFactor * strength * (1f - transientPreservation * 0.25f) * 0.7f
            samples[i] *= attenuation.coerceIn(0.25f, 1f)
        }
    }

    private fun applySoftDeClip(samples: FloatArray, strength: Float) {
        val clipThresh = 0.96f
        for (i in 1 until samples.size - 1) {
            val s = samples[i]
            if (abs(s) >= clipThresh) {
                val sign = if (s >= 0f) 1f else -1f
                // Smooth cubic saturation shoulder to reduce odd-harmonic buzz on flat plateaus
                val softened = sign * (clipThresh - 0.06f * strength)
                samples[i] = s * (1f - strength) + softened * strength
            }
        }
    }

    fun applyAutoLeveler(samples: FloatArray, sampleRate: Int, strength: Float) {
        val targetRms = 0.18f
        var rmsEnv = 0.1f
        val coef = exp(-1.0 / (0.18 * sampleRate)).toFloat()
        for (i in samples.indices) {
            val sq = samples[i] * samples[i]
            rmsEnv = coef * rmsEnv + (1f - coef) * sq
            val curRms = sqrt(rmsEnv).coerceAtLeast(0.012f)
            val desiredGain = (targetRms / curRms).coerceIn(0.45f, 3.2f)
            val appliedGain = 1f + (desiredGain - 1f) * strength
            samples[i] = (samples[i] * appliedGain).coerceIn(-0.98f, 0.98f)
        }
    }
}
