package com.servicegraph.identity.repository

import com.servicegraph.identity.exception.UsernameAlreadyExistsException
import com.servicegraph.identity.model.LocalUser
import com.servicegraph.identity.model.UserRole
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresLocalUserRepository(
    private val jdbc: JdbcTemplate,
) : LocalUserRepository {
    override fun lockInitialSetup() {
        jdbc.execute("SELECT pg_advisory_xact_lock($INITIAL_SETUP_LOCK)")
    }

    override fun count(): Int = jdbc.queryForObject("SELECT count(*) FROM app_user", Int::class.java) ?: 0

    override fun adminCount(): Int = jdbc.queryForObject(
        "SELECT count(*) FROM app_user WHERE role = 'ADMIN' AND enabled = true",
        Int::class.java,
    ) ?: 0

    override fun findByUsername(username: String): LocalUser? = jdbc.query(
        "SELECT * FROM app_user WHERE username = ?",
        ::map,
        username,
    ).firstOrNull()

    override fun findById(id: String): LocalUser? = jdbc.query(
        "SELECT * FROM app_user WHERE id = ?",
        ::map,
        id,
    ).firstOrNull()

    override fun list(): List<LocalUser> = jdbc.query(
        "SELECT * FROM app_user ORDER BY display_name, username",
        ::map,
    )

    override fun create(user: LocalUser): LocalUser {
        try {
            jdbc.update(
                """
                INSERT INTO app_user
                    (id, username, display_name, password_hash, role, enabled, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                user.id,
                user.username,
                user.displayName,
                user.passwordHash,
                user.role.name,
                user.enabled,
                Timestamp.from(user.createdAt),
                Timestamp.from(user.updatedAt),
            )
        } catch (_: DuplicateKeyException) {
            throw UsernameAlreadyExistsException(user.username)
        }
        return user
    }

    override fun update(user: LocalUser): LocalUser {
        try {
            val updated = jdbc.update(
                """
                UPDATE app_user SET username = ?, display_name = ?, password_hash = ?,
                    role = ?, enabled = ?, updated_at = ?
                WHERE id = ?
                """.trimIndent(),
                user.username,
                user.displayName,
                user.passwordHash,
                user.role.name,
                user.enabled,
                Timestamp.from(user.updatedAt),
                user.id,
            )
            if (updated == 0) return user
        } catch (_: DuplicateKeyException) {
            throw UsernameAlreadyExistsException(user.username)
        }
        return user
    }

    override fun deleteAndTransferOwnership(userId: String, replacementUserId: String): Boolean {
        val now = Timestamp.from(java.time.Instant.now())
        jdbc.update(
            """
            INSERT INTO catalog_membership
                (catalog_id, user_id, role, granted_by_id, created_at, updated_at)
            SELECT membership.catalog_id, ?, 'OWNER', ?, ?, ?
            FROM catalog_membership membership
            WHERE membership.user_id = ? AND membership.role = 'OWNER'
              AND NOT EXISTS (
                SELECT 1 FROM catalog_membership other
                WHERE other.catalog_id = membership.catalog_id
                  AND other.user_id <> membership.user_id
                  AND other.role = 'OWNER'
              )
            ON CONFLICT (catalog_id, user_id) DO UPDATE SET
                role = 'OWNER', granted_by_id = EXCLUDED.granted_by_id, updated_at = EXCLUDED.updated_at
            """.trimIndent(),
            replacementUserId,
            replacementUserId,
            now,
            now,
            userId,
        )
        jdbc.update(
            """
            INSERT INTO saved_map_membership
                (saved_map_id, user_id, role, granted_by_id, created_at, updated_at)
            SELECT id, ?, 'OWNER', ?, ?, ? FROM saved_map WHERE owner_id = ?
            ON CONFLICT (saved_map_id, user_id) DO UPDATE SET
                role = 'OWNER', granted_by_id = EXCLUDED.granted_by_id, updated_at = EXCLUDED.updated_at
            """.trimIndent(),
            replacementUserId,
            replacementUserId,
            now,
            now,
            userId,
        )
        jdbc.update("UPDATE saved_map SET owner_id = ? WHERE owner_id = ?", replacementUserId, userId)
        return jdbc.update("DELETE FROM app_user WHERE id = ?", userId) > 0
    }

    override fun claimLegacySavedMaps(user: LocalUser) {
        jdbc.update(
            """
            UPDATE saved_map SET owner_id = ?, created_by_id = ?, updated_by_id = ?
            WHERE owner_id IS NULL
            """.trimIndent(),
            user.id,
            user.id,
            user.id,
        )
        jdbc.update(
            """
            INSERT INTO saved_map_membership
                (saved_map_id, user_id, role, granted_by_id, created_at, updated_at)
            SELECT id, ?, 'OWNER', ?, now(), now()
            FROM saved_map
            WHERE owner_id = ?
            ON CONFLICT (saved_map_id, user_id) DO NOTHING
            """.trimIndent(),
            user.id,
            user.id,
            user.id,
        )
    }

    override fun claimLegacyCatalogs(user: LocalUser) {
        jdbc.update(
            """
            INSERT INTO catalog_membership
                (catalog_id, user_id, role, granted_by_id, created_at, updated_at)
            SELECT id, ?, 'OWNER', ?, now(), now() FROM catalog
            ON CONFLICT (catalog_id, user_id) DO NOTHING
            """.trimIndent(),
            user.id,
            user.id,
        )
    }

    private fun map(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = LocalUser(
        id = rs.getString("id"),
        username = rs.getString("username"),
        displayName = rs.getString("display_name"),
        passwordHash = rs.getString("password_hash"),
        role = UserRole.valueOf(rs.getString("role")),
        enabled = rs.getBoolean("enabled"),
        createdAt = rs.getTimestamp("created_at").toInstant(),
        updatedAt = rs.getTimestamp("updated_at").toInstant(),
    )

    private companion object {
        const val INITIAL_SETUP_LOCK = 7_241_905_202L
    }
}
