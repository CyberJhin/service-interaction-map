package com.servicegraph.catalog.savedmap.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.servicegraph.catalog.savedmap.exception.SavedMapNotFoundException
import com.servicegraph.catalog.savedmap.exception.SavedMapVersionConflictException
import com.servicegraph.catalog.savedmap.model.SavedMap
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet
import java.sql.Timestamp

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresSavedMapRepository(
    private val jdbc: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : SavedMapRepository {
    override fun list(catalogId: String, ownerId: String?): List<SavedMap> = if (ownerId == null) {
        jdbc.query("$SELECT_MAP WHERE sm.catalog_id = ? ORDER BY sm.updated_at DESC, sm.name", ::map, catalogId)
    } else {
        jdbc.query(
            "$SELECT_MAP WHERE sm.catalog_id = ? AND sm.owner_id = ? ORDER BY sm.updated_at DESC, sm.name",
            ::map,
            catalogId,
            ownerId,
        )
    }

    override fun find(catalogId: String, savedMapId: String, ownerId: String?): SavedMap {
        val sql = "$SELECT_MAP WHERE sm.catalog_id = ? AND sm.id = ?" +
            if (ownerId == null) "" else " AND sm.owner_id = ?"
        val args = if (ownerId == null) arrayOf(catalogId, savedMapId) else arrayOf(catalogId, savedMapId, ownerId)
        return jdbc.query(sql, ::map, *args).firstOrNull() ?: throw SavedMapNotFoundException(catalogId, savedMapId)
    }

    @Transactional
    override fun create(savedMap: SavedMap): SavedMap {
        jdbc.update(
            """
            INSERT INTO saved_map
                (id, catalog_id, catalog_revision_id, name, description, state,
                 node_count, edge_count, version, visibility, owner_id, created_by_id, updated_by_id, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            savedMap.id,
            savedMap.catalogId,
            savedMap.catalogRevisionId,
            savedMap.name,
            savedMap.description,
            objectMapper.writeValueAsString(savedMap.state),
            savedMap.nodeCount,
            savedMap.edgeCount,
            savedMap.version,
            savedMap.visibility.name,
            savedMap.ownerId,
            savedMap.createdById,
            savedMap.updatedById,
            Timestamp.from(savedMap.createdAt),
            Timestamp.from(savedMap.updatedAt),
        )
        return savedMap
    }

    @Transactional
    override fun update(savedMap: SavedMap, expectedVersion: Long): SavedMap {
        val updated = savedMap.copy(version = expectedVersion + 1)
        val ownerClause = if (updated.ownerId == null) "" else " AND owner_id = ?"
        val arguments = mutableListOf<Any?>(
            updated.catalogRevisionId,
            updated.name,
            updated.description,
            objectMapper.writeValueAsString(updated.state),
            updated.nodeCount,
            updated.edgeCount,
            updated.version,
            updated.visibility.name,
            updated.updatedById,
            Timestamp.from(updated.updatedAt),
            updated.catalogId,
            updated.id,
            expectedVersion,
        ).also { if (updated.ownerId != null) it += updated.ownerId }
        val rows = jdbc.update(
            """
            UPDATE saved_map SET catalog_revision_id = ?, name = ?, description = ?,
                state = CAST(? AS jsonb), node_count = ?, edge_count = ?, version = ?, visibility = ?,
                updated_by_id = ?, updated_at = ?
            WHERE catalog_id = ? AND id = ? AND version = ?
                $ownerClause
            """.trimIndent(),
            *arguments.toTypedArray(),
        )
        if (rows == 0) {
            val actual = jdbc.query(
                "SELECT version FROM saved_map WHERE catalog_id = ? AND id = ?",
                { rs, _ -> rs.getLong(1) },
                savedMap.catalogId,
                savedMap.id,
            ).firstOrNull() ?: throw SavedMapNotFoundException(savedMap.catalogId, savedMap.id)
            throw SavedMapVersionConflictException(savedMap.id, expectedVersion, actual)
        }
        return updated
    }

    @Transactional
    override fun delete(catalogId: String, savedMapId: String, ownerId: String?) {
        val deleted = if (ownerId == null) {
            jdbc.update("DELETE FROM saved_map WHERE catalog_id = ? AND id = ?", catalogId, savedMapId)
        } else {
            jdbc.update(
                "DELETE FROM saved_map WHERE catalog_id = ? AND id = ? AND owner_id = ?",
                catalogId,
                savedMapId,
                ownerId,
            )
        }
        if (deleted == 0) {
            throw SavedMapNotFoundException(catalogId, savedMapId)
        }
    }

    private fun map(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int): SavedMap = SavedMap(
        id = rs.getString("id"),
        catalogId = rs.getString("catalog_id"),
        catalogRevisionId = rs.getString("catalog_revision_id"),
        name = rs.getString("name"),
        description = rs.getString("description"),
        state = objectMapper.readValue(rs.getString("state")),
        nodeCount = rs.getInt("node_count"),
        edgeCount = rs.getInt("edge_count"),
        version = rs.getLong("version"),
        visibility = com.servicegraph.catalog.savedmap.model.SavedMapVisibility.valueOf(rs.getString("visibility")),
        ownerId = rs.getString("owner_id"),
        ownerName = rs.getString("owner_name"),
        createdById = rs.getString("created_by_id"),
        createdByName = rs.getString("created_by_name"),
        updatedById = rs.getString("updated_by_id"),
        updatedByName = rs.getString("updated_by_name"),
        createdAt = rs.getTimestamp("created_at").toInstant(),
        updatedAt = rs.getTimestamp("updated_at").toInstant(),
    )

    private companion object {
        val SELECT_MAP = """
            SELECT sm.*, owner.display_name AS owner_name,
                creator.display_name AS created_by_name, updater.display_name AS updated_by_name
            FROM saved_map sm
            LEFT JOIN app_user owner ON owner.id = sm.owner_id
            LEFT JOIN app_user creator ON creator.id = sm.created_by_id
            LEFT JOIN app_user updater ON updater.id = sm.updated_by_id
        """.trimIndent()
    }
}
