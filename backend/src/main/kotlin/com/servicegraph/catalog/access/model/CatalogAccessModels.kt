package com.servicegraph.catalog.access.model

import java.time.Instant

enum class CatalogRole(val level: Int) {
    VIEWER(1),
    EDITOR(2),
    OWNER(3),
}

data class CatalogMembership(
    val catalogId: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val role: CatalogRole,
    val grantedById: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)
