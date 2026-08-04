package com.servicegraph.openapi.dto

import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiFetchAttempt
import com.servicegraph.openapi.model.OpenApiServiceResult
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.model.OpenApiSourceKind
import java.time.Instant

data class OpenApiCollectionResponse(
    val id: String,
    val catalogId: String,
    val catalogRevisionId: String,
    val number: Int,
    val status: OpenApiCollectionStatus,
    val trigger: OpenApiCollectionTrigger,
    val requestedByName: String,
    val profileName: String,
    val profileVersion: Long,
    val counts: OpenApiCollectionCounts,
    val createdAt: Instant,
    val startedAt: Instant?,
    val finishedAt: Instant?,
    val failureDetail: String?,
)

data class OpenApiCollectionDetailsResponse(
    val collection: OpenApiCollectionResponse,
    val services: List<OpenApiServiceResultResponse>,
)

data class OpenApiServiceResultResponse(
    val serviceId: String,
    val status: OpenApiServiceResultStatus,
    val attempts: List<OpenApiFetchAttempt>,
    val usedSourceId: String?,
    val usedSourceKind: OpenApiSourceKind?,
    val documentHash: String?,
    val errorCode: String?,
    val errorDetail: String?,
    val operationCount: Int,
    val schemaCount: Int,
    val startedAt: Instant?,
    val finishedAt: Instant?,
    val documentReceivedAt: Instant?,
)

fun OpenApiCollection.toResponse() = OpenApiCollectionResponse(
    id,
    catalogId,
    catalogRevisionId,
    number,
    status,
    trigger,
    requestedByName,
    settingsSnapshot.displayName,
    settingsSnapshot.version,
    counts,
    createdAt,
    startedAt,
    finishedAt,
    failureDetail,
)

fun OpenApiServiceResult.toResponse() = OpenApiServiceResultResponse(
    serviceId,
    status,
    attempts,
    usedSourceId,
    usedSourceKind,
    documentHash,
    errorCode,
    errorDetail,
    operationCount,
    schemaCount,
    startedAt,
    finishedAt,
    documentReceivedAt,
)
