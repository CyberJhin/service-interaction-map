package com.servicegraph.catalog.controller

import com.servicegraph.catalog.dto.ServiceDetailsResponse
import com.servicegraph.catalog.dto.ServiceSummaryResponse
import com.servicegraph.catalog.dto.ServiceSourceResponse
import com.servicegraph.catalog.mapper.ServiceMapper
import com.servicegraph.catalog.service.CatalogService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}/services")
class ServiceController(
    private val catalogService: CatalogService,
) {
    @GetMapping
    fun services(
        @PathVariable catalogId: String,
        @RequestParam(required = false) query: String?,
        @RequestParam(required = false) revisionId: String?,
    ): List<ServiceSummaryResponse> = ServiceMapper.summaries(catalogService.get(catalogId, revisionId), query)

    @GetMapping("/{serviceId}")
    fun service(
        @PathVariable catalogId: String,
        @PathVariable serviceId: String,
        @RequestParam(required = false) revisionId: String?,
    ): ServiceDetailsResponse = ServiceMapper.details(catalogService.get(catalogId, revisionId), serviceId)

    @GetMapping("/{serviceId}/source")
    fun source(
        @PathVariable catalogId: String,
        @PathVariable serviceId: String,
        @RequestParam(required = false) revisionId: String?,
    ): ServiceSourceResponse = catalogService.serviceSource(catalogId, serviceId, revisionId)
}
