package com.servicegraph.catalog.graph.controller

import com.servicegraph.catalog.service.CatalogService
import com.servicegraph.catalog.access.service.CatalogAccessService
import com.servicegraph.catalog.graph.dto.GraphResponse
import com.servicegraph.catalog.graph.mapper.GraphMapper
import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.DiagnosticSeverity
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}")
class GraphController(
    private val catalogService: CatalogService,
    private val access: CatalogAccessService,
) {
    @GetMapping("/graph")
    fun graph(
        @PathVariable catalogId: String,
        @RequestParam root: String,
        @RequestParam(defaultValue = "1") depth: Int,
        @RequestParam(defaultValue = "BOTH") direction: GraphDirection,
        @RequestParam(required = false) protocols: String?,
        @RequestParam(defaultValue = "true") includeUnresolved: Boolean,
        @RequestParam(defaultValue = "false") includeSelfLoops: Boolean,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) revisionId: String?,
    ): GraphResponse {
        access.requireViewer(catalogId)
        val protocolSet = parseProtocols(protocols)
        val view = catalogService.graph(
            catalogId,
            root,
            depth,
            direction,
            protocolSet,
            includeUnresolved,
            includeSelfLoops,
            search,
            revisionId,
        )
        return GraphMapper.response(
            catalogService.get(catalogId, revisionId),
            view,
            root,
            depth,
            direction,
            protocolSet,
            includeUnresolved,
            includeSelfLoops,
        )
    }

    @GetMapping("/relations/{relationId}")
    fun relation(
        @PathVariable catalogId: String,
        @PathVariable relationId: String,
        @RequestParam(required = false) revisionId: String?,
    ): ServiceRelation {
        access.requireViewer(catalogId)
        return catalogService.readyGraph(catalogId, revisionId).relations[relationId]
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Relation '$relationId' was not found")
    }

    @GetMapping("/diagnostics")
    fun diagnostics(
        @PathVariable catalogId: String,
        @RequestParam(required = false) severity: DiagnosticSeverity?,
        @RequestParam(required = false) code: String?,
        @RequestParam(required = false) revisionId: String?,
    ): List<Diagnostic> {
        access.requireViewer(catalogId)
        return catalogService.readyGraph(catalogId, revisionId).diagnostics.filter {
            (severity == null || it.severity == severity) &&
                (code.isNullOrBlank() || it.code == code)
        }
    }

    @GetMapping("/graph/export.json", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun exportGraph(
        @PathVariable catalogId: String,
        @RequestParam root: String,
        @RequestParam(defaultValue = "1") depth: Int,
        @RequestParam(defaultValue = "BOTH") direction: GraphDirection,
        @RequestParam(required = false) protocols: String?,
        @RequestParam(defaultValue = "true") includeUnresolved: Boolean,
        @RequestParam(defaultValue = "false") includeSelfLoops: Boolean,
        @RequestParam(required = false) revisionId: String?,
    ): GraphResponse = graph(
        catalogId,
        root,
        depth,
        direction,
        protocols,
        includeUnresolved,
        includeSelfLoops,
        null,
        revisionId,
    )

    private fun parseProtocols(value: String?): Set<RelationProtocol> {
        if (value.isNullOrBlank()) return emptySet()
        return value.split(',').map { token ->
            runCatching { RelationProtocol.valueOf(token.trim().uppercase()) }
                .getOrElse { throw IllegalArgumentException("Unknown protocol: $token") }
        }.toSet()
    }
}
