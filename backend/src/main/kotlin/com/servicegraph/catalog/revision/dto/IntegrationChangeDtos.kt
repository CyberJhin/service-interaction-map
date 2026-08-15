package com.servicegraph.catalog.revision.dto

import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.ParserFileCoverage
import com.servicegraph.parsing.model.SourceRef

enum class IntegrationChangeStatus { ADDED, REMOVED, MODIFIED, UNCHANGED }
enum class FieldValueType { STRING, STRING_LIST, ENUM, BOOLEAN, EVIDENCE, DIAGNOSTICS }
enum class ObligationSeverity { INFO, WARNING, CRITICAL }

data class IntegrationSnapshot(
    val stableIdentity: String,
    val relationId: String,
    val sourceServiceId: String,
    val targetServiceId: String,
    val externalTarget: Boolean,
    val protocol: RelationProtocol,
    val confidence: RelationConfidence,
    val integrationKey: String? = null,
    val baseUrlRaw: String? = null,
    val endpointTemplates: List<EndpointSnapshot> = emptyList(),
    val resolutionStrategy: String? = null,
    val destination: String? = null,
    val producerBinding: String? = null,
    val consumerBinding: String? = null,
    val producerGroup: String? = null,
    val consumerGroup: String? = null,
    val producerBinder: String? = null,
    val consumerBinder: String? = null,
    val evidence: List<SourceRef>,
    val diagnostics: List<Diagnostic>,
    val identityAmbiguous: Boolean = false,
)

data class EndpointSnapshot(
    val propertyName: String,
    val rawValue: String,
    val resolvedValue: String?,
    val source: SourceRef,
)

data class FieldChange(
    val field: String,
    val valueType: FieldValueType,
    val beforeValue: Any?,
    val afterValue: Any?,
)

data class IntegrationChange(
    val stableIdentity: String,
    val status: IntegrationChangeStatus,
    val protocol: RelationProtocol,
    val before: IntegrationSnapshot?,
    val after: IntegrationSnapshot?,
    val fieldChanges: List<FieldChange>,
)

data class IntegrationChangeSummary(
    val added: Int,
    val removed: Int,
    val modified: Int,
    val unchanged: Int,
    val ambiguous: Int,
)

data class ParserCoverageResponse(
    val configFiles: Int,
    val recognizedServices: Int,
    val recognizedRestIntegrations: Int,
    val recognizedMessageBindings: Int,
    val ignoredConfigFiles: Int,
    val malformedYamlFiles: Int,
    val unresolvedItems: Int,
    val ambiguousItems: Int,
    val diagnosticsByCode: Map<String, Int>,
    val files: List<ParserFileCoverage>,
)

data class TechnicalObligation(
    val id: String,
    val severity: ObligationSeverity,
    val title: String,
    val rationale: String,
    val integrationIdentity: String,
    val status: String = "OPEN",
)
