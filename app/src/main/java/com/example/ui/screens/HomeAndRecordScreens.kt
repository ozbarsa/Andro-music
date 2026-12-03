package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.engine.RecordingState
import com.example.audio.model.*
import com.example.ui.StudioViewModel
import com.example.ui.components.*
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun HomeScreen(
    viewModel: StudioViewModel,
    onNavigate: (String) -> Unit
) {
    val currentProject by viewModel.currentProject.collectAsStateWithLifecycle()
    val projects by viewModel.allProjects.collectAsStateWithLifecycle()
    val inputDevices by viewModel.deviceManager.inputDevices.collectAsStateWithLifecycle()
    val outputDevices by viewModel.deviceManager.outputDevices.collectAsStateWithLifecycle()
    val masterAnalysis by viewModel.masterAnalysis.collectAsStateWithLifecycle()
    val hasBtWarning = outputDevices.any { it.hasLatencyWarning }

    val context = LocalContext.current
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importAudioUri(uri, uri.lastPathSegment)
            onNavigate("studio")
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // Luxury Hero Console Banner
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, StudioBorder)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_hero),
                        contentDescription = "Ultra Studio AI Mixing Console",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        StudioObsidian.copy(alpha = 0.25f),
                                        StudioObsidian.copy(alpha = 0.92f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = StudioAmberDim
                        ) {
                            Text(
                                text = "ULTRA STUDIO AI • PRO MOBILE DAW",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "YOUR VOICE. YOUR INSTRUMENTS. YOUR STUDIO.",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Professional sound anywhere • ${currentProject.sampleRateHz / 1000f} kHz / ${currentProject.bitDepth.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        item {
            // Primary Launchpads
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { onNavigate("record") },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("home_record_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioCrimson,
                        contentColor = Color.White
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(Icons.Rounded.FiberManualRecord, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Record", style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = {
                        importLauncher.launch(arrayOf("audio/*"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("home_import_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioRackElevated,
                        contentColor = StudioCyan
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item {
            // One-Click Studio Callout
            StudioRackCard(accentBorder = StudioAmber.copy(alpha = 0.55f)) {
                SectionHeader(
                    title = "AI One-Click Studio",
                    subtitle = "Noise removal, vocal/instrument sculpting, studio reverb & mastering in one tap",
                    badge = "3 VERSIONS"
                )
                Button(
                    onClick = {
                        if (currentProject.tracks.isEmpty()) {
                            onNavigate("record")
                        } else {
                            viewModel.runOneClickMakeItProfessional()
                            onNavigate("ai_enhance")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("home_make_professional_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioAmber,
                        contentColor = StudioObsidian
                    )
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (currentProject.tracks.isEmpty()) "RECORD FIRST TAKE" else "MAKE IT PROFESSIONAL",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            // Active Session & Hardware Telemetry
            StudioRackCard {
                SectionHeader(
                    title = currentProject.name,
                    subtitle = "${currentProject.tracks.size} tracks • ${currentProject.bpm} BPM • ${currentProject.timeSigNumerator}/${currentProject.timeSigDenominator}",
                    badge = if (hasBtWarning) "BT LATENCY" else "HARDWARE OK"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeIn = inputDevices.firstOrNull()
                    AssistChip(
                        onClick = { onNavigate("record") },
                        label = {
                            Text(
                                activeIn?.name?.take(22) ?: "Built-in Mic",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    if (masterAnalysis != null) {
                        AssistChip(
                            onClick = { onNavigate("mastering") },
                            label = {
                                Text("${String.format("%.1f", masterAnalysis!!.lufsIntegrated)} LUFS")
                            },
                            leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onNavigate("studio") },
                        modifier = Modifier.weight(1f).testTag("home_open_studio_btn")
                    ) { Text("Multitrack") }
                    OutlinedButton(
                        onClick = { onNavigate("mixing") },
                        modifier = Modifier.weight(1f).testTag("home_open_mixing_btn")
                    ) { Text("Console") }
                    OutlinedButton(
                        onClick = { onNavigate("mastering") },
                        modifier = Modifier.weight(1f).testTag("home_open_mastering_btn")
                    ) { Text("Master") }
                }
            }
        }

        item {
            SectionHeader(
                title = "Recent Studio Sessions",
                subtitle = "Offline-first lossless WAV projects"
            )
        }

        items(projects.take(5), key = { it.id }) { proj ->
            val fmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }
            StudioRackCard(
                modifier = Modifier.clickable {
                    viewModel.openProject(proj.id)
                    onNavigate("studio")
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(proj.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${proj.tracks.size} tracks • ${proj.sampleRateHz / 1000f} kHz • ${fmt.format(Date(proj.updatedAtMs))}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Open project", tint = StudioCyan)
                }
            }
        }
    }
}

@Composable
fun RecordScreen(
    viewModel: StudioViewModel,
    onNavigateToStudio: () -> Unit
) {
    val context = LocalContext.current
    var hasRecordPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRecordPermission = granted
        if (granted) viewModel.startNoiseMonitorIfPermitted()
    }

    LaunchedEffect(hasRecordPermission) {
        if (hasRecordPermission) {
            viewModel.startNoiseMonitorIfPermitted()
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopNoiseMonitor() }
    }

    val recState by viewModel.recordingEngine.state.collectAsStateWithLifecycle()
    val liveMeters by viewModel.recordingEngine.liveMeters.collectAsStateWithLifecycle()
    val recoveryFile by viewModel.recordingEngine.hasRecoveryTake.collectAsStateWithLifecycle()
    val formatConfig by viewModel.formatConfig.collectAsStateWithLifecycle()
    val inputDevices by viewModel.deviceManager.inputDevices.collectAsStateWithLifecycle()
    val outputDevices by viewModel.deviceManager.outputDevices.collectAsStateWithLifecycle()
    val btWarning = outputDevices.any { it.hasLatencyWarning }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!hasRecordPermission) {
            item {
                StudioRackCard(accentBorder = StudioAmber) {
                    SectionHeader(
                        title = "Microphone Permission Required",
                        subtitle = "Grant audio capture permission to enable 32-bit studio recording and live hardware metering."
                    )
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.fillMaxWidth().testTag("grant_mic_permission_button")
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Enable Microphone Access")
                    }
                }
            }
        }

        if (recoveryFile != null) {
            item {
                StudioRackCard(accentBorder = StudioCyan) {
                    SectionHeader(
                        title = "Automatic Recording Recovery",
                        subtitle = "An interrupted recording session was safely recovered from disk."
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.recoverPendingTake() },
                            modifier = Modifier.weight(1f).testTag("recover_take_button")
                        ) { Text("Restore Take") }
                        OutlinedButton(
                            onClick = { viewModel.discardRecoveryTake() },
                            modifier = Modifier.weight(1f).testTag("discard_recovery_button")
                        ) { Text("Discard") }
                    }
                }
            }
        }

        if (btWarning) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = StudioAmberDim,
                    border = BorderStroke(1.dp, StudioAmber)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.BluetoothAudio, contentDescription = "Bluetooth latency warning", tint = StudioAmber)
                        Text(
                            text = "Bluetooth audio output detected (~145 ms latency). Use wired headphones or a USB audio interface for zero-lag real-time input monitoring.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                }
            }
        }

        item {
            // Live Meters, Waveform & FFT
            StudioRackCard {
                val activeRec = recState as? RecordingState.Recording
                val countdown = recState as? RecordingState.Countdown
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = when {
                                countdown != null -> "STARTING IN ${countdown.secondsLeft}..."
                                activeRec != null -> "REC • TAKE #${activeRec.currentTakeNumber}"
                                else -> "STUDIO INPUT READY"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (activeRec != null) StudioCrimson else StudioCyan
                        )
                        val ms = activeRec?.elapsedMs ?: 0L
                        val minStr = (ms / 60000L).toString().padStart(2, '0')
                        val secStr = ((ms / 1000L) % 60L).toString().padStart(2, '0')
                        val fracStr = ((ms % 1000L) / 10L).toString().padStart(2, '0')
                        Text(
                            text = "$minStr:$secStr.$fracStr",
                            style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = TextPrimary
                        )
                    }
                    if (activeRec?.silenceDetected == true) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = StudioAmberDim
                        ) {
                            Text(
                                text = "SILENCE",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                SegmentedVuMeter(meters = liveMeters)
                WaveformCanvas(
                    peaks = liveMeters.waveformSamples,
                    accentColor = if (activeRec != null) StudioCrimson else StudioCyan
                )
                FftSpectrumCanvas(bands = liveMeters.spectrumBands)

                // Big Record Transport Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isBusy = recState is RecordingState.Recording || recState is RecordingState.Countdown
                    Button(
                        onClick = {
                            if (!hasRecordPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.toggleRecording()
                            }
                        },
                        modifier = Modifier
                            .size(width = 220.dp, height = 60.dp)
                            .testTag("record_transport_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isBusy) StudioRackElevated else StudioCrimson,
                            contentColor = Color.White
                        ),
                        border = BorderStroke(2.dp, if (isBusy) StudioAmber else Color.White.copy(alpha = 0.25f))
                    ) {
                        Icon(
                            imageVector = if (isBusy) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                            contentDescription = if (isBusy) "Stop Recording" else "Start Recording",
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isBusy) "STOP & SAVE" else "RECORD TAKE",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                if (recState is RecordingState.Error) {
                    Text(
                        text = (recState as RecordingState.Error).message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioCrimson
                    )
                }
            }
        }

        item {
            // Hardware Input & Gain
            StudioRackCard {
                SectionHeader(
                    title = "Input Hardware & Preamp",
                    subtitle = "Internal mic, USB microphone, and external audio interfaces"
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    inputDevices.forEach { dev ->
                        val selected = formatConfig.selectedInputDeviceId == dev.id ||
                            (formatConfig.selectedInputDeviceId == null && dev == inputDevices.firstOrNull())
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.updateFormatConfig { it.copy(selectedInputDeviceId = dev.id) } },
                            label = { Text(dev.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
                StudioParameterSlider(
                    label = "Input Preamp Gain",
                    value = formatConfig.inputGainDb,
                    valueRange = -18f..24f,
                    valueFormatter = { "${String.format("%+.1f", it)} dB" },
                    onValueChange = { g -> viewModel.updateFormatConfig { it.copy(inputGainDb = g) } }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Real-Time Headphone Monitoring", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (btWarning) "Disabled recommended on Bluetooth" else "Low-latency direct foldback",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = formatConfig.monitoringEnabled,
                        onCheckedChange = { on -> viewModel.updateFormatConfig { it.copy(monitoringEnabled = on) } },
                        modifier = Modifier.testTag("monitor_toggle")
                    )
                }
            }
        }

        item {
            // Resolution, Bit Depth, Sample Rate, Channels
            StudioRackCard {
                SectionHeader(
                    title = "Resolution & Format",
                    subtitle = "Non-destructive untouched master saved to originals"
                )
                Text("Bit Depth", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BitDepth.entries.forEach { bd ->
                        FilterChip(
                            selected = formatConfig.bitDepth == bd,
                            onClick = { viewModel.updateFormatConfig { it.copy(bitDepth = bd) } },
                            label = { Text(bd.label) }
                        )
                    }
                }
                Text("Sample Rate", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SampleRateOption.entries.forEach { sr ->
                        FilterChip(
                            selected = formatConfig.sampleRate == sr,
                            onClick = { viewModel.updateFormatConfig { it.copy(sampleRate = sr) } },
                            label = { Text(sr.label) }
                        )
                    }
                }
                Text("Channels", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChannelMode.entries.forEach { ch ->
                        FilterChip(
                            selected = formatConfig.channelMode == ch,
                            onClick = { viewModel.updateFormatConfig { it.copy(channelMode = ch) } },
                            label = { Text(ch.label) }
                        )
                    }
                }
            }
        }

        item {
            // Metronome, Countdown, Punch-in, Loop, Silence
            StudioRackCard {
                SectionHeader(
                    title = "Transport, Metronome & Punch",
                    badge = "${formatConfig.bpm} BPM • ${formatConfig.timeSigNumerator}/${formatConfig.timeSigDenominator}"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Studio Metronome", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = formatConfig.metronomeEnabled,
                        onCheckedChange = { on -> viewModel.updateFormatConfig { it.copy(metronomeEnabled = on) } }
                    )
                }
                StudioParameterSlider(
                    label = "Tempo (BPM)",
                    value = formatConfig.bpm.toFloat(),
                    valueRange = 40f..220f,
                    valueFormatter = { "${it.toInt()} BPM" },
                    onValueChange = { b -> viewModel.updateFormatConfig { it.copy(bpm = b.toInt()) } }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 4, 5, 6, 7).forEach { num ->
                        FilterChip(
                            selected = formatConfig.timeSigNumerator == num,
                            onClick = { viewModel.updateFormatConfig { it.copy(timeSigNumerator = num) } },
                            label = { Text("$num/${formatConfig.timeSigDenominator}") }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 3, 5).forEach { sec ->
                        FilterChip(
                            selected = formatConfig.countdownSeconds == sec,
                            onClick = { viewModel.updateFormatConfig { it.copy(countdownSeconds = sec) } },
                            label = { Text(if (sec == 0) "No Count" else "${sec}s Count") }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Punch-In / Punch-Out Window", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = formatConfig.punchInEnabled,
                        onCheckedChange = { on -> viewModel.updateFormatConfig { it.copy(punchInEnabled = on) } }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Loop Recording Mode", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = formatConfig.loopRecordingEnabled,
                        onCheckedChange = { on -> viewModel.updateFormatConfig { it.copy(loopRecordingEnabled = on) } }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto Silence Detection", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = formatConfig.autoSilenceDetection,
                        onCheckedChange = { on -> viewModel.updateFormatConfig { it.copy(autoSilenceDetection = on) } }
                    )
                }
                OutlinedButton(
                    onClick = onNavigateToStudio,
                    modifier = Modifier.fillMaxWidth().testTag("record_to_studio_button")
                ) {
                    Text("Open Multitrack Studio")
                }
            }
        }
    }
}
