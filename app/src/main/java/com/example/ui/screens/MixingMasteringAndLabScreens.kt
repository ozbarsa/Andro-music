package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.dsp.BiquadFilter
import com.example.audio.dsp.FftAnalyzer
import com.example.audio.dsp.StudioReverbProcessor
import com.example.audio.model.*
import com.example.ui.StudioViewModel
import com.example.ui.components.*
import com.example.ui.theme.*

@Composable
fun MixingScreen(viewModel: StudioViewModel) {
    val project by viewModel.currentProject.collectAsStateWithLifecycle()
    val selectedTrack by viewModel.selectedTrack.collectAsStateWithLifecycle()
    val smartMixReport by viewModel.smartMixReport.collectAsStateWithLifecycle()
    val playback by viewModel.multitrackEngine.playbackState.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("AI Mix & Console", "Studio Reverb", "Dynamics & EQ", "Time & Character")

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = activeTab,
            containerColor = StudioCharcoal,
            contentColor = StudioCyan,
            edgePadding = 12.dp
        ) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("mixing_tab_$idx")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeTab) {
                0 -> {
                    item {
                        StudioRackCard(accentBorder = StudioCyan.copy(alpha = 0.55f)) {
                            SectionHeader(
                                title = "AI Smart Mixing Engine",
                                subtitle = "Detects vocals vs instruments, resolves masking, balances levels & stereo depth",
                                badge = "${project.tracks.size} CH"
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MixPersonality.entries.forEach { personality ->
                                    Button(
                                        onClick = { viewModel.runAiSmartMix(personality) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (project.mixPersonality == personality) StudioAmber else StudioRackElevated,
                                            contentColor = if (project.mixPersonality == personality) StudioObsidian else TextPrimary
                                        ),
                                        modifier = Modifier.testTag("ai_mix_${personality.name.lowercase()}")
                                    ) {
                                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(personality.label)
                                    }
                                }
                            }
                            Button(
                                onClick = { viewModel.playCurrentMix(applyMaster = false) },
                                modifier = Modifier.fillMaxWidth().testTag("mixing_play_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (playback.isPlaying) StudioAmber else StudioEmerald,
                                    contentColor = StudioObsidian
                                )
                            ) {
                                Icon(if (playback.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (playback.isPlaying) "Stop Audition" else "Audition Pre-Master Mix")
                            }
                        }
                    }

                    if (smartMixReport != null) {
                        item { FirebaseAiNoticeBanner(report = smartMixReport!!) }
                    }

                    items(project.tracks, key = { it.id }) { track ->
                        val trackColor = Color(track.colorHex)
                        StudioRackCard(accentBorder = if (track.id == selectedTrack?.id) trackColor else StudioBorder) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.name, style = MaterialTheme.typography.titleMedium, color = trackColor)
                                    Text(track.detectedSource, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilterChip(
                                        selected = track.isMuted,
                                        onClick = { viewModel.updateTrack(track.id) { it.copy(isMuted = !it.isMuted) } },
                                        label = { Text("M") }
                                    )
                                    FilterChip(
                                        selected = track.isSolo,
                                        onClick = { viewModel.updateTrack(track.id) { it.copy(isSolo = !it.isSolo) } },
                                        label = { Text("S") }
                                    )
                                }
                            }
                            StudioParameterSlider(
                                label = "Channel Fader",
                                value = track.volume,
                                valueRange = 0f..1.6f,
                                valueFormatter = { "${(it * 100).toInt()}%" },
                                onValueChange = { v -> viewModel.updateTrack(track.id) { it.copy(volume = v) } }
                            )
                            StudioParameterSlider(
                                label = "Stereo Pan",
                                value = track.pan,
                                valueRange = -1f..1f,
                                valueFormatter = {
                                    when {
                                        it < -0.05f -> "L ${(-it * 100).toInt()}"
                                        it > 0.05f -> "R ${(it * 100).toInt()}"
                                        else -> "CENTER"
                                    }
                                },
                                onValueChange = { p -> viewModel.updateTrack(track.id) { it.copy(pan = p) } }
                            )
                        }
                    }
                }

                1 -> {
                    val track = selectedTrack
                    if (track == null) {
                        item { EmptyTrackNotice() }
                    } else {
                        item {
                            val rev = track.reverbSettings
                            StudioRackCard(accentBorder = StudioAmber.copy(alpha = 0.5f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SectionHeader(
                                        title = "Ultra Realistic Studio Reverb",
                                        subtitle = "8-Channel FDN Algorithmic + FFT IR Convolution",
                                        badge = rev.engineMode.label
                                    )
                                    Switch(
                                        checked = rev.enabled,
                                        onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(enabled = on)) } }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ReverbEngineMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = rev.engineMode == mode,
                                            onClick = { viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(engineMode = mode)) } },
                                            label = { Text(mode.label) }
                                        )
                                    }
                                }
                                Text("13 Acoustic Environments", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReverbEnvironment.entries.forEach { env ->
                                        FilterChip(
                                            selected = rev.environment == env,
                                            onClick = {
                                                val preset = StudioReverbProcessor.presetForEnvironment(env)
                                                    .copy(engineMode = rev.engineMode)
                                                viewModel.updateTrack(track.id, label = env.label) { it.copy(reverbSettings = preset) }
                                            },
                                            label = { Text(env.label) }
                                        )
                                    }
                                }
                                StudioParameterSlider("Wet / Dry Mix", rev.wetDryMix, 0f..0.75f) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(wetDryMix = v)) }
                                }
                                StudioParameterSlider("Room Size", rev.roomSize, 0.1f..1.0f) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(roomSize = v)) }
                                }
                                StudioParameterSlider("Decay Time", rev.decayTimeSec, 0.25f..5.0f, { "${String.format("%.2f", it)}s" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(decayTimeSec = v)) }
                                }
                                StudioParameterSlider("Pre-Delay", rev.preDelayMs, 0f..120f, { "${it.toInt()} ms" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(preDelayMs = v)) }
                                }
                                StudioParameterSlider("Early Reflections", rev.earlyReflections) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(earlyReflections = v)) }
                                }
                                StudioParameterSlider("Diffusion", rev.diffusion) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(diffusion = v)) }
                                }
                                StudioParameterSlider("Damping", rev.damping) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(damping = v)) }
                                }
                                StudioParameterSlider("Stereo Width", rev.width, 0f..1.5f) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(width = v)) }
                                }
                                StudioParameterSlider("HF Decay", rev.highFreqDecay) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(highFreqDecay = v)) }
                                }
                                StudioParameterSlider("LF Decay", rev.lowFreqDecay) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(lowFreqDecay = v)) }
                                }
                                StudioParameterSlider("Reverb Anti-Mud Low Cut", rev.reverbEqLowCutHz, 60f..500f, { "${it.toInt()} Hz" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(reverbSettings = rev.copy(reverbEqLowCutHz = v)) }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val track = selectedTrack
                    if (track == null) {
                        item { EmptyTrackNotice() }
                    } else {
                        val fx = track.effectsRack
                        item {
                            StudioRackCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SectionHeader("Equalization Suite", "Parametric, 3/7/10/31-Band, Dynamic & Linear Phase")
                                    Switch(checked = fx.eqEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(eqEnabled = on)) } })
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    EqMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = fx.eqMode == mode,
                                            onClick = { viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(eqMode = mode)) } },
                                            label = { Text(mode.label) }
                                        )
                                    }
                                }
                                StudioParameterSlider("High Pass Filter", fx.hpfHz, 20f..350f, { "${it.toInt()} Hz" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(hpfHz = v)) }
                                }
                                StudioParameterSlider("Low Pass Filter", fx.lpfHz, 4000f..20000f, { "${it.toInt()} Hz" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(lpfHz = v)) }
                                }
                                StudioParameterSlider("Resonance Suppression", fx.resonanceSuppression) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(resonanceSuppression = v)) }
                                }
                                fx.eqBandGainsDb.forEachIndexed { idx, gain ->
                                    val freq = BiquadFilter.TEN_BAND_FREQS[idx]
                                    val freqLabel = if (freq >= 1000f) "${(freq / 1000f).toInt()}k Hz" else "${freq.toInt()} Hz"
                                    StudioParameterSlider(freqLabel, gain, -12f..12f, { "${String.format("%+.1f", it)} dB" }) { g ->
                                        val nextBands = fx.eqBandGainsDb.toMutableList().also { it[idx] = g }
                                        viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(eqBandGainsDb = nextBands)) }
                                    }
                                }
                            }
                        }

                        item {
                            StudioRackCard {
                                SectionHeader("Dynamics Rack", "Compressor, Multiband, Limiter, Expander, Gate, Transient & De-Esser")
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Studio Compressor", style = MaterialTheme.typography.bodyLarge)
                                    Switch(checked = fx.compressorEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(compressorEnabled = on)) } })
                                }
                                StudioParameterSlider("Threshold", fx.compThresholdDb, -42f..-2f, { "${it.toInt()} dB" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(compThresholdDb = v)) }
                                }
                                StudioParameterSlider("Ratio", fx.compRatio, 1.2f..12f, { "${String.format("%.1f", it)}:1" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(compRatio = v)) }
                                }
                                StudioParameterSlider("Attack / Release", fx.compAttackMs, 1f..60f, { "${it.toInt()} ms" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(compAttackMs = v)) }
                                }
                                StudioParameterSlider("Makeup Gain", fx.compMakeupDb, 0f..12f, { "${String.format("%+.1f", it)} dB" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(compMakeupDb = v)) }
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("3-Band Multiband Comp", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = fx.multibandEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(multibandEnabled = on)) } })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Noise Gate", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = fx.noiseGateEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(noiseGateEnabled = on)) } })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Expander", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = fx.expanderEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(expanderEnabled = on)) } })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Transient Shaper", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = fx.transientShaperEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(transientShaperEnabled = on)) } })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Split-Band De-Esser", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = fx.deEsserEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(deEsserEnabled = on)) } })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Auto Gain Control (AGC)", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = fx.agcEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(agcEnabled = on)) } })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Brickwall Safety Limiter", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = fx.limiterEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(limiterEnabled = on)) } })
                                }
                            }
                        }
                    }
                }

                3 -> {
                    val track = selectedTrack
                    if (track == null) {
                        item { EmptyTrackNotice() }
                    } else {
                        val fx = track.effectsRack
                        item {
                            StudioRackCard {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    SectionHeader("Character & Harmonic Saturation", "Analog, Tape, Tube, Exciter, Overdrive, Bit Crusher, Imager")
                                    Switch(checked = fx.characterEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(characterEnabled = on)) } })
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CharacterType.entries.forEach { ct ->
                                        FilterChip(
                                            selected = fx.characterType == ct,
                                            onClick = { viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(characterType = ct)) } },
                                            label = { Text(ct.label) }
                                        )
                                    }
                                }
                                StudioParameterSlider("Drive / Warmth", fx.saturationDrive) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(saturationDrive = v)) }
                                }
                                StudioParameterSlider("Stereo Imager Width", fx.stereoWidth, 0.4f..1.8f, { "${(it * 100).toInt()}%" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(stereoWidth = v)) }
                                }
                            }
                        }
                        item {
                            StudioRackCard {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    SectionHeader("Delays & Modulation", "Slapback, Stereo, Ping Pong, Tape Echo, Chorus, Flanger, Phaser")
                                    Switch(checked = fx.delayEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(delayEnabled = on)) } })
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DelayType.entries.forEach { dt ->
                                        FilterChip(
                                            selected = fx.delayType == dt,
                                            onClick = { viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(delayType = dt)) } },
                                            label = { Text(dt.label) }
                                        )
                                    }
                                }
                                StudioParameterSlider("Delay Time", fx.delayTimeMs, 40f..800f, { "${it.toInt()} ms" }) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(delayTimeMs = v)) }
                                }
                                StudioParameterSlider("Delay Feedback", fx.delayFeedback, 0f..0.75f) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(delayFeedback = v)) }
                                }
                                StudioParameterSlider("Delay Mix", fx.delayMix, 0f..0.6f) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(delayMix = v)) }
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Modulation (Chorus / Flanger / Phaser)", style = MaterialTheme.typography.bodyLarge)
                                    Switch(checked = fx.modulationEnabled, onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(modulationEnabled = on)) } })
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ModulationType.entries.forEach { mt ->
                                        FilterChip(
                                            selected = fx.modulationType == mt,
                                            onClick = { viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(modulationType = mt)) } },
                                            label = { Text(mt.label) }
                                        )
                                    }
                                }
                                StudioParameterSlider("Modulation Mix", fx.modulationMix, 0f..0.6f) { v ->
                                    viewModel.updateTrack(track.id) { it.copy(effectsRack = fx.copy(modulationMix = v)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MasteringScreen(viewModel: StudioViewModel) {
    val project by viewModel.currentProject.collectAsStateWithLifecycle()
    val masterAnalysis by viewModel.masterAnalysis.collectAsStateWithLifecycle()
    val refComparison by viewModel.referenceComparison.collectAsStateWithLifecycle()
    val playback by viewModel.multitrackEngine.playbackState.collectAsStateWithLifecycle()
    val master = project.mastering

    val refLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.analyzeReferenceTrack(uri, uri.lastPathSegment ?: "Reference Song")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            StudioRackCard(accentBorder = StudioAmber.copy(alpha = 0.6f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(
                        title = "AI Mastering Suite",
                        subtitle = "Platform-calibrated loudness, multiband, stereo image & true peak limiter",
                        badge = master.platformTarget.label.substringBefore(" ")
                    )
                    Switch(
                        checked = master.enabled,
                        onCheckedChange = { on -> viewModel.updateMastering { it.copy(enabled = on) } }
                    )
                }

                Button(
                    onClick = { viewModel.playCurrentMix(applyMaster = true) },
                    modifier = Modifier.fillMaxWidth().testTag("mastering_play_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (playback.isPlaying) StudioAmber else StudioEmerald,
                        contentColor = StudioObsidian
                    )
                ) {
                    Icon(if (playback.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (playback.isPlaying) "Stop Master Preview" else "Audition Mastered Output", fontWeight = FontWeight.Bold)
                }

                Text("Distribution Platform Loudness Profile", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StreamingPlatformTarget.entries.forEach { target ->
                        FilterChip(
                            selected = master.platformTarget == target,
                            onClick = {
                                viewModel.updateMastering {
                                    it.copy(
                                        platformTarget = target,
                                        targetLufs = target.targetLufs,
                                        truePeakCeilingDb = target.truePeakCeilingDb
                                    )
                                }
                            },
                            label = { Text(target.label) }
                        )
                    }
                }

                Text("Mastering Style (10)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MasteringStyle.entries.forEach { st ->
                        FilterChip(
                            selected = master.style == st,
                            onClick = { viewModel.updateMastering { it.copy(style = st) } },
                            label = { Text(st.label) }
                        )
                    }
                }

                StudioParameterSlider("Target Integrated Loudness", master.targetLufs, -24f..-6f, { "${String.format("%.1f", it)} LUFS" }) { v ->
                    viewModel.updateMastering { it.copy(targetLufs = v) }
                }
                StudioParameterSlider("True Peak Limiter Ceiling", master.truePeakCeilingDb, -3.0f..-0.1f, { "${String.format("%.1f", it)} dBTP" }) { v ->
                    viewModel.updateMastering { it.copy(truePeakCeilingDb = v) }
                }
                StudioParameterSlider("Master Low EQ", master.masterEqLowDb, -6f..6f, { "${String.format("%+.1f", it)} dB" }) { v ->
                    viewModel.updateMastering { it.copy(masterEqLowDb = v) }
                }
                StudioParameterSlider("Master Mid EQ", master.masterEqMidDb, -6f..6f, { "${String.format("%+.1f", it)} dB" }) { v ->
                    viewModel.updateMastering { it.copy(masterEqMidDb = v) }
                }
                StudioParameterSlider("Master High / Air EQ", master.masterEqHighDb, -6f..6f, { "${String.format("%+.1f", it)} dB" }) { v ->
                    viewModel.updateMastering { it.copy(masterEqHighDb = v) }
                }
                StudioParameterSlider("Multiband Glue", master.multibandCompAmount) { v ->
                    viewModel.updateMastering { it.copy(multibandCompAmount = v) }
                }
                StudioParameterSlider("Stereo Enhancement", master.stereoEnhancement, 0f..0.7f) { v ->
                    viewModel.updateMastering { it.copy(stereoEnhancement = v) }
                }
                StudioParameterSlider("Analog Saturation & Exciter", master.analogSaturation, 0f..0.6f) { v ->
                    viewModel.updateMastering { it.copy(analogSaturation = v, harmonicExciter = v) }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Mono Compatibility Check", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = master.monoCheckEnabled,
                        onCheckedChange = { on -> viewModel.updateMastering { it.copy(monoCheckEnabled = on) } }
                    )
                }
            }
        }

        // Professional Audio Analysis Lab
        item {
            StudioRackCard(accentBorder = StudioCyan.copy(alpha = 0.55f)) {
                SectionHeader(
                    title = "Professional Audio Analysis Lab",
                    subtitle = "ITU-R BS.1770 LUFS, True Peak, FFT Spectrum, Spectrogram & Vectorscope",
                    badge = "LAB"
                )
                val rep = masterAnalysis
                if (rep == null) {
                    Text(
                        "Add a track or press Audition Mastered Output to inspect live FFT spectrum, spectrogram, LUFS & phase correlation.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    SegmentedVuMeter(meters = FftAnalyzer.toMeterReading(rep))
                    Text("FFT Spectrum Analyzer (20 Hz – 20 kHz)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    FftSpectrumCanvas(bands = rep.spectrumBands)
                    Text("Time-Frequency Spectrogram", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    SpectrogramCanvas(frames = rep.spectrogramFrames)
                    VectorscopeCanvas(points = rep.vectorscopePoints, phaseCorrelation = rep.phaseCorrelation)
                }
            }
        }

        // AI Reference Mixing
        item {
            StudioRackCard {
                SectionHeader(
                    title = "AI Reference Mixing",
                    subtitle = "Compare frequency balance, loudness & stereo width against a reference track without copying audio",
                    badge = "REFERENCE"
                )
                OutlinedButton(
                    onClick = { refLauncher.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth().testTag("import_reference_button")
                ) {
                    Icon(Icons.Rounded.CompareArrows, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import Reference Track")
                }
                val ref = refComparison
                if (ref != null) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("User LUFS: ${String.format("%.1f", ref.userLufs)}", style = StudioMonoStyle, color = StudioCyan)
                        Text("Ref LUFS: ${String.format("%.1f", ref.refLufs)}", style = StudioMonoStyle, color = StudioAmber)
                    }
                    Text(ref.stereoWidthComparison, style = StudioMonoStyle, color = TextSecondary)
                    FirebaseAiNoticeBanner(report = ref.advisoryReport)
                }
            }
        }
    }
}

@Composable
private fun EmptyTrackNotice() {
    StudioRackCard {
        Text(
            "No active track selected. Record or import audio in Studio first.",
            style = MaterialTheme.typography.bodyLarge,
            color = TextSecondary
        )
    }
}
