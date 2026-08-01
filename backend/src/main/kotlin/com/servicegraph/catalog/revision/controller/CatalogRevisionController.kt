package com.servicegraph.catalog.revision.controller

import com.servicegraph.catalog.revision.dto.CatalogRevisionComparisonResponse
import com.servicegraph.catalog.revision.dto.CatalogRevisionResponse
import com.servicegraph.catalog.revision.dto.toResponse
import com.servicegraph.catalog.revision.service.CatalogRevisionService
import com.servicegraph.catalog.access.service.CatalogAccessService
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.net.URI

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}/revisions")
class CatalogRevisionController(
    private val service: CatalogRevisionService,
    private val access: CatalogAccessService,
) {
    @GetMapping
    fun list(@PathVariable catalogId: String): List<CatalogRevisionResponse> {
        access.requireViewer(catalogId)
        return service.list(catalogId).map { it.toResponse() }
    }

    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun import(
        @PathVariable catalogId: String,
        @RequestPart("file") file: MultipartFile,
    ): ResponseEntity<CatalogRevisionResponse> {
        access.requireEditor(catalogId)
        val revision = service.import(catalogId, file)
        return ResponseEntity.created(URI.create("/api/v1/catalogs/$catalogId/revisions/${revision.id}"))
            .body(revision.toResponse())
    }

    @GetMapping("/compare")
    fun compare(
        @PathVariable catalogId: String,
        @RequestParam from: String,
        @RequestParam to: String,
    ): CatalogRevisionComparisonResponse {
        access.requireViewer(catalogId)
        return service.compare(catalogId, from, to)
    }
}
