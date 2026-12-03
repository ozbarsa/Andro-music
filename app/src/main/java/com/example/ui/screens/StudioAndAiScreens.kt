package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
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
import com.example.ai.StudioAiDspEngine
import com.example.audio.model.*
import com.example.ui.StudioViewModel
import com.example.ui.components.*
import com.example.ui.theme.*

@Composable
fun StudioScreen(
    viewModel: StudioViewModel,
    onNavigate: (String) -> Unit
) {
    val project by viewModel.currentProject.collectAsStateWithLifecycle()
    val selectedTrack by viewModel.selectedTrack.collectAsStateWithLifecycle()
    val playback by viewModel.multitrackEngine.playbackState.collectAsStateWithLifecycle()
    val playbackMeters by viewModel.multitrackEngine.playbackMeters.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importAudioUri(uri, uri.lastPathSegment)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            // Transport & Undo/Redo Bar
            StudioRackCard {
                SectionHeader(
                    title = project.name,
                    subtitle = "${project.tracks.size} Tracks • Non-Destructive Multitrack DAW",
                    badge = if (playback.isPlaying) playback.activeVersionLabel else "${project.bpm} BPM"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { viewModel.playCurrentMix(applyMaster = true) },
                        modifier = Modifier.weight(1.3f).testTag("studio_play_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (playback.isPlaying) StudioAmber else StudioEmerald,
                            contentColor = StudioObsidian
                        )
                    ) {
                        Icon(
                            if (playback.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = "Play or Stop Master Mix"
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (playback.isPlaying) "Stop" else "Play Mix")
                    }
                    OutlinedButton(
                        onClick = { viewModel.playOriginalRawSelectedTrack() },
                        enabled = selectedTrack != null,
                        modifier = Modifier.weight(1f).testTag("studio_play_raw_button")
                    ) {
                        Text("Original")
                    }
                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = canUndo,
                        modifier = Modifier.testTag("studio_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                    }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = canRedo,
                        modifier = Modifier.testTag("studio_redo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                    }
                }
                if (playback.isPlaying) {
                    SegmentedVuMeter(meters = playbackMeters)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { onNavigate("record") },
                        modifier = Modifier.weight(1f).testTag("studio_add_record_btn")
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Record Track")
                    }
                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("audio/*")) },
                        modifier = Modifier.weight(1f).testTag("studio_import_btn")
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import Audio")
                    }
                }
            }
        }

        if (project.tracks.isEmpty()) {
            item {
                StudioRackCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(40.dp))
                        Text("Empty Multitrack Timeline", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Record a vocal or instrument take, or import WAV, MP3, M4A, AAC, or FLAC files to start mixing.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(project.tracks, key = { it.id }) { track ->
                val isSelected = track.id == selectedTrack?.id
                val trackColor = Color(track.colorHex)
                StudioRackCard(
                    accentBorder = if (isSelected) trackColor else StudioBorder,
                    modifier = Modifier.clickable { viewModel.selectTrack(track.id) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.name, style = MaterialTheme.typography.titleMedium, color = trackColor)
                            Text(
                                "${track.detectedSource} • ${(track.durationMs / 1000f)}s • Group: ${track.groupName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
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

                    val playFrac = if (playback.isPlaying && track.durationMs > 0) {
                        ((playback.positionMs - track.timelineOffsetMs).toFloat() / track.durationMs).coerceIn(0f, 1f)
                    } else -1f

                    WaveformCanvas(
                        peaks = track.waveformPeaks,
                        accentColor = trackColor,
                        fadeInFrac = if (track.durationMs > 0) track.fadeInMs.toFloat() / track.durationMs else 0f,
                        fadeOutFrac = if (track.durationMs > 0) track.fadeOutMs.toFloat() / track.durationMs else 0f,
                        playheadFrac = playFrac
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.duplicateTrack(track.id) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Duplicate") }
                        OutlinedButton(
                            onClick = { viewModel.splitTrackAtMidpoint(track.id) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Split") }
                        OutlinedButton(
                            onClick = { viewModel.removeTrack(track.id) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StudioCrimson)
                        ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Track") }
                    }
                }
            }
        }

        val active = selectedTrack
        if (active != null) {
            item {
                StudioRackCard(accentBorder = StudioCyan.copy(alpha = 0.5f)) {
                    SectionHeader(
                        title = "Clip Editor • ${active.name}",
                        subtitle = "Non-destructive Trim, Fades, Time Stretch, Pitch Shift, Loop & Automation",
                        badge = "NON-DESTRUCTIVE"
                    )
                    val maxDur = active.durationMs.coerceAtLeast(1000L).toFloat()
                    StudioParameterSlider(
                        label = "Trim Start",
                        value = active.trimStartMs.toFloat(),
                        valueRange = 0f..(maxDur * 0.8f),
                        valueFormatter = { "${(it / 1000f).let { s -> String.format("%.2f", s) }}s" },
                        onValueChange = { v ->
                            viewModel.updateTrack(active.id) { it.copy(trimStartMs = v.toLong()) }
                        }
                    )
                    StudioParameterSlider(
                        label = "Trim End",
                        value = (if (active.trimEndMs > 0L) active.trimEndMs else active.durationMs).toFloat(),
                        valueRange = (maxDur * 0.1f)..maxDur,
                        valueFormatter = { "${(it / 1000f).let { s -> String.format("%.2f", s) }}s" },
                        onValueChange = { v ->
                            viewModel.updateTrack(active.id) { it.copy(trimEndMs = v.toLong()) }
                        }
                    )
                    StudioParameterSlider(
                        label = "Timeline Offset (Sync)",
                        value = active.timelineOffsetMs.toFloat(),
                        valueRange = 0f..15000f,
                        valueFormatter = { "${it.toInt()} ms" },
                        onValueChange = { v ->
                            viewModel.updateTrack(active.id) { it.copy(timelineOffsetMs = v.toLong()) }
                        }
                    )
                    StudioParameterSlider(
                        label = "Fade In",
                        value = active.fadeInMs.toFloat(),
                        valueRange = 0f..3000f,
                        valueFormatter = { "${it.toInt()} ms" },
                        onValueChange = { v ->
                            viewModel.updateTrack(active.id) { it.copy(fadeInMs = v.toLong()) }
                        }
                    )
                    StudioParameterSlider(
                        label = "Fade Out",
                        value = active.fadeOutMs.toFloat(),
                        valueRange = 0f..4000f,
                        valueFormatter = { "${it.toInt()} ms" },
                        onValueChange = { v ->
                            viewModel.updateTrack(active.id) { it.copy(fadeOutMs = v.toLong()) }
                        }
                    )
                    StudioParameterSlider(
                        label = "Time Stretch",
                        value = active.timeStretchRatio,
                        valueRange = 0.6f..1.5f,
                        valueFormatter = { "${String.format("%.2f", it)}x" },
                        onValueChange = { v ->
                            viewModel.updateTrack(active.id) { it.copy(timeStretchRatio = v) }
                        }
                    )
                    StudioParameterSlider(
                        label = "Pitch Shift",
                        value = active.pitchShiftSemitones,
                        valueRange = -12f..12f,
                        valueFormatter = { "${String.format("%+.1f", it)} st" },
                        onValueChange = { v ->
                            viewModel.updateTrack(active.id) { it.copy(pitchShiftSemitones = v) }
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val mid = active.durationMs / 2L
                                val swell = listOf(
                                    AutomationPoint(0L, 0.45f),
                                    AutomationPoint(mid, 1.1f),
                                    AutomationPoint(active.durationMs, 0.85f)
                                )
                                viewModel.updateTrack(active.id, label = "Added Volume Automation") {
                                    it.copy(volumeAutomation = swell)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Auto Swell Curve") }
                        OutlinedButton(
                            onClick = {
                                viewModel.updateTrack(active.id) { it.copy(volumeAutomation = emptyList()) }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Clear Automation") }
                    }
                }
            }
        }
    }
}

@Composable
fun AiEnhanceScreen(
    viewModel: StudioViewModel
) {
    val selectedTrack by viewModel.selectedTrack.collectAsStateWithLifecycle()
    val oneClickBundle by viewModel.oneClickBundle.collectAsStateWithLifecycle()
    val project by viewModel.currentProject.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("One-Click AI", "Noise", "Vocal", "Instrument", "Restore")

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = activeTab,
            containerColor = StudioCharcoal,
            contentColor = StudioAmber,
            edgePadding = 12.dp
        ) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("ai_tab_$idx")
                )
            }
        }

        val track = selectedTrack
        if (track == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Record or import an audio track first to unlock AI Noise Removal, Vocal Suite, Instrument AI & Restoration.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeTab) {
                0 -> {
                    item {
                        StudioRackCard(accentBorder = StudioAmber) {
                            SectionHeader(
                                title = "AI One-Click Studio",
                                subtitle = "Analyzes source, removes noise & room reflections, balances EQ, compresses, adds studio depth & masters",
                                badge = track.detectedSource
                            )
                            Button(
                                onClick = { viewModel.runOneClickMakeItProfessional() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("make_it_professional_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioAmber,
                                    contentColor = StudioObsidian
                                )
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("MAKE IT PROFESSIONAL", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    val bundle = oneClickBundle
                    if (bundle != null) {
                        item {
                            FirebaseAiNoticeBanner(report = bundle.advisoryReport)
                        }
                        items(OneClickTier.entries) { tier ->
                            val isSelected = project.selectedOneClickTier == tier
                            StudioRackCard(accentBorder = if (isSelected) StudioCyan else StudioBorder) {
                                SectionHeader(
                                    title = tier.label,
                                    subtitle = tier.summary,
                                    badge = if (isSelected) "ACTIVE" else null
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = { viewModel.auditionOneClickTier(tier) },
                                        modifier = Modifier.weight(1f).testTag("audition_${tier.name.lowercase()}")
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Audition")
                                    }
                                    Button(
                                        onClick = { viewModel.applyOneClickTier(tier) },
                                        modifier = Modifier.weight(1f).testTag("apply_${tier.name.lowercase()}")
                                    ) {
                                        Text(if (isSelected) "Applied" else "Choose")
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        val ns = track.noiseSettings
                        StudioRackCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SectionHeader(
                                    title = "Ultra AI Noise Removal",
                                    subtitle = "Wind, HVAC, fan, hum, hiss, traffic, keyboard & room ambience"
                                )
                                Switch(
                                    checked = ns.enabled,
                                    onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(enabled = on)) } }
                                )
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NoiseRemovalMode.entries.forEach { m ->
                                    FilterChip(
                                        selected = ns.mode == m,
                                        onClick = { viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(mode = m)) } },
                                        label = { Text(m.label) }
                                    )
                                }
                            }
                            Text(ns.mode.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            StudioParameterSlider("Noise Removal Intensity", ns.intensity) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(intensity = v)) }
                            }
                            StudioParameterSlider("AI Speech Isolation", ns.speechIsolation) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(speechIsolation = v)) }
                            }
                            StudioParameterSlider("AI Vocal Isolation", ns.vocalIsolation) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(vocalIsolation = v)) }
                            }
                            StudioParameterSlider("AI Instrument Isolation", ns.instrumentIsolation) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(instrumentIsolation = v)) }
                            }
                            StudioParameterSlider("De-Reverb", ns.deReverb) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(deReverb = v)) }
                            }
                            StudioParameterSlider("De-Click & De-Crackle", ns.deClick) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(deClick = v, deCrackle = v)) }
                            }
                            StudioParameterSlider("De-Plosive & De-Rustle", ns.dePlosive) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(dePlosive = v, deRustle = v * 0.8f)) }
                            }
                            StudioParameterSlider("Transient Preservation", ns.transientPreservation) { v ->
                                viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(transientPreservation = v)) }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Electrical De-Hum (50/60 Hz Harmonics)", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = ns.deHum,
                                    onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(noiseSettings = ns.copy(deHum = on)) } }
                                )
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        val vs = track.vocalSettings
                        StudioRackCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SectionHeader("Ultra Vocal Enhancement", "14 pro presets + pitch, formant & harmony")
                                Switch(
                                    checked = vs.enabled,
                                    onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(enabled = on)) } }
                                )
                            }
                            Text("Vocal Presets (14)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VocalPreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = vs.preset == preset,
                                        onClick = {
                                            val updated = StudioAiDspEngine.applyVocalPresetValues(preset, vs)
                                            viewModel.updateTrack(track.id, label = preset.label) { it.copy(vocalSettings = updated) }
                                        },
                                        label = { Text(preset.label) }
                                    )
                                }
                            }
                            StudioParameterSlider("Clarity", vs.clarity) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(clarity = v)) } }
                            StudioParameterSlider("Presence", vs.presence) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(presence = v)) } }
                            StudioParameterSlider("Warmth & Body", vs.warmth) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(warmth = v, body = v)) } }
                            StudioParameterSlider("Brightness / Air", vs.brightness) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(brightness = v)) } }
                            StudioParameterSlider("De-Mud & Harshness Cut", vs.deMud) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(deMud = v, harshnessReduction = v * 0.85f)) } }
                            StudioParameterSlider("Sibilance & Breath Control", vs.sibilanceControl) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(sibilanceControl = v, breathControl = v * 0.7f)) } }
                            StudioParameterSlider("Automatic Vocal Leveling", vs.autoLeveling) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(autoLeveling = v)) } }
                            StudioParameterSlider("Natural Pitch Correction", vs.naturalPitchCorrection) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(naturalPitchCorrection = v)) } }
                            StudioParameterSlider("Pro Auto-Tune Strength", vs.autoTuneAmount) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(autoTuneAmount = v)) } }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                KeyScale.entries.forEach { ks ->
                                    FilterChip(
                                        selected = vs.keyScale == ks,
                                        onClick = { viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(keyScale = ks)) } },
                                        label = { Text(ks.label) }
                                    )
                                }
                            }
                            StudioParameterSlider("Vocal Doubling", vs.vocalDoubling) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(vocalDoubling = v)) } }
                            StudioParameterSlider("Vocal Harmonization", vs.harmonization) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(harmonization = v)) } }
                            StudioParameterSlider("Stereo Vocal Widening", vs.stereoWidening) { v -> viewModel.updateTrack(track.id) { it.copy(vocalSettings = vs.copy(stereoWidening = v)) } }
                        }
                    }
                }

                3 -> {
                    item {
                        val inst = track.instrumentSettings
                        StudioRackCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SectionHeader("Ultra Instrument Enhancement", "21 Acoustic, Western & Turkish/Middle Eastern Profiles")
                                Switch(
                                    checked = inst.enabled,
                                    onCheckedChange = { on -> viewModel.updateTrack(track.id) { it.copy(instrumentSettings = inst.copy(enabled = on)) } }
                                )
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                InstrumentProfile.entries.forEach { profile ->
                                    FilterChip(
                                        selected = inst.profile == profile,
                                        onClick = { viewModel.updateTrack(track.id, label = profile.label) { it.copy(instrumentSettings = inst.copy(enabled = true, profile = profile)) } },
                                        label = { Text(profile.label) }
                                    )
                                }
                            }
                            StudioParameterSlider("Tonal Balance", inst.tonalBalance) { v -> viewModel.updateTrack(track.id) { it.copy(instrumentSettings = inst.copy(tonalBalance = v)) } }
                            StudioParameterSlider("Harmonic Detail", inst.harmonicDetail) { v -> viewModel.updateTrack(track.id) { it.copy(instrumentSettings = inst.copy(harmonicDetail = v)) } }
                            StudioParameterSlider("Clarity & Presence", inst.clarity) { v -> viewModel.updateTrack(track.id) { it.copy(instrumentSettings = inst.copy(clarity = v, presence = v)) } }
                            StudioParameterSlider("Resonance Control", inst.resonanceControl) { v -> viewModel.updateTrack(track.id) { it.copy(instrumentSettings = inst.copy(resonanceControl = v)) } }
                            StudioParameterSlider("Dynamic Consistency", inst.dynamicConsistency) { v -> viewModel.updateTrack(track.id) { it.copy(instrumentSettings = inst.copy(dynamicConsistency = v)) } }
                            StudioParameterSlider("Stereo Position", inst.stereoPosition, -1f..1f, { "${(it * 100).toInt()}" }) { v ->
                                viewModel.updateTrack(track.id) { it.copy(instrumentSettings = inst.copy(stereoPosition = v)) }
                            }
                        }
                    }
                }

                4 -> {
                    item {
                        val rest = track.restorationSettings
                        StudioRackCard {
                            SectionHeader(
                                title = "AI Audio Restoration Lab",
                                subtitle = "Honest signal repair — reduces clipping, clicks, crackle & room reflections without inventing uncaptured detail",
                                badge = "RESTORE"
                            )
                            StudioParameterSlider("Soft De-Clipper", rest.repairClipping) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(repairClipping = v)) } }
                            StudioParameterSlider("De-Click", rest.removeClicks) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(removeClicks = v)) } }
                            StudioParameterSlider("De-Crackle", rest.repairCrackling) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(repairCrackling = v)) } }
                            StudioParameterSlider("Restore Muffled Audio", rest.restoreMuffled) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(restoreMuffled = v)) } }
                            StudioParameterSlider("Reduce Harshness", rest.reduceHarshness) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(reduceHarshness = v)) } }
                            StudioParameterSlider("Speech Intelligibility", rest.speechIntelligibility) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(speechIntelligibility = v)) } }
                            StudioParameterSlider("Reduce Room Reflections", rest.reduceRoomReflections) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(reduceRoomReflections = v)) } }
                            StudioParameterSlider("Volume Consistency", rest.repairVolumeConsistency) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(repairVolumeConsistency = v)) } }
                            StudioParameterSlider("Harmonic Detail Recovery", rest.harmonicDetailRecovery) { v -> viewModel.updateTrack(track.id) { it.copy(restorationSettings = rest.copy(harmonicDetailRecovery = v)) } }
                        }
                    }
                }
            }
        }
    }
}
