package com.servicegraph.openapi.dto

import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiRoutingGroup
import com.servicegraph.openapi.model.OpenApiSourceKind
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.time.Instant

data class OpenApiSourceRequest(
    @field:Size(max = 48) val id: String? = null,
    @field:NotBlank @field:Size(max = 100) val displayName: String,
    val kind: OpenApiSourceKind,
    @field:NotBlank @field:Size(max = 2048) val urlTemplate: String,
    val enabled: Boolean = true,
)

data class OpenApiRoutingRuleRequest(
    val group: OpenApiRoutingGroup,
    @field:NotBlank @field:Size(max = 48) val sourceId: String,
    @field:Min(1) @field:Max(32) val priority: Int,
)

data class OpenApiProfileDraftRequest(
    @field:NotBlank @field:Size(max = 100) val displayName: String,
    val active: Boolean,
    @field:NotBlank @field:Size(max = 100) val prefixMatch: String,
    @field:Min(1) @field:Max(32) val maxParallelRequests: Int,
    @field:Min(100) @field:Max(60_000) val connectTimeoutMs: Int,
    @field:Min(100) @field:Max(120_000) val readTimeoutMs: Int,
    @field:Min(1024) @field:Max(52_428_800) val maxDocumentBytes: Long,
    @field:Min(0) @field:Max(5) val maxRetries: Int,
    @field:NotEmpty val allowedHosts: List<@NotBlank @Size(max = 255) String>,
    @field:Valid @field:NotEmpty val sources: List<OpenApiSourceRequest>,
    @field:Valid @field:NotEmpty val routing: List<OpenApiRoutingRuleRequest>,
)

data class UpdateOpenApiProfileRequest(
    @field:Min(1) val expectedVersion: Long,
    @field:Valid val profile: OpenApiProfileDraftRequest,
)

data class PreviewOpenApiProfileRequest(
    @field:NotBlank @field:Size(max = 128) val serviceId: String,
    @field:Valid val profile: OpenApiProfileDraftRequest? = null,
)

data class OpenApiSourceResponse(
    val id: String,
    val displayName: String,
    val kind: OpenApiSourceKind,
    val urlTemplate: String,
    val enabled: Boolean,
)

data class OpenApiRoutingRuleResponse(
    val group: OpenApiRoutingGroup,
    val sourceId: String,
    val priority: Int,
)

data class OpenApiProfileResponse(
    val id: String,
    val displayName: String,
    val active: Boolean,
    val prefixMatch: String,
    val maxParallelRequests: Int,
    val connectTimeoutMs: Int,
    val readTimeoutMs: Int,
    val maxDocumentBytes: Long,
    val maxRetries: Int,
    val allowedHosts: List<String>,
    val version: Long,
    val sources: List<OpenApiSourceResponse>,
    val routing: List<OpenApiRoutingRuleResponse>,
    val updatedAt: Instant,
)

data class OpenApiUrlPreviewResponse(
    val serviceId: String,
    val matchedRule: OpenApiRoutingGroup,
    val prefixMatch: String,
    val urls: List<OpenApiUrlPreviewItemResponse>,
)

data class OpenApiUrlPreviewItemResponse(
    val order: Int,
    val sourceId: String,
    val sourceName: String,
    val sourceKind: OpenApiSourceKind,
    val url: String,
)

data class OpenApiProbeResponse(
    val serviceId: String,
    val results: List<OpenApiProbeResultResponse>,
)

data class OpenApiProbeResultResponse(
    val sourceId: String,
    val sourceName: String,
    val url: String,
    val status: String,
    val httpStatus: Int? = null,
    val specificationVersion: String? = null,
    val operationCount: Int? = null,
    val schemaCount: Int? = null,
    val durationMs: Long,
    val error: String? = null,
)

fun OpenApiProfile.toResponse() = OpenApiProfileResponse(
    id = id,
    displayName = displayName,
    active = active,
    prefixMatch = prefixMatch,
    maxParallelRequests = maxParallelRequests,
    connectTimeoutMs = connectTimeoutMs,
    readTimeoutMs = readTimeoutMs,
    maxDocumentBytes = maxDocumentBytes,
    maxRetries = maxRetries,
    allowedHosts = allowedHosts,
    version = version,
    sources = sources.map { OpenApiSourceResponse(it.id, it.displayName, it.kind, it.urlTemplate, it.enabled) },
    routing = routing.map { OpenApiRoutingRuleResponse(it.group, it.sourceId, it.priority) },
    updatedAt = updatedAt,
)
