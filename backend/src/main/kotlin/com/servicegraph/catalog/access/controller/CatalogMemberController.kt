package com.servicegraph.catalog.access.controller

import com.servicegraph.catalog.access.dto.CatalogMemberResponse
import com.servicegraph.catalog.access.dto.SetCatalogMemberRequest
import com.servicegraph.catalog.access.dto.toResponse
import com.servicegraph.catalog.access.service.CatalogAccessService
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
@RequestMapping("/api/v1/catalogs/{catalogId}/members")
class CatalogMemberController(private val access: CatalogAccessService) {
    @GetMapping
    fun list(@PathVariable catalogId: String): List<CatalogMemberResponse> =
        access.listMembers(catalogId).map { it.toResponse() }

    @GetMapping("/candidates")
    fun candidates(@PathVariable catalogId: String): List<LocalUserResponse> =
        access.candidateUsers(catalogId).map { it.toResponse() }

    @PutMapping
    fun set(
        @PathVariable catalogId: String,
        @Valid @RequestBody request: SetCatalogMemberRequest,
    ): CatalogMemberResponse = access.setMember(catalogId, request.username, request.role).toResponse()

    @DeleteMapping("/{userId}")
    fun delete(@PathVariable catalogId: String, @PathVariable userId: String): ResponseEntity<Void> {
        access.removeMember(catalogId, userId)
        return ResponseEntity.noContent().build()
    }
}
