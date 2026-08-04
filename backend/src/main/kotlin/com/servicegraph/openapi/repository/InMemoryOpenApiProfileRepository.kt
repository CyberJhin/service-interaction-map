package com.servicegraph.openapi.repository

import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiRoutingGroup
import com.servicegraph.openapi.model.OpenApiRoutingRule
import com.servicegraph.openapi.model.OpenApiSource
import com.servicegraph.openapi.model.OpenApiSourceKind
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "file", matchIfMissing = true)
class InMemoryOpenApiProfileRepository : OpenApiProfileRepository {
    private val value = AtomicReference(defaultProfile())

    override fun find(profileId: String): OpenApiProfile? = value.get().takeIf { it.id == profileId }

    override fun update(profile: OpenApiProfile, expectedVersion: Long): Boolean {
        while (true) {
            val current = value.get()
            if (current.id != profile.id || current.version != expectedVersion) return false
            if (value.compareAndSet(current, profile)) return true
        }
    }

    override fun recordAudit(
        action: String,
        profileId: String?,
        actorId: String?,
        actorName: String,
        details: Map<String, Any?>,
    ) = Unit

    private fun defaultProfile(): OpenApiProfile {
        val now = Instant.now()
        return OpenApiProfile(
            id = "dev",
            displayName = "DEV",
            active = true,
            prefixMatch = "ch-",
            maxParallelRequests = 8,
            connectTimeoutMs = 2_000,
            readTimeoutMs = 10_000,
            maxDocumentBytes = 10L * 1024 * 1024,
            maxRetries = 1,
            allowedHosts = listOf("host1", "*.dev.company.local"),
            version = 1,
            sources = listOf(
                OpenApiSource(
                    "common-gateway",
                    "Общий gateway",
                    OpenApiSourceKind.COMMON_GATEWAY,
                    "http://host1/api/v1/{serviceId}/v3/api-docs",
                    true,
                ),
                OpenApiSource(
                    "individual-host",
                    "Индивидуальный host",
                    OpenApiSourceKind.INDIVIDUAL_HOST,
                    "http://{serviceId}.dev.company.local/{serviceId}/v3/api-docs",
                    true,
                ),
            ),
            routing = listOf(
                OpenApiRoutingRule(OpenApiRoutingGroup.PREFIX, "individual-host", 1),
                OpenApiRoutingRule(OpenApiRoutingGroup.PREFIX, "common-gateway", 2),
                OpenApiRoutingRule(OpenApiRoutingGroup.DEFAULT, "common-gateway", 1),
                OpenApiRoutingRule(OpenApiRoutingGroup.DEFAULT, "individual-host", 2),
            ),
            createdAt = now,
            updatedAt = now,
            updatedById = null,
        )
    }
}
