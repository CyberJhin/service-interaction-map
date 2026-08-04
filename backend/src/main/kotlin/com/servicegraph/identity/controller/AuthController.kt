package com.servicegraph.identity.controller

import com.servicegraph.identity.dto.AuthSessionResponse
import com.servicegraph.identity.dto.InitialSetupRequest
import com.servicegraph.identity.dto.LoginRequest
import com.servicegraph.identity.dto.toResponse
import com.servicegraph.identity.security.LocalUserPrincipal
import com.servicegraph.identity.service.AuthenticationService
import com.servicegraph.identity.service.LocalUserService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class AuthController(
    private val users: LocalUserService,
    private val authenticationService: AuthenticationService,
) {
    @GetMapping("/session")
    fun session(authentication: Authentication?, csrfToken: CsrfToken): AuthSessionResponse {
        csrfToken.token
        val principal = authentication?.principal as? LocalUserPrincipal
        return AuthSessionResponse(
            authenticated = principal != null,
            setupRequired = users.setupRequired(),
            user = principal?.let { users.find(it.id).toResponse() },
        )
    }

    @PostMapping("/setup")
    @ResponseStatus(HttpStatus.CREATED)
    fun setup(
        @Valid @RequestBody body: InitialSetupRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): AuthSessionResponse {
        val user = users.initialSetup(body)
        authenticationService.loginAfterSetup(user.username, body.password, request, response)
        return AuthSessionResponse(true, false, user.toResponse())
    }

    @PostMapping("/login")
    fun login(
        @Valid @RequestBody body: LoginRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): AuthSessionResponse {
        val principal = authenticationService.login(body, request, response)
        return AuthSessionResponse(true, false, users.find(principal.id).toResponse())
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(request: HttpServletRequest, response: HttpServletResponse) {
        authenticationService.logout(request, response)
    }
}
