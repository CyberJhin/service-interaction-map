package com.servicegraph.catalog.revision.service

import com.servicegraph.catalog.revision.dto.ManualCoverageHistoryEntry
import com.servicegraph.catalog.revision.dto.UpdateManualCoverageRequest
import com.servicegraph.catalog.revision.model.ManualCoverage
import com.servicegraph.catalog.revision.repository.ManualCoverageRepository
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.catalog.repository.CatalogRepository
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.time.Instant

@Service
class ManualCoverageService(
    private val repository: ManualCoverageRepository,
    private val actorProvider: CurrentActorProvider,
    private val catalogs: CatalogRepository,
    private val changes: IntegrationChangeDetector,
) {
    fun list(catalogId: String, from: String, to: String) = repository.list(catalogId, from, to)

    fun update(catalogId: String, from: String, to: String, request: UpdateManualCoverageRequest): ManualCoverage {
        val before = catalogs.findRevision(catalogId, from)
        val after = catalogs.findRevision(catalogId, to)
        require(changes.compare(before.graph, after.graph).any { it.stableIdentity == request.integrationIdentity }) {
            "Integration identity does not belong to the selected catalog versions"
        }
        val actor = actorProvider.current()
        val id = hash("$catalogId|$from|$to|${request.integrationIdentity}").take(48)
        val existing = repository.list(catalogId, from, to).find { it.id == id }
        return repository.save(ManualCoverage(
            id = id, catalogId = catalogId, fromRevisionId = from, toRevisionId = to,
            integrationIdentity = request.integrationIdentity, status = request.status,
            reference = request.reference?.trim()?.takeIf(String::isNotEmpty),
            note = request.note?.trim()?.takeIf(String::isNotEmpty),
            assessedById = actor.id, assessedByName = actor.displayName, assessedAt = Instant.now(),
            version = (existing?.version ?: 0) + 1,
        ))
    }

    fun history(catalogId: String, coverageId: String): List<ManualCoverageHistoryEntry> {
        val values = repository.history(coverageId)
            .filter { it.catalogId == catalogId }
            .sortedBy(ManualCoverage::version)
        return values.mapIndexed { index, current ->
            ManualCoverageHistoryEntry(values.getOrNull(index - 1), current)
        }.sortedByDescending { it.current.version }
    }

    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
