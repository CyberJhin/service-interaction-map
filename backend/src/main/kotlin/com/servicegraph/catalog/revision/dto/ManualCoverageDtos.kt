package com.servicegraph.catalog.revision.dto

import com.servicegraph.catalog.revision.model.CoverageStatus
import com.servicegraph.catalog.revision.model.ManualCoverage
import jakarta.validation.constraints.Size

data class UpdateManualCoverageRequest(
    @field:Size(min = 1, max = 4096) val integrationIdentity: String,
    val status: CoverageStatus,
    @field:Size(max = 2048) val reference: String? = null,
    @field:Size(max = 4000) val note: String? = null,
)

data class ManualCoverageHistoryEntry(
    val previous: ManualCoverage?,
    val current: ManualCoverage,
)
