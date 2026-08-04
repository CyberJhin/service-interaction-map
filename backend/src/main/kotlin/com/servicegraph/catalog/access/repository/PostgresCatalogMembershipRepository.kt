package com.servicegraph.catalog.access.repository

import com.servicegraph.catalog.access.model.CatalogMembership
import com.servicegraph.catalog.access.model.CatalogRole
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresCatalogMembershipRepository(private val jdbc: JdbcTemplate) : CatalogMembershipRepository {
    override fun role(catalogId: String, userId: String): CatalogRole? = jdbc.query(
        "SELECT role FROM catalog_membership WHERE catalog_id = ? AND user_id = ?",
        { rs, _ -> CatalogRole.valueOf(rs.getString(1)) },
        catalogId,
        userId,
    ).firstOrNull()

    override fun roles(userId: String): Map<String, CatalogRole> = jdbc.query(
        "SELECT catalog_id, role FROM catalog_membership WHERE user_id = ?",
        { rs, _ -> rs.getString("catalog_id") to CatalogRole.valueOf(rs.getString("role")) },
        userId,
    ).toMap()

    override fun list(catalogId: String): List<CatalogMembership> = jdbc.query(
        """
        SELECT m.*, u.username, u.display_name
        FROM catalog_membership m JOIN app_user u ON u.id = m.user_id
        WHERE m.catalog_id = ?
        ORDER BY CASE m.role WHEN 'OWNER' THEN 1 WHEN 'EDITOR' THEN 2 ELSE 3 END,
                 u.display_name, u.username
        """.trimIndent(),
        ::map,
        catalogId,
    )

    override fun upsert(catalogId: String, userId: String, role: CatalogRole, grantedById: String?) {
        val now = Timestamp.from(Instant.now())
        jdbc.update(
            """
            INSERT INTO catalog_membership
                (catalog_id, user_id, role, granted_by_id, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (catalog_id, user_id) DO UPDATE SET
                role = EXCLUDED.role, granted_by_id = EXCLUDED.granted_by_id, updated_at = EXCLUDED.updated_at
            """.trimIndent(),
            catalogId, userId, role.name, grantedById, now, now,
        )
    }

    override fun delete(catalogId: String, userId: String): Boolean =
        jdbc.update("DELETE FROM catalog_membership WHERE catalog_id = ? AND user_id = ?", catalogId, userId) > 0

    override fun ownerCount(catalogId: String): Int = jdbc.queryForObject(
        "SELECT count(*) FROM catalog_membership WHERE catalog_id = ? AND role = 'OWNER'",
        Int::class.java,
        catalogId,
    ) ?: 0

    private fun map(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = CatalogMembership(
        catalogId = rs.getString("catalog_id"),
        userId = rs.getString("user_id"),
        username = rs.getString("username"),
        displayName = rs.getString("display_name"),
        role = CatalogRole.valueOf(rs.getString("role")),
        grantedById = rs.getString("granted_by_id"),
        createdAt = rs.getTimestamp("created_at").toInstant(),
        updatedAt = rs.getTimestamp("updated_at").toInstant(),
    )
}
