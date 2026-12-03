package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.*
import com.example.audio.dsp.*
import com.example.audio.engine.*
import com.example.audio.model.*
import com.example.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface StudioStatusBanner {
    data object None : StudioStatusBanner
    data class Info(val message: String) : StudioStatusBanner
    data class Processing(val message: String) : StudioStatusBanner
    data class Error(val message: String) : StudioStatusBanner
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val database = StudioDatabase.getInstance(appContext)
    private val repository = ProjectRepository(appContext, database.studioDao())
    private val preferences = StudioPreferences(appContext)
    val deviceManager = AudioDeviceManager(appContext)
    val recordingEngine = RecordingEngine(appContext, deviceManager, repository.recoveryDir)
    val multitrackEngine = MultitrackAudioEngine()
    private val aiAdvisor: AiStudioAdvisor = LocalPlaceholderAiAdvisor()

    val userSettings: StateFlow<StudioUserSettings> = preferences.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        StudioUserSettings()
    )

    val allProjects: StateFlow<List<StudioProject>> = repository.allProjects.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val userPresets: StateFlow<List<StudioPresetItem>> = repository.userPresets.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val factoryPresets: List<StudioPresetItem> = repository.getFactoryPresets()

    private val _currentProject = MutableStateFlow(
        StudioProject(
            id = UUID.randomUUID().toString(),
            name = "Session 01 • Studio Master"
        )
    )
    val currentProject: StateFlow<StudioProject> = _currentProject.asStateFlow()

    private val _selectedTrackId = MutableStateFlow<String?>(null)
    val selectedTrackId: StateFlow<String?> = _selectedTrackId.asStateFlow()

    val selectedTrack: StateFlow<TrackModel?> = combine(_currentProject, _selectedTrackId) { proj, id ->
        proj.tracks.firstOrNull { it.id == id } ?: proj.tracks.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val snapshots: StateFlow<List<ProjectVersionSnapshot>> = _currentProject
        .flatMapLatest { proj -> repository.observeSnapshots(proj.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _formatConfig = MutableStateFlow(AudioFormatConfig())
    val formatConfig: StateFlow<AudioFormatConfig> = _formatConfig.asStateFlow()

    private val _analysisMap = MutableStateFlow<Map<String, AudioAnalysisReport>>(emptyMap())
    val analysisMap: StateFlow<Map<String, AudioAnalysisReport>> = _analysisMap.asStateFlow()

    private val _masterAnalysis = MutableStateFlow<AudioAnalysisReport?>(null)
    val masterAnalysis: StateFlow<AudioAnalysisReport?> = _masterAnalysis.asStateFlow()

    private val _oneClickBundle = MutableStateFlow<OneClickResultBundle?>(null)
    val oneClickBundle: StateFlow<OneClickResultBundle?> = _oneClickBundle.asStateFlow()

    private val _smartMixReport = MutableStateFlow<AiAdvisoryReport?>(null)
    val smartMixReport: StateFlow<AiAdvisoryReport?> = _smartMixReport.asStateFlow()

    private val _referenceComparison = MutableStateFlow<ReferenceComparisonResult?>(null)
    val referenceComparison: StateFlow<ReferenceComparisonResult?> = _referenceComparison.asStateFlow()

    private val _statusBanner = MutableStateFlow<StudioStatusBanner>(StudioStatusBanner.None)
    val statusBanner: StateFlow<StudioStatusBanner> = _statusBanner.asStateFlow()

    private val _lastExportedFile = MutableStateFlow<File?>(null)
    val lastExportedFile: StateFlow<File?> = _lastExportedFile.asStateFlow()

    // Non-destructive Undo / Redo Stacks
    private val undoStack = ArrayDeque<StudioProject>()
    private val redoStack = ArrayDeque<StudioProject>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    init {
        viewModelScope.launch {
            val savedProjects = repository.allProjects.first()
            if (savedProjects.isNotEmpty()) {
                val latest = savedProjects.first()
                _currentProject.value = latest
                _selectedTrackId.value = latest.tracks.firstOrNull()?.id
                reanalyzeProject(latest)
            } else {
                val initial = repository.createNewProject("Session 01 • Studio Master")
                _currentProject.value = initial
            }
        }
        viewModelScope.launch {
            userSettings.collect { s ->
                _formatConfig.update { cfg ->
                    cfg.copy(
                        sampleRate = SampleRateOption.entries.firstOrNull { it.hz == s.defaultSampleRateHz } ?: SampleRateOption.SR_48000,
                        bitDepth = BitDepth.entries.firstOrNull { it.bits == s.defaultBitDepthBits } ?: BitDepth.FLOAT_32,
                        countdownSeconds = s.defaultCountdownSeconds,
                        inputGainDb = s.defaultInputGainDb
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        deviceManager.release()
        recordingEngine.stopRecording()
        recordingEngine.stopBackgroundNoiseMonitor()
        multitrackEngine.stopPlayback()
    }

    fun dismissBanner() {
        _statusBanner.value = StudioStatusBanner.None
    }

    fun updateFormatConfig(transform: (AudioFormatConfig) -> AudioFormatConfig) {
        _formatConfig.update(transform)
    }

    fun startNoiseMonitorIfPermitted() {
        if (_formatConfig.value.backgroundNoiseMonitor) {
            recordingEngine.startBackgroundNoiseMonitor(viewModelScope, _formatConfig.value)
        }
    }

    fun stopNoiseMonitor() {
        recordingEngine.stopBackgroundNoiseMonitor()
    }

    fun toggleRecording() {
        val currentState = recordingEngine.state.value
        if (currentState is RecordingState.Recording || currentState is RecordingState.Countdown) {
            recordingEngine.stopRecording()
        } else {
            val takeFile = File(repository.originalsDir, "take_${System.currentTimeMillis()}.wav")
            recordingEngine.startRecording(
                scope = viewModelScope,
                config = _formatConfig.value,
                outputFile = takeFile
            ) { savedFile, sr, ch, bits, durationMs ->
                viewModelScope.launch {
                    ingestAudioFileAsNewTrack(
                        file = savedFile,
                        trackTitle = "Take ${_currentProject.value.tracks.size + 1}",
                        durationMs = durationMs,
                        sampleRate = sr,
                        channels = ch
                    )
                }
            }
        }
    }

    fun recoverPendingTake() {
        val file = recordingEngine.hasRecoveryTake.value ?: return
        viewModelScope.launch {
            val dest = File(repository.originalsDir, "recovered_${System.currentTimeMillis()}.wav")
            withContext(Dispatchers.IO) {
                file.copyTo(dest, overwrite = true)
            }
            recordingEngine.clearRecoveryTake()
            val wav = withContext(Dispatchers.IO) { WavCodec.readWav(dest) }
            if (wav != null) {
                ingestAudioFileAsNewTrack(dest, "Recovered Take", wav.durationMs, wav.sampleRate, wav.channels)
                _statusBanner.value = StudioStatusBanner.Info("Recovered unsaved recording safely.")
            }
        }
    }

    fun discardRecoveryTake() {
        recordingEngine.clearRecoveryTake()
    }

    fun importAudioUri(uri: Uri, displayName: String? = null) {
        viewModelScope.launch {
            _statusBanner.value = StudioStatusBanner.Processing("Importing high-resolution audio...")
            val dest = File(repository.originalsDir, "import_${System.currentTimeMillis()}.wav")
            val decoded = MediaAudioCodec.importUriToWav(appContext, uri, dest)
            if (decoded != null) {
                val name = displayName?.substringBeforeLast('.')?.take(28)?.ifBlank { null }
                    ?: "Imported Audio ${_currentProject.value.tracks.size + 1}"
                ingestAudioFileAsNewTrack(dest, name, decoded.durationMs, decoded.sampleRate, decoded.channels)
                _statusBanner.value = StudioStatusBanner.Info("Imported $name (${decoded.sampleRate / 1000f} kHz) non-destructively.")
            } else {
                dest.delete()
                _statusBanner.value = StudioStatusBanner.Error("Could not decode selected audio format.")
            }
        }
    }

    private suspend fun ingestAudioFileAsNewTrack(
        file: File,
        trackTitle: String,
        durationMs: Long,
        sampleRate: Int,
        channels: Int
    ) {
        val wav = withContext(Dispatchers.IO) { WavCodec.readWav(file) } ?: return
        val peaks = withContext(Dispatchers.Default) {
            WavCodec.extractWaveformPeaks(wav.samples, wav.channels, 120)
        }
        val report = withContext(Dispatchers.Default) {
            FftAnalyzer.analyzeBuffer(wav.samples, wav.sampleRate, wav.channels)
        }
        val palette = listOf(0xFF22D3EE, 0xFFF5A623, 0xFF10B981, 0xFFA855F7, 0xFFF43F5E)
        val idx = _currentProject.value.tracks.size
        val newTrack = TrackModel(
            id = UUID.randomUUID().toString(),
            projectId = _currentProject.value.id,
            name = trackTitle,
            sourceFilePath = file.absolutePath,
            originalBackupPath = file.absolutePath,
            detectedSource = report.detectedSource,
            durationMs = wav.durationMs.coerceAtLeast(durationMs),
            trimEndMs = wav.durationMs.coerceAtLeast(durationMs),
            colorHex = palette[idx % palette.size],
            waveformPeaks = peaks,
            vocalSettings = VocalEnhancementSettings(enabled = report.isLikelyVocal),
            instrumentSettings = InstrumentEnhancementSettings(
                enabled = !report.isLikelyVocal,
                profile = report.suggestedInstrument ?: InstrumentProfile.ACOUSTIC_GUITAR
            )
        )
        _analysisMap.update { it + (newTrack.id to report) }
        commitProjectMutation(snapshotLabel = "Added $trackTitle") { proj ->
            proj.copy(
                sampleRateHz = sampleRate,
                tracks = proj.tracks + newTrack
            )
        }
        _selectedTrackId.value = newTrack.id
        recomputeMasterAnalysis()
    }

    fun selectTrack(trackId: String) {
        _selectedTrackId.value = trackId
    }

    fun updateTrack(trackId: String, label: String? = null, transform: (TrackModel) -> TrackModel) {
        commitProjectMutation(snapshotLabel = label) { proj ->
            proj.copy(
                tracks = proj.tracks.map { if (it.id == trackId) transform(it) else it }
            )
        }
    }

    fun duplicateTrack(trackId: String) {
        val src = _currentProject.value.tracks.firstOrNull { it.id == trackId } ?: return
        val dup = src.copy(
            id = UUID.randomUUID().toString(),
            name = "${src.name} (Dup)"
        )
        _analysisMap.value[src.id]?.let { rep ->
            _analysisMap.update { it + (dup.id to rep) }
        }
        commitProjectMutation(snapshotLabel = "Duplicated ${src.name}") { proj ->
            proj.copy(tracks = proj.tracks + dup)
        }
        _selectedTrackId.value = dup.id
    }

    fun splitTrackAtMidpoint(trackId: String) {
        val src = _currentProject.value.tracks.firstOrNull { it.id == trackId } ?: return
        val effectiveEnd = if (src.trimEndMs > src.trimStartMs) src.trimEndMs else src.durationMs
        val mid = (src.trimStartMs + effectiveEnd) / 2L
        if (mid <= src.trimStartMs + 200L) return
        val firstHalf = src.copy(trimEndMs = mid, fadeOutMs = 25L)
        val secondHalf = src.copy(
            id = UUID.randomUUID().toString(),
            name = "${src.name} • Part 2",
            trimStartMs = mid,
            trimEndMs = effectiveEnd,
            timelineOffsetMs = src.timelineOffsetMs + (mid - src.trimStartMs),
            fadeInMs = 25L
        )
        commitProjectMutation(snapshotLabel = "Split ${src.name}") { proj ->
            val updated = proj.tracks.flatMap { if (it.id == trackId) listOf(firstHalf, secondHalf) else listOf(it) }
            proj.copy(tracks = updated)
        }
    }

    fun removeTrack(trackId: String) {
        commitProjectMutation(snapshotLabel = "Removed track") { proj ->
            proj.copy(tracks = proj.tracks.filterNot { it.id == trackId })
        }
    }

    fun updateMastering(transform: (MasteringSettings) -> MasteringSettings) {
        commitProjectMutation { proj ->
            proj.copy(mastering = transform(proj.mastering))
        }
        recomputeMasterAnalysis()
    }

    fun runOneClickMakeItProfessional() {
        val track = selectedTrack.value ?: run {
            _statusBanner.value = StudioStatusBanner.Error("Record or import a track first.")
            return
        }
        viewModelScope.launch {
            _statusBanner.value = StudioStatusBanner.Processing("Analyzing acoustic profile, noise floor & dynamics...")
            val analysis = _analysisMap.value[track.id] ?: run {
                val wav = withContext(Dispatchers.IO) { WavCodec.readWav(File(track.sourceFilePath)) }
                if (wav != null) FftAnalyzer.analyzeBuffer(wav.samples, wav.sampleRate, wav.channels)
                else FftAnalyzer.analyzeBuffer(FloatArray(0), 48000, 1)
            }
            _analysisMap.update { it + (track.id to analysis) }
            val (nat, prem, ult) = withContext(Dispatchers.Default) {
                StudioAiDspEngine.buildOneClickVersions(track, analysis)
            }
            val advisory = aiAdvisor.generateOneClickSummary(analysis, OneClickTier.PREMIUM_STUDIO)
            _oneClickBundle.value = OneClickResultBundle(nat, prem, ult, advisory)
            applyOneClickTier(OneClickTier.PREMIUM_STUDIO)
            _statusBanner.value = StudioStatusBanner.Info("MAKE IT PROFESSIONAL complete — compare Natural, Premium & Ultra Studio.")
        }
    }

    fun applyOneClickTier(tier: OneClickTier) {
        val bundle = _oneClickBundle.value ?: return
        val chosen = when (tier) {
            OneClickTier.NATURAL_STUDIO -> bundle.naturalTrack
            OneClickTier.PREMIUM_STUDIO -> bundle.premiumTrack
            OneClickTier.ULTRA_STUDIO -> bundle.ultraTrack
        }
        commitProjectMutation(snapshotLabel = "AI One-Click: ${tier.label}") { proj ->
            proj.copy(
                selectedOneClickTier = tier,
                tracks = proj.tracks.map { if (it.id == chosen.id) chosen else it },
                mastering = proj.mastering.copy(
                    enabled = tier != OneClickTier.NATURAL_STUDIO,
                    style = if (tier == OneClickTier.ULTRA_STUDIO) MasteringStyle.PREMIUM_POP else MasteringStyle.STREAMING
                )
            )
        }
    }

    fun auditionOneClickTier(tier: OneClickTier) {
        val bundle = _oneClickBundle.value ?: return
        val track = when (tier) {
            OneClickTier.NATURAL_STUDIO -> bundle.naturalTrack
            OneClickTier.PREMIUM_STUDIO -> bundle.premiumTrack
            OneClickTier.ULTRA_STUDIO -> bundle.ultraTrack
        }
        viewModelScope.launch {
            _statusBanner.value = StudioStatusBanner.Processing("Rendering ${tier.label} preview...")
            val buf = multitrackEngine.renderSingleTrackStereo(track, _currentProject.value.sampleRateHz)
            if (buf != null) {
                _statusBanner.value = StudioStatusBanner.None
                multitrackEngine.playBuffer(viewModelScope, buf, versionLabel = tier.label)
            } else {
                _statusBanner.value = StudioStatusBanner.Error("Audio source unavailable.")
            }
        }
    }

    fun runAiSmartMix(personality: MixPersonality) {
        val proj = _currentProject.value
        if (proj.tracks.isEmpty()) {
            _statusBanner.value = StudioStatusBanner.Error("Add at least one track before running AI Mix.")
            return
        }
        viewModelScope.launch {
            _statusBanner.value = StudioStatusBanner.Processing("AI Smart Mix balancing levels, EQ & masking...")
            val mixedTracks = withContext(Dispatchers.Default) {
                StudioAiDspEngine.applySmartMix(proj.tracks, personality, _analysisMap.value)
            }
            val report = aiAdvisor.generateSmartMixReport(mixedTracks, personality)
            _smartMixReport.value = report
            commitProjectMutation(snapshotLabel = "AI Mix (${personality.label})") { cur ->
                cur.copy(mixPersonality = personality, tracks = mixedTracks)
            }
            recomputeMasterAnalysis()
            _statusBanner.value = StudioStatusBanner.Info("Applied ${personality.label}. All faders & EQs remain customizable.")
        }
    }

    fun analyzeReferenceTrack(uri: Uri, refName: String) {
        viewModelScope.launch {
            _statusBanner.value = StudioStatusBanner.Processing("Analyzing reference spectral balance & loudness...")
            val tmp = File(appContext.cacheDir, "ref_analyze_${System.currentTimeMillis()}.wav")
            val refBuf = MediaAudioCodec.importUriToWav(appContext, uri, tmp)
            if (refBuf == null) {
                tmp.delete()
                _statusBanner.value = StudioStatusBanner.Error("Unable to decode reference track.")
                return@launch
            }
            val refReport = withContext(Dispatchers.Default) {
                FftAnalyzer.analyzeBuffer(refBuf.samples, refBuf.sampleRate, refBuf.channels)
            }
            tmp.delete()

            val mixBuf = multitrackEngine.renderProjectStereo(_currentProject.value, applyMasteringChain = true)
            val userReport = withContext(Dispatchers.Default) {
                FftAnalyzer.analyzeBuffer(mixBuf.samples, mixBuf.sampleRate, mixBuf.channels)
            }
            _masterAnalysis.value = userReport
            val advisory = aiAdvisor.generateReferenceMixAdvice(userReport, refReport, refName)
            _referenceComparison.value = ReferenceComparisonResult(
                referenceFileName = refName,
                userLufs = userReport.lufsIntegrated,
                refLufs = refReport.lufsIntegrated,
                userDynamicRangeDb = userReport.dynamicRangeDb,
                refDynamicRangeDb = refReport.dynamicRangeDb,
                lowDeltaDb = (userReport.lowEndEnergyRatio - refReport.lowEndEnergyRatio) * 18f,
                midDeltaDb = (userReport.midEnergyRatio - refReport.midEnergyRatio) * 18f,
                highDeltaDb = (userReport.highEnergyRatio - refReport.highEnergyRatio) * 18f,
                stereoWidthComparison = "User Phase Corr: ${String.format("%.2f", userReport.phaseCorrelation)} vs Ref: ${String.format("%.2f", refReport.phaseCorrelation)}",
                advisoryReport = advisory
            )
            _statusBanner.value = StudioStatusBanner.Info("Reference comparison ready.")
        }
    }

    fun playCurrentMix(applyMaster: Boolean = true) {
        if (multitrackEngine.playbackState.value.isPlaying) {
            multitrackEngine.stopPlayback()
            return
        }
        val proj = _currentProject.value
        if (proj.tracks.isEmpty()) {
            _statusBanner.value = StudioStatusBanner.Error("No tracks in session to play.")
            return
        }
        viewModelScope.launch {
            _statusBanner.value = StudioStatusBanner.Processing("Preparing real-time DSP playback...")
            val mix = multitrackEngine.renderProjectStereo(proj, applyMasteringChain = applyMaster)
            val report = withContext(Dispatchers.Default) {
                FftAnalyzer.analyzeBuffer(mix.samples, mix.sampleRate, mix.channels)
            }
            _masterAnalysis.value = report
            _statusBanner.value = StudioStatusBanner.None
            multitrackEngine.playBuffer(
                viewModelScope,
                mix,
                versionLabel = if (applyMaster) "Mastered Mix" else "Pre-Master Mix"
            )
        }
    }

    fun playOriginalRawSelectedTrack() {
        val track = selectedTrack.value ?: return
        viewModelScope.launch {
            val wav = withContext(Dispatchers.IO) { WavCodec.readWav(File(track.originalBackupPath)) } ?: return@launch
            multitrackEngine.playBuffer(viewModelScope, wav, versionLabel = "Original Untouched")
        }
    }

    fun stopPlayback() {
        multitrackEngine.stopPlayback()
    }

    fun exportProject(config: ExportConfig) {
        val proj = _currentProject.value
        if (proj.tracks.isEmpty()) {
            _statusBanner.value = StudioStatusBanner.Error("Nothing to export yet — record or import audio first.")
            return
        }
        viewModelScope.launch {
            _statusBanner.value = StudioStatusBanner.Processing("Rendering ${config.format.label}...")
            val safeName = proj.name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(24)
            val outFile = File(repository.exportsDir, "${safeName}_${System.currentTimeMillis()}.${config.format.extension}")
            val mix = multitrackEngine.renderProjectStereo(proj, applyMasteringChain = true)
            val res = MediaAudioCodec.exportAudio(mix, outFile, config)
            if (config.exportStems) {
                proj.tracks.forEachIndexed { idx, track ->
                    val stemBuf = multitrackEngine.renderSingleTrackStereo(track, config.sampleRate.hz)
                    if (stemBuf != null) {
                        val stemFile = File(repository.exportsDir, "${safeName}_stem${idx + 1}_${track.name.replace(" ", "_")}.${config.format.extension}")
                        MediaAudioCodec.exportAudio(stemBuf, stemFile, config)
                    }
                }
            }
            res.onSuccess { file ->
                _lastExportedFile.value = file
                _statusBanner.value = StudioStatusBanner.Info("Exported: ${file.name}" + if (config.exportStems) " + all stems" else "")
            }.onFailure { err ->
                _statusBanner.value = StudioStatusBanner.Error(err.localizedMessage ?: "Export failed")
            }
        }
    }

    fun shareFile(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Audio from Ultra Studio AI"))
        }.onFailure {
            _statusBanner.value = StudioStatusBanner.Error("Unable to open share sheet.")
        }
    }

    // Project Management
    fun createProject(name: String) {
        viewModelScope.launch {
            val s = userSettings.value
            val created = repository.createNewProject(
                name = name,
                sampleRateHz = s.defaultSampleRateHz,
                bitDepth = BitDepth.entries.firstOrNull { it.bits == s.defaultBitDepthBits } ?: BitDepth.FLOAT_32
            )
            openProject(created.id)
        }
    }

    fun openProject(projectId: String) {
        viewModelScope.launch {
            val loaded = repository.getProject(projectId) ?: return@launch
            undoStack.clear(); redoStack.clear()
            _canUndo.value = false; _canRedo.value = false
            _currentProject.value = loaded
            _selectedTrackId.value = loaded.tracks.firstOrNull()?.id
            reanalyzeProject(loaded)
        }
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            repository.renameProject(projectId, newName)
            if (_currentProject.value.id == projectId) {
                _currentProject.value = _currentProject.value.copy(name = newName.trim())
            }
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch {
            val dup = repository.duplicateProject(projectId)
            if (dup != null) _statusBanner.value = StudioStatusBanner.Info("Duplicated '${dup.name}'.")
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
        }
    }

    fun createManualSnapshot(label: String) {
        viewModelScope.launch {
            repository.saveProject(_currentProject.value, snapshotLabel = label.ifBlank { "Manual Checkpoint" })
            _statusBanner.value = StudioStatusBanner.Info("Saved version snapshot.")
        }
    }

    fun restoreSnapshot(snapshot: ProjectVersionSnapshot) {
        viewModelScope.launch {
            val restored = repository.restoreSnapshot(snapshot) ?: return@launch
            _currentProject.value = restored
            _selectedTrackId.value = restored.tracks.firstOrNull()?.id
            reanalyzeProject(restored)
            _statusBanner.value = StudioStatusBanner.Info("Restored snapshot: ${snapshot.label}")
        }
    }

    fun saveSelectedTrackAsPreset(name: String, category: String) {
        val track = selectedTrack.value ?: return
        viewModelScope.launch {
            repository.saveCustomPreset(name, category, "Custom DSP Chain (${track.detectedSource})", track)
            _statusBanner.value = StudioStatusBanner.Info("Saved preset '$name'.")
        }
    }

    fun applyPresetToSelectedTrack(preset: StudioPresetItem) {
        val target = selectedTrack.value ?: return
        val template = ProjectSerializer.trackFromJson(preset.serializedChainJson) ?: return
        updateTrack(target.id, label = "Applied ${preset.name}") { cur ->
            cur.copy(
                noiseSettings = template.noiseSettings,
                vocalSettings = template.vocalSettings,
                instrumentSettings = template.instrumentSettings,
                reverbSettings = template.reverbSettings,
                effectsRack = template.effectsRack,
                restorationSettings = template.restorationSettings
            )
        }
        _statusBanner.value = StudioStatusBanner.Info("Applied preset '${preset.name}'.")
    }

    fun deleteCustomPreset(id: String) {
        viewModelScope.launch { repository.deleteCustomPreset(id) }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.removeLast()
        redoStack.addLast(_currentProject.value)
        _currentProject.value = prev
        syncUndoFlags()
        viewModelScope.launch { repository.saveProject(prev, createAutoBackup = false) }
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val next = redoStack.removeLast()
        undoStack.addLast(_currentProject.value)
        _currentProject.value = next
        syncUndoFlags()
        viewModelScope.launch { repository.saveProject(next, createAutoBackup = false) }
    }

    fun updateUserSettings(transform: (StudioUserSettings) -> StudioUserSettings) {
        viewModelScope.launch {
            preferences.updateSettings(transform)
        }
    }

    private fun commitProjectMutation(
        snapshotLabel: String? = null,
        mutate: (StudioProject) -> StudioProject
    ) {
        val prev = _currentProject.value
        val next = mutate(prev).copy(updatedAtMs = System.currentTimeMillis())
        if (prev != next) {
            if (undoStack.size >= 25) undoStack.removeFirst()
            undoStack.addLast(prev)
            redoStack.clear()
            syncUndoFlags()
            _currentProject.value = next
            viewModelScope.launch {
                repository.saveProject(
                    next,
                    createAutoBackup = userSettings.value.autoBackupEnabled && snapshotLabel != null,
                    snapshotLabel = snapshotLabel
                )
            }
        }
    }

    private fun syncUndoFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun reanalyzeProject(project: StudioProject) {
        viewModelScope.launch {
            val map = mutableMapOf<String, AudioAnalysisReport>()
            withContext(Dispatchers.Default) {
                project.tracks.forEach { t ->
                    val wav = WavCodec.readWav(File(t.sourceFilePath))
                    if (wav != null) {
                        map[t.id] = FftAnalyzer.analyzeBuffer(wav.samples, wav.sampleRate, wav.channels)
                    }
                }
            }
            _analysisMap.value = map
            recomputeMasterAnalysis()
        }
    }

    private fun recomputeMasterAnalysis() {
        val proj = _currentProject.value
        if (proj.tracks.isEmpty()) {
            _masterAnalysis.value = null
            return
        }
        viewModelScope.launch {
            val mix = multitrackEngine.renderProjectStereo(proj, applyMasteringChain = true)
            val rep = withContext(Dispatchers.Default) {
                FftAnalyzer.analyzeBuffer(mix.samples, mix.sampleRate, mix.channels)
            }
            _masterAnalysis.value = rep
        }
    }
}
