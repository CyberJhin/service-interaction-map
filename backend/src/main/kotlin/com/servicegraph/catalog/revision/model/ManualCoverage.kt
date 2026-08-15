package com.servicegraph.catalog.revision.model

import java.time.Instant

enum class CoverageStatus { UNASSESSED, MANUAL, AUTOMATED, NOT_APPLICABLE }

data class ManualCoverage(
    val id: String,
    val catalogId: String,
    val fromRevisionId: String,
    val toRevisionId: String,
    val integrationIdentity: String,
    val status: CoverageStatus,
    val reference: String?,
    val note: String?,
    val assessedById: String?,
    val assessedByName: String,
    val assessedAt: Instant,
    val version: Long,
)
