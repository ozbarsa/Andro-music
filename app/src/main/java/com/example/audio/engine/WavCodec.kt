package com.example.audio.engine

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class AudioBufferData(
    val samples: FloatArray, // Interleaved if stereo
    val sampleRate: Int,
    val channels: Int,
    val bitDepth: Int
) {
    val frameCount: Int get() = if (channels > 0) samples.size / channels else 0
    val durationMs: Long get() = if (sampleRate > 0) (frameCount * 1000L) / sampleRate else 0L
}

object WavCodec {
    fun writeWavHeader(
        raf: RandomAccessFile,
        sampleRate: Int,
        channels: Int,
        bitDepth: Int,
        dataSizeBytes: Long
    ) {
        val isFloat = bitDepth == 32
        val audioFormat = if (isFloat) 3 else 1 // 3 = IEEE Float, 1 = PCM
        val bytesPerSample = bitDepth / 8
        val byteRate = sampleRate.toLong() * channels * bytesPerSample
        val blockAlign = channels * bytesPerSample
        val chunkSize = 36L + dataSizeBytes

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(chunkSize.toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM/IEEE chunk size
        header.putShort(audioFormat.toShort())
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate.toInt())
        header.putShort(blockAlign.toShort())
        header.putShort(bitDepth.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSizeBytes.toInt())

        raf.seek(0L)
        raf.write(header.array())
    }

    fun writeFloatSamplesToWav(
        file: File,
        samples: FloatArray,
        sampleRate: Int,
        channels: Int,
        bitDepth: Int = 32
    ) {
        file.parentFile?.mkdirs()
        val clampedDepth = when (bitDepth) {
            16, 24, 32 -> bitDepth
            else -> 32
        }
        val bytesPerSample = clampedDepth / 8
        val dataSizeBytes = samples.size.toLong() * bytesPerSample

        FileOutputStream(file).use { fos ->
            BufferedOutputStream(fos, 65536).use { bos ->
                val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                val isFloat = clampedDepth == 32
                val audioFormat = if (isFloat) 3 else 1
                val byteRate = sampleRate.toLong() * channels * bytesPerSample
                val blockAlign = channels * bytesPerSample
                header.put("RIFF".toByteArray(Charsets.US_ASCII))
                header.putInt((36L + dataSizeBytes).toInt())
                header.put("WAVE".toByteArray(Charsets.US_ASCII))
                header.put("fmt ".toByteArray(Charsets.US_ASCII))
                header.putInt(16)
                header.putShort(audioFormat.toShort())
                header.putShort(channels.toShort())
                header.putInt(sampleRate)
                header.putInt(byteRate.toInt())
                header.putShort(blockAlign.toShort())
                header.putShort(clampedDepth.toShort())
                header.put("data".toByteArray(Charsets.US_ASCII))
                header.putInt(dataSizeBytes.toInt())
                bos.write(header.array())

                val buf = ByteBuffer.allocate(4096 * bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)
                var idx = 0
                while (idx < samples.size) {
                    buf.clear()
                    val chunk = min(4096, samples.size - idx)
                    when (clampedDepth) {
                        16 -> {
                            for (i in 0 until chunk) {
                                val s = samples[idx + i].coerceIn(-1f, 1f)
                                buf.putShort((s * 32767f).toInt().toShort())
                            }
                        }
                        24 -> {
                            for (i in 0 until chunk) {
                                val s = samples[idx + i].coerceIn(-1f, 1f)
                                val v = (s * 8388607f).toInt()
                                buf.put((v and 0xFF).toByte())
                                buf.put(((v shr 8) and 0xFF).toByte())
                                buf.put(((v shr 16) and 0xFF).toByte())
                            }
                        }
                        else -> {
                            for (i in 0 until chunk) {
                                buf.putFloat(samples[idx + i])
                            }
                        }
                    }
                    bos.write(buf.array(), 0, chunk * bytesPerSample)
                    idx += chunk
                }
                bos.flush()
            }
        }
    }

