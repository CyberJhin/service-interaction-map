package com.servicegraph.catalog.graph.model

import com.servicegraph.parsing.model.BindingDirection
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.EndpointTemplate
import com.servicegraph.parsing.model.SourceRef

enum class ResolutionStrategy {
    EXACT_ID,
    EXACT_ALIAS,
    NORMALIZED,
    TOKEN_SIMILARITY,
}

data class ResolutionCandidate(
    val targetServiceId: String,
    val strategy: ResolutionStrategy,
    val confidence: Int,
)

sealed interface ResolutionResult {
    data class Resolved(
        val targetServiceId: String,
        val strategy: ResolutionStrategy,
        val confidence: Int,
    ) : ResolutionResult

    data class Ambiguous(
        val candidates: List<ResolutionCandidate>,
    ) : ResolutionResult

    data class Unresolved(
        val logicalName: String,
    ) : ResolutionResult
}

enum class RelationProtocol {
    REST,
    KAFKA,
    RABBITMQ,
    MESSAGING,
    UNKNOWN,
}

data class BindingOverride(
    val direction: BindingDirection? = null,
    val brokerType: BrokerType? = null,
)

enum class RelationConfidence {
    HIGH,
    MEDIUM,
    LOW,
}

data class RestRelationDetail(
    val integrationKey: String,
    val baseUrlRaw: String,
    val endpointTemplates: List<EndpointTemplate>,
    val resolutionStrategy: ResolutionStrategy?,
    val confidence: Int,
    val source: SourceRef,
)

data class MessagingRelationDetail(
    val destination: String,
    val producerBinding: String?,
    val consumerBinding: String?,
    val brokerType: BrokerType,
    val producerSource: SourceRef?,
    val consumerSource: SourceRef?,
    val producerGroup: String? = null,
    val consumerGroup: String? = null,
    val producerBinder: String? = null,
    val consumerBinder: String? = null,
)

data class RelationCandidate(
    val sourceServiceId: String,
    val targetServiceId: String,
    val protocol: RelationProtocol,
    val restDetail: RestRelationDetail? = null,
    val messagingDetail: MessagingRelationDetail? = null,
    val confidence: RelationConfidence,
    val diagnostics: List<Diagnostic> = emptyList(),
)

data class ServiceRelation(
    val id: String,
    val sourceServiceId: String,
    val targetServiceId: String,
    val protocols: Set<RelationProtocol>,
    val restDetails: List<RestRelationDetail>,
    val messagingDetails: List<MessagingRelationDetail>,
    val confidence: RelationConfidence,
    val diagnostics: List<Diagnostic>,
)

data class ServiceNode(
    val id: String,
    val displayName: String,
    val resolved: Boolean,
    val sourceFile: String? = null,
)

data class ServiceGraph(
    val nodes: Map<String, ServiceNode>,
    val relations: Map<String, ServiceRelation>,
    val outgoing: Map<String, Set<String>>,
    val incoming: Map<String, Set<String>>,
    val diagnostics: List<Diagnostic>,
)

enum class GraphDirection {
    OUTGOING,
    INCOMING,
    BOTH,
}

data class GraphQuery(
    val rootServiceId: String,
    val maxDepth: Int,
    val direction: GraphDirection = GraphDirection.BOTH,
    val protocols: Set<RelationProtocol> = emptySet(),
    val includeUnresolved: Boolean = true,
    val includeSelfLoops: Boolean = false,
    val search: String? = null,
)

data class GraphNodeView(
    val node: ServiceNode,
    val level: Int,
)

data class GraphView(
    val nodes: List<GraphNodeView>,
    val relations: List<ServiceRelation>,
    val diagnostics: List<Diagnostic>,
)
