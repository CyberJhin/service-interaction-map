package com.servicegraph.catalog.savedmap.dto

import com.servicegraph.catalog.savedmap.model.SavedMap
import com.servicegraph.catalog.savedmap.model.SavedMapState
import com.servicegraph.catalog.savedmap.model.SavedMapMembership
import com.servicegraph.catalog.savedmap.model.SavedMapRole
import com.servicegraph.catalog.savedmap.model.SavedMapVisibility
import com.servicegraph.catalog.savedmap.model.SavedMapVersion
import com.servicegraph.catalog.savedmap.model.SavedMapAuditEvent
import com.servicegraph.catalog.savedmap.model.UserNotification
import com.servicegraph.catalog.savedmap.model.SavedMapChangeType
import com.servicegraph.catalog.savedmap.model.SavedMapAuditAction
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import java.time.Instant

data class CreateSavedMapRequest(
    @field:NotBlank
    @field:Size(max = 120)
    val name: String,
    @field:Size(max = 1000)
    val description: String? = null,
    val catalogRevisionId: String? = null,
    val visibility: SavedMapVisibility = SavedMapVisibility.PRIVATE,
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
    val visibility: SavedMapVisibility,
    val currentUserRole: SavedMapRole,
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
    visibility = visibility,
    currentUserRole = requireNotNull(currentUserRole),
    ownerId = ownerId,
    ownerName = ownerName,
    createdById = createdById,
    createdByName = createdByName,
    updatedById = updatedById,
    updatedByName = updatedByName,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

data class SavedMapMemberResponse(
    val userId: String,
    val username: String,
    val displayName: String,
    val role: SavedMapRole,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class SetSavedMapMemberRequest(
    @field:NotBlank val username: String,
    val role: SavedMapRole,
)

data class SetSavedMapVisibilityRequest(
    val visibility: SavedMapVisibility,
    @field:Positive val version: Long,
)

fun SavedMapMembership.toResponse() = SavedMapMemberResponse(
    userId, username, displayName, role, createdAt, updatedAt,
)

data class RestoreSavedMapRequest(
    @field:Positive val sourceVersion: Long,
    @field:Positive val expectedVersion: Long,
)

data class SavedMapVersionResponse(
    val version: Long,
    val catalogRevisionId: String?,
    val name: String,
    val description: String?,
    val state: SavedMapState,
    val nodeCount: Int,
    val edgeCount: Int,
    val visibility: SavedMapVisibility,
    val changeType: SavedMapChangeType,
    val changeSummary: String,
    val actorId: String?,
    val actorName: String,
    val createdAt: Instant,
)

fun SavedMapVersion.toResponse() = SavedMapVersionResponse(
    version, catalogRevisionId, name, description, state, nodeCount, edgeCount,
    visibility, changeType, changeSummary, actorId, actorName, createdAt,
)

data class SavedMapAuditEventResponse(
    val id: String,
    val action: SavedMapAuditAction,
    val mapVersion: Long?,
    val actorId: String?,
    val actorName: String,
    val details: Map<String, String>,
    val createdAt: Instant,
)

fun SavedMapAuditEvent.toResponse() = SavedMapAuditEventResponse(
    id, action, mapVersion, actorId, actorName, details, createdAt,
)

data class NotificationResponse(
    val id: String,
    val catalogId: String,
    val savedMapId: String,
    val type: String,
    val title: String,
    val message: String,
    val readAt: Instant?,
    val createdAt: Instant,
)

data class NotificationInboxResponse(
    val items: List<NotificationResponse>,
    val unreadCount: Int,
)

fun UserNotification.toResponse() = NotificationResponse(
    id, catalogId, savedMapId, type, title, message, readAt, createdAt,
)
