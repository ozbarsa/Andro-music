package com.example.audio.dsp

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import com.example.audio.engine.AudioBufferData
import com.example.audio.engine.WavCodec
import com.example.audio.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class PlaybackState(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val activeVersionLabel: String = "Current Mix"
)

class MultitrackAudioEngine {

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _playbackMeters = MutableStateFlow(MeterReading())
    val playbackMeters: StateFlow<MeterReading> = _playbackMeters.asStateFlow()

    private var playJob: Job? = null

    suspend fun renderProjectStereo(
        project: StudioProject,
        applyMasteringChain: Boolean = true
    ): AudioBufferData = withContext(Dispatchers.Default) {
        val sr = project.sampleRateHz.coerceIn(44100, 96000)
        val activeTracks = selectPlayableTracks(project.tracks)
        if (activeTracks.isEmpty()) {
            return@withContext AudioBufferData(FloatArray(sr * 2), sr, 2, 32)
        }

        // Compute total project frames across all track offsets + durations
        var maxEndSamples = sr
        val renderedTracks = activeTracks.mapNotNull { track ->
            val raw = WavCodec.readWav(File(track.sourceFilePath)) ?: return@mapNotNull null
            val resampled = if (raw.sampleRate != sr) {
                com.example.audio.engine.MediaAudioCodec.resampleLinear(raw, sr)
            } else raw

            // Non-destructive trim + fade-in/fade-out + pitch/time stretch
            val edited = applyNonDestructiveClipEdits(resampled, track, sr)
            val (l, r) = EffectsAndMasteringDsp.processTrackChain(edited.samples, sr, edited.channels, track)
            val offsetFrames = ((track.timelineOffsetMs / 1000.0) * sr).toInt().coerceAtLeast(0)
            val endFrames = offsetFrames + l.size
            if (endFrames > maxEndSamples) maxEndSamples = endFrames
            Triple(offsetFrames, l, r)
        }

        val mixL = FloatArray(maxEndSamples)
        val mixR = FloatArray(maxEndSamples)

        for ((offset, l, r) in renderedTracks) {
            for (i in l.indices) {
                val dst = offset + i
                if (dst < maxEndSamples) {
                    mixL[dst] += l[i]
                    mixR[dst] += r[i]
                }
            }
        }

        if (applyMasteringChain) {
            EffectsAndMasteringDsp.applyMastering(mixL, mixR, sr, project.mastering)
        }

        val interleaved = FloatArray(maxEndSamples * 2)
        for (i in 0 until maxEndSamples) {
            interleaved[i * 2] = mixL[i].coerceIn(-1f, 1f)
            interleaved[i * 2 + 1] = mixR[i].coerceIn(-1f, 1f)
        }
        AudioBufferData(interleaved, sr, 2, 32)
    }

    suspend fun renderSingleTrackStereo(
        track: TrackModel,
        targetSampleRate: Int
    ): AudioBufferData? = withContext(Dispatchers.Default) {
        val raw = WavCodec.readWav(File(track.sourceFilePath)) ?: return@withContext null
        val resampled = if (raw.sampleRate != targetSampleRate) {
            com.example.audio.engine.MediaAudioCodec.resampleLinear(raw, targetSampleRate)
        } else raw
        val edited = applyNonDestructiveClipEdits(resampled, track, targetSampleRate)
        val (l, r) = EffectsAndMasteringDsp.processTrackChain(edited.samples, targetSampleRate, edited.channels, track)
        val interleaved = FloatArray(l.size * 2)
        for (i in l.indices) {
            interleaved[i * 2] = l[i].coerceIn(-1f, 1f)
            interleaved[i * 2 + 1] = r[i].coerceIn(-1f, 1f)
        }
        AudioBufferData(interleaved, targetSampleRate, 2, 32)
    }

