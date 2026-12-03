package com.example.audio.engine

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import com.example.audio.dsp.FftAnalyzer
import com.example.audio.model.AudioFormatConfig
import com.example.audio.model.BitDepth
import com.example.audio.model.ChannelMode
import com.example.audio.model.MeterReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface RecordingState {
    data object Idle : RecordingState
    data class Countdown(val secondsLeft: Int) : RecordingState
    data class Recording(
        val elapsedMs: Long,
        val activeFilePath: String,
        val currentTakeNumber: Int,
        val silenceDetected: Boolean,
        val actualSampleRate: Int,
        val actualBitDepth: Int,
        val punchActive: Boolean
    ) : RecordingState
    data class Error(val message: String) : RecordingState
}

class RecordingEngine(
    private val context: Context,
    private val deviceManager: AudioDeviceManager,
    private val recoveryDir: File
) {
    private val _state = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private val _liveMeters = MutableStateFlow(MeterReading())
    val liveMeters: StateFlow<MeterReading> = _liveMeters.asStateFlow()

    private val _hasRecoveryTake = MutableStateFlow<File?>(null)
    val hasRecoveryTake: StateFlow<File?> = _hasRecoveryTake.asStateFlow()

    private var recordingJob: Job? = null
    private var monitorJob: Job? = null

    init {
        checkPendingRecovery()
    }

    fun checkPendingRecovery() {
        val pending = recoveryDir.listFiles()?.firstOrNull { it.extension == "wav" && it.length() > 44L }
        _hasRecoveryTake.value = pending
    }

    fun clearRecoveryTake() {
        recoveryDir.listFiles()?.forEach { it.delete() }
        _hasRecoveryTake.value = null
    }

    @SuppressLint("MissingPermission")
    fun startBackgroundNoiseMonitor(scope: CoroutineScope, config: AudioFormatConfig) {
        if (recordingJob?.isActive == true || monitorJob?.isActive == true) return
        monitorJob = scope.launch(Dispatchers.IO) {
            val sr = 48000
            val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) return@launch
            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.UNPROCESSED,
                    sr,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    max(minBuf, 4096)
                ).takeIf { it.state == AudioRecord.STATE_INITIALIZED } ?: AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sr,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    max(minBuf, 4096)
                )
            }.getOrNull() ?: return@launch

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return@launch
            }
            deviceManager.findInputDeviceInfo(config.selectedInputDeviceId)?.let {
                recorder.setPreferredDevice(it)
            }
            val buf = ShortArray(1024)
            val floatBuf = FloatArray(1024)
            runCatching {
                recorder.startRecording()
                while (isActive && recordingJob?.isActive != true) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        var peak = 0f
                        for (i in 0 until read) {
                            val s = buf[i] / 32768f
                            floatBuf[i] = s
                            sumSq += s * s
                            if (abs(s) > peak) peak = abs(s)
                        }
                        val rms = sqrt(sumSq / read).toFloat()
                        val rmsDb = linearToDb(rms)
                        val peakDb = linearToDb(peak)
                        val spectrum = FftAnalyzer.computeSpectrumBands(floatBuf, read, 48)
                        _liveMeters.value = _liveMeters.value.copy(
                            peakLeftDb = peakDb,
                            peakRightDb = peakDb,
                            rmsLeftDb = rmsDb,
                            rmsRightDb = rmsDb,
                            noiseFloorDb = (_liveMeters.value.noiseFloorDb * 0.85f + rmsDb * 0.15f),
                            clippingDetected = peak >= 0.99f,
                            spectrumBands = spectrum
                        )
                    }
                }
            }
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
    }

    fun stopBackgroundNoiseMonitor() {
        monitorJob?.cancel()
        monitorJob = null
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        config: AudioFormatConfig,
        outputFile: File,
        onRecordingComplete: (File, Int, Int, Int, Long) -> Unit
    ) {
        if (recordingJob?.isActive == true) return
        stopBackgroundNoiseMonitor()

        recordingJob = scope.launch(Dispatchers.IO) {
            try {
                // Countdown
                for (sec in config.countdownSeconds downTo 1) {
                    _state.value = RecordingState.Countdown(sec)
                    if (config.metronomeEnabled) {
                        playSingleClick(isAccent = sec == config.countdownSeconds)
                    }
                    delay(1000L)
                }

                RecordingForegroundService.start(context)

                val (audioRecord, actualRate, actualEncoding, actualBitDepth) = createOptimalAudioRecord(config)
                    ?: run {
                        _state.value = RecordingState.Error("Unable to initialize microphone hardware.")
                        RecordingForegroundService.stop(context)
                        return@launch
                    }

                deviceManager.findInputDeviceInfo(config.selectedInputDeviceId)?.let {
                    audioRecord.setPreferredDevice(it)
                }

                val channels = config.channelMode.channels
                val monitorTrack = if (config.monitoringEnabled) {
                    createLowLatencyMonitorTrack(actualRate, channels)
                } else null

                val metroTrack = if (config.metronomeEnabled) {
                    createLowLatencyMonitorTrack(actualRate, 1)
                } else null

                val accentClick = buildClickSamples(actualRate, accent = true)
                val beatClick = buildClickSamples(actualRate, accent = false)
                val framesPerBeat = ((60.0 / config.bpm.coerceIn(40, 240)) * actualRate).toLong()

                val recoveryFile = File(recoveryDir, "recovery_${System.currentTimeMillis()}.wav")
                outputFile.parentFile?.mkdirs()

                var takeNumber = 1
                var totalFramesWritten = 0L
                val gainLinear = 10f.pow(config.inputGainDb / 20f)
                val blockSize = 1024 * channels
                val floatBlock = FloatArray(blockSize)
                val shortBlock = ShortArray(blockSize)
                val waveformHistory = ArrayList<Float>(200)

                val rafOutput = RandomAccessFile(outputFile, "rw")
                val rafRecovery = RandomAccessFile(recoveryFile, "rw")
                WavCodec.writeWavHeader(rafOutput, actualRate, channels, actualBitDepth, 0L)
                WavCodec.writeWavHeader(rafRecovery, actualRate, channels, actualBitDepth, 0L)

                audioRecord.startRecording()
                monitorTrack?.play()
                metroTrack?.play()

                val startWallMs = System.currentTimeMillis()
                var lastRecoveryFlushMs = startWallMs
                var beatCounter = 0L
                var nextBeatFrame = 0L
                var silenceFrames = 0L
                val silenceThreshold = 10f.pow(config.silenceThresholdDb / 20f)
                val byteStaging = ByteBuffer.allocate(blockSize * 4).order(ByteOrder.LITTLE_ENDIAN)

                try {
                    while (isActive) {
                        val samplesRead = if (actualEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                            audioRecord.read(floatBlock, 0, blockSize, AudioRecord.READ_BLOCKING)
                        } else {
                            val n = audioRecord.read(shortBlock, 0, blockSize)
                            for (i in 0 until n) {
                                floatBlock[i] = shortBlock[i] / 32768f
                            }
                            n
                        }

                        if (samplesRead <= 0) continue

                        val framesRead = samplesRead / channels
                        val elapsedMs = System.currentTimeMillis() - startWallMs

                        // Metronome pulse
                        if (metroTrack != null && totalFramesWritten >= nextBeatFrame) {
                            val isAccent = (beatCounter % config.timeSigNumerator.coerceAtLeast(1)) == 0L
                            val click = if (isAccent) accentClick else beatClick
                            metroTrack.write(click, 0, click.size, AudioTrack.WRITE_NON_BLOCKING)
                            beatCounter++
                            nextBeatFrame += framesPerBeat
                        }

                        // Apply input gain & measure Peak/RMS/Clipping
                        var peakL = 0f
                        var peakR = 0f
                        var sumSqL = 0.0
                        var sumSqR = 0.0
                        var clipped = false

                        for (i in 0 until samplesRead) {
                            val gained = floatBlock[i] * gainLinear
                            if (abs(gained) >= 0.99f) clipped = true
                            val safeSample = gained.coerceIn(-1f, 1f)
                            floatBlock[i] = safeSample
                            if (channels == 1 || i % 2 == 0) {
                                peakL = max(peakL, abs(safeSample))
                                sumSqL += safeSample * safeSample
                            } else {
                                peakR = max(peakR, abs(safeSample))
                                sumSqR += safeSample * safeSample
                            }
                        }

                        if (channels == 1) {
                            peakR = peakL
                            sumSqR = sumSqL
                        }

                        val rmsL = sqrt(sumSqL / max(1, framesRead)).toFloat()
                        val rmsR = sqrt(sumSqR / max(1, framesRead)).toFloat()

                        if (config.autoSilenceDetection && max(rmsL, rmsR) < silenceThreshold) {
                            silenceFrames += framesRead
                        } else {
                            silenceFrames = 0L
                        }
                        val silenceDetected = silenceFrames > actualRate * 2L

                        // Punch-in / Punch-out gating
                        val punchActive = !config.punchInEnabled ||
                            (elapsedMs in config.punchInStartMs..config.punchInEndMs)

                        // Loop take rollover
                        if (config.loopRecordingEnabled && config.punchInEnabled && elapsedMs > config.punchInEndMs) {
                            takeNumber++
                        }

                        if (punchActive) {
                            byteStaging.clear()
                            when (actualBitDepth) {
                                16 -> {
                                    for (i in 0 until samplesRead) {
                                        byteStaging.putShort((floatBlock[i] * 32767f).toInt().toShort())
                                    }
                                    val len = samplesRead * 2
                                    rafOutput.write(byteStaging.array(), 0, len)
                                    rafRecovery.write(byteStaging.array(), 0, len)
                                }
                                24 -> {
                                    for (i in 0 until samplesRead) {
                                        val v = (floatBlock[i] * 8388607f).toInt()
                                        byteStaging.put((v and 0xFF).toByte())
                                        byteStaging.put(((v shr 8) and 0xFF).toByte())
                                        byteStaging.put(((v shr 16) and 0xFF).toByte())
                                    }
                                    val len = samplesRead * 3
                                    rafOutput.write(byteStaging.array(), 0, len)
                                    rafRecovery.write(byteStaging.array(), 0, len)
                                }
                                else -> {
                                    for (i in 0 until samplesRead) {
                                        byteStaging.putFloat(floatBlock[i])
                                    }
                                    val len = samplesRead * 4
                                    rafOutput.write(byteStaging.array(), 0, len)
                                    rafRecovery.write(byteStaging.array(), 0, len)
                                }
                            }
                            totalFramesWritten += framesRead
                        }

                        // Live monitoring
                        monitorTrack?.write(floatBlock, 0, samplesRead, AudioTrack.WRITE_NON_BLOCKING)

                        // Periodic recovery header flush every 1.5s
                        val now = System.currentTimeMillis()
                        if (now - lastRecoveryFlushMs >= 1500L) {
                            val bytesSoFar = totalFramesWritten * channels * (actualBitDepth / 8)
                            val pos = rafRecovery.filePointer
                            WavCodec.writeWavHeader(rafRecovery, actualRate, channels, actualBitDepth, bytesSoFar)
                            rafRecovery.seek(pos)
                            lastRecoveryFlushMs = now
                        }

                        // Update meters & live waveform
                        if (waveformHistory.size >= 140) waveformHistory.removeAt(0)
                        waveformHistory.add(max(peakL, peakR).coerceIn(0.02f, 1f))
                        val spectrum = FftAnalyzer.computeSpectrumBands(floatBlock, samplesRead, 48)
                        _liveMeters.value = MeterReading(
                            peakLeftDb = linearToDb(peakL),
                            peakRightDb = linearToDb(peakR),
                            rmsLeftDb = linearToDb(rmsL),
                            rmsRightDb = linearToDb(rmsR),
                            truePeakDb = linearToDb(max(peakL, peakR)),
                            lufsMomentary = linearToDb((rmsL + rmsR) * 0.5f) - 0.7f,
                            lufsShortTerm = linearToDb((rmsL + rmsR) * 0.5f) - 0.7f,
                            lufsIntegrated = linearToDb((rmsL + rmsR) * 0.5f) - 0.7f,
                            phaseCorrelation = 1f,
                            clippingDetected = clipped,
                            noiseFloorDb = min(-30f, linearToDb(min(rmsL, rmsR))),
                            dynamicRangeDb = (linearToDb(max(peakL, peakR)) - linearToDb(max(rmsL, 0.0001f))).coerceIn(1f, 30f),
                            spectrumBands = spectrum,
                            waveformSamples = waveformHistory.toList()
                        )

                        _state.value = RecordingState.Recording(
                            elapsedMs = elapsedMs,
                            activeFilePath = outputFile.absolutePath,
                            currentTakeNumber = takeNumber,
                            silenceDetected = silenceDetected,
                            actualSampleRate = actualRate,
                            actualBitDepth = actualBitDepth,
                            punchActive = punchActive
                        )
                    }
                } finally {
                    val finalDataBytes = totalFramesWritten * channels * (actualBitDepth / 8)
                    WavCodec.writeWavHeader(rafOutput, actualRate, channels, actualBitDepth, finalDataBytes)
                    rafOutput.close()
                    rafRecovery.close()
                    recoveryFile.delete()
                    _hasRecoveryTake.value = null

                    runCatching { audioRecord.stop() }
                    runCatching { audioRecord.release() }
                    runCatching { monitorTrack?.stop(); monitorTrack?.release() }
                    runCatching { metroTrack?.stop(); metroTrack?.release() }
                    RecordingForegroundService.stop(context)

                    val durationMs = (totalFramesWritten * 1000L) / actualRate
                    if (totalFramesWritten > 0) {
                        onRecordingComplete(outputFile, actualRate, channels, actualBitDepth, durationMs)
                    }
                    _state.value = RecordingState.Idle
                }
            } catch (e: Exception) {
                RecordingForegroundService.stop(context)
                _state.value = RecordingState.Error(e.localizedMessage ?: "Recording failed")
            }
        }
    }

    fun stopRecording() {
        recordingJob?.cancel()
        recordingJob = null
    }

    @SuppressLint("MissingPermission")
    private fun createOptimalAudioRecord(config: AudioFormatConfig): QuadRecord? {
        val channelMask = if (config.channelMode == ChannelMode.STEREO) {
            AudioFormat.CHANNEL_IN_STEREO
        } else {
            AudioFormat.CHANNEL_IN_MONO
        }
        val candidateRates = listOf(config.sampleRate.hz, 48000, 44100).distinct()
        val candidateEncodings = when (config.bitDepth) {
            BitDepth.FLOAT_32 -> listOf(
                AudioFormat.ENCODING_PCM_FLOAT to 32,
                AudioFormat.ENCODING_PCM_16BIT to 16
            )
            BitDepth.PCM_24 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                listOf(
                    AudioFormat.ENCODING_PCM_24BIT_PACKED to 24,
                    AudioFormat.ENCODING_PCM_FLOAT to 32,
                    AudioFormat.ENCODING_PCM_16BIT to 16
                )
            } else {
                listOf(
                    AudioFormat.ENCODING_PCM_FLOAT to 32,
                    AudioFormat.ENCODING_PCM_16BIT to 16
                )
            }
            BitDepth.PCM_16 -> listOf(AudioFormat.ENCODING_PCM_16BIT to 16)
        }

        for (rate in candidateRates) {
            for ((encoding, bits) in candidateEncodings) {
                val minBuf = AudioRecord.getMinBufferSize(rate, channelMask, encoding)
                if (minBuf <= 0) continue
                val rec = runCatching {
                    AudioRecord.Builder()
                        .setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(encoding)
                                .setSampleRate(rate)
                                .setChannelMask(channelMask)
                                .build()
                        )
                        .setBufferSizeInBytes(max(minBuf * 2, 8192))
                        .build()
                }.getOrNull() ?: runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        rate,
                        channelMask,
                        encoding,
                        max(minBuf * 2, 8192)
                    )
                }.getOrNull()

                if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                    return QuadRecord(rec, rate, encoding, bits)
                }
                rec?.release()
            }
        }
        return null
    }

    private fun createLowLatencyMonitorTrack(sampleRate: Int, channels: Int): AudioTrack? {
        val outMask = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, outMask, AudioFormat.ENCODING_PCM_FLOAT)
        if (minBuf <= 0) return null
        return runCatching {
            val builder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(outMask)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .build()
                )
                .setBufferSizeInBytes(max(minBuf, 2048))
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            builder.build().takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        }.getOrNull()
    }

    private fun playSingleClick(isAccent: Boolean) {
        val sr = 48000
        val click = buildClickSamples(sr, isAccent)
        val track = createLowLatencyMonitorTrack(sr, 1) ?: return
        runCatching {
            track.play()
            track.write(click, 0, click.size, AudioTrack.WRITE_BLOCKING)
            track.stop()
            track.release()
        }
    }

    private fun buildClickSamples(sampleRate: Int, accent: Boolean): FloatArray {
        val len = (sampleRate * 0.035f).toInt()
        val freq = if (accent) 1320f else 880f
        return FloatArray(len) { i ->
            val t = i.toFloat() / sampleRate
            val env = exp(-t * 95f)
            (sin(2.0 * PI * freq * t) * env * 0.45f).toFloat()
        }
    }

    private fun linearToDb(linear: Float): Float {
        return if (linear <= 1e-6f) -60f else (20f * log10(linear)).coerceIn(-60f, 6f)
    }

    private data class QuadRecord(
        val record: AudioRecord,
        val rate: Int,
        val encoding: Int,
        val bits: Int
    )
}
