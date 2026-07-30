package com.servicegraph.catalog.mapper

import com.servicegraph.catalog.dto.DiagnosticCountsResponse
import com.servicegraph.catalog.dto.ServiceDetailsResponse
import com.servicegraph.catalog.dto.ServiceSummaryResponse
import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.graph.model.ServiceNode
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.DiagnosticSeverity

object ServiceMapper {
    fun summaries(catalog: PersistedCatalog, query: String?): List<ServiceSummaryResponse> {
        val graph = requireNotNull(catalog.graph)
        return graph.nodes.values.asSequence()
            .filter { query.isNullOrBlank() || it.displayName.contains(query.trim(), ignoreCase = true) }
            .map { summary(catalog, it) }
            .sortedBy { it.id }
            .toList()
    }

    fun details(catalog: PersistedCatalog, serviceId: String): ServiceDetailsResponse {
        val graph = requireNotNull(catalog.graph)
        val node = graph.nodes[serviceId] ?: throw NoSuchElementException("Service '$serviceId' was not found")
        val parsed = catalog.parsingResult
        val identity = parsed?.services?.find { it.identity.canonicalId == serviceId }?.identity
        return ServiceDetailsResponse(
            service = summary(catalog, node),
            aliases = identity?.aliases.orEmpty(),
            restIntegrations = parsed?.restIntegrations.orEmpty().filter { it.ownerServiceId == serviceId },
            messageBindings = parsed?.messageBindings.orEmpty().filter { it.ownerServiceId == serviceId },
            incomingRelations = graph.incoming[serviceId].orEmpty().mapNotNull(graph.relations::get),
            outgoingRelations = graph.outgoing[serviceId].orEmpty().mapNotNull(graph.relations::get),
            diagnostics = graph.diagnostics.filter { it.serviceId == serviceId },
        )
    }

    private fun summary(catalog: PersistedCatalog, node: ServiceNode): ServiceSummaryResponse {
        val identity = catalog.parsingResult?.services
            ?.find { it.identity.canonicalId == node.id }
            ?.identity
        return ServiceSummaryResponse(
            id = node.id,
            displayName = node.displayName,
            resolved = node.resolved,
            declaredName = identity?.declaredName,
            directoryName = identity?.directoryName,
            sourceFile = identity?.sourceFile,
            diagnosticCounts = counts(catalog.graph?.diagnostics.orEmpty(), node.id),
        )
    }

    private fun counts(diagnostics: List<Diagnostic>, serviceId: String) = DiagnosticCountsResponse(
        warning = diagnostics.count {
            it.serviceId == serviceId && it.severity == DiagnosticSeverity.WARNING
        },
        error = diagnostics.count {
            it.serviceId == serviceId && it.severity == DiagnosticSeverity.ERROR
        },
    )
}
