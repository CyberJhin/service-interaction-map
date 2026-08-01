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
    val catalogRevisionId: String? = null,
    @field:Valid
    val state: SavedMapState,
)

data class UpdateSavedMapRequest(
    @field:NotBlank
    @field:Size(max = 120)
    val name: String,
    @field:Size(max = 1000)
    val description: String? = null,
    val catalogRevisionId: String? = null,
    @field:Valid
    val state: SavedMapState,
    val version: Long,
)

data class CopySavedMapRequest(
    @field:Size(max = 120)
    val name: String? = null,
)

data class SavedMapMigrationRequest(
    val targetRevisionId: String? = null,
    @field:Size(max = 120)
    val name: String? = null,
)

data class SavedMapMigrationPreviewResponse(
    val sourceRevisionId: String,
    val targetRevisionId: String,
    val canMigrate: Boolean,
    val missingRootServiceIds: List<String>,
    val removedExpandedServiceIds: List<String>,
    val removedHiddenServiceIds: List<String>,
    val migratedState: SavedMapState?,
    val nodeCount: Int?,
    val edgeCount: Int?,
)

data class SavedMapResponse(
    val id: String,
    val catalogId: String,
    val catalogRevisionId: String,
    val name: String,
    val description: String?,
    val state: SavedMapState,
    val nodeCount: Int,
    val edgeCount: Int,
    val version: Long,
    val ownerId: String?,
    val ownerName: String?,
    val createdById: String?,
    val createdByName: String?,
    val updatedById: String?,
    val updatedByName: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

fun SavedMap.toResponse() = SavedMapResponse(
    id = id,
    catalogId = catalogId,
    catalogRevisionId = requireNotNull(catalogRevisionId),
    name = name,
    description = description,
    state = state,
    nodeCount = nodeCount,
    edgeCount = edgeCount,
    version = version,
    ownerId = ownerId,
    ownerName = ownerName,
    createdById = createdById,
    createdByName = createdByName,
    updatedById = updatedById,
    updatedByName = updatedByName,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
