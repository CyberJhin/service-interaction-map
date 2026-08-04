package com.servicegraph.openapi.repository

import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.model.OpenApiServiceResult
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.model.OpenApiRelationMatch
import com.servicegraph.openapi.model.OpenApiOperationOverride
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "file", matchIfMissing = true)
class InMemoryOpenApiCollectionRepository : OpenApiCollectionRepository {
    private val collections = ConcurrentHashMap<String, OpenApiCollection>()
    private val results = ConcurrentHashMap<String, ConcurrentHashMap<String, OpenApiServiceResult>>()
    private val strategies = ConcurrentHashMap<Pair<String, String>, String>()
    private val documents = ConcurrentHashMap<String, OpenApiDocument>()
    private val operations = ConcurrentHashMap<String, List<OpenApiOperation>>()
    private val schemas = ConcurrentHashMap<String, List<OpenApiSchema>>()
    private val matches = ConcurrentHashMap<String, List<OpenApiRelationMatch>>()
    private val overrides = ConcurrentHashMap<Triple<String, String, String>, OpenApiOperationOverride>()

    override fun nextCollectionNumber(catalogId: String, revisionId: String): Int = collections.values
        .filter { it.catalogId == catalogId && it.catalogRevisionId == revisionId }
        .maxOfOrNull { it.number }?.plus(1) ?: 1

    override fun create(collection: OpenApiCollection, serviceIds: List<String>) {
        check(collections.putIfAbsent(collection.id, collection) == null) { "Collection already exists" }
        val now = collection.createdAt
        results[collection.id] = ConcurrentHashMap(serviceIds.associateWith { serviceId ->
            OpenApiServiceResult("openapi-result-${UUID.randomUUID()}", collection.id, serviceId, OpenApiServiceResultStatus.QUEUED)
                .copy(startedAt = null, finishedAt = null, documentReceivedAt = null)
        })
        collections[collection.id] = collection.copy(counts = collection.counts.copy(total = serviceIds.size), createdAt = now)
    }

    override fun find(collectionId: String): OpenApiCollection? = collections[collectionId]

    override fun list(catalogId: String?, revisionId: String?, limit: Int): List<OpenApiCollection> = collections.values
        .filter { catalogId == null || it.catalogId == catalogId }
        .filter { revisionId == null || it.catalogRevisionId == revisionId }
        .sortedByDescending { it.createdAt }
        .take(limit)

    override fun updateStatus(
        collectionId: String,
        status: OpenApiCollectionStatus,
        startedAt: Instant?,
        finishedAt: Instant?,
        failureDetail: String?,
    ) {
        collections.computeIfPresent(collectionId) { _, value ->
            value.copy(
                status = status,
                startedAt = startedAt ?: value.startedAt,
                finishedAt = finishedAt ?: value.finishedAt,
                failureDetail = failureDetail,
            )
        }
    }

    override fun refreshCounts(collectionId: String): OpenApiCollection {
        val values = serviceResults(collectionId)
        val processed = values.count { it.status !in setOf(OpenApiServiceResultStatus.QUEUED, OpenApiServiceResultStatus.RUNNING) }
        val counts = OpenApiCollectionCounts(
            total = values.size,
            processed = processed,
            success = values.count { it.status == OpenApiServiceResultStatus.SUCCESS },
            missing = values.count { it.status == OpenApiServiceResultStatus.NOT_FOUND },
            authError = values.count { it.status == OpenApiServiceResultStatus.AUTH_ERROR },
            unavailable = values.count { it.status == OpenApiServiceResultStatus.UNAVAILABLE },
            invalid = values.count { it.status in setOf(OpenApiServiceResultStatus.INVALID_DOCUMENT, OpenApiServiceResultStatus.FAILED) },
        )
        collections.computeIfPresent(collectionId) { _, value -> value.copy(counts = counts) }
        return requireNotNull(collections[collectionId])
    }

    override fun serviceResults(collectionId: String): List<OpenApiServiceResult> =
        results[collectionId]?.values?.sortedBy { it.serviceId }.orEmpty()

    override fun saveServiceResult(result: OpenApiServiceResult) {
        results[result.collectionId]?.set(result.serviceId, result)
            ?: error("Collection '${result.collectionId}' was not found")
    }

    override fun requestCancellation(collectionId: String): Boolean {
        val current = collections[collectionId] ?: return false
        if (current.status !in setOf(OpenApiCollectionStatus.QUEUED, OpenApiCollectionStatus.RUNNING)) return false
        collections[collectionId] = current.copy(status = OpenApiCollectionStatus.CANCEL_REQUESTED)
        return true
    }

    override fun cancellationRequested(collectionId: String): Boolean =
        collections[collectionId]?.status == OpenApiCollectionStatus.CANCEL_REQUESTED

    override fun lastSuccessfulSource(profileId: String, serviceId: String): String? = strategies[profileId to serviceId]

    override fun rememberSuccessfulSource(profileId: String, serviceId: String, sourceId: String, at: Instant) {
        strategies[profileId to serviceId] = sourceId
    }

    override fun findDocument(hash: String): OpenApiDocument? = documents[hash]
    override fun saveDocument(document: OpenApiDocument): Boolean = documents.putIfAbsent(document.hash, document) == null
    override fun hasParsedContract(hash: String): Boolean = operations.containsKey(hash)

    override fun saveContract(hash: String, operations: List<OpenApiOperation>, schemas: List<OpenApiSchema>) {
        this.operations.putIfAbsent(hash, operations)
        this.schemas.putIfAbsent(hash, schemas)
    }

    override fun operations(hash: String): List<OpenApiOperation> = operations[hash].orEmpty()
    override fun schemas(hash: String): List<OpenApiSchema> = schemas[hash].orEmpty()
    override fun latestCompleted(catalogId: String, revisionId: String): OpenApiCollection? = collections.values
        .filter { it.catalogId == catalogId && it.catalogRevisionId == revisionId }
        .filter { it.status in setOf(OpenApiCollectionStatus.COMPLETED, OpenApiCollectionStatus.COMPLETED_WITH_ERRORS) }
        .maxByOrNull { it.number }
    override fun serviceResult(collectionId: String, serviceId: String): OpenApiServiceResult? = results[collectionId]?.get(serviceId)
    override fun operationsByIds(ids: Collection<String>): List<OpenApiOperation> {
        val wanted = ids.toSet()
        return operations.values.flatten().filter { it.id in wanted }
    }
    override fun replaceRelationMatches(collectionId: String, matches: List<OpenApiRelationMatch>) {
        this.matches[collectionId] = matches
    }
    override fun relationMatches(collectionId: String, relationId: String): List<OpenApiRelationMatch> =
        matches[collectionId].orEmpty().filter { it.relationId == relationId }
    override fun saveOverride(override: OpenApiOperationOverride) {
        overrides[Triple(override.collectionId, override.relationId, override.restDetailKey)] = override
    }
    override fun findOverride(collectionId: String, relationId: String, restDetailKey: String): OpenApiOperationOverride? =
        overrides[Triple(collectionId, relationId, restDetailKey)]
    override fun recordAudit(
        action: String,
        collectionId: String?,
        catalogId: String?,
        actorId: String?,
        actorName: String,
        details: Map<String, Any?>,
    ) = Unit
}
