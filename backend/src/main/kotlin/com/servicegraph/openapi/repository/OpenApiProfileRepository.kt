package com.servicegraph.openapi.repository

import com.servicegraph.openapi.model.OpenApiProfile

interface OpenApiProfileRepository {
    fun find(profileId: String = "dev"): OpenApiProfile?
    fun update(profile: OpenApiProfile, expectedVersion: Long): Boolean
    fun recordAudit(
        action: String,
        profileId: String?,
        actorId: String?,
        actorName: String,
        details: Map<String, Any?>,
    )
}
