package com.servicegraph.catalog.graph.builder

import com.servicegraph.catalog.graph.model.RelationCandidate
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ResolutionResult
import com.servicegraph.catalog.graph.model.RestRelationDetail
import com.servicegraph.catalog.graph.resolver.RestTargetResolver
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.DiagnosticSeverity
import com.servicegraph.parsing.model.RawRestIntegration
import com.servicegraph.parsing.model.ServiceIdentity

data class CandidateBuildResult(
    val candidates: List<RelationCandidate>,
    val diagnostics: List<Diagnostic>,
)

class RestRelationBuilder(
    private val resolver: RestTargetResolver = RestTargetResolver(),
) {
    fun build(
        integrations: List<RawRestIntegration>,
        services: List<ServiceIdentity>,
        aliases: Map<String, String> = emptyMap(),
    ): CandidateBuildResult {
        val candidates = mutableListOf<RelationCandidate>()
        val diagnostics = mutableListOf<Diagnostic>()

        integrations.forEach { integration ->
            when (val resolution = resolver.resolve(integration.integrationKey, services, aliases)) {
                is ResolutionResult.Resolved -> {
                    candidates += RelationCandidate(
                        sourceServiceId = integration.ownerServiceId,
                        targetServiceId = resolution.targetServiceId,
                        protocol = RelationProtocol.REST,
                        restDetail = RestRelationDetail(
                            integrationKey = integration.integrationKey,
                            baseUrlRaw = integration.baseUrlRaw,
                            endpointTemplates = integration.endpointTemplates,
                            resolutionStrategy = resolution.strategy,
                            confidence = resolution.confidence,
                            source = integration.source,
                        ),
                        confidence = confidence(resolution.confidence),
                    )
                }
                is ResolutionResult.Ambiguous -> {
                    diagnostics += Diagnostic(
                        code = "REST_TARGET_AMBIGUOUS",
                        severity = DiagnosticSeverity.WARNING,
                        message = "REST target '${integration.integrationKey}' matches multiple services",
                        serviceId = integration.ownerServiceId,
                        source = integration.source,
                        context = mapOf(
                            "logicalName" to integration.integrationKey,
                            "candidates" to resolution.candidates,
                        ),
                    )
                }
                is ResolutionResult.Unresolved -> {
                    val diagnostic = Diagnostic(
                        code = "REST_TARGET_UNRESOLVED",
                        severity = DiagnosticSeverity.WARNING,
                        message = "REST target '${resolution.logicalName}' was not found",
                        serviceId = integration.ownerServiceId,
                        source = integration.source,
                        context = mapOf("logicalName" to resolution.logicalName),
                    )
                    diagnostics += diagnostic
                    candidates += RelationCandidate(
                        sourceServiceId = integration.ownerServiceId,
                        targetServiceId = "unresolved:${resolution.logicalName}",
                        protocol = RelationProtocol.REST,
                        restDetail = RestRelationDetail(
                            integration.integrationKey,
                            integration.baseUrlRaw,
                            integration.endpointTemplates,
                            null,
                            0,
                            integration.source,
                        ),
                        confidence = RelationConfidence.LOW,
                        diagnostics = listOf(diagnostic),
                    )
                }
            }
        }
        return CandidateBuildResult(candidates, diagnostics)
    }

    private fun confidence(value: Int): RelationConfidence = when {
        value >= 90 -> RelationConfidence.HIGH
        value >= 70 -> RelationConfidence.MEDIUM
        else -> RelationConfidence.LOW
    }
}
