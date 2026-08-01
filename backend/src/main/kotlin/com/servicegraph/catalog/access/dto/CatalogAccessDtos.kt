package com.servicegraph.catalog.access.dto

import com.servicegraph.catalog.access.model.CatalogMembership
import com.servicegraph.catalog.access.model.CatalogRole
import com.servicegraph.catalog.model.CatalogStatus
import com.servicegraph.catalog.model.ImportSummary
import jakarta.validation.constraints.NotBlank
import java.time.Instant

data class CatalogSummaryResponse(
    val catalogId: String,
    val name: String?,
    val status: CatalogStatus,
    val summary: ImportSummary?,
    val currentRevisionNumber: Int,
    val updatedAt: Instant,
    val role: CatalogRole,
)

data class CatalogMemberResponse(
    val userId: String,
    val username: String,
    val displayName: String,
    val role: CatalogRole,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class UserCatalogAccessResponse(
    val catalogId: String,
    val name: String?,
    val role: CatalogRole?,
    val inherited: Boolean,
)

data class SetCatalogMemberRequest(
    @field:NotBlank val username: String,
    val role: CatalogRole,
)

fun CatalogMembership.toResponse() = CatalogMemberResponse(
    userId, username, displayName, role, createdAt, updatedAt,
)
