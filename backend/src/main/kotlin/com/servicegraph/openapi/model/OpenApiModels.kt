package com.servicegraph.openapi.model

import com.fasterxml.jackson.databind.JsonNode
import java.time.Instant

enum class OpenApiSourceKind { COMMON_GATEWAY, INDIVIDUAL_HOST, CUSTOM }
enum class OpenApiRoutingGroup { PREFIX, DEFAULT }

data class OpenApiSource(
    val id: String,
    val displayName: String,
    val kind: OpenApiSourceKind,
    val urlTemplate: String,
    val enabled: Boolean,
)

data class OpenApiRoutingRule(
    val group: OpenApiRoutingGroup,
    val sourceId: String,
    val priority: Int,
)

data class OpenApiProfile(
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
    val sources: List<OpenApiSource>,
    val routing: List<OpenApiRoutingRule>,
    val createdAt: Instant,
    val updatedAt: Instant,
    val updatedById: String?,
)

enum class OpenApiCollectionStatus {
    QUEUED, RUNNING, COMPLETED, COMPLETED_WITH_ERRORS, CANCEL_REQUESTED, CANCELLED, FAILED,
}

enum class OpenApiCollectionTrigger { CATALOG_IMPORT, MANUAL, RETRY_ERRORS }

data class OpenApiCollectionCounts(
    val total: Int = 0,
    val processed: Int = 0,
    val success: Int = 0,
    val missing: Int = 0,
    val authError: Int = 0,
    val unavailable: Int = 0,
    val invalid: Int = 0,
)

data class OpenApiCollection(
    val id: String,
    val catalogId: String,
    val catalogRevisionId: String,
    val number: Int,
    val status: OpenApiCollectionStatus,
    val trigger: OpenApiCollectionTrigger,
    val requestedById: String?,
    val requestedByName: String,
    val settingsSnapshot: OpenApiProfile,
    val counts: OpenApiCollectionCounts,
    val createdAt: Instant,
    val startedAt: Instant? = null,
    val finishedAt: Instant? = null,
    val failureDetail: String? = null,
)

enum class OpenApiServiceResultStatus {
    QUEUED, RUNNING, SUCCESS, NOT_FOUND, AUTH_ERROR, UNAVAILABLE, INVALID_DOCUMENT, CANCELLED, FAILED,
}

data class OpenApiFetchAttempt(
    val sourceId: String,
    val sourceKind: OpenApiSourceKind,
    val url: String,
    val status: String,
    val httpStatus: Int? = null,
    val durationMs: Long,
    val errorCode: String? = null,
    val errorDetail: String? = null,
)

data class OpenApiServiceResult(
    val id: String,
    val collectionId: String,
    val serviceId: String,
    val status: OpenApiServiceResultStatus,
    val attempts: List<OpenApiFetchAttempt> = emptyList(),
    val usedSourceId: String? = null,
    val usedSourceKind: OpenApiSourceKind? = null,
    val documentHash: String? = null,
    val errorCode: String? = null,
    val errorDetail: String? = null,
    val operationCount: Int = 0,
    val schemaCount: Int = 0,
    val startedAt: Instant? = null,
    val finishedAt: Instant? = null,
    val documentReceivedAt: Instant? = null,
)

data class OpenApiDocument(
    val hash: String,
    val storageKey: String,
    val specificationVersion: String,
    val originalContentType: String?,
    val compressedSizeBytes: Long,
    val uncompressedSizeBytes: Long,
    val createdAt: Instant,
)

data class OpenApiOperation(
    val id: String,
    val documentHash: String,
    val httpMethod: String,
    val path: String,
    val normalizedPath: String,
    val operationId: String?,
    val summary: String?,
    val description: String?,
    val deprecated: Boolean,
    val parameters: JsonNode,
    val requestBody: JsonNode?,
    val responses: JsonNode,
)

data class OpenApiSchema(val documentHash: String, val name: String, val schema: JsonNode)

enum class OpenApiRelationMatchStatus {
    MATCHED, AMBIGUOUS_HTTP_METHOD, PATH_NOT_FOUND, DOCUMENT_UNAVAILABLE, MANUALLY_RESOLVED,
}

data class OpenApiRelationMatch(
    val id: String,
    val collectionId: String,
    val catalogRevisionId: String,
    val relationId: String,
    val restDetailKey: String,
    val targetServiceId: String,
    val rawPath: String,
    val normalizedPath: String,
    val status: OpenApiRelationMatchStatus,
    val candidateOperationIds: List<String>,
    val selectedOperationId: String?,
    val createdAt: Instant,
)

data class OpenApiOperationOverride(
    val catalogRevisionId: String,
    val collectionId: String,
    val relationId: String,
    val restDetailKey: String,
    val selectedOperationId: String,
    val updatedById: String?,
    val updatedByName: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)
