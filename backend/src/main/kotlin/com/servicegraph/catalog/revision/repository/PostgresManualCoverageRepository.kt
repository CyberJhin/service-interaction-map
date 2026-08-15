package com.servicegraph.catalog.revision.repository

import com.servicegraph.catalog.revision.model.CoverageStatus
import com.servicegraph.catalog.revision.model.ManualCoverage
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet
import java.sql.Timestamp

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresManualCoverageRepository(private val jdbc: JdbcTemplate) : ManualCoverageRepository {
    override fun list(catalogId: String, fromRevisionId: String, toRevisionId: String) = jdbc.query(
        """SELECT * FROM integration_review_coverage WHERE catalog_id = ? AND from_revision_id = ? AND to_revision_id = ? ORDER BY integration_identity""",
        ::map, catalogId, fromRevisionId, toRevisionId,
    )

    @Transactional
    override fun save(value: ManualCoverage): ManualCoverage {
        jdbc.update(
            """
            INSERT INTO integration_review_coverage
                (id, catalog_id, from_revision_id, to_revision_id, integration_identity, coverage_status,
                 reference, note, assessed_by_id, assessed_by_name, assessed_at, version)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (catalog_id, from_revision_id, to_revision_id, integration_identity) DO UPDATE SET
                coverage_status = EXCLUDED.coverage_status, reference = EXCLUDED.reference, note = EXCLUDED.note,
                assessed_by_id = EXCLUDED.assessed_by_id, assessed_by_name = EXCLUDED.assessed_by_name,
                assessed_at = EXCLUDED.assessed_at, version = EXCLUDED.version
            """.trimIndent(),
            value.id, value.catalogId, value.fromRevisionId, value.toRevisionId, value.integrationIdentity,
            value.status.name, value.reference, value.note, value.assessedById, value.assessedByName,
            Timestamp.from(value.assessedAt), value.version,
        )
        jdbc.update(
            """
            INSERT INTO integration_review_coverage_history
                (coverage_id, catalog_id, from_revision_id, to_revision_id, integration_identity, coverage_status,
                 reference, note, assessed_by_id, assessed_by_name, assessed_at, version)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            value.id, value.catalogId, value.fromRevisionId, value.toRevisionId, value.integrationIdentity,
            value.status.name, value.reference, value.note, value.assessedById, value.assessedByName,
            Timestamp.from(value.assessedAt), value.version,
        )
        return value
    }

    override fun history(coverageId: String) = jdbc.query(
        """SELECT coverage_id AS id, catalog_id, from_revision_id, to_revision_id, integration_identity,
           coverage_status, reference, note, assessed_by_id, assessed_by_name, assessed_at, version
           FROM integration_review_coverage_history WHERE coverage_id = ? ORDER BY version DESC""",
        ::map, coverageId,
    )

    private fun map(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = ManualCoverage(
        id = rs.getString("id"), catalogId = rs.getString("catalog_id"),
        fromRevisionId = rs.getString("from_revision_id"), toRevisionId = rs.getString("to_revision_id"),
        integrationIdentity = rs.getString("integration_identity"),
        status = CoverageStatus.valueOf(rs.getString("coverage_status")), reference = rs.getString("reference"),
        note = rs.getString("note"), assessedById = rs.getString("assessed_by_id"),
        assessedByName = rs.getString("assessed_by_name"), assessedAt = rs.getTimestamp("assessed_at").toInstant(),
        version = rs.getLong("version"),
    )
}
