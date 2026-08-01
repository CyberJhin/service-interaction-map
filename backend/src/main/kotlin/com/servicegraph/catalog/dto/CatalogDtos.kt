package com.servicegraph.catalog.dto

import com.servicegraph.catalog.model.CatalogStatus
import com.servicegraph.catalog.model.ImportSummary
import com.servicegraph.catalog.access.model.CatalogRole
import java.time.Instant

data class CatalogImportResponse(
    val catalogId: String,
    val status: CatalogStatus,
    val revisionId: String? = null,
)

data class CatalogStatusResponse(
    val catalogId: String,
    val name: String?,
    val status: CatalogStatus,
    val progress: Int,
    val summary: ImportSummary?,
    val failureCode: String?,
    val failureDetail: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val currentRevisionId: String? = null,
    val currentRevisionNumber: Int = 1,
    val role: CatalogRole = CatalogRole.OWNER,
)
