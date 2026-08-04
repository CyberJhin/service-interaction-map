package com.servicegraph.catalog.revision.dto

import com.servicegraph.catalog.model.CatalogRevision
import com.servicegraph.catalog.model.ImportSummary
import java.time.Instant

data class CatalogRevisionResponse(
    val id: String,
    val catalogId: String,
    val number: Int,
    val sourceHash: String,
    val createdAt: Instant,
    val summary: ImportSummary,
    val active: Boolean,
)

data class RevisionChangeSet(
    val added: List<String>,
    val removed: List<String>,
    val changed: List<String>,
)

data class CatalogRevisionComparisonResponse(
    val fromRevision: CatalogRevisionResponse,
    val toRevision: CatalogRevisionResponse,
    val services: RevisionChangeSet,
    val relations: RevisionChangeSet,
)

fun CatalogRevision.toResponse() = CatalogRevisionResponse(
    id, catalogId, number, sourceHash, createdAt, summary, active,
)
