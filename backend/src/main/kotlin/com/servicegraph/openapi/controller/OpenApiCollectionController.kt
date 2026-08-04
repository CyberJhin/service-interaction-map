package com.servicegraph.openapi.controller

import com.servicegraph.openapi.dto.OpenApiCollectionDetailsResponse
import com.servicegraph.openapi.dto.OpenApiCollectionResponse
import com.servicegraph.openapi.service.OpenApiCollectionService
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/openapi/collections")
@PreAuthorize("hasRole('ADMIN')")
class OpenApiCollectionController(
    private val service: OpenApiCollectionService,
) {
    @GetMapping
    fun list(
        @RequestParam(required = false) catalogId: String?,
        @RequestParam(required = false) revisionId: String?,
        @RequestParam(defaultValue = "100") limit: Int,
    ): List<OpenApiCollectionResponse> = service.list(catalogId, revisionId, limit)

    @GetMapping("/{collectionId}")
    fun details(@PathVariable collectionId: String): OpenApiCollectionDetailsResponse = service.details(collectionId)

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun start(
        @RequestParam catalogId: String,
        @RequestParam(required = false) revisionId: String?,
    ): OpenApiCollectionResponse = service.start(catalogId, revisionId)

    @PostMapping("/{collectionId}/retry-errors")
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun retry(@PathVariable collectionId: String): OpenApiCollectionResponse = service.retry(collectionId)

    @PostMapping("/{collectionId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancel(@PathVariable collectionId: String) = service.cancel(collectionId)
}
