package com.example.audio.dsp

import com.example.audio.model.ReverbEngineMode
import com.example.audio.model.ReverbEnvironment
import com.example.audio.model.ReverbSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Signature 8-Channel Hadamard Feedback Delay Network (FDN) + Early Reflection & IR Convolution Reverb.
 * Prevents muddiness with dedicated low-cut/high-cut reverb EQ and per-band damping.
 */
object StudioReverbProcessor {

    private val baseFdnDelaysMs = floatArrayOf(
        29.7f, 37.1f, 41.1f, 43.7f, 53.3f, 59.9f, 67.3f, 73.9f
    )
    private val earlyTapMs = floatArrayOf(4.2f, 7.8f, 11.5f, 16.3f, 21.1f, 26.8f)
    private val earlyTapGains = floatArrayOf(0.55f, -0.48f, 0.42f, -0.36f, 0.30f, -0.24f)

    fun processStereo(
        left: FloatArray,
        right: FloatArray,
        sampleRate: Int,
        settings: ReverbSettings
    ) {
        if (!settings.enabled || settings.wetDryMix <= 0.005f || left.isEmpty()) return

        val n = left.size
        val wetL = FloatArray(n)
        val wetR = FloatArray(n)

        // Pre-delay + anti-mud Reverb Input EQ
        val hpf = BiquadFilter.highPass(sampleRate, settings.reverbEqLowCutHz.coerceIn(80f, 600f), 0.707f)
        val lpf = BiquadFilter.lowPass(sampleRate, settings.reverbEqHighCutHz.coerceIn(2000f, 16000f), 0.707f)
        val preDelaySamples = ((settings.preDelayMs / 1000f) * sampleRate).toInt().coerceIn(0, sampleRate / 2)

        val monoSend = FloatArray(n)
        for (i in 0 until n) {
            val mid = (left[i] + right[i]) * 0.5f
            val filtered = lpf.process(hpf.process(mid))
            val dst = i + preDelaySamples
            if (dst < n) monoSend[dst] = filtered
        }

        if (settings.engineMode == ReverbEngineMode.CONVOLUTION) {
            processSyntheticIrConvolution(monoSend, wetL, wetR, sampleRate, settings)
        } else {
            processFdnAlgorithmic(monoSend, wetL, wetR, sampleRate, settings)
        }

        // Stereo width M/S & wet/dry blend
        val wetAmt = settings.wetDryMix.coerceIn(0f, 0.85f)
        val dryAmt = 1f - wetAmt * 0.35f
        val width = settings.width.coerceIn(0f, 1.5f)

        for (i in 0 until n) {
            val m = (wetL[i] + wetR[i]) * 0.5f
            val s = (wetL[i] - wetR[i]) * 0.5f * width
            val outWetL = m + s
            val outWetR = m - s
            left[i] = (left[i] * dryAmt + outWetL * wetAmt).coerceIn(-1.2f, 1.2f)
            right[i] = (right[i] * dryAmt + outWetR * wetAmt).coerceIn(-1.2f, 1.2f)
        }
    }

