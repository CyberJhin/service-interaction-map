package com.servicegraph.catalog.savedmap.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.catalog.savedmap.dto.CopySavedMapRequest
import com.servicegraph.catalog.savedmap.dto.CreateSavedMapRequest
import com.servicegraph.catalog.savedmap.dto.UpdateSavedMapRequest
import com.servicegraph.catalog.savedmap.exception.SavedMapStateTooLargeException
import com.servicegraph.catalog.savedmap.model.SavedMap
import com.servicegraph.catalog.savedmap.model.SavedMapState
import com.servicegraph.catalog.savedmap.model.SavedMapViewport
import com.servicegraph.catalog.savedmap.repository.SavedMapRepository
import com.servicegraph.catalog.service.CatalogService
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.UUID

@Service
class SavedMapService(
    private val repository: SavedMapRepository,
    private val catalogService: CatalogService,
    private val objectMapper: ObjectMapper,
) {
    fun list(catalogId: String, query: String?): List<SavedMap> {
        catalogService.get(catalogId)
        val maps = repository.list(catalogId).map(::withoutCamera)
        val normalizedQuery = query?.trim()?.takeIf(String::isNotEmpty) ?: return maps
        return maps.filter {
            it.name.contains(normalizedQuery, ignoreCase = true) ||
                it.description?.contains(normalizedQuery, ignoreCase = true) == true
        }
    }

    fun get(catalogId: String, savedMapId: String): SavedMap {
        catalogService.get(catalogId)
        return withoutCamera(repository.find(catalogId, savedMapId))
    }

    fun create(catalogId: String, request: CreateSavedMapRequest): SavedMap {
        val graph = catalogService.readyGraph(catalogId)
        val state = normalizeAndValidate(request.state, graph)
        validateStateSize(state)
        val now = Instant.now()
        val counts = snapshotCounts(catalogId, state)
        return repository.create(
            SavedMap(
                id = "map-${UUID.randomUUID()}",
                catalogId = catalogId,
                name = normalizeName(request.name),
                description = normalizeDescription(request.description),
                state = state,
                nodeCount = counts.first,
                edgeCount = counts.second,
                version = 1,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    fun update(
        catalogId: String,
        savedMapId: String,
        request: UpdateSavedMapRequest,
    ): SavedMap {
        require(request.version > 0) { "Version must be positive" }
        val graph = catalogService.readyGraph(catalogId)
        val current = repository.find(catalogId, savedMapId)
        val state = normalizeAndValidate(request.state, graph)
        validateStateSize(state)
        val counts = snapshotCounts(catalogId, state)
        return repository.update(
            current.copy(
                name = normalizeName(request.name),
                description = normalizeDescription(request.description),
                state = state,
                nodeCount = counts.first,
                edgeCount = counts.second,
                updatedAt = Instant.now(),
            ),
            request.version,
        )
    }

    fun copy(
        catalogId: String,
        savedMapId: String,
        request: CopySavedMapRequest,
    ): SavedMap {
        catalogService.get(catalogId)
        val source = withoutCamera(repository.find(catalogId, savedMapId))
        val now = Instant.now()
        return repository.create(
            source.copy(
                id = "map-${UUID.randomUUID()}",
                name = request.name?.let(::normalizeName) ?: "${source.name} — копия",
                version = 1,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    fun delete(catalogId: String, savedMapId: String) {
        catalogService.get(catalogId)
        repository.delete(catalogId, savedMapId)
    }

    private fun normalizeAndValidate(state: SavedMapState, graph: ServiceGraph): SavedMapState {
        require(state.schemaVersion == SavedMapState.CURRENT_SCHEMA_VERSION) {
            "Unsupported saved map schema version: ${state.schemaVersion}"
        }
        require(state.rootServiceIds.size == 1) { "Exactly one root service is required" }
        val root = state.rootServiceIds.single().trim()
        val rootNode = graph.nodes[root] ?: throw IllegalArgumentException("Unknown root service: $root")
        require(rootNode.resolved) { "Root service must be resolved" }
        require(state.depth in 1..5) { "Depth must be between 1 and 5" }
        require(state.protocols.isNotEmpty()) { "At least one protocol is required" }
        require(state.viewport.x.isFinite() && state.viewport.y.isFinite()) { "Viewport position must be finite" }
        require(state.viewport.zoom.isFinite() && state.viewport.zoom in 0.05..3.0) {
            "Viewport zoom must be between 0.05 and 3.0"
        }

        val hidden = state.hiddenServiceIds.map(String::trim).filter(String::isNotEmpty).distinct().sorted()
        val hiddenSet = hidden.toSet()
        val expanded = state.expandedServiceIds
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
            .filterNot(hiddenSet::contains)
            .sorted()
        require(root !in hidden) { "Root service cannot be hidden" }
        require(state.depth == 1 || expanded.isEmpty()) { "Expanded services are only supported at depth 1" }
        expanded.forEach { serviceId ->
            val node = graph.nodes[serviceId] ?: throw IllegalArgumentException("Unknown expanded service: $serviceId")
            require(node.resolved) { "Expanded service must be resolved: $serviceId" }
            require(serviceId != root) { "Root service cannot be expanded explicitly" }
        }
        hidden.forEach { serviceId ->
            require(serviceId in graph.nodes) { "Unknown hidden service: $serviceId" }
        }

        return state.copy(
            rootServiceIds = listOf(root),
            expandedServiceIds = expanded,
            hiddenServiceIds = hidden,
            viewport = SavedMapViewport.DEFAULT,
            selectedElement = state.selectedElement?.trim()?.takeIf(String::isNotEmpty),
        )
    }

    private fun withoutCamera(savedMap: SavedMap): SavedMap = savedMap.copy(
        state = savedMap.state.copy(viewport = SavedMapViewport.DEFAULT),
    )

    private fun snapshotCounts(catalogId: String, state: SavedMapState): Pair<Int, Int> {
        val roots = state.rootServiceIds + state.expandedServiceIds
        val views = roots.map { root ->
            catalogService.graph(
                catalogId = catalogId,
                root = root,
                depth = if (root == state.rootServiceIds.single()) state.depth else 1,
                direction = state.direction,
                protocols = state.protocols,
                includeUnresolved = true,
                includeSelfLoops = false,
                search = null,
            )
        }
        val hidden = state.hiddenServiceIds.toSet()
        val nodeIds = views.flatMap { view -> view.nodes.map { it.node.id } }.toSet() - hidden
        val edgeIds = views.flatMap { view -> view.relations }
            .filter { it.sourceServiceId in nodeIds && it.targetServiceId in nodeIds }
            .map { it.id }
            .toSet()
        return nodeIds.size to edgeIds.size
    }

    private fun normalizeName(value: String): String = stripControlCharacters(value).trim().also {
        require(it.isNotEmpty()) { "Saved map name is required" }
        require(it.length <= 120) { "Saved map name must not exceed 120 characters" }
    }

    private fun normalizeDescription(value: String?): String? = value
        ?.let(::stripControlCharacters)
        ?.trim()
        ?.takeIf(String::isNotEmpty)
        ?.also {
        require(it.length <= 1000) { "Saved map description must not exceed 1000 characters" }
    }

    private fun validateStateSize(state: SavedMapState) {
        val actualBytes = objectMapper.writeValueAsBytes(state).size
        if (actualBytes > MAXIMUM_STATE_BYTES) {
            throw SavedMapStateTooLargeException(actualBytes, MAXIMUM_STATE_BYTES)
        }
    }

    private fun stripControlCharacters(value: String): String = value.filterNot {
        Character.isISOControl(it.code)
    }

    private companion object {
        const val MAXIMUM_STATE_BYTES = 256 * 1024
    }
}
