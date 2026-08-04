package com.servicegraph.openapi.controller

import com.servicegraph.catalog.access.service.CatalogAccessService
import com.servicegraph.openapi.dto.OpenApiOperationOverrideRequest
import com.servicegraph.openapi.dto.OpenApiRelationContractResponse
import com.servicegraph.openapi.service.OpenApiRelationContractService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}/relations/{relationId}/openapi-contract")
class OpenApiRelationContractController(
    private val service: OpenApiRelationContractService,
    private val access: CatalogAccessService,
) {
    @GetMapping
    fun contract(
        @PathVariable catalogId: String,
        @PathVariable relationId: String,
        @RequestParam(required = false) revisionId: String?,
        @RequestParam(required = false) collectionId: String?,
    ): OpenApiRelationContractResponse {
        access.requireViewer(catalogId)
        return service.contract(catalogId, relationId, revisionId, collectionId)
    }

    @PutMapping("/override")
    fun override(
        @PathVariable catalogId: String,
        @PathVariable relationId: String,
        @RequestParam(required = false) revisionId: String?,
        @RequestParam collectionId: String,
        @RequestBody request: OpenApiOperationOverrideRequest,
    ): OpenApiRelationContractResponse {
        access.requireEditor(catalogId)
        return service.override(catalogId, relationId, revisionId, collectionId, request)
    }
}