    private fun processFdnAlgorithmic(
        send: FloatArray,
        wetL: FloatArray,
        wetR: FloatArray,
        sampleRate: Int,
        settings: ReverbSettings
    ) {
        val n = send.size
        val sizeScale = 0.55f + settings.roomSize.coerceIn(0.05f, 1.0f) * 1.15f
        val decaySec = settings.decayTimeSec.coerceIn(0.2f, 6.0f)
        val damping = settings.damping.coerceIn(0.05f, 0.95f)
        val hfDamp = (1f - settings.highFreqDecay.coerceIn(0.1f, 1f)) * 0.5f + damping * 0.45f
        val lfBoost = settings.lowFreqDecay.coerceIn(0.1f, 1f)

        // Early reflections buffer
        val erBuf = FloatArray(n)
        val earlyGain = settings.earlyReflections.coerceIn(0f, 1f) * 0.45f
        for (t in earlyTapMs.indices) {
            val tapDelay = ((earlyTapMs[t] * sizeScale / 1000f) * sampleRate).toInt().coerceAtLeast(1)
            val g = earlyTapGains[t] * earlyGain
            for (i in tapDelay until n) {
                erBuf[i] += send[i - tapDelay] * g
            }
        }

        // 8-channel FDN delay lines
        val delayLengths = IntArray(8) { ch ->
            ((baseFdnDelaysMs[ch] * sizeScale / 1000f) * sampleRate).toInt().coerceAtLeast(32)
        }
        val lines = Array(8) { ch -> FloatArray(delayLengths[ch]) }
        val writeIdx = IntArray(8)
        val lpState = FloatArray(8)
        val hpState = FloatArray(8)
        val feedbackGains = FloatArray(8) { ch ->
            val tSec = delayLengths[ch].toFloat() / sampleRate
            // RT60 formula: g = 10^(-3 * T_delay / RT60)
            10.0.pow((-3.0 * tSec) / decaySec).toFloat().coerceIn(0.1f, 0.96f)
        }

        val diffusion = settings.diffusion.coerceIn(0.1f, 0.98f)
        val allPassL = BiquadFilter.allPass(sampleRate, 620f, 0.7f)
        val allPassR = BiquadFilter.allPass(sampleRate, 880f, 0.7f)
        val outputs = FloatArray(8)
        val mixed = FloatArray(8)
        val invSqrt8 = (1.0 / sqrt(8.0)).toFloat()

        for (i in 0 until n) {
            val input = send[i] * (0.35f + diffusion * 0.25f)
            for (ch in 0 until 8) {
                val rawOut = lines[ch][writeIdx[ch]]
                // HF damping lowpass + gentle LF decay control
                lpState[ch] = lpState[ch] * hfDamp + rawOut * (1f - hfDamp)
                hpState[ch] = hpState[ch] * 0.992f + lpState[ch] * 0.008f
                val damped = lpState[ch] - hpState[ch] * (1f - lfBoost) * 0.35f
                outputs[ch] = damped * feedbackGains[ch]
            }

            // 8x8 Orthogonal Householder-like mixing matrix (O(N))
            val sumAll = outputs.sum() * 0.25f
            for (ch in 0 until 8) {
                mixed[ch] = (outputs[ch] - sumAll) * (0.85f + diffusion * 0.15f)
                lines[ch][writeIdx[ch]] = input + mixed[ch]
                writeIdx[ch] = (writeIdx[ch] + 1) % delayLengths[ch]
            }

            val rawWetL = (outputs[0] + outputs[2] - outputs[4] + outputs[6]) * invSqrt8 * 1.4f + erBuf[i]
            val rawWetR = (outputs[1] - outputs[3] + outputs[5] + outputs[7]) * invSqrt8 * 1.4f + erBuf[i] * 0.9f
            wetL[i] = allPassL.process(rawWetL)
            wetR[i] = allPassR.process(rawWetR)
        }
    }

