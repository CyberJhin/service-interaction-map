package com.servicegraph.catalog.savedmap.repository

import com.servicegraph.catalog.savedmap.model.SavedMapMembership
import com.servicegraph.catalog.savedmap.model.SavedMapRole
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresSavedMapMembershipRepository(private val jdbc: JdbcTemplate) : SavedMapMembershipRepository {
    override fun role(savedMapId: String, userId: String): SavedMapRole? = jdbc.query(
        "SELECT role FROM saved_map_membership WHERE saved_map_id = ? AND user_id = ?",
        { rs, _ -> SavedMapRole.valueOf(rs.getString(1)) }, savedMapId, userId,
    ).firstOrNull()

    override fun roles(userId: String): Map<String, SavedMapRole> = jdbc.query(
        "SELECT saved_map_id, role FROM saved_map_membership WHERE user_id = ?",
        { rs, _ -> rs.getString("saved_map_id") to SavedMapRole.valueOf(rs.getString("role")) }, userId,
    ).toMap()

    override fun list(savedMapId: String): List<SavedMapMembership> = jdbc.query(
        """
        SELECT m.*, u.username, u.display_name
        FROM saved_map_membership m JOIN app_user u ON u.id = m.user_id
        WHERE m.saved_map_id = ?
        ORDER BY CASE m.role WHEN 'OWNER' THEN 1 WHEN 'EDITOR' THEN 2 ELSE 3 END,
                 u.display_name, u.username
        """.trimIndent(),
        ::map, savedMapId,
    )

    override fun upsert(savedMapId: String, userId: String, role: SavedMapRole, grantedById: String?) {
        val now = Timestamp.from(Instant.now())
        jdbc.update(
            """
            INSERT INTO saved_map_membership
                (saved_map_id, user_id, role, granted_by_id, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (saved_map_id, user_id) DO UPDATE SET
                role = EXCLUDED.role, granted_by_id = EXCLUDED.granted_by_id, updated_at = EXCLUDED.updated_at
            """.trimIndent(),
            savedMapId, userId, role.name, grantedById, now, now,
        )
    }

    override fun delete(savedMapId: String, userId: String): Boolean =
        jdbc.update("DELETE FROM saved_map_membership WHERE saved_map_id = ? AND user_id = ?", savedMapId, userId) > 0

    override fun ownerCount(savedMapId: String): Int = jdbc.queryForObject(
        "SELECT count(*) FROM saved_map_membership WHERE saved_map_id = ? AND role = 'OWNER'",
        Int::class.java, savedMapId,
    ) ?: 0

    private fun map(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = SavedMapMembership(
        savedMapId = rs.getString("saved_map_id"),
        userId = rs.getString("user_id"),
        username = rs.getString("username"),
        displayName = rs.getString("display_name"),
        role = SavedMapRole.valueOf(rs.getString("role")),
        grantedById = rs.getString("granted_by_id"),
        createdAt = rs.getTimestamp("created_at").toInstant(),
        updatedAt = rs.getTimestamp("updated_at").toInstant(),
    )
}
