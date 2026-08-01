package com.servicegraph.identity.model

import java.time.Instant

enum class UserRole {
    ADMIN,
    USER,
}

data class LocalUser(
    val id: String,
    val username: String,
    val displayName: String,
    val passwordHash: String,
    val role: UserRole,
    val enabled: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class CurrentActor(
    val id: String?,
    val username: String,
    val displayName: String,
    val role: UserRole,
)
