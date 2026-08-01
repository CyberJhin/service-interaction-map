package com.servicegraph.catalog.controller

import com.servicegraph.catalog.dto.CatalogImportResponse
import com.servicegraph.catalog.dto.CatalogStatusResponse
import com.servicegraph.catalog.service.CatalogImportService
import com.servicegraph.catalog.service.CatalogService
import com.servicegraph.catalog.access.dto.CatalogSummaryResponse
import com.servicegraph.catalog.access.service.CatalogAccessService
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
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
@RequestMapping("/api/v1/catalogs")
class CatalogController(
    private val importService: CatalogImportService,
    private val catalogService: CatalogService,
    private val access: CatalogAccessService,
) {
    @GetMapping
    fun list(): List<CatalogSummaryResponse> = access.listCatalogs()

    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun importCatalog(
        @RequestPart("file") file: MultipartFile,
        @RequestParam(required = false) name: String?,
    ): ResponseEntity<CatalogImportResponse> {
        val catalog = importService.import(file, name)
        access.grantOwner(catalog.catalogId)
        return ResponseEntity.created(URI.create("/api/v1/catalogs/${catalog.catalogId}"))
            .body(CatalogImportResponse(catalog.catalogId, catalog.status, catalog.currentRevisionId))
    }

    @GetMapping("/{catalogId}/status")
    fun status(@PathVariable catalogId: String): CatalogStatusResponse {
        val role = access.requireViewer(catalogId)
        val catalog = catalogService.get(catalogId)
        return CatalogStatusResponse(
            catalogId = catalog.catalogId,
            name = catalog.name,
            status = catalog.status,
            progress = catalog.progress,
            summary = catalog.summary,
            failureCode = catalog.failureCode,
            failureDetail = catalog.failureDetail,
            createdAt = catalog.createdAt,
            updatedAt = catalog.updatedAt,
            currentRevisionId = catalog.currentRevisionId,
            currentRevisionNumber = catalog.currentRevisionNumber,
            role = role,
        )
    }

    @DeleteMapping("/{catalogId}")
    fun delete(@PathVariable catalogId: String): ResponseEntity<Void> {
        access.requireOwner(catalogId)
        catalogService.delete(catalogId)
        return ResponseEntity.noContent().build()
    }
}
