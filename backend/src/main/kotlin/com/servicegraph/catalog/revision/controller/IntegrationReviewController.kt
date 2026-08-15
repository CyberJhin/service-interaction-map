package com.servicegraph.catalog.revision.controller

import com.servicegraph.catalog.access.service.CatalogAccessService
import com.servicegraph.catalog.revision.dto.CatalogRevisionComparisonResponse
import com.servicegraph.catalog.revision.dto.UpdateManualCoverageRequest
import com.servicegraph.catalog.revision.model.ManualCoverage
import com.servicegraph.catalog.revision.service.CatalogRevisionService
import com.servicegraph.catalog.revision.service.ManualCoverageService
import com.servicegraph.openapi.dto.OpenApiCollectionResponse
import com.servicegraph.openapi.dto.toResponse
import com.servicegraph.openapi.service.ManualOpenApiSnapshotService
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}/revisions")
class IntegrationReviewController(
    private val revisions: CatalogRevisionService,
    private val access: CatalogAccessService,
    private val coverage: ManualCoverageService,
    private val manualOpenApiSnapshots: ManualOpenApiSnapshotService,
) {
    @GetMapping("/compare")
    fun compare(
        @PathVariable catalogId: String,
        @RequestParam from: String,
        @RequestParam to: String,
    ): CatalogRevisionComparisonResponse {
        access.requireViewer(catalogId)
        return revisions.compare(catalogId, from, to)
    }

    @GetMapping("/compare/coverage")
    fun coverage(
        @PathVariable catalogId: String,
        @RequestParam from: String,
        @RequestParam to: String,
    ): List<ManualCoverage> {
        access.requireViewer(catalogId)
        return coverage.list(catalogId, from, to)
    }

    @PutMapping("/compare/coverage")
    fun updateCoverage(
        @PathVariable catalogId: String,
        @RequestParam from: String,
        @RequestParam to: String,
        @Valid @RequestBody request: UpdateManualCoverageRequest,
    ): ManualCoverage {
        access.requireEditor(catalogId)
        return coverage.update(catalogId, from, to, request)
    }

    @GetMapping("/compare/coverage/{coverageId}/history")
    fun coverageHistory(
        @PathVariable catalogId: String,
        @PathVariable coverageId: String,
    ): List<ManualCoverage> {
        access.requireViewer(catalogId)
        return coverage.history(catalogId, coverageId)
    }

    @PostMapping("/{revisionId}/openapi-snapshots", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun uploadOpenApiSnapshot(
        @PathVariable catalogId: String,
        @PathVariable revisionId: String,
        @RequestParam serviceId: String,
        @RequestPart("file") file: MultipartFile,
    ): OpenApiCollectionResponse {
        access.requireEditor(catalogId)
        return manualOpenApiSnapshots.upload(catalogId, revisionId, serviceId, file).toResponse()
    }
}
