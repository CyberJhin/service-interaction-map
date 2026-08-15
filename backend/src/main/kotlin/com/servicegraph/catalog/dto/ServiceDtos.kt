package com.servicegraph.catalog.dto

import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.RawMessageBinding
import com.servicegraph.parsing.model.RawRestIntegration

data class DiagnosticCountsResponse(
    val warning: Int,
    val error: Int,
)

data class ServiceSummaryResponse(
    val id: String,
    val displayName: String,
    val resolved: Boolean,
    val declaredName: String?,
    val directoryName: String?,
    val sourceFile: String?,
    val diagnosticCounts: DiagnosticCountsResponse,
)

data class ServiceDetailsResponse(
    val service: ServiceSummaryResponse,
    val aliases: Set<String>,
    val restIntegrations: List<RawRestIntegration>,
    val messageBindings: List<RawMessageBinding>,
    val incomingRelations: List<ServiceRelation>,
    val outgoingRelations: List<ServiceRelation>,
    val diagnostics: List<Diagnostic>,
)

data class ServiceSourceResponse(
    val serviceId: String,
    val relativeFilePath: String,
    val language: String = "yaml",
    val content: String,
    val sizeBytes: Int,
    val lineCount: Int,
    val redacted: Boolean,
)
