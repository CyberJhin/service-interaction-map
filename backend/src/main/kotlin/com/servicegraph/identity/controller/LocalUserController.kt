package com.servicegraph.identity.controller

import com.servicegraph.identity.dto.CreateLocalUserRequest
import com.servicegraph.identity.dto.LocalUserResponse
import com.servicegraph.identity.dto.toResponse
import com.servicegraph.identity.service.LocalUserService
import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class LocalUserController(
    private val service: LocalUserService,
) {
    @GetMapping
    fun list(): List<LocalUserResponse> = service.list().map { it.toResponse() }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody request: CreateLocalUserRequest): LocalUserResponse =
        service.create(request).toResponse()
}
