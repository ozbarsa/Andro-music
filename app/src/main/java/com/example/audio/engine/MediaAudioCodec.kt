package com.example.audio.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import com.example.audio.model.ExportConfig
import com.example.audio.model.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.min

object MediaAudioCodec {

    suspend fun importUriToWav(
        context: Context,
        uri: Uri,
        destWavFile: File
    ): AudioBufferData? = withContext(Dispatchers.IO) {
        // First check if the URI resolves directly to a WAV stream
        val tempCopy = File(context.cacheDir, "import_tmp_${System.currentTimeMillis()}")
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempCopy.outputStream().use { output -> input.copyTo(output) }
            }
            WavCodec.readWav(tempCopy)?.let { wav ->
                WavCodec.writeFloatSamplesToWav(
                    destWavFile,
                    wav.samples,
                    wav.sampleRate,
                    wav.channels,
                    32
                )
                tempCopy.delete()
                return@withContext wav.copy(bitDepth = 32)
            }
            // Otherwise decode M4A / AAC / MP3 / FLAC / OGG via MediaExtractor + MediaCodec
            decodeCompressedAudioToWav(tempCopy, destWavFile)
        }.also {
            tempCopy.delete()
        }.getOrNull()
    }

    private fun decodeCompressedAudioToWav(sourceFile: File, destWavFile: File): AudioBufferData? {
        val extractor = MediaExtractor()
        extractor.setDataSource(sourceFile.absolutePath)
        var audioTrackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val tf = extractor.getTrackFormat(i)
            val mime = tf.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrackIndex = i
                format = tf
                break
            }
        }
        if (audioTrackIndex < 0 || format == null) {
            extractor.release()
            return null
        }

        extractor.selectTrack(audioTrackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val decodedFloats = ArrayList<Float>(sampleRate * channels * 10)
        val bufferInfo = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var outSampleRate = sampleRate
        var outChannels = channels

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            outSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            outChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val pcmBuf = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)
                            val shortBuf = pcmBuf.asShortBuffer()
                            val arr = ShortArray(shortBuf.remaining())
                            shortBuf.get(arr)
                            for (s in arr) {
                                decodedFloats.add(s / 32768f)
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            extractor.release()
        }

        if (decodedFloats.isEmpty()) return null
        val samples = decodedFloats.toFloatArray()
        WavCodec.writeFloatSamplesToWav(destWavFile, samples, outSampleRate, outChannels, 32)
        return AudioBufferData(samples, outSampleRate, outChannels, 32)
    }

    suspend fun exportAudio(
        buffer: AudioBufferData,
        destFile: File,
        config: ExportConfig
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val resampled = if (buffer.sampleRate != config.sampleRate.hz) {
                resampleLinear(buffer, config.sampleRate.hz)
            } else {
                buffer
            }

            when (config.format) {
                ExportFormat.WAV_16 -> {
                    WavCodec.writeFloatSamplesToWav(destFile, resampled.samples, resampled.sampleRate, resampled.channels, 16)
                    destFile
                }
                ExportFormat.WAV_24 -> {
                    WavCodec.writeFloatSamplesToWav(destFile, resampled.samples, resampled.sampleRate, resampled.channels, 24)
                    destFile
                }
                ExportFormat.WAV_32F -> {
                    WavCodec.writeFloatSamplesToWav(destFile, resampled.samples, resampled.sampleRate, resampled.channels, 32)
                    destFile
                }
                ExportFormat.M4A_AAC, ExportFormat.MP3_COMPAT -> {
                    encodeAacM4a(resampled, destFile, config.mp3BitrateKbps * 1000)
                    destFile
                }
            }
        }
    }

    private fun encodeAacM4a(buffer: AudioBufferData, destFile: File, bitrateBps: Int) {
        destFile.parentFile?.mkdirs()
        if (destFile.exists()) destFile.delete()
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val format = MediaFormat.createAudioFormat(mime, buffer.sampleRate, buffer.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps.coerceIn(96_000, 320_000))
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        val codec = MediaCodec.createEncoderByType(mime)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(destFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerTrack = -1
        var muxerStarted = false

        val pcmShorts = ShortArray(buffer.samples.size) { i ->
            (buffer.samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }

        val info = MediaCodec.BufferInfo()
        var sampleCursor = 0
        var eosSent = false
        var eosReceived = false

        try {
            while (!eosReceived) {
                if (!eosSent) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (sampleCursor >= pcmShorts.size) {
                            val ptsUs = (sampleCursor.toLong() / buffer.channels) * 1_000_000L / buffer.sampleRate
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosSent = true
                        } else {
                            val maxSamples = min(inBuf.remaining() / 2, pcmShorts.size - sampleCursor)
                            val ptsUs = (sampleCursor.toLong() / buffer.channels) * 1_000_000L / buffer.sampleRate
                            val ordered = inBuf.order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until maxSamples) {
                                ordered.putShort(pcmShorts[sampleCursor + i])
                            }
                            sampleCursor += maxSamples
                            codec.queueInputBuffer(inIdx, 0, maxSamples * 2, ptsUs, 0)
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            muxerTrack = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && muxerStarted) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(muxerTrack, outBuf, info)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            eosReceived = true
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    fun resampleLinear(buffer: AudioBufferData, targetRate: Int): AudioBufferData {
        if (buffer.sampleRate == targetRate || buffer.frameCount < 2) return buffer
        val ratio = buffer.sampleRate.toDouble() / targetRate.toDouble()
        val outFrames = ((buffer.frameCount - 1) / ratio).toInt().coerceAtLeast(1)
        val out = FloatArray(outFrames * buffer.channels)
        for (i in 0 until outFrames) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, buffer.frameCount - 2)
            val frac = (srcPos - idx0).toFloat()
            for (c in 0 until buffer.channels) {
                val s0 = buffer.samples[idx0 * buffer.channels + c]
                val s1 = buffer.samples[(idx0 + 1) * buffer.channels + c]
                out[i * buffer.channels + c] = s0 + (s1 - s0) * frac
            }
        }
        return AudioBufferData(out, targetRate, buffer.channels, buffer.bitDepth)
    }
}
