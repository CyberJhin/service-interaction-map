package com.servicegraph.identity.security

import com.servicegraph.identity.model.CurrentActor
import com.servicegraph.identity.model.UserRole
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component

@Component
class CurrentActorProvider(
    @Value("\${service-map.security.enabled:false}") private val securityEnabled: Boolean,
) {
    fun current(): CurrentActor {
        if (!securityEnabled) return CurrentActor(null, "local", "Локальная область", UserRole.ADMIN)
        val principal = SecurityContextHolder.getContext().authentication?.principal as? LocalUserPrincipal
            ?: throw org.springframework.security.authentication.AuthenticationCredentialsNotFoundException(
                "Authentication is required",
            )
        return CurrentActor(principal.id, principal.username, principal.displayName, principal.role)
    }
}
