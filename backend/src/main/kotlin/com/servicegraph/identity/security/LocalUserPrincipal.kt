package com.servicegraph.identity.security

import com.servicegraph.identity.model.LocalUser
import com.servicegraph.identity.model.UserRole
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.userdetails.UserDetails

class LocalUserPrincipal(
    val id: String,
    private val localUsername: String,
    val displayName: String,
    val role: UserRole,
    private val encodedPassword: String,
    private val accountEnabled: Boolean,
) : UserDetails {
    constructor(user: LocalUser) : this(
        id = user.id,
        localUsername = user.username,
        displayName = user.displayName,
        role = user.role,
        encodedPassword = user.passwordHash,
        accountEnabled = user.enabled,
    )

    override fun getAuthorities() = listOf(SimpleGrantedAuthority("ROLE_${role.name}"))
    override fun getPassword(): String = encodedPassword
    override fun getUsername(): String = localUsername
    override fun isEnabled(): Boolean = accountEnabled
}
