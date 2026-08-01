package com.servicegraph.catalog.savedmap.service

import com.servicegraph.catalog.savedmap.model.SavedMap
import com.servicegraph.catalog.savedmap.model.SavedMapAuditAction
import com.servicegraph.catalog.savedmap.model.SavedMapAuditEvent
import com.servicegraph.catalog.savedmap.model.SavedMapChangeType
import com.servicegraph.catalog.savedmap.model.SavedMapVersion
import com.servicegraph.catalog.savedmap.model.UserNotification
import com.servicegraph.catalog.savedmap.repository.SavedMapCollaborationRepository
import com.servicegraph.identity.security.CurrentActorProvider
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.UUID

@Service
class SavedMapCollaborationService(
    @Value("\${service-map.security.enabled:false}") private val securityEnabled: Boolean,
    private val repositories: ObjectProvider<SavedMapCollaborationRepository>,
    private val actors: CurrentActorProvider,
) {
    fun recordVersion(
        map: SavedMap,
        changeType: SavedMapChangeType,
        summary: String,
        notifyShared: Boolean = false,
        details: Map<String, String> = emptyMap(),
    ) {
        val repository = repositories.ifAvailable ?: return
        val actor = actors.current()
        val now = map.updatedAt
        repository.saveVersion(
            SavedMapVersion(
                savedMapId = map.id,
                version = map.version,
                catalogRevisionId = map.catalogRevisionId,
                name = map.name,
                description = map.description,
                state = map.state,
                nodeCount = map.nodeCount,
                edgeCount = map.edgeCount,
                visibility = map.visibility,
                changeType = changeType,
                changeSummary = summary,
                actorId = actor.id,
                actorName = actor.displayName,
                createdAt = now,
            ),
        )
        val action = when (changeType) {
            SavedMapChangeType.CREATED, SavedMapChangeType.IMPORTED -> SavedMapAuditAction.CREATED
            SavedMapChangeType.UPDATED -> SavedMapAuditAction.UPDATED
            SavedMapChangeType.VISIBILITY_CHANGED -> SavedMapAuditAction.VISIBILITY_CHANGED
            SavedMapChangeType.RESTORED -> SavedMapAuditAction.RESTORED
        }
        val event = event(map, action, map.version, details + ("summary" to summary), now)
        repository.saveEvent(event)
        if (notifyShared && map.visibility.name == "SHARED" && securityEnabled) {
            repository.notifyCatalogParticipants(
                event,
                type = if (action == SavedMapAuditAction.RESTORED) "MAP_RESTORED" else "MAP_CHANGED",
                title = if (action == SavedMapAuditAction.RESTORED) "Общая карта восстановлена" else "Общая карта изменена",
                message = "${actor.displayName}: ${map.name} · $summary",
            )
        }
    }

    fun audit(map: SavedMap, action: SavedMapAuditAction, details: Map<String, String> = emptyMap()) {
        val repository = repositories.ifAvailable ?: return
        repository.saveEvent(event(map, action, map.version, details, Instant.now()))
    }

    fun history(map: SavedMap): List<SavedMapVersion> = repositories.ifAvailable?.versions(map.id) ?: listOf(
        SavedMapVersion(
            map.id, map.version, map.catalogRevisionId, map.name, map.description, map.state,
            map.nodeCount, map.edgeCount, map.visibility, SavedMapChangeType.IMPORTED,
            "Текущее состояние", map.updatedById, map.updatedByName ?: "Локальная область", map.updatedAt,
        ),
    )

    fun version(map: SavedMap, version: Long): SavedMapVersion = repositories.ifAvailable?.version(map.id, version)
        ?: history(map).firstOrNull { it.version == version }
        ?: throw NoSuchElementException("Saved map version '$version' was not found")

    fun activity(map: SavedMap): List<SavedMapAuditEvent> = repositories.ifAvailable?.events(map.id) ?: emptyList()

    fun notifications(unreadOnly: Boolean, limit: Int): Pair<List<UserNotification>, Int> {
        if (!securityEnabled) return emptyList<UserNotification>() to 0
        val repository = repositories.ifAvailable ?: return emptyList<UserNotification>() to 0
        val userId = requireNotNull(actors.current().id)
        return repository.notifications(userId, unreadOnly, limit.coerceIn(1, 100)) to repository.unreadCount(userId)
    }

    fun markRead(notificationId: String) {
        if (!securityEnabled) return
        val repository = repositories.ifAvailable ?: return
        if (!repository.markNotificationRead(requireNotNull(actors.current().id), notificationId, Instant.now())) {
            throw NoSuchElementException("Notification '$notificationId' was not found")
        }
    }

    fun markAllRead() {
        if (!securityEnabled) return
        repositories.ifAvailable?.markAllNotificationsRead(requireNotNull(actors.current().id), Instant.now())
    }

    private fun event(
        map: SavedMap,
        action: SavedMapAuditAction,
        version: Long?,
        details: Map<String, String>,
        createdAt: Instant,
    ): SavedMapAuditEvent {
        val actor = actors.current()
        return SavedMapAuditEvent(
            id = "event-${UUID.randomUUID()}",
            catalogId = map.catalogId,
            savedMapId = map.id,
            savedMapName = map.name,
            action = action,
            mapVersion = version,
            actorId = actor.id,
            actorName = actor.displayName,
            details = details,
            createdAt = createdAt,
        )
    }
}
