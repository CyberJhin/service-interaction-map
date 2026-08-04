package com.servicegraph.catalog.savedmap.controller

import com.servicegraph.catalog.access.service.CatalogAccessService
import com.servicegraph.catalog.savedmap.dto.SavedMapMemberResponse
import com.servicegraph.catalog.savedmap.dto.SavedMapResponse
import com.servicegraph.catalog.savedmap.dto.SetSavedMapMemberRequest
import com.servicegraph.catalog.savedmap.dto.SetSavedMapVisibilityRequest
import com.servicegraph.catalog.savedmap.dto.toResponse
import com.servicegraph.catalog.savedmap.service.SavedMapService
import com.servicegraph.identity.dto.LocalUserResponse
import com.servicegraph.identity.dto.toResponse
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}/saved-maps/{savedMapId}")
class SavedMapAccessController(
    private val service: SavedMapService,
    private val catalogAccess: CatalogAccessService,
) {
    @GetMapping("/members")
    fun members(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
    ): List<SavedMapMemberResponse> {
        catalogAccess.requireViewer(catalogId)
        return service.members(catalogId, savedMapId).map { it.toResponse() }
    }

    @GetMapping("/members/candidates")
    fun memberCandidates(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
    ): List<LocalUserResponse> {
        catalogAccess.requireViewer(catalogId)
        return service.memberCandidates(catalogId, savedMapId).map { it.toResponse() }
    }

    @PutMapping("/members")
    fun setMember(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @Valid @RequestBody request: SetSavedMapMemberRequest,
    ): SavedMapMemberResponse {
        catalogAccess.requireViewer(catalogId)
        return service.setMember(catalogId, savedMapId, request.username, request.role).toResponse()
    }

    @DeleteMapping("/members/{userId}")
    fun removeMember(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @PathVariable userId: String,
    ): ResponseEntity<Void> {
        catalogAccess.requireViewer(catalogId)
        service.removeMember(catalogId, savedMapId, userId)
        return ResponseEntity.noContent().build()
    }

    @PutMapping("/visibility")
    fun setVisibility(
        @PathVariable catalogId: String,
        @PathVariable savedMapId: String,
        @Valid @RequestBody request: SetSavedMapVisibilityRequest,
    ): SavedMapResponse {
        catalogAccess.requireViewer(catalogId)
        return service.setVisibility(catalogId, savedMapId, request.visibility, request.version).toResponse()
    }
}
