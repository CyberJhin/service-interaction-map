package com.servicegraph.catalog.savedmap.model

import com.fasterxml.jackson.annotation.JsonIgnore
import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.RelationProtocol
import java.time.Instant

enum class SavedMapLayout {
    RADIAL,
    LAYERED,
}

enum class SavedMapVisibility {
    PRIVATE,
    SHARED,
}

enum class SavedMapRole(val level: Int) {
    VIEWER(1),
    EDITOR(2),
    OWNER(3),
}

data class SavedMapMembership(
    val savedMapId: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val role: SavedMapRole,
    val grantedById: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class SavedMapViewport(
    val x: Double,
    val y: Double,
    val zoom: Double,
) {
    companion object {
        val DEFAULT = SavedMapViewport(x = 0.0, y = 0.0, zoom = 1.0)
    }
}

data class SavedMapState(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val rootServiceIds: List<String>,
    val depth: Int,
    val expandedServiceIds: List<String> = emptyList(),
    val hiddenServiceIds: List<String> = emptyList(),
    val protocols: Set<RelationProtocol>,
    val direction: GraphDirection,
    val layout: SavedMapLayout,
    // Kept in schema v1 for backward compatibility. Camera position is no longer persisted.
    val viewport: SavedMapViewport = SavedMapViewport.DEFAULT,
    val selectedElement: String? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class SavedMap(
    val id: String,
    val catalogId: String,
    val catalogRevisionId: String? = null,
    val name: String,
    val description: String?,
    val state: SavedMapState,
    val nodeCount: Int,
    val edgeCount: Int,
    val version: Long,
    val visibility: SavedMapVisibility = SavedMapVisibility.PRIVATE,
    val ownerId: String? = null,
    val ownerName: String? = null,
    val createdById: String? = null,
    val createdByName: String? = null,
    val updatedById: String? = null,
    val updatedByName: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    @get:JsonIgnore
    val currentUserRole: SavedMapRole? = null,
)
