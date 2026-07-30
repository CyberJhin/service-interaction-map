package com.servicegraph.catalog.graph.builder

import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.catalog.graph.model.ServiceNode
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.ServiceIdentity

class ServiceGraphBuilder {
    fun build(
        services: List<ServiceIdentity>,
        relations: List<ServiceRelation>,
        diagnostics: List<Diagnostic> = emptyList(),
    ): ServiceGraph {
        val nodes = services.associate { identity ->
            identity.canonicalId to ServiceNode(
                id = identity.canonicalId,
                displayName = identity.canonicalId,
                resolved = true,
                sourceFile = identity.sourceFile,
            )
        }.toMutableMap()
        relations.flatMap { listOf(it.sourceServiceId, it.targetServiceId) }
            .filter { it !in nodes }
            .distinct()
            .forEach { id ->
                nodes[id] = ServiceNode(
                    id = id,
                    displayName = unresolvedDisplayName(id),
                    resolved = false,
                )
            }
        val relationMap = relations.associateBy { it.id }
        return ServiceGraph(
            nodes = nodes.toSortedMap(),
            relations = relationMap,
            outgoing = index(relations) { it.sourceServiceId },
            incoming = index(relations) { it.targetServiceId },
            diagnostics = diagnostics,
        )
    }

    private fun unresolvedDisplayName(id: String): String =
        if (id.startsWith(EXTERNAL_MESSAGING_PREFIX)) {
            id.split(':', limit = 4).getOrElse(3) { id }
        } else {
            id.removePrefix("unresolved:")
        }

    private fun index(
        relations: List<ServiceRelation>,
        selector: (ServiceRelation) -> String,
    ): Map<String, Set<String>> = relations.groupBy(selector)
        .mapValues { (_, values) -> values.map { it.id }.toSortedSet() }

    private companion object {
        const val EXTERNAL_MESSAGING_PREFIX = "external:messaging:"
    }
}