    fun playBuffer(
        scope: CoroutineScope,
        buffer: AudioBufferData,
        startMs: Long = 0L,
        versionLabel: String = "Studio Mix"
    ) {
        stopPlayback()
        if (buffer.samples.isEmpty()) return

        playJob = scope.launch(Dispatchers.IO) {
            val sr = buffer.sampleRate
            val channels = buffer.channels.coerceIn(1, 2)
            val outMask = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
            val minBuf = AudioTrack.getMinBufferSize(sr, outMask, AudioFormat.ENCODING_PCM_FLOAT)
            if (minBuf <= 0) return@launch

            val track = runCatching {
                val b = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sr)
                            .setChannelMask(outMask)
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .build()
                    )
                    .setBufferSizeInBytes(max(minBuf * 2, 8192))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    b.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
                b.build()
            }.getOrNull() ?: return@launch

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return@launch
            }

            val totalFrames = buffer.frameCount
            val totalMs = buffer.durationMs
            val startFrame = ((startMs / 1000.0) * sr).toInt().coerceIn(0, max(0, totalFrames - 1))
            var cursorFrame = startFrame
            val chunkFrames = 1024

            _playbackState.value = PlaybackState(
                isPlaying = true,
                positionMs = startMs,
                totalDurationMs = totalMs,
                activeVersionLabel = versionLabel
            )

            try {
                track.play()
                while (isActive && cursorFrame < totalFrames) {
                    val framesToWrite = min(chunkFrames, totalFrames - cursorFrame)
                    val sampleOffset = cursorFrame * channels
                    val sampleCount = framesToWrite * channels
                    track.write(buffer.samples, sampleOffset, sampleCount, AudioTrack.WRITE_BLOCKING)

                    // Update live playback meters
                    var pkL = 0f; var pkR = 0f; var sqL = 0.0; var sqR = 0.0
                    for (f in 0 until framesToWrite) {
                        val l = buffer.samples[sampleOffset + f * channels]
                        val r = if (channels == 2) buffer.samples[sampleOffset + f * channels + 1] else l
                        pkL = max(pkL, abs(l))
                        pkR = max(pkR, abs(r))
                        sqL += l * l
                        sqR += r * r
                    }
                    val rmsL = sqrt(sqL / framesToWrite).toFloat()
                    val rmsR = sqrt(sqR / framesToWrite).toFloat()
                    val slice = buffer.samples.copyOfRange(sampleOffset, sampleOffset + sampleCount)
                    val spectrum = FftAnalyzer.computeSpectrumBands(slice, slice.size, 48)
                    val posMs = (cursorFrame * 1000L) / sr
                    _playbackState.value = PlaybackState(true, posMs, totalMs, versionLabel)
                    _playbackMeters.value = _playbackMeters.value.copy(
                        peakLeftDb = linToDb(pkL),
                        peakRightDb = linToDb(pkR),
                        rmsLeftDb = linToDb(rmsL),
                        rmsRightDb = linToDb(rmsR),
                        truePeakDb = linToDb(max(pkL, pkR)),
                        lufsMomentary = linToDb((rmsL + rmsR) * 0.5f) - 0.7f,
                        clippingDetected = max(pkL, pkR) >= 0.992f,
                        spectrumBands = spectrum
                    )
                    cursorFrame += framesToWrite
                }
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
                _playbackState.value = PlaybackState(false, 0L, totalMs, versionLabel)
            }
        }
    }

    fun stopPlayback() {
        playJob?.cancel()
        playJob = null
        _playbackState.value = _playbackState.value.copy(isPlaying = false)
    }

    private fun selectPlayableTracks(tracks: List<TrackModel>): List<TrackModel> {
        val anySolo = tracks.any { it.isSolo }
        return if (anySolo) {
            tracks.filter { it.isSolo && !it.isMuted }
        } else {
            tracks.filter { !it.isMuted }
        }
    }

    private fun applyNonDestructiveClipEdits(
        buffer: AudioBufferData,
        track: TrackModel,
        sr: Int
    ): AudioBufferData {
        val startFrame = ((track.trimStartMs / 1000.0) * sr).toInt().coerceIn(0, max(0, buffer.frameCount - 1))
        val rawEndFrame = if (track.trimEndMs > track.trimStartMs) {
            ((track.trimEndMs / 1000.0) * sr).toInt().coerceIn(startFrame + 1, buffer.frameCount)
        } else {
            buffer.frameCount
        }
        val ch = buffer.channels
        var slice = buffer.samples.copyOfRange(startFrame * ch, rawEndFrame * ch)

        // Optional Time-Stretch & Pitch Shift on mono/stereo
        if (abs(track.timeStretchRatio - 1f) > 0.02f || abs(track.pitchShiftSemitones) > 0.05f) {
            if (ch == 1) {
                if (abs(track.timeStretchRatio - 1f) > 0.02f) {
                    slice = EffectsAndMasteringDsp.timeStretchArray(slice, track.timeStretchRatio)
                }
                if (abs(track.pitchShiftSemitones) > 0.05f) {
                    slice = EffectsAndMasteringDsp.pitchShiftArray(slice, sr, track.pitchShiftSemitones)
                }
            } else {
                var l = FloatArray(slice.size / 2) { slice[it * 2] }
                var r = FloatArray(slice.size / 2) { slice[it * 2 + 1] }
                if (abs(track.timeStretchRatio - 1f) > 0.02f) {
                    l = EffectsAndMasteringDsp.timeStretchArray(l, track.timeStretchRatio)
                    r = EffectsAndMasteringDsp.timeStretchArray(r, track.timeStretchRatio)
                }
                if (abs(track.pitchShiftSemitones) > 0.05f) {
                    l = EffectsAndMasteringDsp.pitchShiftArray(l, sr, track.pitchShiftSemitones)
                    r = EffectsAndMasteringDsp.pitchShiftArray(r, sr, track.pitchShiftSemitones)
                }
                val len = min(l.size, r.size)
                slice = FloatArray(len * 2)
                for (i in 0 until len) {
                    slice[i * 2] = l[i]
                    slice[i * 2 + 1] = r[i]
                }
            }
        }

        val frames = slice.size / ch
        val fadeInFrames = ((track.fadeInMs / 1000.0) * sr).toInt().coerceIn(0, frames / 2)
        val fadeOutFrames = ((track.fadeOutMs / 1000.0) * sr).toInt().coerceIn(0, frames / 2)

        for (i in 0 until fadeInFrames) {
            val g = i.toFloat() / fadeInFrames.coerceAtLeast(1)
            for (c in 0 until ch) slice[i * ch + c] *= g
        }
        for (i in 0 until fadeOutFrames) {
            val g = i.toFloat() / fadeOutFrames.coerceAtLeast(1)
            val idx = frames - 1 - i
            for (c in 0 until ch) slice[idx * ch + c] *= g
        }

        // Track Volume Automation (linear interpolation across keyframes)
        if (track.volumeAutomation.size >= 2) {
            val pts = track.volumeAutomation.sortedBy { it.timeMs }
            for (f in 0 until frames) {
                val tMs = (f * 1000L) / sr
                val autoGain = interpolateAutomation(pts, tMs)
                for (c in 0 until ch) slice[f * ch + c] *= autoGain
            }
        }

        return AudioBufferData(slice, sr, ch, 32)
    }

    private fun interpolateAutomation(points: List<AutomationPoint>, timeMs: Long): Float {
        if (timeMs <= points.first().timeMs) return points.first().value
        if (timeMs >= points.last().timeMs) return points.last().value
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            if (timeMs in a.timeMs..b.timeMs) {
                val span = (b.timeMs - a.timeMs).coerceAtLeast(1L).toFloat()
                val t = (timeMs - a.timeMs) / span
                return a.value + (b.value - a.value) * t
            }
        }
        return 1f
    }

    private fun linToDb(v: Float): Float = if (v <= 1e-6f) -60f else (20f * log10(v)).coerceIn(-60f, 6f)
}
