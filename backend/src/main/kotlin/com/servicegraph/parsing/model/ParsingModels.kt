package com.servicegraph.parsing.model

// Normalized values extracted from service configuration files.
import com.fasterxml.jackson.databind.JsonNode

data class SourceRef(
    val serviceId: String,
    val relativeFilePath: String,
    val yamlPath: String,
    val line: Int? = null,
    val column: Int? = null,
    val extractor: String? = null,
)

data class ServiceIdentity(
    val canonicalId: String,
    val directoryName: String,
    val declaredName: String?,
    val aliases: Set<String>,
    val sourceFile: String,
)

data class ParsedServiceConfig(
    val identity: ServiceIdentity,
    val tree: JsonNode,
)

data class EndpointTemplate(
    val propertyName: String,
    val rawValue: String,
    val source: SourceRef,
    val resolvedValue: String? = null,
)

data class RawRestIntegration(
    val ownerServiceId: String,
    val integrationKey: String,
    val baseUrlRaw: String,
    val endpointTemplates: List<EndpointTemplate>,
    val source: SourceRef,
)

enum class BindingDirection {
    CONSUMER,
    PRODUCER,
    UNKNOWN,
}

enum class BrokerType {
    KAFKA,
    RABBITMQ,
    UNKNOWN,
}

data class RawMessageBinding(
    val ownerServiceId: String,
    val bindingName: String,
    val destination: String,
    val direction: BindingDirection,
    val directionEvidence: List<String>,
    val binderName: String?,
    val brokerType: BrokerType,
    val group: String?,
    val contentType: String?,
    val metadata: Map<String, JsonNode>,
    val source: SourceRef,
)

enum class DiagnosticSeverity {
    INFO,
    WARNING,
    ERROR,
}

data class Diagnostic(
    val code: String,
    val severity: DiagnosticSeverity,
    val message: String,
    val serviceId: String? = null,
    val source: SourceRef? = null,
    val context: Map<String, Any?> = emptyMap(),
)

data class CatalogParsingResult(
    val services: List<ParsedServiceConfig>,
    val restIntegrations: List<RawRestIntegration>,
    val messageBindings: List<RawMessageBinding>,
    val diagnostics: List<Diagnostic>,
)
