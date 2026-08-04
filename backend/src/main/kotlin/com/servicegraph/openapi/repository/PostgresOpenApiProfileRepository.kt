package com.servicegraph.openapi.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiRoutingGroup
import com.servicegraph.openapi.model.OpenApiRoutingRule
import com.servicegraph.openapi.model.OpenApiSource
import com.servicegraph.openapi.model.OpenApiSourceKind
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresOpenApiProfileRepository(
    private val jdbc: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : OpenApiProfileRepository {
    override fun find(profileId: String): OpenApiProfile? {
        val profile = jdbc.query(
            "SELECT * FROM openapi_profile WHERE id = ?",
            { rs, _ ->
                OpenApiProfile(
                    id = rs.getString("id"),
                    displayName = rs.getString("display_name"),
                    active = rs.getBoolean("active"),
                    prefixMatch = rs.getString("prefix_match"),
                    maxParallelRequests = rs.getInt("max_parallel_requests"),
                    connectTimeoutMs = rs.getInt("connect_timeout_ms"),
                    readTimeoutMs = rs.getInt("read_timeout_ms"),
                    maxDocumentBytes = rs.getLong("max_document_bytes"),
                    maxRetries = rs.getInt("max_retries"),
                    allowedHosts = (rs.getArray("allowed_hosts").array as Array<*>).map(Any?::toString),
                    version = rs.getLong("version"),
                    sources = emptyList(),
                    routing = emptyList(),
                    createdAt = rs.getTimestamp("created_at").toInstant(),
                    updatedAt = rs.getTimestamp("updated_at").toInstant(),
                    updatedById = rs.getString("updated_by_id"),
                )
            },
            profileId,
        ).firstOrNull() ?: return null
        val sources = jdbc.query(
            "SELECT * FROM openapi_source WHERE profile_id = ? ORDER BY display_name, id",
            { rs, _ ->
                OpenApiSource(
                    id = rs.getString("id"),
                    displayName = rs.getString("display_name"),
                    kind = OpenApiSourceKind.valueOf(rs.getString("source_kind")),
                    urlTemplate = rs.getString("url_template"),
                    enabled = rs.getBoolean("enabled"),
                )
            },
            profileId,
        )
        val routing = jdbc.query(
            "SELECT rule_group, source_id, priority FROM openapi_routing_rule WHERE profile_id = ? ORDER BY rule_group, priority",
            { rs, _ ->
                OpenApiRoutingRule(
                    group = OpenApiRoutingGroup.valueOf(rs.getString("rule_group")),
                    sourceId = rs.getString("source_id"),
                    priority = rs.getInt("priority"),
                )
            },
            profileId,
        )
        return profile.copy(sources = sources, routing = routing)
    }

    @Transactional
    override fun update(profile: OpenApiProfile, expectedVersion: Long): Boolean {
        val updated = jdbc.update(
            """
            UPDATE openapi_profile SET display_name = ?, active = ?, prefix_match = ?,
                max_parallel_requests = ?, connect_timeout_ms = ?, read_timeout_ms = ?,
                max_document_bytes = ?, max_retries = ?, allowed_hosts = CAST(? AS text[]), version = ?,
                updated_at = ?, updated_by_id = ?
            WHERE id = ? AND version = ?
            """.trimIndent(),
            profile.displayName,
            profile.active,
            profile.prefixMatch,
            profile.maxParallelRequests,
            profile.connectTimeoutMs,
            profile.readTimeoutMs,
            profile.maxDocumentBytes,
            profile.maxRetries,
            profile.allowedHosts.joinToString(",", "{", "}"),
            profile.version,
            Timestamp.from(profile.updatedAt),
            profile.updatedById,
            profile.id,
            expectedVersion,
        )
        if (updated == 0) return false

        jdbc.update("DELETE FROM openapi_routing_rule WHERE profile_id = ?", profile.id)
        val retainedIds = profile.sources.map { it.id }
        if (retainedIds.isEmpty()) {
            jdbc.update("DELETE FROM openapi_source WHERE profile_id = ?", profile.id)
        } else {
            val placeholders = retainedIds.joinToString(",") { "?" }
            jdbc.update(
                "DELETE FROM openapi_source WHERE profile_id = ? AND id NOT IN ($placeholders)",
                *(listOf(profile.id) + retainedIds).toTypedArray(),
            )
        }
        profile.sources.forEach { source ->
            jdbc.update(
                """
                INSERT INTO openapi_source
                    (id, profile_id, display_name, source_kind, url_template, enabled, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET display_name = EXCLUDED.display_name,
                    source_kind = EXCLUDED.source_kind, url_template = EXCLUDED.url_template,
                    enabled = EXCLUDED.enabled, updated_at = EXCLUDED.updated_at
                """.trimIndent(),
                source.id,
                profile.id,
                source.displayName,
                source.kind.name,
                source.urlTemplate,
                source.enabled,
                Timestamp.from(profile.updatedAt),
                Timestamp.from(profile.updatedAt),
            )
        }
        profile.routing.forEach { rule ->
            jdbc.update(
                "INSERT INTO openapi_routing_rule (profile_id, rule_group, source_id, priority) VALUES (?, ?, ?, ?)",
                profile.id,
                rule.group.name,
                rule.sourceId,
                rule.priority,
            )
        }
        return true
    }

    override fun recordAudit(
        action: String,
        profileId: String?,
        actorId: String?,
        actorName: String,
        details: Map<String, Any?>,
    ) {
        jdbc.update(
            """
            INSERT INTO openapi_audit_event
                (id, action, profile_id, actor_id, actor_name, details, created_at)
            VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            """.trimIndent(),
            "openapi-audit-${UUID.randomUUID()}",
            action,
            profileId,
            actorId,
            actorName,
            objectMapper.writeValueAsString(details),
            Timestamp.from(Instant.now()),
        )
    }
}
