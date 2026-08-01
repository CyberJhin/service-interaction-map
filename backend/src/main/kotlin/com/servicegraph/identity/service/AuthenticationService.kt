package com.servicegraph.identity.service

import com.servicegraph.identity.dto.LoginRequest
import com.servicegraph.identity.exception.InvalidCredentialsException
import com.servicegraph.identity.security.LocalUserPrincipal
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler
import org.springframework.security.web.context.SecurityContextRepository
import org.springframework.stereotype.Service

@Service
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class AuthenticationService(
    private val authenticationManager: AuthenticationManager,
    private val securityContextRepository: SecurityContextRepository,
) {
    fun login(login: LoginRequest, request: HttpServletRequest, response: HttpServletResponse): LocalUserPrincipal {
        val authentication = try {
            authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(login.username.trim().lowercase(), login.password),
            )
        } catch (_: org.springframework.security.core.AuthenticationException) {
            throw InvalidCredentialsException()
        }
        val context = SecurityContextHolder.createEmptyContext().also { it.authentication = authentication }
        SecurityContextHolder.setContext(context)
        if (request.getSession(false) != null) request.changeSessionId()
        securityContextRepository.saveContext(context, request, response)
        return authentication.principal as LocalUserPrincipal
    }

    fun loginAfterSetup(username: String, password: String, request: HttpServletRequest, response: HttpServletResponse) =
        login(LoginRequest(username, password), request, response)

    fun logout(request: HttpServletRequest, response: HttpServletResponse) {
        SecurityContextLogoutHandler().logout(request, response, SecurityContextHolder.getContext().authentication)
    }
}
