package com.servicegraph.catalog.graph.service

import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.GraphNodeView
import com.servicegraph.catalog.graph.model.GraphQuery
import com.servicegraph.catalog.graph.model.GraphView
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.DiagnosticSeverity
import java.util.ArrayDeque

class GraphQueryService {
    fun query(graph: ServiceGraph, query: GraphQuery): GraphView {
        require(query.maxDepth in 1..10) { "maxDepth must be between 1 and 10" }
        require(query.rootServiceId in graph.nodes) { "Unknown root service: ${query.rootServiceId}" }

        val levels = mutableMapOf(query.rootServiceId to 0)
        val visibleRelationIds = linkedSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(query.rootServiceId)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val level = levels.getValue(current)
            if (level == query.maxDepth) continue
            relationIds(graph, current, query.direction).forEach { relationId ->
                val relation = graph.relations.getValue(relationId)
                if (!matches(relation, graph, query)) return@forEach
                visibleRelationIds += relationId
                val neighbor = when (current) {
                    relation.sourceServiceId -> relation.targetServiceId
                    else -> relation.sourceServiceId
                }
                if (neighbor !in levels) {
                    levels[neighbor] = level + 1
                    queue.add(neighbor)
                }
            }
        }

        val diagnostics = graph.diagnostics.toMutableList()
        if (levels.size > 300) {
            diagnostics += Diagnostic(
                code = "GRAPH_TOO_LARGE",
                severity = DiagnosticSeverity.WARNING,
                message = "Graph query returned ${levels.size} nodes; reduce depth or apply filters",
                context = mapOf("nodeCount" to levels.size),
            )
        }
        return GraphView(
            nodes = levels.entries.sortedWith(compareBy({ it.value }, { it.key }))
                .map { (id, level) -> GraphNodeView(graph.nodes.getValue(id), level) },
            relations = visibleRelationIds.map(graph.relations::getValue).sortedBy { it.id },
            diagnostics = diagnostics,
        )
    }

    private fun relationIds(
        graph: ServiceGraph,
        serviceId: String,
        direction: GraphDirection,
    ): Set<String> = when (direction) {
        GraphDirection.OUTGOING -> graph.outgoing[serviceId].orEmpty()
        GraphDirection.INCOMING -> graph.incoming[serviceId].orEmpty()
        GraphDirection.BOTH -> graph.outgoing[serviceId].orEmpty() + graph.incoming[serviceId].orEmpty()
    }

    private fun matches(
        relation: ServiceRelation,
        graph: ServiceGraph,
        query: GraphQuery,
    ): Boolean {
        if (!query.includeSelfLoops && relation.sourceServiceId == relation.targetServiceId) return false
        if (!query.includeUnresolved) {
            if (graph.nodes.getValue(relation.sourceServiceId).resolved.not()) return false
            if (graph.nodes.getValue(relation.targetServiceId).resolved.not()) return false
        }
        if (query.protocols.isNotEmpty() && relation.protocols.intersect(query.protocols).isEmpty()) return false
        val search = query.search?.trim()?.takeIf(String::isNotEmpty) ?: return true
        return relation.sourceServiceId.contains(search, ignoreCase = true) ||
            relation.targetServiceId.contains(search, ignoreCase = true)
    }
}
