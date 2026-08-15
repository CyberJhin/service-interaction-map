package com.servicegraph.openapi.service

import com.servicegraph.catalog.service.CatalogService
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.parser.OpenApiContractParser
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import com.servicegraph.openapi.repository.OpenApiProfileRepository
import com.servicegraph.openapi.storage.OpenApiDocumentStorage
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.multipart.MultipartFile
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

@Service
class ManualOpenApiSnapshotService(
    private val collections: OpenApiCollectionRepository,
    private val profiles: OpenApiProfileRepository,
    private val catalogs: CatalogService,
    private val parser: OpenApiContractParser,
    private val storage: OpenApiDocumentStorage,
    private val actors: CurrentActorProvider,
    private val matcher: OpenApiRelationMatcher,
) {
    @Transactional
    fun upload(catalogId: String, revisionId: String, serviceId: String, file: MultipartFile): OpenApiCollection {
        require(!file.isEmpty) { "OpenAPI document is empty" }
        val catalog = catalogs.get(catalogId, revisionId)
        require(catalog.parsingResult?.services?.any { it.identity.canonicalId == serviceId } == true) {
            "Service '$serviceId' is not present in revision '$revisionId'"
        }
        val profile = requireNotNull(profiles.find()) { "OpenAPI profile was not found" }
        val content = file.bytes
        require(content.size <= profile.maxDocumentBytes) { "OpenAPI document exceeds ${profile.maxDocumentBytes} bytes" }
        val actor = actors.current()
        val now = Instant.now()
        val collectionId = "openapi-collection-${UUID.randomUUID()}"
        val serviceIds = catalog.parsingResult.services.map { it.identity.canonicalId }.distinct().sorted()
        val collection = OpenApiCollection(
            id = collectionId, catalogId = catalogId, catalogRevisionId = revisionId,
            number = collections.nextCollectionNumber(catalogId, revisionId),
            status = OpenApiCollectionStatus.RUNNING, trigger = OpenApiCollectionTrigger.MANUAL,
            requestedById = actor.id, requestedByName = actor.displayName, settingsSnapshot = profile,
            counts = OpenApiCollectionCounts(total = serviceIds.size), createdAt = now, startedAt = now,
        )
        collections.create(collection, serviceIds)
        val previous = collections.latestCompleted(catalogId, revisionId)
        val previousByService = previous?.let { collections.serviceResults(it.id).associateBy { result -> result.serviceId } }.orEmpty()
        collections.serviceResults(collectionId).forEach { queued ->
            val prior = previousByService[queued.serviceId]
            collections.saveServiceResult(if (prior?.documentHash != null) {
                queued.copy(
                    status = prior.status, attempts = prior.attempts, usedSourceId = "manual-upload",
                    usedSourceKind = null, documentHash = prior.documentHash, errorCode = prior.errorCode,
                    errorDetail = prior.errorDetail, operationCount = prior.operationCount, schemaCount = prior.schemaCount,
                    startedAt = now, finishedAt = now, documentReceivedAt = prior.documentReceivedAt,
                )
            } else {
                queued.copy(status = OpenApiServiceResultStatus.NOT_FOUND, usedSourceId = "manual-upload",
                    errorCode = "MANUAL_SNAPSHOT_NOT_UPLOADED", errorDetail = "No offline snapshot uploaded for this service",
                    startedAt = now, finishedAt = now)
            })
        }
        val hash = sha256(content)
        val contract = parser.parse(hash, content)
        val stored = storage.store(content)
        collections.saveDocument(OpenApiDocument(
            hash, stored.storageKey, contract.inspection.specificationVersion, file.contentType,
            stored.compressedSizeBytes, stored.uncompressedSizeBytes, now,
        ))
        if (!collections.hasParsedContract(hash)) collections.saveContract(hash, contract.operations, contract.schemas)
        val target = requireNotNull(collections.serviceResult(collectionId, serviceId))
        collections.saveServiceResult(target.copy(
            status = OpenApiServiceResultStatus.SUCCESS, usedSourceId = "manual-upload", documentHash = hash,
            errorCode = null, errorDetail = null, operationCount = contract.operations.size, schemaCount = contract.schemas.size,
            startedAt = now, finishedAt = Instant.now(), documentReceivedAt = now,
        ))
        val refreshed = collections.refreshCounts(collectionId)
        val finalStatus = if (refreshed.counts.success == refreshed.counts.total) OpenApiCollectionStatus.COMPLETED
            else OpenApiCollectionStatus.COMPLETED_WITH_ERRORS
        collections.updateStatus(collectionId, finalStatus, startedAt = now, finishedAt = Instant.now())
        matcher.match(collectionId)
        collections.recordAudit("MANUAL_SNAPSHOT_UPLOADED", collectionId, catalogId, actor.id, actor.displayName,
            mapOf("revisionId" to revisionId, "serviceId" to serviceId, "documentHash" to hash))
        return collections.refreshCounts(collectionId)
    }

    private fun sha256(content: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(content).joinToString("") { "%02x".format(it) }
}
