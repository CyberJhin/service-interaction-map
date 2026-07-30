package com.servicegraph.catalog.graph.service

import com.servicegraph.catalog.graph.builder.MessageRelationBuilder
import com.servicegraph.catalog.graph.builder.RelationAggregator
import com.servicegraph.catalog.graph.builder.RestRelationBuilder
import com.servicegraph.catalog.graph.builder.ServiceGraphBuilder
import com.servicegraph.catalog.graph.model.BindingOverride
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.parsing.model.CatalogParsingResult
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.RawMessageBinding

class GraphBuildService(
    private val restRelationBuilder: RestRelationBuilder = RestRelationBuilder(),
    private val messageRelationBuilder: MessageRelationBuilder = MessageRelationBuilder(),
    private val relationAggregator: RelationAggregator = RelationAggregator(),
    private val graphBuilder: ServiceGraphBuilder = ServiceGraphBuilder(),
) {
    fun build(
        catalog: CatalogParsingResult,
        aliases: Map<String, String> = emptyMap(),
        bindingOverrides: Map<String, Map<String, BindingOverride>> = emptyMap(),
    ): ServiceGraph {
        val identities = catalog.services.map { it.identity }
        val rest = restRelationBuilder.build(catalog.restIntegrations, identities, aliases)
        val effectiveBindings = applyOverrides(catalog.messageBindings, bindingOverrides)
        val messaging = messageRelationBuilder.build(effectiveBindings)
        val relations = relationAggregator.aggregate(rest.candidates + messaging.candidates)
        val diagnostics = (
            removeResolvedBindingDiagnostics(catalog.diagnostics, bindingOverrides) +
                rest.diagnostics +
                messaging.diagnostics
            )
            .distinctBy {
                listOf(
                    it.code,
                    it.serviceId,
                    it.source?.relativeFilePath,
                    it.source?.yamlPath,
                )
            }
        return graphBuilder.build(
            services = identities,
            relations = relations,
            diagnostics = diagnostics,
        )
    }

    private fun applyOverrides(
        bindings: List<RawMessageBinding>,
        overrides: Map<String, Map<String, BindingOverride>>,
    ): List<RawMessageBinding> = bindings.map { binding ->
        val override = overrides[binding.ownerServiceId]?.get(binding.bindingName)
            ?: return@map binding
        binding.copy(
            direction = override.direction ?: binding.direction,
            directionEvidence = if (override.direction != null) {
                binding.directionEvidence + "manual override"
            } else {
                binding.directionEvidence
            },
            brokerType = override.brokerType ?: binding.brokerType,
        )
    }

    private fun removeResolvedBindingDiagnostics(
        diagnostics: List<Diagnostic>,
        overrides: Map<String, Map<String, BindingOverride>>,
    ): List<Diagnostic> = diagnostics.filterNot { diagnostic ->
        val serviceId = diagnostic.serviceId ?: return@filterNot false
        val bindingName = diagnostic.context["bindingName"] as? String
            ?: diagnostic.source?.yamlPath?.substringAfterLast('.')
            ?: return@filterNot false
        val override = overrides[serviceId]?.get(bindingName) ?: return@filterNot false
        (diagnostic.code == "UNKNOWN_BINDING_DIRECTION" && override.direction != null) ||
            (diagnostic.code == "UNKNOWN_BINDER_TYPE" && override.brokerType != null)
    }
}
