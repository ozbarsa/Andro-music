package com.example.data

import android.content.Context
import com.example.audio.model.BitDepth
import com.example.audio.model.InstrumentEnhancementSettings
import com.example.audio.model.InstrumentProfile
import com.example.audio.model.MasteringSettings
import com.example.audio.model.MasteringStyle
import com.example.audio.model.NoiseRemovalMode
import com.example.audio.model.NoiseRemovalSettings
import com.example.audio.model.ProjectVersionSnapshot
import com.example.audio.model.ReverbEnvironment
import com.example.audio.model.ReverbSettings
import com.example.audio.model.StudioPresetItem
import com.example.audio.model.StudioProject
import com.example.audio.model.TrackModel
import com.example.audio.model.VocalEnhancementSettings
import com.example.audio.model.VocalPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class ProjectRepository(
    private val context: Context,
    private val dao: StudioDao
) {
    val originalsDir: File by lazy {
        File(context.filesDir, "originals").apply { mkdirs() }
    }
    val projectsDir: File by lazy {
        File(context.filesDir, "projects").apply { mkdirs() }
    }
    val exportsDir: File by lazy {
        File(context.filesDir, "exports").apply { mkdirs() }
    }
    val recoveryDir: File by lazy {
        File(context.filesDir, "recovery").apply { mkdirs() }
    }

    val allProjects: Flow<List<StudioProject>> = dao.observeAllProjects().map { entities ->
        entities.mapNotNull { entity ->
            ProjectSerializer.fromJson(entity.serializedPayloadJson)
        }
    }

    val userPresets: Flow<List<StudioPresetItem>> = dao.observeUserPresets().map { entities ->
        entities.map { entity ->
            StudioPresetItem(
                id = entity.id,
                name = entity.name,
                category = entity.category,
                description = entity.description,
                isFactory = false,
                serializedChainJson = entity.serializedChainJson
            )
        }
    }

    fun observeSnapshots(projectId: String): Flow<List<ProjectVersionSnapshot>> =
        dao.observeSnapshotsForProject(projectId).map { list ->
            list.map {
                ProjectVersionSnapshot(
                    id = it.id,
                    projectId = it.projectId,
                    label = it.label,
                    createdAtMs = it.createdAtMs,
                    isAutoBackup = it.isAutoBackup,
                    serializedStateJson = it.serializedStateJson
                )
            }
        }

    suspend fun saveProject(
        project: StudioProject,
        createAutoBackup: Boolean = false,
        snapshotLabel: String? = null
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val updated = project.copy(updatedAtMs = now)
        val json = ProjectSerializer.toJson(updated)
        dao.upsertProject(
            ProjectEntity(
                id = updated.id,
                name = updated.name,
                bpm = updated.bpm,
                timeSigNumerator = updated.timeSigNumerator,
                timeSigDenominator = updated.timeSigDenominator,
                sampleRateHz = updated.sampleRateHz,
                bitDepthBits = updated.bitDepth.bits,
                createdAtMs = updated.createdAtMs,
                updatedAtMs = now,
                serializedPayloadJson = json
            )
        )
        if (createAutoBackup || snapshotLabel != null) {
            dao.insertSnapshot(
                ProjectSnapshotEntity(
                    id = UUID.randomUUID().toString(),
                    projectId = updated.id,
                    label = snapshotLabel ?: "Auto Backup",
                    createdAtMs = now,
                    isAutoBackup = snapshotLabel == null,
                    serializedStateJson = json
                )
            )
        }
    }

    suspend fun getProject(projectId: String): StudioProject? = withContext(Dispatchers.IO) {
        dao.getProjectById(projectId)?.let { ProjectSerializer.fromJson(it.serializedPayloadJson) }
    }

    suspend fun createNewProject(name: String, sampleRateHz: Int = 48000, bitDepth: BitDepth = BitDepth.FLOAT_32): StudioProject {
        val now = System.currentTimeMillis()
        val project = StudioProject(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Studio Session" },
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            createdAtMs = now,
            updatedAtMs = now,
            mastering = MasteringSettings(style = MasteringStyle.STREAMING)
        )
        saveProject(project, createAutoBackup = true, snapshotLabel = "Initial Session")
        return project
    }

    suspend fun renameProject(projectId: String, newName: String) {
        val existing = getProject(projectId) ?: return
        if (newName.isBlank()) return
        saveProject(existing.copy(name = newName.trim()), snapshotLabel = "Renamed to ${newName.trim()}")
    }

    suspend fun duplicateProject(projectId: String): StudioProject? = withContext(Dispatchers.IO) {
        val source = getProject(projectId) ?: return@withContext null
        val now = System.currentTimeMillis()
        val newId = UUID.randomUUID().toString()
        val duplicatedTracks = source.tracks.map { track ->
            track.copy(
                id = UUID.randomUUID().toString(),
                projectId = newId
            )
        }
        val copyProject = source.copy(
            id = newId,
            name = "${source.name} (Copy)",
            createdAtMs = now,
            updatedAtMs = now,
            tracks = duplicatedTracks
        )
        saveProject(copyProject, snapshotLabel = "Duplicated from ${source.name}")
        copyProject
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        dao.deleteSnapshotsForProject(projectId)
        dao.deleteProjectById(projectId)
    }

    suspend fun restoreSnapshot(snapshot: ProjectVersionSnapshot): StudioProject? {
        val restored = ProjectSerializer.fromJson(snapshot.serializedStateJson) ?: return null
        saveProject(restored, snapshotLabel = "Restored: ${snapshot.label}")
        return restored
    }

    suspend fun saveCustomPreset(name: String, category: String, description: String, track: TrackModel) {
        val preset = UserPresetEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Custom Chain" },
            category = category,
            description = description,
            createdAtMs = System.currentTimeMillis(),
            serializedChainJson = ProjectSerializer.trackToJson(track)
        )
        dao.upsertPreset(preset)
    }

    suspend fun deleteCustomPreset(id: String) {
        dao.deletePresetById(id)
    }

    fun getFactoryPresets(): List<StudioPresetItem> {
        val dummyBase = TrackModel(
            id = "factory",
            projectId = "factory",
            name = "Preset",
            sourceFilePath = "",
            originalBackupPath = ""
        )
        val presets = listOf(
            Triple("Vocal • Pop Lead Gloss", "Vocal", "Airy 12k shelf, tight 4:1 comp, plate studio reverb") to dummyBase.copy(
                noiseSettings = NoiseRemovalSettings(enabled = true, mode = NoiseRemovalMode.STUDIO_CLEAN, intensity = 0.65f),
                vocalSettings = VocalEnhancementSettings(enabled = true, preset = VocalPreset.POP, clarity = 0.72f, presence = 0.68f, brightness = 0.60f, sibilanceControl = 0.65f, autoLeveling = 0.70f),
                reverbSettings = ReverbSettings(enabled = true, environment = ReverbEnvironment.PLATE_STUDIO, wetDryMix = 0.22f, decayTimeSec = 1.45f)
            ),
            Triple("Vocal • Warm Radio & Podcast", "Broadcast", "Deep chest warmth, broadcast de-esser, zero reverb") to dummyBase.copy(
                noiseSettings = NoiseRemovalSettings(enabled = true, mode = NoiseRemovalMode.STUDIO_CLEAN, intensity = 0.75f, deReverb = 0.65f),
                vocalSettings = VocalEnhancementSettings(enabled = true, preset = VocalPreset.PODCAST, warmth = 0.75f, body = 0.70f, clarity = 0.60f, breathControl = 0.65f, autoLeveling = 0.85f),
                reverbSettings = ReverbSettings(enabled = false)
            ),
            Triple("Vocal • Cinematic Cathedral", "Vocal", "Lush harmonic sheen, wide stereo doubler, grand hall") to dummyBase.copy(
                noiseSettings = NoiseRemovalSettings(enabled = true, mode = NoiseRemovalMode.NATURAL, intensity = 0.50f),
                vocalSettings = VocalEnhancementSettings(enabled = true, preset = VocalPreset.CINEMATIC, tonalBalance = 0.8f, warmth = 0.65f, brightness = 0.6f, vocalDoubling = 0.35f, stereoWidening = 0.55f),
                reverbSettings = ReverbSettings(enabled = true, environment = ReverbEnvironment.CINEMATIC_SPACE, wetDryMix = 0.32f, decayTimeSec = 2.8f)
            ),
            Triple("Instrument • Acoustic Guitar Sparkle", "Instrument", "String transient detail, 220Hz mud cut, warm room") to dummyBase.copy(
                noiseSettings = NoiseRemovalSettings(enabled = true, mode = NoiseRemovalMode.NATURAL, intensity = 0.40f),
                vocalSettings = VocalEnhancementSettings(enabled = false),
                instrumentSettings = InstrumentEnhancementSettings(enabled = true, profile = InstrumentProfile.ACOUSTIC_GUITAR, clarity = 0.70f, harmonicDetail = 0.65f, tonalBalance = 0.60f),
                reverbSettings = ReverbSettings(enabled = true, environment = ReverbEnvironment.ACOUSTIC_ROOM, wetDryMix = 0.20f, decayTimeSec = 1.05f)
            ),
            Triple("Instrument • Oud / Bağlama / Ney Traditional", "Instrument", "Resonance taming, woody midrange presence, concert hall") to dummyBase.copy(
                noiseSettings = NoiseRemovalSettings(enabled = true, mode = NoiseRemovalMode.NATURAL, intensity = 0.45f),
                vocalSettings = VocalEnhancementSettings(enabled = false),
                instrumentSettings = InstrumentEnhancementSettings(enabled = true, profile = InstrumentProfile.OUD, tonalBalance = 0.72f, resonanceControl = 0.65f, harmonicDetail = 0.60f),
                reverbSettings = ReverbSettings(enabled = true, environment = ReverbEnvironment.WARM_CHAMBER, wetDryMix = 0.24f, decayTimeSec = 1.45f)
            ),
            Triple("Restoration • Street / Wind Rescue", "Restoration", "Extreme noise reduction, de-hum, de-plosive & speech boost") to dummyBase.copy(
                noiseSettings = NoiseRemovalSettings(enabled = true, mode = NoiseRemovalMode.EXTREME, intensity = 0.90f, speechIsolation = 0.80f, deReverb = 0.70f, dePlosive = 0.75f, lowFreqRumbleCutHz = 110f),
                vocalSettings = VocalEnhancementSettings(enabled = true, preset = VocalPreset.NATURAL, clarity = 0.75f, vocalRestoration = 0.80f),
                reverbSettings = ReverbSettings(enabled = false)
            )
        )
        return presets.mapIndexed { idx, (meta, track) ->
            StudioPresetItem(
                id = "factory_$idx",
                name = meta.first,
                category = meta.second,
                description = meta.third,
                isFactory = true,
                serializedChainJson = ProjectSerializer.trackToJson(track)
            )
        }
    }
}
