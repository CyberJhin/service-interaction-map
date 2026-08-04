package com.servicegraph.catalog.model

import com.servicegraph.catalog.graph.model.BindingOverride
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.parsing.model.CatalogParsingResult
import java.time.Instant

enum class CatalogStatus {
    PROCESSING,
    READY,
    FAILED,
}

data class ImportSummary(
    val services: Int,
    val yamlFiles: Int,
    val restIntegrations: Int,
    val messageBindings: Int,
    val relations: Int,
    val warnings: Int,
    val errors: Int,
)

data class PersistedCatalog(
    val catalogId: String,
    val name: String?,
    val status: CatalogStatus,
    val progress: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
    val summary: ImportSummary?,
    val parsingResult: CatalogParsingResult?,
    val graph: ServiceGraph?,
    val aliases: Map<String, String> = emptyMap(),
    val bindingOverrides: Map<String, Map<String, BindingOverride>> = emptyMap(),
    val failureCode: String? = null,
    val failureDetail: String? = null,
    val currentRevisionId: String? = null,
    val currentRevisionNumber: Int = 1,
    val sourceHash: String? = null,
)

data class CatalogRevision(
    val id: String,
    val catalogId: String,
    val number: Int,
    val sourceHash: String,
    val createdAt: Instant,
    val summary: ImportSummary,
    val active: Boolean,
)
