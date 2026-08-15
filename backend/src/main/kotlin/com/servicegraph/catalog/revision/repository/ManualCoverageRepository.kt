package com.servicegraph.catalog.revision.repository

import com.servicegraph.catalog.revision.model.ManualCoverage

interface ManualCoverageRepository {
    fun list(catalogId: String, fromRevisionId: String, toRevisionId: String): List<ManualCoverage>
    fun save(value: ManualCoverage): ManualCoverage
    fun history(coverageId: String): List<ManualCoverage>
}
