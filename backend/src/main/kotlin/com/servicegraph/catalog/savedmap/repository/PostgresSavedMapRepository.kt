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
    override fun list(catalogId: String): List<SavedMap> = jdbc.query(
        "SELECT * FROM saved_map WHERE catalog_id = ? ORDER BY updated_at DESC, name",
        ::map,
        catalogId,
    )

    override fun find(catalogId: String, savedMapId: String): SavedMap = jdbc.query(
        "SELECT * FROM saved_map WHERE catalog_id = ? AND id = ?",
        ::map,
        catalogId,
        savedMapId,
    ).firstOrNull() ?: throw SavedMapNotFoundException(catalogId, savedMapId)

    @Transactional
    override fun create(savedMap: SavedMap): SavedMap {
        jdbc.update(
            """
            INSERT INTO saved_map
                (id, catalog_id, catalog_revision_id, name, description, state,
                 node_count, edge_count, version, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?, ?)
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
            Timestamp.from(savedMap.createdAt),
            Timestamp.from(savedMap.updatedAt),
        )
        return savedMap
    }

    @Transactional
    override fun update(savedMap: SavedMap, expectedVersion: Long): SavedMap {
        val updated = savedMap.copy(version = expectedVersion + 1)
        val rows = jdbc.update(
            """
            UPDATE saved_map SET catalog_revision_id = ?, name = ?, description = ?,
                state = CAST(? AS jsonb), node_count = ?, edge_count = ?, version = ?, updated_at = ?
            WHERE catalog_id = ? AND id = ? AND version = ?
            """.trimIndent(),
            updated.catalogRevisionId,
            updated.name,
            updated.description,
            objectMapper.writeValueAsString(updated.state),
            updated.nodeCount,
            updated.edgeCount,
            updated.version,
            Timestamp.from(updated.updatedAt),
            updated.catalogId,
            updated.id,
            expectedVersion,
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
    override fun delete(catalogId: String, savedMapId: String) {
        if (jdbc.update("DELETE FROM saved_map WHERE catalog_id = ? AND id = ?", catalogId, savedMapId) == 0) {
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
        createdAt = rs.getTimestamp("created_at").toInstant(),
        updatedAt = rs.getTimestamp("updated_at").toInstant(),
    )
}
