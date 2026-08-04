package com.servicegraph.catalog.graph.mapper

import com.servicegraph.catalog.dto.DiagnosticCountsResponse
import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.graph.dto.EdgeSummaryResponse
import com.servicegraph.catalog.graph.dto.GraphEdgeResponse
import com.servicegraph.catalog.graph.dto.GraphNodeResponse
import com.servicegraph.catalog.graph.dto.GraphQueryResponse
import com.servicegraph.catalog.graph.dto.GraphResponse
import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.GraphView
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.DiagnosticSeverity

object GraphMapper {
    fun response(
        catalog: PersistedCatalog,
        view: GraphView,
        root: String,
        depth: Int,
        direction: GraphDirection,
        protocols: Set<RelationProtocol>,
        includeUnresolved: Boolean,
        includeSelfLoops: Boolean,
    ): GraphResponse {
        val identities = catalog.parsingResult?.services.orEmpty()
            .associateBy { it.identity.canonicalId }
        return GraphResponse(
            catalogId = catalog.catalogId,
            rootServiceId = root,
            query = GraphQueryResponse(depth, direction, protocols, includeUnresolved, includeSelfLoops),
            nodes = view.nodes.map { item ->
                val identity = identities[item.node.id]?.identity
                GraphNodeResponse(
                    id = item.node.id,
                    displayName = item.node.displayName,
                    level = item.level,
                    resolved = item.node.resolved,
                    declaredName = identity?.declaredName,
                    directoryName = identity?.directoryName,
                    diagnosticCounts = counts(view.diagnostics, item.node.id),
                )
            },
            edges = view.relations.map(::edge),
            warnings = view.diagnostics.filter { it.severity != DiagnosticSeverity.INFO },
        )
    }

    private fun edge(relation: ServiceRelation) = GraphEdgeResponse(
        id = relation.id,
        source = relation.sourceServiceId,
        target = relation.targetServiceId,
        protocols = relation.protocols,
        confidence = relation.confidence,
        summary = EdgeSummaryResponse(
            restIntegrationCount = relation.restDetails.sumOf { maxOf(1, it.endpointTemplates.size) },
            destinationCount = relation.messagingDetails.map { it.destination }.distinct().size,
        ),
    )

    private fun counts(diagnostics: List<Diagnostic>, serviceId: String) = DiagnosticCountsResponse(
        warning = diagnostics.count {
            it.serviceId == serviceId && it.severity == DiagnosticSeverity.WARNING
        },
        error = diagnostics.count {
            it.serviceId == serviceId && it.severity == DiagnosticSeverity.ERROR
        },
    )
}
