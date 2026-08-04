package com.servicegraph.catalog.savedmap.controller

import com.servicegraph.catalog.savedmap.dto.CopySavedMapRequest
import com.servicegraph.catalog.savedmap.dto.CreateSavedMapRequest
import com.servicegraph.catalog.savedmap.dto.SavedMapResponse
import com.servicegraph.catalog.savedmap.dto.UpdateSavedMapRequest
import com.servicegraph.catalog.savedmap.dto.SavedMapMigrationPreviewResponse
import com.servicegraph.catalog.savedmap.dto.SavedMapMigrationRequest
import com.servicegraph.catalog.savedmap.dto.toResponse
import com.servicegraph.catalog.savedmap.service.SavedMapService
import com.servicegraph.catalog.access.service.CatalogAccessService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}/saved-maps")
class SavedMapController(
    private val service: SavedMapService,
    private val access: CatalogAccessService,
) {
    @GetMapping
    fun list(
        @PathVariable catalogId: String,
        @RequestParam(required = false) query: String?,
    ): List<SavedMapResponse> {
        access.requireViewer(catalogId)
        return service.list(catalogId, query).map { it.toResponse() }
    }

    @PostMapping
    fun create(
        @PathVariable catalogId: String,
        @Valid @RequestBody request: CreateSavedMapRequest,
    ): ResponseEntity<SavedMapResponse> {
        access.requireViewer(catalogId)
        val savedMap = service.create(catalogId, request)
        return ResponseEntity.created(
            URI.create("/api/v1/catalogs/$catalogId/saved-maps/${savedMap.id}"),
        ).body(savedMap.toResponse())
    }

    @GetMapping("/{savedMapId}")
    fun get(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
    ): SavedMapResponse {
        access.requireViewer(catalogId)
        return service.get(catalogId, savedMapId).toResponse()
    }

    @PutMapping("/{savedMapId}")
    fun update(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @Valid @RequestBody request: UpdateSavedMapRequest,
    ): SavedMapResponse {
        access.requireViewer(catalogId)
        return service.update(catalogId, savedMapId, request).toResponse()
    }

    @PostMapping("/{savedMapId}/copies")
    fun copy(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @Valid @RequestBody request: CopySavedMapRequest = CopySavedMapRequest(),
    ): ResponseEntity<SavedMapResponse> {
        access.requireViewer(catalogId)
        val savedMap = service.copy(catalogId, savedMapId, request)
        return ResponseEntity.created(
            URI.create("/api/v1/catalogs/$catalogId/saved-maps/${savedMap.id}"),
        ).body(savedMap.toResponse())
    }

    @PostMapping("/{savedMapId}/migration-preview")
    fun migrationPreview(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @Valid @RequestBody request: SavedMapMigrationRequest = SavedMapMigrationRequest(),
    ): SavedMapMigrationPreviewResponse {
        access.requireViewer(catalogId)
        return service.migrationPreview(catalogId, savedMapId, request)
    }

    @PostMapping("/{savedMapId}/migration-copies")
    fun migrationCopy(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @Valid @RequestBody request: SavedMapMigrationRequest = SavedMapMigrationRequest(),
    ): ResponseEntity<SavedMapResponse> {
        access.requireViewer(catalogId)
        val savedMap = service.migrationCopy(catalogId, savedMapId, request)
        return ResponseEntity.created(
            URI.create("/api/v1/catalogs/$catalogId/saved-maps/${savedMap.id}"),
        ).body(savedMap.toResponse())
    }

    @DeleteMapping("/{savedMapId}")
    fun delete(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
    ): ResponseEntity<Void> {
        access.requireViewer(catalogId)
        service.delete(catalogId, savedMapId)
        return ResponseEntity.noContent().build()
    }
}
