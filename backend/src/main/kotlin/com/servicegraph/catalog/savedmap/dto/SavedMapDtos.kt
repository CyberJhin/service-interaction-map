package com.servicegraph.catalog.savedmap.dto

import com.servicegraph.catalog.savedmap.model.SavedMap
import com.servicegraph.catalog.savedmap.model.SavedMapState
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class CreateSavedMapRequest(
    @field:NotBlank
    @field:Size(max = 120)
    val name: String,
    @field:Size(max = 1000)
    val description: String? = null,
    @field:Valid
    val state: SavedMapState,
)

data class UpdateSavedMapRequest(
    @field:NotBlank
    @field:Size(max = 120)
    val name: String,
    @field:Size(max = 1000)
    val description: String? = null,
    @field:Valid
    val state: SavedMapState,
    val version: Long,
)

data class CopySavedMapRequest(
    @field:Size(max = 120)
    val name: String? = null,
)

data class SavedMapResponse(
    val id: String,
    val catalogId: String,
    val name: String,
    val description: String?,
    val state: SavedMapState,
    val nodeCount: Int,
    val edgeCount: Int,
    val version: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
)

fun SavedMap.toResponse() = SavedMapResponse(
    id = id,
    catalogId = catalogId,
    name = name,
    description = description,
    state = state,
    nodeCount = nodeCount,
    edgeCount = edgeCount,
    version = version,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
