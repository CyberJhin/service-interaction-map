package com.servicegraph.catalog.savedmap.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.catalog.savedmap.dto.CopySavedMapRequest
import com.servicegraph.catalog.savedmap.dto.CreateSavedMapRequest
import com.servicegraph.catalog.savedmap.dto.UpdateSavedMapRequest
import com.servicegraph.catalog.savedmap.dto.SavedMapMigrationPreviewResponse
import com.servicegraph.catalog.savedmap.dto.SavedMapMigrationRequest
import com.servicegraph.catalog.savedmap.exception.SavedMapStateTooLargeException
import com.servicegraph.catalog.savedmap.model.SavedMap
import com.servicegraph.catalog.savedmap.model.SavedMapState
import com.servicegraph.catalog.savedmap.model.SavedMapViewport
import com.servicegraph.catalog.savedmap.model.SavedMapVisibility
import com.servicegraph.catalog.savedmap.model.SavedMapRole
import com.servicegraph.catalog.savedmap.model.SavedMapMembership
import com.servicegraph.catalog.savedmap.model.SavedMapAuditAction
import com.servicegraph.catalog.savedmap.model.SavedMapAuditEvent
import com.servicegraph.catalog.savedmap.model.SavedMapChangeType
import com.servicegraph.catalog.savedmap.model.SavedMapVersion
import com.servicegraph.catalog.savedmap.repository.SavedMapRepository
import com.servicegraph.catalog.service.CatalogService
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.identity.model.LocalUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class SavedMapService(
    private val repository: SavedMapRepository,
    private val catalogService: CatalogService,
    private val objectMapper: ObjectMapper,
    private val actors: CurrentActorProvider,
    private val access: SavedMapAccessService,
    private val collaboration: SavedMapCollaborationService,
) {
    fun list(catalogId: String, query: String?): List<SavedMap> {
        catalogService.get(catalogId)
        val maps = access.visible(repository.list(catalogId, null)).map { materializeRevision(withoutCamera(it)) }
        val normalizedQuery = query?.trim()?.takeIf(String::isNotEmpty) ?: return maps
        return maps.filter {
            it.name.contains(normalizedQuery, ignoreCase = true) ||
                it.description?.contains(normalizedQuery, ignoreCase = true) == true
        }
    }

    fun get(catalogId: String, savedMapId: String): SavedMap {
        catalogService.get(catalogId)
        return materializeRevision(withoutCamera(access.requireViewer(repository.find(catalogId, savedMapId, null))))
    }

    @Transactional
    fun create(catalogId: String, request: CreateSavedMapRequest): SavedMap {
        val revisionId = request.catalogRevisionId ?: currentRevisionId(catalogId)
        val graph = catalogService.readyGraph(catalogId, revisionId)
        val state = normalizeAndValidate(request.state, graph)
        validateStateSize(state)
        val now = Instant.now()
        val actor = actors.current()
        val counts = snapshotCounts(catalogId, revisionId, state)
        val created = repository.create(
            SavedMap(
                id = "map-${UUID.randomUUID()}",
                catalogId = catalogId,
                catalogRevisionId = revisionId,
                name = normalizeName(request.name),
                description = normalizeDescription(request.description),
                state = state,
                nodeCount = counts.first,
                edgeCount = counts.second,
                version = 1,
                visibility = request.visibility,
                ownerId = actor.id,
                ownerName = actor.displayName,
                createdById = actor.id,
                createdByName = actor.displayName,
                updatedById = actor.id,
                updatedByName = actor.displayName,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val owned = access.grantOwner(created)
        collaboration.recordVersion(owned, SavedMapChangeType.CREATED, "Карта создана")
        return owned
    }

    @Transactional
    fun update(
        catalogId: String,
        savedMapId: String,
        request: UpdateSavedMapRequest,
    ): SavedMap {
        require(request.version > 0) { "Version must be positive" }
        val actor = actors.current()
        val current = materializeRevision(access.requireEditor(repository.find(catalogId, savedMapId, null)))
        val revisionId = requireNotNull(current.catalogRevisionId)
        require(request.catalogRevisionId == null || request.catalogRevisionId == revisionId) {
            "A saved map revision can only be changed by creating a migration copy"
        }
        val graph = catalogService.readyGraph(catalogId, revisionId)
        val state = normalizeAndValidate(request.state, graph)
        validateStateSize(state)
        val counts = snapshotCounts(catalogId, revisionId, state)
        val updated = repository.update(
            current.copy(
                name = normalizeName(request.name),
                description = normalizeDescription(request.description),
                state = state,
                nodeCount = counts.first,
                edgeCount = counts.second,
                updatedById = actor.id,
                updatedByName = actor.displayName,
                updatedAt = Instant.now(),
            ),
            request.version,
        )
        collaboration.recordVersion(updated, SavedMapChangeType.UPDATED, "Состояние карты сохранено", notifyShared = true)
        return updated
    }

    @Transactional
    fun copy(
        catalogId: String,
        savedMapId: String,
        request: CopySavedMapRequest,
    ): SavedMap {
        catalogService.get(catalogId)
        val actor = actors.current()
        val source = materializeRevision(withoutCamera(access.requireViewer(repository.find(catalogId, savedMapId, null))))
        val now = Instant.now()
        val created = repository.create(
            source.copy(
                id = "map-${UUID.randomUUID()}",
                name = request.name?.let(::normalizeName) ?: "${source.name} — копия",
                version = 1,
                visibility = SavedMapVisibility.PRIVATE,
                ownerId = actor.id,
                ownerName = actor.displayName,
                createdById = actor.id,
                createdByName = actor.displayName,
                updatedById = actor.id,
                updatedByName = actor.displayName,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val owned = access.grantOwner(created)
        collaboration.recordVersion(owned, SavedMapChangeType.CREATED, "Создана копия карты")
        return owned
    }

    @Transactional
    fun delete(catalogId: String, savedMapId: String) {
        catalogService.get(catalogId)
        val map = access.requireOwner(repository.find(catalogId, savedMapId, null))
        collaboration.audit(map, SavedMapAuditAction.DELETED)
        repository.delete(catalogId, savedMapId, null)
    }

    fun migrationPreview(
        catalogId: String,
        savedMapId: String,
        request: SavedMapMigrationRequest,
    ): SavedMapMigrationPreviewResponse {
        val source = get(catalogId, savedMapId)
        val targetRevisionId = request.targetRevisionId ?: currentRevisionId(catalogId)
        val targetGraph = catalogService.readyGraph(catalogId, targetRevisionId)
        val missingRoots = source.state.rootServiceIds.filter { targetGraph.nodes[it]?.resolved != true }
        val removedExpanded = source.state.expandedServiceIds.filter { targetGraph.nodes[it]?.resolved != true }
        val removedHidden = source.state.hiddenServiceIds.filter { it !in targetGraph.nodes }
        val migratedState = if (missingRoots.isEmpty()) source.state.copy(
            expandedServiceIds = source.state.expandedServiceIds - removedExpanded.toSet(),
            hiddenServiceIds = source.state.hiddenServiceIds - removedHidden.toSet(),
            selectedElement = null,
        ) else null
        val counts = migratedState?.let { snapshotCounts(catalogId, targetRevisionId, it) }
        return SavedMapMigrationPreviewResponse(
            sourceRevisionId = requireNotNull(source.catalogRevisionId),
            targetRevisionId = targetRevisionId,
            canMigrate = migratedState != null,
            missingRootServiceIds = missingRoots,
            removedExpandedServiceIds = removedExpanded,
            removedHiddenServiceIds = removedHidden,
            migratedState = migratedState,
            nodeCount = counts?.first,
            edgeCount = counts?.second,
        )
    }

    @Transactional
    fun migrationCopy(
        catalogId: String,
        savedMapId: String,
        request: SavedMapMigrationRequest,
    ): SavedMap {
        val source = get(catalogId, savedMapId)
        val preview = migrationPreview(catalogId, savedMapId, request)
        require(preview.canMigrate && preview.migratedState != null) {
            "Saved map cannot be migrated because its root service is absent in the target revision"
        }
        val now = Instant.now()
        val actor = actors.current()
        val created = repository.create(
            source.copy(
                id = "map-${UUID.randomUUID()}",
                catalogRevisionId = preview.targetRevisionId,
                name = request.name?.let(::normalizeName)
                    ?: "${source.name} — версия каталога ${revisionNumber(catalogId, preview.targetRevisionId)}",
                state = preview.migratedState,
                nodeCount = requireNotNull(preview.nodeCount),
                edgeCount = requireNotNull(preview.edgeCount),
                version = 1,
                visibility = SavedMapVisibility.PRIVATE,
                ownerId = actor.id,
                ownerName = actor.displayName,
                createdById = actor.id,
                createdByName = actor.displayName,
                updatedById = actor.id,
                updatedByName = actor.displayName,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val owned = access.grantOwner(created)
        collaboration.recordVersion(owned, SavedMapChangeType.CREATED, "Создана копия для новой версии каталога")
        return owned
    }

    fun members(catalogId: String, savedMapId: String): List<SavedMapMembership> =
        access.listMembers(get(catalogId, savedMapId))

    fun memberCandidates(catalogId: String, savedMapId: String): List<LocalUser> =
        access.candidateUsers(get(catalogId, savedMapId))

    @Transactional
    fun setMember(catalogId: String, savedMapId: String, username: String, role: SavedMapRole): SavedMapMembership {
        val map = get(catalogId, savedMapId)
        val previous = access.listMembers(map).firstOrNull { it.username.equals(username, ignoreCase = true) }
        val membership = access.setMember(map, username, role)
        collaboration.audit(
            map,
            if (previous == null) SavedMapAuditAction.MEMBER_GRANTED else SavedMapAuditAction.MEMBER_ROLE_CHANGED,
            mapOf("user" to membership.displayName, "role" to membership.role.name),
        )
        return membership
    }

    @Transactional
    fun removeMember(catalogId: String, savedMapId: String, userId: String) {
        val map = get(catalogId, savedMapId)
        val member = access.listMembers(map).firstOrNull { it.userId == userId }
        access.removeMember(map, userId)
        collaboration.audit(map, SavedMapAuditAction.MEMBER_REMOVED, mapOf("user" to (member?.displayName ?: userId)))
    }

    @Transactional
    fun setVisibility(
        catalogId: String,
        savedMapId: String,
        visibility: SavedMapVisibility,
        version: Long,
    ): SavedMap {
        require(version > 0) { "Version must be positive" }
        val actor = actors.current()
        val current = access.requireOwner(repository.find(catalogId, savedMapId, null))
        val updated = repository.update(
            current.copy(
                visibility = visibility,
                updatedById = actor.id,
                updatedByName = actor.displayName,
                updatedAt = Instant.now(),
            ),
            version,
        )
        collaboration.recordVersion(
            updated,
            SavedMapChangeType.VISIBILITY_CHANGED,
            if (visibility == SavedMapVisibility.SHARED) "Карта опубликована" else "Карта сделана личной",
            notifyShared = visibility == SavedMapVisibility.SHARED,
            details = mapOf("visibility" to visibility.name),
        )
        return materializeRevision(withoutCamera(updated.copy(currentUserRole = SavedMapRole.OWNER)))
    }

    fun history(catalogId: String, savedMapId: String): List<SavedMapVersion> {
        val map = get(catalogId, savedMapId)
        return collaboration.history(map)
    }

    fun historyVersion(catalogId: String, savedMapId: String, version: Long): SavedMapVersion {
        val map = get(catalogId, savedMapId)
        return collaboration.version(map, version)
    }

    fun activity(catalogId: String, savedMapId: String): List<SavedMapAuditEvent> {
        val map = get(catalogId, savedMapId)
        return collaboration.activity(map)
    }

    @Transactional
    fun restore(catalogId: String, savedMapId: String, sourceVersion: Long, expectedVersion: Long): SavedMap {
        require(sourceVersion > 0 && expectedVersion > 0) { "Versions must be positive" }
        val actor = actors.current()
        val current = access.requireEditor(repository.find(catalogId, savedMapId, null))
        val snapshot = collaboration.version(current, sourceVersion)
        val restored = repository.update(
            current.copy(
                catalogRevisionId = snapshot.catalogRevisionId,
                name = snapshot.name,
                description = snapshot.description,
                state = snapshot.state,
                nodeCount = snapshot.nodeCount,
                edgeCount = snapshot.edgeCount,
                updatedById = actor.id,
                updatedByName = actor.displayName,
                updatedAt = Instant.now(),
            ),
            expectedVersion,
        )
        collaboration.recordVersion(
            restored,
            SavedMapChangeType.RESTORED,
            "Восстановлена версия $sourceVersion",
            notifyShared = true,
            details = mapOf("sourceVersion" to sourceVersion.toString()),
        )
        return materializeRevision(withoutCamera(restored.copy(currentUserRole = current.currentUserRole)))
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

    private fun snapshotCounts(catalogId: String, revisionId: String, state: SavedMapState): Pair<Int, Int> {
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
                revisionId = revisionId,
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

    private fun materializeRevision(savedMap: SavedMap): SavedMap = savedMap.copy(
        catalogRevisionId = savedMap.catalogRevisionId ?: catalogService.revisions(savedMap.catalogId)
            .minBy { it.number }
            .id,
    )

    private fun currentRevisionId(catalogId: String): String = catalogService.revisions(catalogId)
        .first { it.active }
        .id

    private fun revisionNumber(catalogId: String, revisionId: String): Int = catalogService.revisions(catalogId)
        .first { it.id == revisionId }
        .number

    private companion object {
        const val MAXIMUM_STATE_BYTES = 256 * 1024
    }
}
