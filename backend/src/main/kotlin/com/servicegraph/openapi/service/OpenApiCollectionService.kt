package com.servicegraph.openapi.service

import com.servicegraph.catalog.service.CatalogService
import com.servicegraph.identity.model.UserRole
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.openapi.dto.OpenApiCollectionDetailsResponse
import com.servicegraph.openapi.dto.OpenApiCollectionResponse
import com.servicegraph.openapi.dto.toResponse
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service

@Service
class OpenApiCollectionService(
    private val repository: OpenApiCollectionRepository,
    private val coordinator: OpenApiCollectionCoordinator,
    private val catalogs: CatalogService,
    private val actors: CurrentActorProvider,
) {
    fun list(catalogId: String?, revisionId: String?, limit: Int): List<OpenApiCollectionResponse> {
        requireAdmin()
        return repository.list(catalogId, revisionId, limit).map { repository.refreshCounts(it.id).toResponse() }
    }

    fun details(collectionId: String): OpenApiCollectionDetailsResponse {
        requireAdmin()
        val collection = repository.find(collectionId)
            ?: throw NoSuchElementException("OpenAPI collection '$collectionId' was not found")
        return OpenApiCollectionDetailsResponse(
            repository.refreshCounts(collection.id).toResponse(),
            repository.serviceResults(collection.id).map { it.toResponse() },
        )
    }

    fun start(catalogId: String, revisionId: String?): OpenApiCollectionResponse {
        requireAdmin()
        return coordinator.startManual(catalogs.get(catalogId, revisionId)).toResponse()
    }

    fun retry(collectionId: String): OpenApiCollectionResponse {
        requireAdmin()
        return coordinator.retryErrors(collectionId).toResponse()
    }

    fun cancel(collectionId: String) {
        requireAdmin()
        if (!coordinator.cancel(collectionId)) {
            throw IllegalArgumentException("OpenAPI collection cannot be cancelled in its current state")
        }
    }

    private fun requireAdmin() {
        if (actors.current().role != UserRole.ADMIN) throw AccessDeniedException("System administrator role is required")
    }
}
