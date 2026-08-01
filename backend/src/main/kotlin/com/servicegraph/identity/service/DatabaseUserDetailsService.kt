package com.servicegraph.identity.service

import com.servicegraph.identity.repository.LocalUserRepository
import com.servicegraph.identity.security.LocalUserPrincipal
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Service

@Service
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class DatabaseUserDetailsService(
    private val repository: LocalUserRepository,
) : UserDetailsService {
    override fun loadUserByUsername(username: String): LocalUserPrincipal = repository
        .findByUsername(username.trim().lowercase())
        ?.let(::LocalUserPrincipal)
        ?: throw UsernameNotFoundException("User was not found")
}
