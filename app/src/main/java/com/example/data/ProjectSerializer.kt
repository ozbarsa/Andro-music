package com.example.data

import com.example.audio.model.StudioProject
import com.example.audio.model.TrackModel
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object ProjectSerializer {
    private val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val projectAdapter = moshi.adapter(StudioProject::class.java)
    private val trackAdapter = moshi.adapter(TrackModel::class.java)

    fun toJson(project: StudioProject): String = projectAdapter.toJson(project)

    fun fromJson(json: String): StudioProject? = runCatching {
        projectAdapter.fromJson(json)
    }.getOrNull()

    fun trackToJson(track: TrackModel): String = trackAdapter.toJson(track)

    fun trackFromJson(json: String): TrackModel? = runCatching {
        trackAdapter.fromJson(json)
    }.getOrNull()
}
