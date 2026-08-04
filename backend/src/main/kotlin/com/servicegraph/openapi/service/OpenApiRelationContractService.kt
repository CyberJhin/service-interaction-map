package com.servicegraph.openapi.service

import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.openapi.dto.OpenApiOperationContractResponse
import com.servicegraph.openapi.dto.OpenApiOperationOverrideRequest
import com.servicegraph.openapi.dto.OpenApiRelationContractResponse
import com.servicegraph.openapi.dto.OpenApiRestContractResponse
import com.servicegraph.openapi.dto.availableContract
import com.servicegraph.openapi.dto.summaryResponse
import com.servicegraph.openapi.dto.unavailableContract
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiOperationOverride
import com.servicegraph.openapi.model.OpenApiRelationMatchStatus
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import org.springframework.stereotype.Service
import java.time.Instant

@Service
class OpenApiRelationContractService(
    private val repository: OpenApiCollectionRepository,
    private val catalogs: CatalogRepository,
    private val matcher: OpenApiRelationMatcher,
    private val schemaResolver: OpenApiSchemaResolver,
    private val actors: CurrentActorProvider,
) {
    fun contract(catalogId: String, relationId: String, revisionId: String?, collectionId: String?): OpenApiRelationContractResponse {
        val revision = revisionId ?: requireNotNull(catalogs.find(catalogId).currentRevisionId) { "Catalog has no active version" }
        val collection = collectionId?.let(repository::find) ?: repository.latestCompleted(catalogId, revision)
            ?: return unavailableContract(revision, relationId, "Для этой версии каталога ещё нет завершённого OpenAPI-сбора")
        require(collection.catalogId == catalogId && collection.catalogRevisionId == revision) { "OpenAPI snapshot belongs to another catalog version" }
        var matches = repository.relationMatches(collection.id, relationId)
        if (matches.isEmpty()) {
            matcher.match(collection.id)
            matches = repository.relationMatches(collection.id, relationId)
        }
        val calls = matches.map { match ->
            val candidatesById = repository.operationsByIds(match.candidateOperationIds).associateBy(OpenApiOperation::id)
            val candidates = match.candidateOperationIds.mapNotNull(candidatesById::get)
            val override = repository.findOverride(collection.id, relationId, match.restDetailKey)
            val selectedId = override?.selectedOperationId ?: match.selectedOperationId
            val selected = candidates.firstOrNull { it.id == selectedId }
                ?: selectedId?.let { repository.operationsByIds(listOf(it)).singleOrNull() }
            OpenApiRestContractResponse(
                restDetailKey = match.restDetailKey,
                targetServiceId = match.targetServiceId,
                rawPath = match.rawPath,
                normalizedPath = match.normalizedPath,
                status = if (override != null) OpenApiRelationMatchStatus.MANUALLY_RESOLVED else match.status,
                candidates = candidates.map(OpenApiOperation::summaryResponse),
                selectedOperation = selected?.let(::operationContract),
                manuallyResolved = override != null,
            )
        }
        return availableContract(collection, relationId, calls)
    }

    fun override(catalogId: String, relationId: String, revisionId: String?, collectionId: String, request: OpenApiOperationOverrideRequest): OpenApiRelationContractResponse {
        val revision = revisionId ?: requireNotNull(catalogs.find(catalogId).currentRevisionId)
        val collection = requireNotNull(repository.find(collectionId)) { "OpenAPI snapshot '$collectionId' was not found" }
        require(collection.catalogId == catalogId && collection.catalogRevisionId == revision) { "OpenAPI snapshot belongs to another catalog version" }
        val match = repository.relationMatches(collectionId, relationId).firstOrNull { it.restDetailKey == request.restDetailKey }
            ?: throw NoSuchElementException("REST call '${request.restDetailKey}' was not found")
        require(request.operationId in match.candidateOperationIds) { "Operation must be selected from matching candidates" }
        val actor = actors.current()
        val now = Instant.now()
        val previous = repository.findOverride(collectionId, relationId, request.restDetailKey)
        repository.saveOverride(OpenApiOperationOverride(
            catalogRevisionId = revision,
            collectionId = collectionId,
            relationId = relationId,
            restDetailKey = request.restDetailKey,
            selectedOperationId = request.operationId,
            updatedById = actor.id,
            updatedByName = actor.displayName,
            createdAt = previous?.createdAt ?: now,
            updatedAt = now,
        ))
        repository.recordAudit(
            action = "OPERATION_OVERRIDE_UPDATED",
            collectionId = collectionId,
            catalogId = catalogId,
            actorId = actor.id,
            actorName = actor.displayName,
            details = mapOf("relationId" to relationId, "restDetailKey" to request.restDetailKey, "operationId" to request.operationId),
        )
        return contract(catalogId, relationId, revision, collectionId)
    }

    private fun operationContract(operation: OpenApiOperation): OpenApiOperationContractResponse {
        val schemas = repository.schemas(operation.documentHash)
        return OpenApiOperationContractResponse(
            operation = operation.summaryResponse(),
            description = operation.description,
            parameters = schemaResolver.resolve(operation.parameters, schemas),
            requestBodies = schemaResolver.requestBodies(operation, schemas),
            responseBodies = schemaResolver.responseBodies(operation, schemas),
        )
    }
}
