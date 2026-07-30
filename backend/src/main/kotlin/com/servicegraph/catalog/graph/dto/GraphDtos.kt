package com.servicegraph.catalog.graph.dto

import com.servicegraph.catalog.dto.DiagnosticCountsResponse
import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.parsing.model.Diagnostic

data class GraphQueryResponse(
    val depth: Int,
    val direction: GraphDirection,
    val protocols: Set<RelationProtocol>,
    val includeUnresolved: Boolean,
    val includeSelfLoops: Boolean,
)

data class GraphNodeResponse(
    val id: String,
    val displayName: String,
    val level: Int,
    val resolved: Boolean,
    val declaredName: String?,
    val directoryName: String?,
    val diagnosticCounts: DiagnosticCountsResponse,
)

data class EdgeSummaryResponse(
    val restIntegrationCount: Int,
    val destinationCount: Int,
)

data class GraphEdgeResponse(
    val id: String,
    val source: String,
    val target: String,
    val protocols: Set<RelationProtocol>,
    val confidence: RelationConfidence,
    val summary: EdgeSummaryResponse,
)

data class GraphResponse(
    val catalogId: String,
    val rootServiceId: String,
    val query: GraphQueryResponse,
    val nodes: List<GraphNodeResponse>,
    val edges: List<GraphEdgeResponse>,
    val warnings: List<Diagnostic>,
)
