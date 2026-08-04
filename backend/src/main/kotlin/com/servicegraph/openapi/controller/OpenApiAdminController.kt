package com.servicegraph.openapi.controller

import com.servicegraph.openapi.dto.OpenApiProfileResponse
import com.servicegraph.openapi.dto.OpenApiUrlPreviewResponse
import com.servicegraph.openapi.dto.PreviewOpenApiProfileRequest
import com.servicegraph.openapi.dto.UpdateOpenApiProfileRequest
import com.servicegraph.openapi.service.OpenApiProfileService
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/openapi")
@PreAuthorize("hasRole('ADMIN')")
class OpenApiAdminController(
    private val service: OpenApiProfileService,
) {
    @GetMapping("/profile")
    fun profile(): OpenApiProfileResponse = service.get()

    @PutMapping("/profile")
    fun update(@Valid @RequestBody request: UpdateOpenApiProfileRequest): OpenApiProfileResponse =
        service.update(request)

    @PostMapping("/preview")
    fun preview(@Valid @RequestBody request: PreviewOpenApiProfileRequest): OpenApiUrlPreviewResponse =
        service.preview(request)
}