    fun readWav(file: File): AudioBufferData? {
        if (!file.exists() || file.length() < 44L) return null
        return runCatching {
            FileInputStream(file).use { fis ->
                BufferedInputStream(fis, 65536).use { bis ->
                    val riff = ByteArray(12)
                    if (bis.read(riff) < 12) return null
                    if (String(riff, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                        String(riff, 8, 4, Charsets.US_ASCII) != "WAVE"
                    ) return null

                    var audioFormat = 1
                    var channels = 1
                    var sampleRate = 48000
                    var bitDepth = 16
                    var dataBytes: ByteArray? = null

                    val chunkHeader = ByteArray(8)
                    while (bis.read(chunkHeader) == 8) {
                        val bb = ByteBuffer.wrap(chunkHeader).order(ByteOrder.LITTLE_ENDIAN)
                        val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                        val size = bb.getInt(4).toLong() and 0xFFFFFFFFL
                        when (id) {
                            "fmt " -> {
                                val fmtSize = size.toInt().coerceAtLeast(16)
                                val fmt = ByteArray(fmtSize)
                                bis.readNBytesCompat(fmt, fmtSize)
                                val fmtBuf = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                                audioFormat = fmtBuf.getShort(0).toInt() and 0xFFFF
                                channels = (fmtBuf.getShort(2).toInt() and 0xFFFF).coerceAtLeast(1)
                                sampleRate = fmtBuf.getInt(4).coerceAtLeast(8000)
                                bitDepth = (fmtBuf.getShort(14).toInt() and 0xFFFF).coerceAtLeast(16)
                                if (audioFormat == 0xFFFE && fmtSize >= 26) {
                                    val subFormat = fmtBuf.getShort(24).toInt() and 0xFFFF
                                    audioFormat = subFormat
                                }
                            }
                            "data" -> {
                                val actualSize = min(size, file.length()).toInt().coerceAtLeast(0)
                                val raw = ByteArray(actualSize)
                                val read = bis.readNBytesCompat(raw, actualSize)
                                dataBytes = if (read == actualSize) raw else raw.copyOf(read)
                                break
                            }
                            else -> {
                                val skipCount = size + (size and 1L)
                                bis.skipFullyCompat(skipCount)
                            }
                        }
                    }

                    val rawData = dataBytes ?: return null
                    val samples = decodePcmToFloat(rawData, audioFormat, bitDepth)
                    AudioBufferData(samples, sampleRate, channels, bitDepth)
                }
            }
        }.getOrNull()
    }

    private fun decodePcmToFloat(raw: ByteArray, audioFormat: Int, bitDepth: Int): FloatArray {
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        return when {
            bitDepth == 32 && audioFormat == 3 -> {
                val count = raw.size / 4
                FloatArray(count) { i -> bb.getFloat(i * 4) }
            }
            bitDepth == 32 -> {
                val count = raw.size / 4
                FloatArray(count) { i -> bb.getInt(i * 4) / 2147483648f }
            }
            bitDepth == 24 -> {
                val count = raw.size / 3
                FloatArray(count) { i ->
                    val b0 = raw[i * 3].toInt() and 0xFF
                    val b1 = raw[i * 3 + 1].toInt() and 0xFF
                    val b2 = raw[i * 3 + 2].toInt() // signed high byte
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    sample24 / 8388608f
                }
            }
            else -> {
                val count = raw.size / 2
                FloatArray(count) { i -> bb.getShort(i * 2) / 32768f }
            }
        }
    }

    fun extractWaveformPeaks(samples: FloatArray, channels: Int, targetBars: Int = 120): List<Float> {
        if (samples.isEmpty() || channels <= 0) return List(targetBars) { 0.04f }
        val frames = samples.size / channels
        if (frames == 0) return List(targetBars) { 0.04f }
        val step = max(1, frames / targetBars)
        val out = ArrayList<Float>(targetBars)
        var f = 0
        while (f < frames && out.size < targetBars) {
            var peak = 0f
            val end = min(frames, f + step)
            for (i in f until end) {
                var mono = 0f
                for (c in 0 until channels) {
                    mono += abs(samples[i * channels + c])
                }
                mono /= channels
                if (mono > peak) peak = mono
            }
            out.add(peak.coerceIn(0.02f, 1f))
            f += step
        }
        return out
    }

    private fun BufferedInputStream.readNBytesCompat(dest: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val n = read(dest, total, length - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun BufferedInputStream.skipFullyCompat(bytes: Long) {
        var remaining = bytes
        while (remaining > 0) {
            val skipped = skip(remaining)
            if (skipped <= 0) {
                if (read() == -1) break
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }
}
