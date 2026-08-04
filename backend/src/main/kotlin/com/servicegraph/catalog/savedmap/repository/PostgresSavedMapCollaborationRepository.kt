package com.servicegraph.catalog.savedmap.repository

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.servicegraph.catalog.savedmap.model.SavedMapAuditAction
import com.servicegraph.catalog.savedmap.model.SavedMapAuditEvent
import com.servicegraph.catalog.savedmap.model.SavedMapChangeType
import com.servicegraph.catalog.savedmap.model.SavedMapState
import com.servicegraph.catalog.savedmap.model.SavedMapVersion
import com.servicegraph.catalog.savedmap.model.SavedMapVisibility
import com.servicegraph.catalog.savedmap.model.UserNotification
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresSavedMapCollaborationRepository(
    private val jdbc: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : SavedMapCollaborationRepository {
    override fun saveVersion(version: SavedMapVersion) {
        jdbc.update(
            """
            INSERT INTO saved_map_version
                (saved_map_id, version, catalog_revision_id, name, description, state,
                 node_count, edge_count, visibility, change_type, change_summary,
                 actor_id, actor_name, created_at)
            VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            version.savedMapId, version.version, version.catalogRevisionId, version.name,
            version.description, objectMapper.writeValueAsString(version.state), version.nodeCount,
            version.edgeCount, version.visibility.name, version.changeType.name, version.changeSummary,
            version.actorId, version.actorName, Timestamp.from(version.createdAt),
        )
    }

    override fun versions(savedMapId: String): List<SavedMapVersion> = jdbc.query(
        "SELECT * FROM saved_map_version WHERE saved_map_id = ? ORDER BY version DESC",
        ::mapVersion,
        savedMapId,
    )

    override fun version(savedMapId: String, version: Long): SavedMapVersion? = jdbc.query(
        "SELECT * FROM saved_map_version WHERE saved_map_id = ? AND version = ?",
        ::mapVersion,
        savedMapId,
        version,
    ).firstOrNull()

    override fun saveEvent(event: SavedMapAuditEvent) {
        jdbc.update(
            """
            INSERT INTO saved_map_audit_event
                (id, catalog_id, saved_map_id, saved_map_name, action, map_version,
                 actor_id, actor_name, details, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            """.trimIndent(),
            event.id, event.catalogId, event.savedMapId, event.savedMapName, event.action.name,
            event.mapVersion, event.actorId, event.actorName, objectMapper.writeValueAsString(event.details),
            Timestamp.from(event.createdAt),
        )
    }

    override fun events(savedMapId: String, limit: Int): List<SavedMapAuditEvent> = jdbc.query(
        "SELECT * FROM saved_map_audit_event WHERE saved_map_id = ? ORDER BY created_at DESC LIMIT ?",
        ::mapEvent,
        savedMapId,
        limit,
    )

    override fun notifyCatalogParticipants(
        event: SavedMapAuditEvent,
        type: String,
        title: String,
        message: String,
    ) {
        val now = Timestamp.from(event.createdAt)
        jdbc.update(
            """
            INSERT INTO user_notification
                (id, user_id, catalog_id, saved_map_id, event_id, type, title, message, created_at)
            SELECT gen_random_uuid()::text, u.id, ?, ?, ?, ?, ?, ?, ?
            FROM app_user u
            WHERE u.enabled = TRUE
              AND u.id <> COALESCE(?, '')
              AND (u.role = 'ADMIN' OR EXISTS (
                  SELECT 1 FROM catalog_membership cm
                  WHERE cm.catalog_id = ? AND cm.user_id = u.id
              ))
            ON CONFLICT (user_id, event_id) DO NOTHING
            """.trimIndent(),
            event.catalogId, event.savedMapId, event.id, type, title, message, now,
            event.actorId, event.catalogId,
        )
    }

    override fun notifications(userId: String, unreadOnly: Boolean, limit: Int): List<UserNotification> {
        val unreadClause = if (unreadOnly) " AND read_at IS NULL" else ""
        return jdbc.query(
            "SELECT * FROM user_notification WHERE user_id = ?$unreadClause ORDER BY created_at DESC LIMIT ?",
            ::mapNotification,
            userId,
            limit,
        )
    }

    override fun unreadCount(userId: String): Int = jdbc.queryForObject(
        "SELECT count(*) FROM user_notification WHERE user_id = ? AND read_at IS NULL",
        Int::class.java,
        userId,
    ) ?: 0

    override fun markNotificationRead(userId: String, notificationId: String, readAt: Instant): Boolean = jdbc.update(
        "UPDATE user_notification SET read_at = COALESCE(read_at, ?) WHERE id = ? AND user_id = ?",
        Timestamp.from(readAt), notificationId, userId,
    ) > 0

    override fun markAllNotificationsRead(userId: String, readAt: Instant): Int = jdbc.update(
        "UPDATE user_notification SET read_at = ? WHERE user_id = ? AND read_at IS NULL",
        Timestamp.from(readAt), userId,
    )

    private fun mapVersion(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = SavedMapVersion(
        savedMapId = rs.getString("saved_map_id"),
        version = rs.getLong("version"),
        catalogRevisionId = rs.getString("catalog_revision_id"),
        name = rs.getString("name"),
        description = rs.getString("description"),
        state = objectMapper.readValue<SavedMapState>(rs.getString("state")),
        nodeCount = rs.getInt("node_count"),
        edgeCount = rs.getInt("edge_count"),
        visibility = SavedMapVisibility.valueOf(rs.getString("visibility")),
        changeType = SavedMapChangeType.valueOf(rs.getString("change_type")),
        changeSummary = rs.getString("change_summary"),
        actorId = rs.getString("actor_id"),
        actorName = rs.getString("actor_name"),
        createdAt = rs.getTimestamp("created_at").toInstant(),
    )

    private fun mapEvent(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = SavedMapAuditEvent(
        id = rs.getString("id"),
        catalogId = rs.getString("catalog_id"),
        savedMapId = rs.getString("saved_map_id"),
        savedMapName = rs.getString("saved_map_name"),
        action = SavedMapAuditAction.valueOf(rs.getString("action")),
        mapVersion = rs.getLong("map_version").let { if (rs.wasNull()) null else it },
        actorId = rs.getString("actor_id"),
        actorName = rs.getString("actor_name"),
        details = objectMapper.readValue(rs.getString("details"), object : TypeReference<Map<String, String>>() {}),
        createdAt = rs.getTimestamp("created_at").toInstant(),
    )

    private fun mapNotification(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = UserNotification(
        id = rs.getString("id"),
        catalogId = rs.getString("catalog_id"),
        savedMapId = rs.getString("saved_map_id"),
        eventId = rs.getString("event_id"),
        type = rs.getString("type"),
        title = rs.getString("title"),
        message = rs.getString("message"),
        readAt = rs.getTimestamp("read_at")?.toInstant(),
        createdAt = rs.getTimestamp("created_at").toInstant(),
    )
}
