package com.servicegraph.openapi.service

import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.task.TaskExecutor
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.UUID

@Service
class OpenApiCollectionCoordinator(
    private val repository: OpenApiCollectionRepository,
    private val profiles: OpenApiProfileService,
    private val actors: CurrentActorProvider,
    private val runner: OpenApiCollectionRunner,
    @Qualifier("openApiCollectionTaskExecutor") private val executor: TaskExecutor,
    @Value("\${service-map.openapi.auto-collect:false}") private val autoCollect: Boolean,
) {
    fun startAutomatic(catalog: PersistedCatalog): OpenApiCollection? {
        if (!autoCollect) return null
        val revisionId = catalog.currentRevisionId ?: return null
        val services = catalog.parsingResult?.services.orEmpty().map { it.identity.canonicalId }
        return start(catalog.catalogId, revisionId, services, OpenApiCollectionTrigger.CATALOG_IMPORT)
    }

    @Synchronized
    fun startManual(catalog: PersistedCatalog): OpenApiCollection {
        val revisionId = requireNotNull(catalog.currentRevisionId) { "Catalog has no active revision" }
        val services = catalog.parsingResult?.services.orEmpty().map { it.identity.canonicalId }
        return start(catalog.catalogId, revisionId, services, OpenApiCollectionTrigger.MANUAL)
    }

    @Synchronized
    fun retryErrors(collectionId: String): OpenApiCollection {
        val source = repository.find(collectionId) ?: throw NoSuchElementException("OpenAPI collection '$collectionId' was not found")
        val services = repository.serviceResults(collectionId)
            .filter { it.status != OpenApiServiceResultStatus.SUCCESS }
            .map { it.serviceId }
        require(services.isNotEmpty()) { "OpenAPI collection has no failed services" }
        return start(source.catalogId, source.catalogRevisionId, services, OpenApiCollectionTrigger.RETRY_ERRORS)
    }

    fun cancel(collectionId: String): Boolean {
        val collection = repository.find(collectionId) ?: return false
        val cancelled = repository.requestCancellation(collectionId)
        if (cancelled) {
            val actor = actors.current()
            repository.recordAudit("COLLECTION_CANCEL_REQUESTED", collectionId, collection.catalogId, actor.id, actor.displayName)
        }
        return cancelled
    }

    private fun start(
        catalogId: String,
        revisionId: String,
        serviceIds: List<String>,
        trigger: OpenApiCollectionTrigger,
    ): OpenApiCollection {
        val actor = actors.current()
        val profile = profiles.currentProfile()
        require(profile.active) { "OpenAPI profile '${profile.displayName}' is disabled" }
        val now = Instant.now()
        val collection = OpenApiCollection(
            id = "openapi-collection-${UUID.randomUUID()}",
            catalogId = catalogId,
            catalogRevisionId = revisionId,
            number = repository.nextCollectionNumber(catalogId, revisionId),
            status = OpenApiCollectionStatus.QUEUED,
            trigger = trigger,
            requestedById = actor.id,
            requestedByName = actor.displayName,
            settingsSnapshot = profile,
            counts = OpenApiCollectionCounts(total = serviceIds.distinct().size),
            createdAt = now,
        )
        repository.create(collection, serviceIds.distinct())
        repository.recordAudit(
            action = "COLLECTION_STARTED",
            collectionId = collection.id,
            catalogId = catalogId,
            actorId = actor.id,
            actorName = actor.displayName,
            details = mapOf("trigger" to trigger.name, "revisionId" to revisionId, "serviceCount" to serviceIds.distinct().size),
        )
        executor.execute { runner.run(collection.id) }
        return requireNotNull(repository.find(collection.id))
    }
}
