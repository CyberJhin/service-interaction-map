package com.servicegraph.catalog.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.servicegraph.catalog.exception.CatalogNotFoundException
import com.servicegraph.catalog.model.CatalogRevision
import com.servicegraph.catalog.model.PersistedCatalog
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.io.InputStream
import java.nio.file.Path
import java.sql.Timestamp
import java.time.Instant

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresCatalogRepository(
    private val jdbc: JdbcTemplate,
    private val objectMapper: ObjectMapper,
    private val storage: CatalogSourceStorage,
) : CatalogRepository {
    override fun list(): List<PersistedCatalog> = jdbc.query(
        "SELECT snapshot FROM catalog ORDER BY updated_at DESC",
        { rs, _ -> objectMapper.readValue<PersistedCatalog>(rs.getString("snapshot")) },
    )

    override fun create(catalogId: String): Path = storage.createCatalog(catalogId)

    override fun storeSource(catalogId: String, input: InputStream): Path = storage.storeActive(catalogId, input)

    @Transactional
    override fun saveRevision(catalog: PersistedCatalog, source: ByteArray) {
        val revisionId = requireNotNull(catalog.currentRevisionId) { "Catalog revision ID is required" }
        val storageKey = storage.storeRevision(catalog.catalogId, revisionId, source)
        try {
            upsertCatalog(catalog, currentRevisionMustExist = false)
            jdbc.update(
                """
                INSERT INTO catalog_revision
                    (id, catalog_id, revision_number, source_hash, created_at, summary, source_storage_key, snapshot)
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, CAST(? AS jsonb))
                """.trimIndent(),
                revisionId,
                catalog.catalogId,
                catalog.currentRevisionNumber,
                catalog.sourceHash.orEmpty(),
                Timestamp.from(catalog.updatedAt),
                json(requireNotNull(catalog.summary)),
                storageKey,
                json(catalog),
            )
            storeNormalizedRevision(catalog, revisionId)
            jdbc.update(
                "UPDATE catalog SET current_revision_id = ?, current_revision_number = ?, source_hash = ? WHERE id = ?",
                revisionId,
                catalog.currentRevisionNumber,
                catalog.sourceHash,
                catalog.catalogId,
            )
        } catch (error: Exception) {
            storage.deleteRevision(catalog.catalogId, revisionId)
            throw error
        }
    }

    @Transactional
    override fun ensureLegacyRevision(catalogId: String): PersistedCatalog {
        val catalog = find(catalogId)
        if (catalog.currentRevisionId != null) return catalog
        val revisionId = "revision-${catalogId.removePrefix("catalog-")}"
        val source = storage.activeSource(catalogId) ?: ByteArray(0)
        val migrated = catalog.copy(
            currentRevisionId = revisionId,
            currentRevisionNumber = 1,
            sourceHash = sha256(source),
        )
        saveRevision(migrated, source)
        return migrated
    }

    override fun listRevisions(catalogId: String): List<CatalogRevision> {
        val current = ensureLegacyRevision(catalogId)
        return jdbc.query(
            """
            SELECT id, catalog_id, revision_number, source_hash, created_at, summary
            FROM catalog_revision WHERE catalog_id = ? ORDER BY revision_number DESC
            """.trimIndent(),
            { rs, _ ->
                CatalogRevision(
                    id = rs.getString("id"),
                    catalogId = rs.getString("catalog_id"),
                    number = rs.getInt("revision_number"),
                    sourceHash = rs.getString("source_hash"),
                    createdAt = rs.getTimestamp("created_at").toInstant(),
                    summary = objectMapper.readValue(rs.getString("summary")),
                    active = rs.getString("id") == current.currentRevisionId,
                )
            },
            catalogId,
        )
    }

    override fun findRevision(catalogId: String, revisionId: String): PersistedCatalog =
        jdbc.query(
            "SELECT snapshot FROM catalog_revision WHERE catalog_id = ? AND id = ?",
            { rs, _ -> objectMapper.readValue<PersistedCatalog>(rs.getString("snapshot")) },
            catalogId,
            revisionId,
        ).firstOrNull() ?: throw CatalogNotFoundException("$catalogId/$revisionId")

    @Transactional
    override fun save(catalog: PersistedCatalog) {
        upsertCatalog(catalog, currentRevisionMustExist = true)
    }

    override fun find(catalogId: String): PersistedCatalog =
        jdbc.query(
            "SELECT snapshot FROM catalog WHERE id = ?",
            { rs, _ -> objectMapper.readValue<PersistedCatalog>(rs.getString("snapshot")) },
            catalogId,
        ).firstOrNull() ?: throw CatalogNotFoundException(catalogId)

    override fun readSourceFile(catalogId: String, relativeFilePath: String, revisionId: String?): ByteArray? {
        val effectiveRevisionId = revisionId ?: find(catalogId).currentRevisionId
            ?: throw CatalogNotFoundException(catalogId)
        val storageKey = jdbc.query(
            "SELECT source_storage_key FROM catalog_revision WHERE catalog_id = ? AND id = ?",
            { rs, _ -> rs.getString(1) },
            catalogId,
            effectiveRevisionId,
        ).firstOrNull() ?: throw CatalogNotFoundException("$catalogId/$effectiveRevisionId")
        return storage.readSourceFile(storageKey, relativeFilePath)
    }

    @Transactional
    override fun delete(catalogId: String) {
        val deleted = jdbc.update("DELETE FROM catalog WHERE id = ?", catalogId)
        if (deleted == 0) throw CatalogNotFoundException(catalogId)
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = storage.deleteCatalog(catalogId)
        })
    }

    override fun workingDirectory(catalogId: String): Path = storage.workingDirectory(catalogId)

    private fun upsertCatalog(catalog: PersistedCatalog, currentRevisionMustExist: Boolean) {
        val revisionId = catalog.currentRevisionId?.takeIf {
            currentRevisionMustExist && jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM catalog_revision WHERE id = ?)",
                Boolean::class.java,
                it,
            ) == true
        }
        jdbc.update(
            """
            INSERT INTO catalog
                (id, name, status, progress, created_at, updated_at, current_revision_id,
                 current_revision_number, source_hash, summary, failure_code, failure_detail, snapshot)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, CAST(? AS jsonb))
            ON CONFLICT (id) DO UPDATE SET
                name = EXCLUDED.name, status = EXCLUDED.status, progress = EXCLUDED.progress,
                updated_at = EXCLUDED.updated_at, current_revision_id = EXCLUDED.current_revision_id,
                current_revision_number = EXCLUDED.current_revision_number, source_hash = EXCLUDED.source_hash,
                summary = EXCLUDED.summary, failure_code = EXCLUDED.failure_code,
                failure_detail = EXCLUDED.failure_detail, snapshot = EXCLUDED.snapshot
            """.trimIndent(),
            catalog.catalogId,
            catalog.name,
            catalog.status.name,
            catalog.progress,
            Timestamp.from(catalog.createdAt),
            Timestamp.from(catalog.updatedAt),
            revisionId,
            catalog.currentRevisionNumber,
            catalog.sourceHash,
            catalog.summary?.let(::json),
            catalog.failureCode,
            catalog.failureDetail,
            json(catalog),
        )
    }

    private fun storeNormalizedRevision(catalog: PersistedCatalog, revisionId: String) {
        val parsedById = catalog.parsingResult?.services.orEmpty().associateBy { it.identity.canonicalId }
        catalog.graph?.nodes.orEmpty().values.forEach { node ->
            jdbc.update(
                """
                INSERT INTO catalog_service
                    (revision_id, service_id, display_name, source_file, resolved, payload)
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb))
                """.trimIndent(),
                revisionId,
                node.id,
                node.displayName,
                node.sourceFile,
                node.resolved,
                json(parsedById[node.id] ?: node),
            )
        }
        catalog.graph?.relations.orEmpty().values.forEach { relation ->
            val protocols = relation.protocols.sortedBy { it.name }.joinToString(",", "{", "}") { it.name }
            jdbc.update(
                """
                INSERT INTO catalog_relation
                    (revision_id, relation_id, source_service_id, target_service_id, protocols, confidence, payload)
                VALUES (?, ?, ?, ?, CAST(? AS text[]), ?, CAST(? AS jsonb))
                """.trimIndent(),
                revisionId,
                relation.id,
                relation.sourceServiceId,
                relation.targetServiceId,
                protocols,
                relation.confidence.name,
                json(relation),
            )
        }
    }

    private fun json(value: Any): String = objectMapper.writeValueAsString(value)

    private fun sha256(content: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(content)
        .joinToString("") { "%02x".format(it) }
}
