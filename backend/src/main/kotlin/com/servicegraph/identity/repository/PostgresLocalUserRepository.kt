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
