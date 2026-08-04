package com.servicegraph.catalog.savedmap.controller

import com.servicegraph.catalog.access.service.CatalogAccessService
import com.servicegraph.catalog.savedmap.dto.RestoreSavedMapRequest
import com.servicegraph.catalog.savedmap.dto.SavedMapAuditEventResponse
import com.servicegraph.catalog.savedmap.dto.SavedMapResponse
import com.servicegraph.catalog.savedmap.dto.SavedMapVersionResponse
import com.servicegraph.catalog.savedmap.dto.toResponse
import com.servicegraph.catalog.savedmap.service.SavedMapService
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}/saved-maps/{savedMapId}")
class SavedMapHistoryController(
    private val service: SavedMapService,
    private val catalogAccess: CatalogAccessService,
) {
    @GetMapping("/history")
    fun history(@PathVariable catalogId: String, @PathVariable savedMapId: String): List<SavedMapVersionResponse> {
        catalogAccess.requireViewer(catalogId)
        return service.history(catalogId, savedMapId).map { it.toResponse() }
    }

    @GetMapping("/history/{version}")
    fun version(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @PathVariable version: Long,
    ): SavedMapVersionResponse {
        catalogAccess.requireViewer(catalogId)
        return service.historyVersion(catalogId, savedMapId, version).toResponse()
    }

    @PostMapping("/restore")
    fun restore(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @Valid @RequestBody request: RestoreSavedMapRequest,
    ): SavedMapResponse {
        catalogAccess.requireViewer(catalogId)
        return service.restore(catalogId, savedMapId, request.sourceVersion, request.expectedVersion).toResponse()
    }

    @GetMapping("/activity")
    fun activity(@PathVariable catalogId: String, @PathVariable savedMapId: String): List<SavedMapAuditEventResponse> {
        catalogAccess.requireViewer(catalogId)
        return service.activity(catalogId, savedMapId).map { it.toResponse() }
    }
}
