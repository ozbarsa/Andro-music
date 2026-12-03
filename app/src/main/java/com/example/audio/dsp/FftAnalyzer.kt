package com.example.audio.dsp

import com.example.audio.model.InstrumentProfile
import com.example.audio.model.MeterReading
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class AudioAnalysisReport(
    val detectedSource: String,
    val suggestedInstrument: InstrumentProfile?,
    val isLikelyVocal: Boolean,
    val lufsIntegrated: Float,
    val truePeakDb: Float,
    val rmsDb: Float,
    val noiseFloorDb: Float,
    val dynamicRangeDb: Float,
    val crestFactorDb: Float,
    val spectralCentroidHz: Float,
    val lowEndEnergyRatio: Float,
    val midEnergyRatio: Float,
    val highEnergyRatio: Float,
    val clippingSamplesCount: Int,
    val phaseCorrelation: Float,
    val spectrumBands: List<Float>,
    val spectrogramFrames: List<List<Float>>,
    val vectorscopePoints: List<Pair<Float, Float>>
)

object FftAnalyzer {

    fun fftInPlace(real: FloatArray, imag: FloatArray, inverse: Boolean = false) {
        val n = real.size
        if (n <= 1 || (n and (n - 1)) != 0) return

        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        val dir = if (inverse) 1.0 else -1.0
        var len = 2
        while (len <= n) {
            val angle = dir * 2.0 * PI / len
            val wLenReal = cos(angle).toFloat()
            val wLenImag = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wReal = 1f
                var wImag = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + half] * wReal - imag[i + k + half] * wImag
                    val vI = real[i + k + half] * wImag + imag[i + k + half] * wReal
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + half] = uR - vR
                    imag[i + k + half] = uI - vI
                    val nextWReal = wReal * wLenReal - wImag * wLenImag
                    wImag = wReal * wLenImag + wImag * wLenReal
                    wReal = nextWReal
                }
                i += len
            }
            len = len shl 1
        }

        if (inverse) {
            val invN = 1f / n
            for (i in 0 until n) {
                real[i] *= invN
                imag[i] *= invN
            }
        }
    }

    fun computeSpectrumBands(samples: FloatArray, sampleCount: Int, numBands: Int = 48): List<Float> {
        val fftSize = 1024
        val re = FloatArray(fftSize)
        val im = FloatArray(fftSize)
        val copyLen = min(sampleCount, fftSize)
        for (i in 0 until copyLen) {
            val window = 0.5f * (1f - cos(2.0 * PI * i / (copyLen - 1).coerceAtLeast(1))).toFloat()
            re[i] = samples[i] * window
        }
        fftInPlace(re, im)

        val half = fftSize / 2
        val bands = ArrayList<Float>(numBands)
        for (b in 0 until numBands) {
            // Logarithmic frequency spacing
            val frac0 = b.toDouble() / numBands
            val frac1 = (b + 1).toDouble() / numBands
            val idx0 = (1.0 * Math.pow(half.toDouble(), frac0)).toInt().coerceIn(1, half - 1)
            val idx1 = max(idx0 + 1, (1.0 * Math.pow(half.toDouble(), frac1)).toInt().coerceIn(2, half))
            var magSum = 0f
            for (k in idx0 until idx1) {
                magSum += sqrt(re[k] * re[k] + im[k] * im[k])
            }
            val avgMag = magSum / (idx1 - idx0)
            val db = 20f * log10((avgMag / (fftSize * 0.25f)).coerceAtLeast(1e-5f))
            bands.add(((db + 64f) / 64f).coerceIn(0.02f, 1f))
        }
        return bands
    }

    fun analyzeBuffer(samples: FloatArray, sampleRate: Int, channels: Int): AudioAnalysisReport {
        if (samples.isEmpty() || channels <= 0) {
            return AudioAnalysisReport(
                detectedSource = "Empty Track",
                suggestedInstrument = null,
                isLikelyVocal = true,
                lufsIntegrated = -60f,
                truePeakDb = -60f,
                rmsDb = -60f,
                noiseFloorDb = -60f,
                dynamicRangeDb = 0f,
                crestFactorDb = 0f,
                spectralCentroidHz = 1000f,
                lowEndEnergyRatio = 0.33f,
                midEnergyRatio = 0.34f,
                highEnergyRatio = 0.33f,
                clippingSamplesCount = 0,
                phaseCorrelation = 1f,
                spectrumBands = List(48) { 0.05f },
                spectrogramFrames = emptyList(),
                vectorscopePoints = emptyList()
            )
        }

        val frames = samples.size / channels
        val mono = FloatArray(frames) { f ->
            if (channels == 1) samples[f]
            else (samples[f * 2] + samples[f * 2 + 1]) * 0.5f
        }

        // K-weighted filter approximation for ITU-R BS.1770 LUFS
        val kShelf = BiquadFilter.highShelf(sampleRate, 1681.97f, 4.0f, 0.707f)
        val kHpf = BiquadFilter.highPass(sampleRate, 38.13f, 0.5f)
        var kSumSq = 0.0
        var peak = 0f
        var sumSq = 0.0
        var clipCount = 0
        var zcrCount = 0

        for (i in 0 until frames) {
            val s = mono[i]
            val absS = abs(s)
            if (absS > peak) peak = absS
            if (absS >= 0.992f) clipCount++
            sumSq += s * s
            if (i > 0 && ((mono[i] >= 0f) != (mono[i - 1] >= 0f))) zcrCount++
            val kw = kHpf.process(kShelf.process(s))
            kSumSq += kw * kw
        }

        val rms = sqrt(sumSq / max(1, frames)).toFloat()
        val kRmsSq = (kSumSq / max(1, frames)).coerceAtLeast(1e-12)
        val lufs = (-0.691 + 10.0 * log10(kRmsSq)).toFloat().coerceIn(-70f, 0f)
        val truePeakDb = if (peak <= 1e-6f) -60f else (20f * log10(peak)).coerceIn(-60f, 3f)
        val rmsDb = if (rms <= 1e-6f) -60f else (20f * log10(rms)).coerceIn(-60f, 0f)
        val crestDb = (truePeakDb - rmsDb).coerceIn(0f, 30f)

        // Noise floor estimation via 10th percentile frame RMS
        val windowFrames = max(256, sampleRate / 20)
        val frameRmsList = ArrayList<Float>()
        var pos = 0
        while (pos + windowFrames <= frames) {
            var wSum = 0.0
            for (k in pos until pos + windowFrames) {
                wSum += mono[k] * mono[k]
            }
            val wRms = sqrt(wSum / windowFrames).toFloat()
            if (wRms > 1e-6f) frameRmsList.add(wRms)
            pos += windowFrames
        }
        frameRmsList.sort()
        val tenth = if (frameRmsList.isNotEmpty()) frameRmsList[(frameRmsList.size * 0.1f).toInt().coerceIn(0, frameRmsList.lastIndex)] else 0.001f
        val ninetieth = if (frameRmsList.isNotEmpty()) frameRmsList[(frameRmsList.size * 0.9f).toInt().coerceIn(0, frameRmsList.lastIndex)] else 0.1f
        val noiseFloorDb = (20f * log10(tenth.coerceAtLeast(1e-5f))).coerceIn(-72f, -15f)
        val dynamicRangeDb = (20f * log10((ninetieth / tenth.coerceAtLeast(1e-5f)).coerceAtLeast(1f))).coerceIn(2f, 32f)

        // Phase correlation & Vectorscope points
        var corrNum = 0.0
        var corrDenL = 0.0
        var corrDenR = 0.0
        val vectorPts = ArrayList<Pair<Float, Float>>(96)
        val vecStep = max(1, frames / 96)
        for (i in 0 until frames) {
            val l = if (channels == 1) mono[i] else samples[i * 2]
            val r = if (channels == 1) mono[i] else samples[i * 2 + 1]
            corrNum += l * r
            corrDenL += l * l
            corrDenR += r * r
            if (i % vecStep == 0 && vectorPts.size < 96) {
                vectorPts.add(l to r)
            }
        }
        val phaseCorr = if (corrDenL > 1e-9 && corrDenR > 1e-9) {
            (corrNum / sqrt(corrDenL * corrDenR)).toFloat().coerceIn(-1f, 1f)
        } else 1f

        // Spectrogram & average spectrum + spectral centroid
        val fftSize = 1024
        val numSpectroFrames = 28
        val spectroStep = max(1, (frames - fftSize) / numSpectroFrames)
        val spectroFrames = ArrayList<List<Float>>(numSpectroFrames)
        val avgBands = FloatArray(48)
        var centroidWeighted = 0.0
        var centroidMagSum = 0.0
        var lowE = 0.0; var midE = 0.0; var highE = 0.0

        val re = FloatArray(fftSize)
        val im = FloatArray(fftSize)
        var frameIdx = 0
        while (frameIdx + fftSize <= frames && spectroFrames.size < numSpectroFrames) {
            for (k in 0 until fftSize) {
                val win = 0.5f * (1f - cos(2.0 * PI * k / (fftSize - 1))).toFloat()
                re[k] = mono[frameIdx + k] * win
                im[k] = 0f
            }
            fftInPlace(re, im)

            val half = fftSize / 2
            for (k in 1 until half) {
                val mag = sqrt((re[k] * re[k] + im[k] * im[k]).toDouble())
                val freq = k.toDouble() * sampleRate / fftSize
                centroidWeighted += freq * mag
                centroidMagSum += mag
                when {
                    freq < 250.0 -> lowE += mag
                    freq < 3500.0 -> midE += mag
                    else -> highE += mag
                }
            }

            val bands = ArrayList<Float>(48)
            for (b in 0 until 48) {
                val frac0 = b.toDouble() / 48
                val frac1 = (b + 1).toDouble() / 48
                val idx0 = Math.pow(half.toDouble(), frac0).toInt().coerceIn(1, half - 1)
                val idx1 = max(idx0 + 1, Math.pow(half.toDouble(), frac1).toInt().coerceIn(2, half))
                var m = 0f
                for (k in idx0 until idx1) m += sqrt(re[k] * re[k] + im[k] * im[k])
                val avg = m / (idx1 - idx0)
                val db = 20f * log10((avg / (fftSize * 0.25f)).coerceAtLeast(1e-5f))
                val norm = ((db + 64f) / 64f).coerceIn(0.02f, 1f)
                bands.add(norm)
                avgBands[b] += norm
            }
            spectroFrames.add(bands)
            frameIdx += spectroStep
        }

        val countFrames = max(1, spectroFrames.size)
        val finalSpectrum = avgBands.map { (it / countFrames).coerceIn(0.02f, 1f) }
        val centroidHz = if (centroidMagSum > 1e-9) (centroidWeighted / centroidMagSum).toFloat() else 1400f
        val totalE = (lowE + midE + highE).coerceAtLeast(1e-9)
        val lowRatio = (lowE / totalE).toFloat()
        val midRatio = (midE / totalE).toFloat()
        val highRatio = (highE / totalE).toFloat()

        // Classify audio source using acoustic heuristics
        val zcrPerSec = zcrCount.toFloat() * sampleRate / max(1, frames)
        val (sourceLabel, suggestedInst, isVocal) = classifySource(
            centroidHz = centroidHz,
            lowRatio = lowRatio,
            midRatio = midRatio,
            highRatio = highRatio,
            crestDb = crestDb,
            zcrPerSec = zcrPerSec
        )

        return AudioAnalysisReport(
            detectedSource = sourceLabel,
            suggestedInstrument = suggestedInst,
            isLikelyVocal = isVocal,
            lufsIntegrated = lufs,
            truePeakDb = truePeakDb,
            rmsDb = rmsDb,
            noiseFloorDb = noiseFloorDb,
            dynamicRangeDb = dynamicRangeDb,
            crestFactorDb = crestDb,
            spectralCentroidHz = centroidHz,
            lowEndEnergyRatio = lowRatio,
            midEnergyRatio = midRatio,
            highEnergyRatio = highRatio,
            clippingSamplesCount = clipCount,
            phaseCorrelation = phaseCorr,
            spectrumBands = finalSpectrum,
            spectrogramFrames = spectroFrames,
            vectorscopePoints = vectorPts
        )
    }

    private fun classifySource(
        centroidHz: Float,
        lowRatio: Float,
        midRatio: Float,
        highRatio: Float,
        crestDb: Float,
        zcrPerSec: Float
    ): Triple<String, InstrumentProfile?, Boolean> {
        return when {
            crestDb > 18f && highRatio > 0.25f ->
                Triple("Percussion / Drums", InstrumentProfile.DRUMS, false)
            lowRatio > 0.55f && centroidHz < 550f ->
                Triple("Bass Guitar / Low Instrument", InstrumentProfile.BASS_GUITAR, false)
            midRatio > 0.55f && centroidHz in 750f..2200f && zcrPerSec in 400f..2800f ->
                Triple("Lead Vocal / Voice", null, true)
            centroidHz in 1600f..3200f && crestDb in 10f..17f ->
                Triple("Acoustic Plucked (Guitar / Oud / Bağlama)", InstrumentProfile.ACOUSTIC_GUITAR, false)
            centroidHz in 900f..1600f && crestDb > 11f ->
                Triple("Piano / Harmonic Keys", InstrumentProfile.PIANO, false)
            centroidHz > 2800f && zcrPerSec > 2800f ->
                Triple("Bowed / Woodwind (Violin / Flute / Ney)", InstrumentProfile.VIOLIN, false)
            else -> Triple("Studio Vocal / Speech", null, true)
        }
    }

    fun toMeterReading(report: AudioAnalysisReport): MeterReading {
        return MeterReading(
            peakLeftDb = report.truePeakDb,
            peakRightDb = report.truePeakDb,
            rmsLeftDb = report.rmsDb,
            rmsRightDb = report.rmsDb,
            truePeakDb = report.truePeakDb,
            lufsMomentary = report.lufsIntegrated,
            lufsShortTerm = report.lufsIntegrated,
            lufsIntegrated = report.lufsIntegrated,
            phaseCorrelation = report.phaseCorrelation,
            clippingDetected = report.clippingSamplesCount > 0,
            noiseFloorDb = report.noiseFloorDb,
            dynamicRangeDb = report.dynamicRangeDb,
            spectrumBands = report.spectrumBands,
            vectorscopePoints = report.vectorscopePoints
        )
    }
}
