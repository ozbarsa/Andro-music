package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.model.*
import com.example.ui.StudioViewModel
import com.example.ui.components.SectionHeader
import com.example.ui.components.StudioParameterSlider
import com.example.ui.components.StudioRackCard
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ProjectsScreen(
    viewModel: StudioViewModel,
    onOpenStudio: () -> Unit
) {
    val context = LocalContext.current
    val currentProject by viewModel.currentProject.collectAsStateWithLifecycle()
    val projects by viewModel.allProjects.collectAsStateWithLifecycle()
    val snapshots by viewModel.snapshots.collectAsStateWithLifecycle()
    val lastExport by viewModel.lastExportedFile.collectAsStateWithLifecycle()

    var newProjectName by remember { mutableStateOf("") }
    var renameText by remember(currentProject.id) { mutableStateOf(currentProject.name) }
    var snapshotLabel by remember { mutableStateOf("") }
    var exportConfig by remember { mutableStateOf(ExportConfig()) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importAudioUri(uri, uri.lastPathSegment)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            // High-Resolution Export & Stems
            StudioRackCard(accentBorder = StudioAmber.copy(alpha = 0.5f)) {
                SectionHeader(
                    title = "High-Resolution Export & Share",
                    subtitle = "16/24/32-bit Float WAV, AAC/M4A, MP3 stream & individual stems",
                    badge = exportConfig.format.extension.uppercase()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExportFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = exportConfig.format == fmt,
                            onClick = { exportConfig = exportConfig.copy(format = fmt) },
                            label = { Text(fmt.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(SampleRateOption.SR_44100, SampleRateOption.SR_48000, SampleRateOption.SR_96000).forEach { sr ->
                        FilterChip(
                            selected = exportConfig.sampleRate == sr,
                            onClick = { exportConfig = exportConfig.copy(sampleRate = sr) },
                            label = { Text(sr.label) }
                        )
                    }
                }
                if (exportConfig.format == ExportFormat.MP3_COMPAT || exportConfig.format == ExportFormat.M4A_AAC) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(128, 192, 256, 320).forEach { kbps ->
                            FilterChip(
                                selected = exportConfig.mp3BitrateKbps == kbps,
                                onClick = { exportConfig = exportConfig.copy(mp3BitrateKbps = kbps) },
                                label = { Text("$kbps kbps") }
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Export All Individual Stems", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = exportConfig.exportStems,
                        onCheckedChange = { exportConfig = exportConfig.copy(exportStems = it) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.exportProject(exportConfig) },
                        modifier = Modifier.weight(1f).testTag("export_audio_button")
                    ) {
                        Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Render Export")
                    }
                    OutlinedButton(
                        onClick = { lastExport?.let { viewModel.shareFile(context, it) } },
                        enabled = lastExport != null,
                        modifier = Modifier.weight(1f).testTag("share_export_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share File")
                    }
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth().testTag("projects_import_audio_btn")
                ) {
                    Text("Import Audio (WAV / AIFF / FLAC / MP3 / AAC / M4A)")
                }
            }
        }

        item {
            // Create & Rename Active Project
            StudioRackCard {
                SectionHeader("Active Session Management", "Offline-first Room database + automatic backups")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text("Rename Active Project") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { viewModel.renameProject(currentProject.id, renameText) },
                        modifier = Modifier.testTag("rename_project_button")
                    ) { Text("Save") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        label = { Text("New Project Title") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            viewModel.createProject(newProjectName.ifBlank { "Session ${projects.size + 1}" })
                            newProjectName = ""
                        },
                        modifier = Modifier.testTag("create_project_button")
                    ) { Text("Create") }
                }
            }
        }

        item {
            // Project Version History
            StudioRackCard {
                SectionHeader("Project Version History", "Automatic backups & manual restore checkpoints")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = snapshotLabel,
                        onValueChange = { snapshotLabel = it },
                        label = { Text("Checkpoint Label") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            viewModel.createManualSnapshot(snapshotLabel)
                            snapshotLabel = ""
                        },
                        modifier = Modifier.testTag("save_snapshot_button")
                    ) { Text("Snapshot") }
                }
                val fmt = remember { SimpleDateFormat("MMM dd HH:mm:ss", Locale.getDefault()) }
                snapshots.take(6).forEach { snap ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(snap.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${if (snap.isAutoBackup) "Auto Backup" else "Manual"} • ${fmt.format(Date(snap.createdAtMs))}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        TextButton(onClick = { viewModel.restoreSnapshot(snap) }) { Text("Restore") }
                    }
                }
            }
        }

        item {
            SectionHeader("Saved Offline Projects", "${projects.size} local sessions")
        }

        items(projects, key = { it.id }) { proj ->
            val isCurrent = proj.id == currentProject.id
            StudioRackCard(
                accentBorder = if (isCurrent) StudioCyan else StudioBorder,
                modifier = Modifier.clickable {
                    viewModel.openProject(proj.id)
                    onOpenStudio()
                }
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(proj.name, style = MaterialTheme.typography.titleMedium, color = if (isCurrent) StudioCyan else TextPrimary)
                        Text("${proj.tracks.size} tracks • ${proj.sampleRateHz / 1000f} kHz", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                    Row {
                        IconButton(onClick = { viewModel.duplicateProject(proj.id) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate Project")
                        }
                        if (projects.size > 1) {
                            IconButton(onClick = { viewModel.deleteProject(proj.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Project", tint = StudioCrimson)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PresetsScreen(viewModel: StudioViewModel) {
    val selectedTrack by viewModel.selectedTrack.collectAsStateWithLifecycle()
    val userPresets by viewModel.userPresets.collectAsStateWithLifecycle()
    val factoryPresets = viewModel.factoryPresets
    var customName by remember { mutableStateOf("") }
    var customCategory by remember { mutableStateOf("Vocal") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            StudioRackCard(accentBorder = StudioAmber.copy(alpha = 0.5f)) {
                SectionHeader(
                    title = "Save Current DSP Chain",
                    subtitle = selectedTrack?.let { "Capture EQ, Noise, Vocal/Instrument & Reverb from '${it.name}'" }
                        ?: "Select or record a track to save its processing chain"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("Preset Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            viewModel.saveSelectedTrackAsPreset(customName.ifBlank { "My Studio Chain" }, customCategory)
                            customName = ""
                        },
                        enabled = selectedTrack != null,
                        modifier = Modifier.testTag("save_custom_preset_button")
                    ) { Text("Save") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Vocal", "Instrument", "Broadcast", "Restoration").forEach { cat ->
                        FilterChip(
                            selected = customCategory == cat,
                            onClick = { customCategory = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }
        }

        if (userPresets.isNotEmpty()) {
            item { SectionHeader("Custom Studio Presets", "${userPresets.size} saved chains") }
            items(userPresets, key = { it.id }) { preset ->
                StudioRackCard {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.name, style = MaterialTheme.typography.titleMedium, color = StudioCyan)
                            Text("${preset.category} • ${preset.description}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                        Row {
                            Button(
                                onClick = { viewModel.applyPresetToSelectedTrack(preset) },
                                enabled = selectedTrack != null
                            ) { Text("Apply") }
                            IconButton(onClick = { viewModel.deleteCustomPreset(preset.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Preset", tint = StudioCrimson)
                            }
                        }
                    }
                }
            }
        }

        item { SectionHeader("Factory Pro Presets", "Engineered by Grammy-grade DSP curves") }
        items(factoryPresets, key = { it.id }) { preset ->
            StudioRackCard {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(preset.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(preset.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { viewModel.applyPresetToSelectedTrack(preset) },
                        enabled = selectedTrack != null,
                        modifier = Modifier.testTag("apply_preset_${preset.id}")
                    ) { Text("Load") }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: StudioViewModel) {
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val inputs by viewModel.deviceManager.inputDevices.collectAsStateWithLifecycle()
    val outputs by viewModel.deviceManager.outputDevices.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            StudioRackCard {
                SectionHeader("Audio Engine & Performance", "Low-latency AAudio/AudioTrack, memory & thermal optimization")
                Text("Default Sample Rate", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SampleRateOption.entries.forEach { sr ->
                        FilterChip(
                            selected = settings.defaultSampleRateHz == sr.hz,
                            onClick = { viewModel.updateUserSettings { it.copy(defaultSampleRateHz = sr.hz) } },
                            label = { Text(sr.label) }
                        )
                    }
                }
                Text("Default Bit Depth", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BitDepth.entries.forEach { bd ->
                        FilterChip(
                            selected = settings.defaultBitDepthBits == bd.bits,
                            onClick = { viewModel.updateUserSettings { it.copy(defaultBitDepthBits = bd.bits) } },
                            label = { Text(bd.label) }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Low-Latency Audio Path", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.lowLatencyAudioEnabled,
                        onCheckedChange = { on -> viewModel.updateUserSettings { it.copy(lowLatencyAudioEnabled = on) } }
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Automatic Clipping Safety Limiter", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.autoGainSafetyLimiter,
                        onCheckedChange = { on -> viewModel.updateUserSettings { it.copy(autoGainSafetyLimiter = on) } }
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Battery & Thermal Safe Mode", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.thermalSafeMode,
                        onCheckedChange = { on -> viewModel.updateUserSettings { it.copy(thermalSafeMode = on) } }
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Automatic Project Backups", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.autoBackupEnabled,
                        onCheckedChange = { on -> viewModel.updateUserSettings { it.copy(autoBackupEnabled = on) } }
                    )
                }
                StudioParameterSlider(
                    label = "Default Input Preamp Gain",
                    value = settings.defaultInputGainDb,
                    valueRange = -12f..18f,
                    valueFormatter = { "${String.format("%+.1f", it)} dB" },
                    onValueChange = { g -> viewModel.updateUserSettings { it.copy(defaultInputGainDb = g) } }
                )
            }
        }

        item {
            StudioRackCard(accentBorder = StudioAmber.copy(alpha = 0.5f)) {
                SectionHeader(
                    title = "Cloud AI & Cloud Backup Status",
                    subtitle = "Firebase setup was declined — offline storage & on-device DSP remain 100% active",
                    badge = "OFFLINE MODE"
                )
                Text(
                    "All recordings, multitrack sessions, presets, version snapshots, and real-time DSP effects run locally and offline. Cloud Gemini insights & Firestore cloud sync require enabling Firebase in AI Studio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        item {
            StudioRackCard {
                SectionHeader("Connected Audio Hardware", "Detected inputs & outputs")
                Text("Inputs (${inputs.size})", style = MaterialTheme.typography.labelSmall, color = StudioCyan)
                inputs.forEach { d ->
                    Text("• ${d.name} • ~${d.estimatedLatencyMs} ms", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text("Outputs (${outputs.size})", style = MaterialTheme.typography.labelSmall, color = StudioAmber)
                outputs.forEach { d ->
                    Text(
                        "• ${d.name} • ~${d.estimatedLatencyMs} ms" + if (d.hasLatencyWarning) " (Latency Warning)" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (d.hasLatencyWarning) StudioAmber else TextPrimary
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.deviceManager.refreshDevices() },
                    modifier = Modifier.fillMaxWidth().testTag("refresh_hardware_button")
                ) { Text("Rescan USB / Audio Interfaces") }
            }
        }
    }
}
