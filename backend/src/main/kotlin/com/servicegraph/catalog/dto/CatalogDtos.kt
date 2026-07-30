package com.servicegraph.catalog.dto

import com.servicegraph.catalog.model.CatalogStatus
import com.servicegraph.catalog.model.ImportSummary
import java.time.Instant

data class CatalogImportResponse(
    val catalogId: String,
    val status: CatalogStatus,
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
)
