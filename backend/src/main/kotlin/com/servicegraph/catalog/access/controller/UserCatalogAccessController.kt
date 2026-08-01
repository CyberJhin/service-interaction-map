package com.servicegraph.catalog.access.controller

import com.servicegraph.catalog.access.dto.UserCatalogAccessResponse
import com.servicegraph.catalog.access.service.CatalogAccessService
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/users/{userId}/catalog-access")
@PreAuthorize("hasRole('ADMIN')")
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class UserCatalogAccessController(
    private val access: CatalogAccessService,
) {
    @GetMapping
    fun list(@PathVariable userId: String): List<UserCatalogAccessResponse> = access.accessForUser(userId)
}
