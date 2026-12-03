package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val bpm: Int,
    val timeSigNumerator: Int,
    val timeSigDenominator: Int,
    val sampleRateHz: Int,
    val bitDepthBits: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val serializedPayloadJson: String
)

@Entity(tableName = "project_snapshots")
data class ProjectSnapshotEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val label: String,
    val createdAtMs: Long,
    val isAutoBackup: Boolean,
    val serializedStateJson: String
)

@Entity(tableName = "user_presets")
data class UserPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val description: String,
    val createdAtMs: Long,
    val serializedChainJson: String
)