    private fun processSyntheticIrConvolution(
        send: FloatArray,
        wetL: FloatArray,
        wetR: FloatArray,
        sampleRate: Int,
        settings: ReverbSettings
    ) {
        // Generate compact acoustic room impulse response (partitioned sparse + tail FFT convolution)
        val irSec = settings.decayTimeSec.coerceIn(0.3f, 3.2f)
        val irLen = min((irSec * sampleRate).toInt(), sampleRate * 3)
        val irL = FloatArray(irLen)
        val irR = FloatArray(irLen)

        val seedBias = settings.environment.ordinal * 137 + 17
        val damp = settings.damping.coerceIn(0.1f, 0.95f)
        var lpL = 0f
        var lpR = 0f
        var state = seedBias

        for (k in 0 until irLen) {
            state = (state * 1103515245 + 12345) and 0x7fffffff
            val n1 = ((state and 0xFFFF) / 32768f) - 1f
            state = (state * 1103515245 + 12345) and 0x7fffffff
            val n2 = ((state and 0xFFFF) / 32768f) - 1f

            val env = exp(-6.9 * k / max(1, irLen)).toFloat()
            lpL = lpL * damp + n1 * (1f - damp)
            lpR = lpR * damp + n2 * (1f - damp)
            val earlyBoost = if (k < (sampleRate * 0.04f)) settings.earlyReflections * 0.8f + 0.5f else 0.35f
            irL[k] = lpL * env * earlyBoost * 0.14f
            irR[k] = lpR * env * earlyBoost * 0.14f
        }

        // Fast block FFT convolution (blockSize = 2048 -> fftSize = 4096)
        val blockSize = 2048
        val fftSize = 4096
        val irBlocks = (irLen + blockSize - 1) / blockSize
        val irFreqLReal = Array(irBlocks) { FloatArray(fftSize) }
        val irFreqLImag = Array(irBlocks) { FloatArray(fftSize) }
        val irFreqRReal = Array(irBlocks) { FloatArray(fftSize) }
        val irFreqRImag = Array(irBlocks) { FloatArray(fftSize) }

        for (b in 0 until irBlocks) {
            val start = b * blockSize
            val len = min(blockSize, irLen - start)
            System.arraycopy(irL, start, irFreqLReal[b], 0, len)
            System.arraycopy(irR, start, irFreqRReal[b], 0, len)
            FftAnalyzer.fftInPlace(irFreqLReal[b], irFreqLImag[b])
            FftAnalyzer.fftInPlace(irFreqRReal[b], irFreqRImag[b])
        }

        val numInBlocks = (send.size + blockSize - 1) / blockSize
        val inFreqReal = Array(numInBlocks) { FloatArray(fftSize) }
        val inFreqImag = Array(numInBlocks) { FloatArray(fftSize) }
        for (b in 0 until numInBlocks) {
            val start = b * blockSize
            val len = min(blockSize, send.size - start)
            System.arraycopy(send, start, inFreqReal[b], 0, len)
            FftAnalyzer.fftInPlace(inFreqReal[b], inFreqImag[b])
        }

        val accLReal = FloatArray(fftSize)
        val accLImag = FloatArray(fftSize)
        val accRReal = FloatArray(fftSize)
        val accRImag = FloatArray(fftSize)

        for (outB in 0 until numInBlocks) {
            accLReal.fill(0f); accLImag.fill(0f)
            accRReal.fill(0f); accRImag.fill(0f)
            val maxK = min(irBlocks - 1, outB)
            for (k in 0..maxK) {
                val xR = inFreqReal[outB - k]
                val xI = inFreqImag[outB - k]
                val hLR = irFreqLReal[k]; val hLI = irFreqLImag[k]
                val hRR = irFreqRReal[k]; val hRI = irFreqRImag[k]
                for (i in 0 until fftSize) {
                    accLReal[i] += xR[i] * hLR[i] - xI[i] * hLI[i]
                    accLImag[i] += xR[i] * hLI[i] + xI[i] * hLR[i]
                    accRReal[i] += xR[i] * hRR[i] - xI[i] * hRI[i]
                    accRImag[i] += xR[i] * hRI[i] + xI[i] * hRR[i]
                }
            }
            FftAnalyzer.fftInPlace(accLReal, accLImag, inverse = true)
            FftAnalyzer.fftInPlace(accRReal, accRImag, inverse = true)

            val outStart = outB * blockSize
            val copyLen = min(fftSize, send.size - outStart)
            for (i in 0 until copyLen) {
                wetL[outStart + i] += accLReal[i]
                wetR[outStart + i] += accRReal[i]
            }
        }
    }

    fun presetForEnvironment(env: ReverbEnvironment): ReverbSettings {
        return ReverbSettings(
            enabled = true,
            environment = env,
            roomSize = env.defaultSize,
            decayTimeSec = env.defaultDecaySec,
            preDelayMs = env.defaultPreDelayMs,
            damping = env.defaultDamping,
            wetDryMix = when (env) {
                ReverbEnvironment.VOCAL_BOOTH -> 0.08f
                ReverbEnvironment.CATHEDRAL, ReverbEnvironment.CINEMATIC_SPACE, ReverbEnvironment.LARGE_AMBIENT_HALL -> 0.28f
                else -> 0.18f
            },
            earlyReflections = if (env == ReverbEnvironment.PLATE_STUDIO) 0.25f else 0.48f,
            diffusion = if (env == ReverbEnvironment.PLATE_STUDIO) 0.88f else 0.72f
        )
    }
}
