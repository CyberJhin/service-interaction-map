package com.servicegraph.identity.security

import com.servicegraph.identity.repository.LocalUserRepository
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.context.SecurityContextRepository
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

@Component
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class LocalUserStateFilter(
    private val users: LocalUserRepository,
    private val securityContexts: SecurityContextRepository,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val currentAuthentication = SecurityContextHolder.getContext().authentication
        val currentPrincipal = currentAuthentication?.principal as? LocalUserPrincipal
        if (currentPrincipal == null) {
            filterChain.doFilter(request, response)
            return
        }

        val user = users.findById(currentPrincipal.id)
        if (user == null || !user.enabled) {
            SecurityContextHolder.clearContext()
            request.getSession(false)?.invalidate()
            filterChain.doFilter(request, response)
            return
        }

        val refreshedPrincipal = LocalUserPrincipal(user)
        val refreshedAuthentication = UsernamePasswordAuthenticationToken.authenticated(
            refreshedPrincipal,
            refreshedPrincipal.password,
            refreshedPrincipal.authorities,
        ).also { it.details = currentAuthentication.details }
        SecurityContextHolder.getContext().authentication = refreshedAuthentication
        securityContexts.saveContext(SecurityContextHolder.getContext(), request, response)
        filterChain.doFilter(request, response)
    }
}
