package com.servicegraph.openapi.dto

import com.fasterxml.jackson.databind.JsonNode
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiRelationMatchStatus

data class OpenApiOperationSummaryResponse(
    val id: String,
    val method: String,
    val path: String,
    val operationId: String?,
    val summary: String?,
    val deprecated: Boolean,
)

data class OpenApiOperationContractResponse(
    val operation: OpenApiOperationSummaryResponse,
    val description: String?,
    val parameters: JsonNode,
    val requestBodies: List<OpenApiContentSchemaResponse>,
    val responseBodies: List<OpenApiResponseSchemaResponse>,
)

data class OpenApiContentSchemaResponse(val contentType: String, val schema: JsonNode)
data class OpenApiResponseSchemaResponse(val statusCode: String, val contentType: String, val schema: JsonNode)

data class OpenApiRestContractResponse(
    val restDetailKey: String,
    val targetServiceId: String,
    val rawPath: String,
    val normalizedPath: String,
    val status: OpenApiRelationMatchStatus,
    val candidates: List<OpenApiOperationSummaryResponse>,
    val selectedOperation: OpenApiOperationContractResponse?,
    val manuallyResolved: Boolean,
)

data class OpenApiRelationContractResponse(
    val available: Boolean,
    val message: String?,
    val collectionId: String?,
    val collectionNumber: Int?,
    val catalogRevisionId: String,
    val relationId: String,
    val restCalls: List<OpenApiRestContractResponse>,
)

data class OpenApiOperationOverrideRequest(val restDetailKey: String, val operationId: String)

fun OpenApiOperation.summaryResponse() = OpenApiOperationSummaryResponse(
    id = id,
    method = httpMethod,
    path = path,
    operationId = operationId,
    summary = summary,
    deprecated = deprecated,
)

fun unavailableContract(revisionId: String, relationId: String, message: String) = OpenApiRelationContractResponse(
    available = false,
    message = message,
    collectionId = null,
    collectionNumber = null,
    catalogRevisionId = revisionId,
    relationId = relationId,
    restCalls = emptyList(),
)

fun availableContract(collection: OpenApiCollection, relationId: String, calls: List<OpenApiRestContractResponse>) =
    OpenApiRelationContractResponse(true, null, collection.id, collection.number, collection.catalogRevisionId, relationId, calls)
