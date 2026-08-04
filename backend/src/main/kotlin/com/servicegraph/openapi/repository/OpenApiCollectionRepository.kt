package com.servicegraph.openapi.repository

import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.model.OpenApiServiceResult
import com.servicegraph.openapi.model.OpenApiRelationMatch
import com.servicegraph.openapi.model.OpenApiOperationOverride
import java.time.Instant

interface OpenApiCollectionRepository {
    fun nextCollectionNumber(catalogId: String, revisionId: String): Int
    fun create(collection: OpenApiCollection, serviceIds: List<String>)
    fun find(collectionId: String): OpenApiCollection?
    fun list(catalogId: String? = null, revisionId: String? = null, limit: Int = 100): List<OpenApiCollection>
    fun updateStatus(
        collectionId: String,
        status: OpenApiCollectionStatus,
        startedAt: Instant? = null,
        finishedAt: Instant? = null,
        failureDetail: String? = null,
    )
    fun refreshCounts(collectionId: String): OpenApiCollection
    fun serviceResults(collectionId: String): List<OpenApiServiceResult>
    fun saveServiceResult(result: OpenApiServiceResult)
    fun requestCancellation(collectionId: String): Boolean
    fun cancellationRequested(collectionId: String): Boolean
    fun lastSuccessfulSource(profileId: String, serviceId: String): String?
    fun rememberSuccessfulSource(profileId: String, serviceId: String, sourceId: String, at: Instant)
    fun findDocument(hash: String): OpenApiDocument?
    fun saveDocument(document: OpenApiDocument): Boolean
    fun hasParsedContract(hash: String): Boolean
    fun saveContract(hash: String, operations: List<OpenApiOperation>, schemas: List<OpenApiSchema>)
    fun operations(hash: String): List<OpenApiOperation>
    fun schemas(hash: String): List<OpenApiSchema>
    fun latestCompleted(catalogId: String, revisionId: String): OpenApiCollection?
    fun serviceResult(collectionId: String, serviceId: String): OpenApiServiceResult?
    fun operationsByIds(ids: Collection<String>): List<OpenApiOperation>
    fun replaceRelationMatches(collectionId: String, matches: List<OpenApiRelationMatch>)
    fun relationMatches(collectionId: String, relationId: String): List<OpenApiRelationMatch>
    fun saveOverride(override: OpenApiOperationOverride)
    fun findOverride(collectionId: String, relationId: String, restDetailKey: String): OpenApiOperationOverride?
    fun recordAudit(
        action: String,
        collectionId: String?,
        catalogId: String?,
        actorId: String?,
        actorName: String,
        details: Map<String, Any?> = emptyMap(),
    )
}
