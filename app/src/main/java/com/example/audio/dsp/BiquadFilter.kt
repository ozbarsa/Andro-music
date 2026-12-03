package com.example.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh

class BiquadFilter(
    private var b0: Double = 1.0,
    private var b1: Double = 0.0,
    private var b2: Double = 0.0,
    private var a1: Double = 0.0,
    private var a2: Double = 0.0
) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    fun process(x: Float): Float {
        val inD = x.toDouble()
        val y = b0 * inD + z1
        z1 = b1 * inD - a1 * y + z2
        z2 = b2 * inD - a2 * y
        return y.toFloat()
    }

    fun processArrayInPlace(samples: FloatArray, stride: Int = 1, offset: Int = 0) {
        var i = offset
        while (i < samples.size) {
            samples[i] = process(samples[i])
            i += stride
        }
    }

    companion object {
        fun highPass(sampleRate: Int, freqHz: Float, q: Float = 0.707f): BiquadFilter {
            val f = freqHz.coerceIn(10f, sampleRate * 0.45f).toDouble()
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1f))
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = ((1.0 + cosW) * 0.5) / a0,
                b1 = (-(1.0 + cosW)) / a0,
                b2 = ((1.0 + cosW) * 0.5) / a0,
                a1 = (-2.0 * cosW) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun lowPass(sampleRate: Int, freqHz: Float, q: Float = 0.707f): BiquadFilter {
            val f = freqHz.coerceIn(20f, sampleRate * 0.48f).toDouble()
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1f))
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = ((1.0 - cosW) * 0.5) / a0,
                b1 = (1.0 - cosW) / a0,
                b2 = ((1.0 - cosW) * 0.5) / a0,
                a1 = (-2.0 * cosW) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun notch(sampleRate: Int, freqHz: Float, q: Float = 12f): BiquadFilter {
            val f = freqHz.coerceIn(15f, sampleRate * 0.48f).toDouble()
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.5f))
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = 1.0 / a0,
                b1 = (-2.0 * cosW) / a0,
                b2 = 1.0 / a0,
                a1 = (-2.0 * cosW) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun bandPass(sampleRate: Int, freqHz: Float, q: Float = 2.0f): BiquadFilter {
            val f = freqHz.coerceIn(20f, sampleRate * 0.48f).toDouble()
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2f))
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = alpha / a0,
                b1 = 0.0,
                b2 = -alpha / a0,
                a1 = (-2.0 * cosW) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun peaking(sampleRate: Int, freqHz: Float, gainDb: Float, q: Float = 1.2f): BiquadFilter {
            if (kotlin.math.abs(gainDb) < 0.05f) return BiquadFilter()
            val f = freqHz.coerceIn(20f, sampleRate * 0.48f).toDouble()
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1f))
            val a0 = 1.0 + alpha / a
            return BiquadFilter(
                b0 = (1.0 + alpha * a) / a0,
                b1 = (-2.0 * cosW) / a0,
                b2 = (1.0 - alpha * a) / a0,
                a1 = (-2.0 * cosW) / a0,
                a2 = (1.0 - alpha / a) / a0
            )
        }

        fun lowShelf(sampleRate: Int, freqHz: Float, gainDb: Float, slope: Float = 0.707f): BiquadFilter {
            if (kotlin.math.abs(gainDb) < 0.05f) return BiquadFilter()
            val f = freqHz.coerceIn(20f, sampleRate * 0.45f).toDouble()
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / 2.0 * kotlin.math.sqrt((a + 1.0 / a) * (1.0 / slope.coerceAtLeast(0.2f) - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * kotlin.math.sqrt(a) * alpha
            val a0 = (a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha
            return BiquadFilter(
                b0 = (a * ((a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha)) / a0,
                b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW)) / a0,
                b2 = (a * ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha)) / a0,
                a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW)) / a0,
                a2 = ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha) / a0
            )
        }

        fun highShelf(sampleRate: Int, freqHz: Float, gainDb: Float, slope: Float = 0.707f): BiquadFilter {
            if (kotlin.math.abs(gainDb) < 0.05f) return BiquadFilter()
            val f = freqHz.coerceIn(20f, sampleRate * 0.48f).toDouble()
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / 2.0 * kotlin.math.sqrt((a + 1.0 / a) * (1.0 / slope.coerceAtLeast(0.2f) - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * kotlin.math.sqrt(a) * alpha
            val a0 = (a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha
            return BiquadFilter(
                b0 = (a * ((a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha)) / a0,
                b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW)) / a0,
                b2 = (a * ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha)) / a0,
                a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW)) / a0,
                a2 = ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha) / a0
            )
        }

        fun allPass(sampleRate: Int, freqHz: Float, q: Float = 0.707f): BiquadFilter {
            val f = freqHz.coerceIn(20f, sampleRate * 0.48f).toDouble()
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = (1.0 - alpha) / a0,
                b1 = (-2.0 * cosW) / a0,
                b2 = (1.0 + alpha) / a0,
                a1 = (-2.0 * cosW) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        val TEN_BAND_FREQS = floatArrayOf(
            31.5f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
        )
    }
}
