package com.servicegraph.catalog.revision.repository

import com.servicegraph.catalog.revision.model.ManualCoverage
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository
import java.util.concurrent.ConcurrentHashMap

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "file", matchIfMissing = true)
class InMemoryManualCoverageRepository : ManualCoverageRepository {
    private val current = ConcurrentHashMap<String, ManualCoverage>()
    private val events = ConcurrentHashMap<String, MutableList<ManualCoverage>>()

    override fun list(catalogId: String, fromRevisionId: String, toRevisionId: String) = current.values
        .filter { it.catalogId == catalogId && it.fromRevisionId == fromRevisionId && it.toRevisionId == toRevisionId }
        .sortedBy(ManualCoverage::integrationIdentity)

    @Synchronized
    override fun save(value: ManualCoverage): ManualCoverage {
        current[value.id] = value
        events.computeIfAbsent(value.id) { mutableListOf() }.add(value)
        return value
    }

    override fun history(coverageId: String) = events[coverageId].orEmpty().sortedByDescending(ManualCoverage::version)
}
