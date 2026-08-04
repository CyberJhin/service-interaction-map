package com.servicegraph.openapi.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiFetchAttempt
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.model.OpenApiServiceResult
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.model.OpenApiSourceKind
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.BatchPreparedStatementSetter
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class PostgresOpenApiCollectionRepository(
    private val jdbc: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : OpenApiCollectionRepository {
    override fun nextCollectionNumber(catalogId: String, revisionId: String): Int = jdbc.queryForObject(
        "SELECT COALESCE(MAX(collection_number), 0) + 1 FROM openapi_collection WHERE catalog_id = ? AND catalog_revision_id = ?",
        Int::class.java,
        catalogId,
        revisionId,
    ) ?: 1

    @Transactional
    override fun create(collection: OpenApiCollection, serviceIds: List<String>) {
        jdbc.update(
            """
            INSERT INTO openapi_collection
                (id, catalog_id, catalog_revision_id, collection_number, status, trigger_type,
                 requested_by_id, requested_by_name, settings_snapshot, service_total,
                 service_processed, service_success, service_missing, service_auth_error,
                 service_unavailable, service_invalid, created_at, started_at, finished_at, failure_detail)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            collection.id,
            collection.catalogId,
            collection.catalogRevisionId,
            collection.number,
            collection.status.name,
            collection.trigger.name,
            collection.requestedById,
            collection.requestedByName,
            objectMapper.writeValueAsString(collection.settingsSnapshot),
            serviceIds.size,
            collection.counts.processed,
            collection.counts.success,
            collection.counts.missing,
            collection.counts.authError,
            collection.counts.unavailable,
            collection.counts.invalid,
            Timestamp.from(collection.createdAt),
            collection.startedAt?.let(Timestamp::from),
            collection.finishedAt?.let(Timestamp::from),
            collection.failureDetail,
        )
        jdbc.batchUpdate(
            """
            INSERT INTO openapi_service_result (id, collection_id, service_id, status)
            VALUES (?, ?, ?, 'QUEUED')
            """.trimIndent(),
            object : BatchPreparedStatementSetter {
                override fun getBatchSize(): Int = serviceIds.size
                override fun setValues(statement: PreparedStatement, index: Int) {
                    statement.setString(1, "openapi-result-${UUID.randomUUID()}")
                    statement.setString(2, collection.id)
                    statement.setString(3, serviceIds[index])
                }
            },
        )
    }

    override fun find(collectionId: String): OpenApiCollection? = jdbc.query(
        "SELECT * FROM openapi_collection WHERE id = ?",
        ::mapCollection,
        collectionId,
    ).firstOrNull()

    override fun list(catalogId: String?, revisionId: String?, limit: Int): List<OpenApiCollection> {
        val conditions = mutableListOf<String>()
        val arguments = mutableListOf<Any>()
        catalogId?.let { conditions += "catalog_id = ?"; arguments += it }
        revisionId?.let { conditions += "catalog_revision_id = ?"; arguments += it }
        val where = conditions.takeIf { it.isNotEmpty() }?.joinToString(" AND ", " WHERE ").orEmpty()
        arguments += limit.coerceIn(1, 500)
        return jdbc.query(
            "SELECT * FROM openapi_collection$where ORDER BY created_at DESC LIMIT ?",
            ::mapCollection,
            *arguments.toTypedArray(),
        )
    }

    override fun updateStatus(
        collectionId: String,
        status: OpenApiCollectionStatus,
        startedAt: Instant?,
        finishedAt: Instant?,
        failureDetail: String?,
    ) {
        jdbc.update(
            """
            UPDATE openapi_collection SET status = ?, started_at = COALESCE(?, started_at),
                finished_at = COALESCE(?, finished_at), failure_detail = ? WHERE id = ?
            """.trimIndent(),
            status.name,
            startedAt?.let(Timestamp::from),
            finishedAt?.let(Timestamp::from),
            failureDetail,
            collectionId,
        )
    }

    @Transactional
    override fun refreshCounts(collectionId: String): OpenApiCollection {
        jdbc.update(
            """
            UPDATE openapi_collection c SET
                service_total = stats.total,
                service_processed = stats.processed,
                service_success = stats.success,
                service_missing = stats.missing,
                service_auth_error = stats.auth_error,
                service_unavailable = stats.unavailable,
                service_invalid = stats.invalid
            FROM (
                SELECT collection_id, COUNT(*) AS total,
                    COUNT(*) FILTER (WHERE status NOT IN ('QUEUED', 'RUNNING')) AS processed,
                    COUNT(*) FILTER (WHERE status = 'SUCCESS') AS success,
                    COUNT(*) FILTER (WHERE status = 'NOT_FOUND') AS missing,
                    COUNT(*) FILTER (WHERE status = 'AUTH_ERROR') AS auth_error,
                    COUNT(*) FILTER (WHERE status = 'UNAVAILABLE') AS unavailable,
                    COUNT(*) FILTER (WHERE status IN ('INVALID_DOCUMENT', 'FAILED')) AS invalid
                FROM openapi_service_result WHERE collection_id = ? GROUP BY collection_id
            ) stats WHERE c.id = stats.collection_id
            """.trimIndent(),
            collectionId,
        )
        return requireNotNull(find(collectionId))
    }

    override fun serviceResults(collectionId: String): List<OpenApiServiceResult> = jdbc.query(
        "SELECT * FROM openapi_service_result WHERE collection_id = ? ORDER BY service_id",
        ::mapServiceResult,
        collectionId,
    )

    override fun saveServiceResult(result: OpenApiServiceResult) {
        val updated = jdbc.update(
            """
            UPDATE openapi_service_result SET status = ?, attempts = CAST(? AS jsonb),
                used_source_id = ?, used_source_kind = ?, document_hash = ?, error_code = ?,
                error_detail = ?, operation_count = ?, schema_count = ?, started_at = ?,
                finished_at = ?, document_received_at = ?
            WHERE collection_id = ? AND service_id = ?
            """.trimIndent(),
            result.status.name,
            objectMapper.writeValueAsString(result.attempts),
            result.usedSourceId,
            result.usedSourceKind?.name,
            result.documentHash,
            result.errorCode,
            result.errorDetail,
            result.operationCount,
            result.schemaCount,
            result.startedAt?.let(Timestamp::from),
            result.finishedAt?.let(Timestamp::from),
            result.documentReceivedAt?.let(Timestamp::from),
            result.collectionId,
            result.serviceId,
        )
        check(updated == 1) { "OpenAPI service result '${result.collectionId}/${result.serviceId}' was not found" }
    }

    override fun requestCancellation(collectionId: String): Boolean = jdbc.update(
        "UPDATE openapi_collection SET status = 'CANCEL_REQUESTED' WHERE id = ? AND status IN ('QUEUED', 'RUNNING')",
        collectionId,
    ) > 0

    override fun cancellationRequested(collectionId: String): Boolean = jdbc.queryForObject(
        "SELECT status = 'CANCEL_REQUESTED' FROM openapi_collection WHERE id = ?",
        Boolean::class.java,
        collectionId,
    ) ?: false

    override fun lastSuccessfulSource(profileId: String, serviceId: String): String? = jdbc.query(
        "SELECT source_id FROM openapi_service_strategy WHERE profile_id = ? AND service_id = ?",
        { rs, _ -> rs.getString(1) },
        profileId,
        serviceId,
    ).firstOrNull()

    override fun rememberSuccessfulSource(profileId: String, serviceId: String, sourceId: String, at: Instant) {
        jdbc.update(
            """
            INSERT INTO openapi_service_strategy (profile_id, service_id, source_id, updated_at)
            VALUES (?, ?, ?, ?) ON CONFLICT (profile_id, service_id) DO UPDATE
            SET source_id = EXCLUDED.source_id, updated_at = EXCLUDED.updated_at
            """.trimIndent(),
            profileId,
            serviceId,
            sourceId,
            Timestamp.from(at),
        )
    }

    override fun findDocument(hash: String): OpenApiDocument? = jdbc.query(
        "SELECT * FROM openapi_document WHERE document_hash = ?",
        ::mapDocument,
        hash,
    ).firstOrNull()

    override fun saveDocument(document: OpenApiDocument): Boolean = jdbc.update(
        """
        INSERT INTO openapi_document
            (document_hash, storage_key, specification_version, original_content_type,
             compressed_size_bytes, uncompressed_size_bytes, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (document_hash) DO NOTHING
        """.trimIndent(),
        document.hash,
        document.storageKey,
        document.specificationVersion,
        document.originalContentType,
        document.compressedSizeBytes,
        document.uncompressedSizeBytes,
        Timestamp.from(document.createdAt),
    ) > 0

    override fun hasParsedContract(hash: String): Boolean = jdbc.queryForObject(
        "SELECT EXISTS(SELECT 1 FROM openapi_operation WHERE document_hash = ?)",
        Boolean::class.java,
        hash,
    ) ?: false

    @Transactional
    override fun saveContract(hash: String, operations: List<OpenApiOperation>, schemas: List<OpenApiSchema>) {
        operations.forEach { operation ->
            jdbc.update(
                """
                INSERT INTO openapi_operation
                    (id, document_hash, http_method, path, normalized_path, operation_id,
                     summary, description, deprecated, parameters, request_body, responses)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), CAST(? AS jsonb))
                ON CONFLICT (document_hash, http_method, path) DO NOTHING
                """.trimIndent(),
                operation.id,
                hash,
                operation.httpMethod,
                operation.path,
                operation.normalizedPath,
                operation.operationId,
                operation.summary,
                operation.description,
                operation.deprecated,
                objectMapper.writeValueAsString(operation.parameters),
                operation.requestBody?.let(objectMapper::writeValueAsString),
                objectMapper.writeValueAsString(operation.responses),
            )
        }
        schemas.forEach { schema ->
            jdbc.update(
                """
                INSERT INTO openapi_schema (document_hash, schema_name, schema)
                VALUES (?, ?, CAST(? AS jsonb)) ON CONFLICT (document_hash, schema_name) DO NOTHING
                """.trimIndent(),
                hash,
                schema.name,
                objectMapper.writeValueAsString(schema.schema),
            )
        }
    }

    override fun operations(hash: String): List<OpenApiOperation> = jdbc.query(
        "SELECT * FROM openapi_operation WHERE document_hash = ? ORDER BY path, http_method",
        ::mapOperation,
        hash,
    )

    override fun schemas(hash: String): List<OpenApiSchema> = jdbc.query(
        "SELECT * FROM openapi_schema WHERE document_hash = ? ORDER BY schema_name",
        { rs, _ -> OpenApiSchema(hash, rs.getString("schema_name"), objectMapper.readTree(rs.getString("schema"))) },
        hash,
    )

    private fun mapCollection(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = OpenApiCollection(
        id = rs.getString("id"),
        catalogId = rs.getString("catalog_id"),
        catalogRevisionId = rs.getString("catalog_revision_id"),
        number = rs.getInt("collection_number"),
        status = OpenApiCollectionStatus.valueOf(rs.getString("status")),
        trigger = OpenApiCollectionTrigger.valueOf(rs.getString("trigger_type")),
        requestedById = rs.getString("requested_by_id"),
        requestedByName = rs.getString("requested_by_name"),
        settingsSnapshot = objectMapper.readValue<OpenApiProfile>(rs.getString("settings_snapshot")),
        counts = OpenApiCollectionCounts(
            total = rs.getInt("service_total"),
            processed = rs.getInt("service_processed"),
            success = rs.getInt("service_success"),
            missing = rs.getInt("service_missing"),
            authError = rs.getInt("service_auth_error"),
            unavailable = rs.getInt("service_unavailable"),
            invalid = rs.getInt("service_invalid"),
        ),
        createdAt = rs.getTimestamp("created_at").toInstant(),
        startedAt = rs.getTimestamp("started_at")?.toInstant(),
        finishedAt = rs.getTimestamp("finished_at")?.toInstant(),
        failureDetail = rs.getString("failure_detail"),
    )

    private fun mapServiceResult(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = OpenApiServiceResult(
        id = rs.getString("id"),
        collectionId = rs.getString("collection_id"),
        serviceId = rs.getString("service_id"),
        status = OpenApiServiceResultStatus.valueOf(rs.getString("status")),
        attempts = objectMapper.readValue<List<OpenApiFetchAttempt>>(rs.getString("attempts")),
        usedSourceId = rs.getString("used_source_id"),
        usedSourceKind = rs.getString("used_source_kind")?.let(OpenApiSourceKind::valueOf),
        documentHash = rs.getString("document_hash"),
        errorCode = rs.getString("error_code"),
        errorDetail = rs.getString("error_detail"),
        operationCount = rs.getInt("operation_count"),
        schemaCount = rs.getInt("schema_count"),
        startedAt = rs.getTimestamp("started_at")?.toInstant(),
        finishedAt = rs.getTimestamp("finished_at")?.toInstant(),
        documentReceivedAt = rs.getTimestamp("document_received_at")?.toInstant(),
    )

    private fun mapDocument(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = OpenApiDocument(
        hash = rs.getString("document_hash"),
        storageKey = rs.getString("storage_key"),
        specificationVersion = rs.getString("specification_version"),
        originalContentType = rs.getString("original_content_type"),
        compressedSizeBytes = rs.getLong("compressed_size_bytes"),
        uncompressedSizeBytes = rs.getLong("uncompressed_size_bytes"),
        createdAt = rs.getTimestamp("created_at").toInstant(),
    )

    private fun mapOperation(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int) = OpenApiOperation(
        id = rs.getString("id"),
        documentHash = rs.getString("document_hash"),
        httpMethod = rs.getString("http_method"),
        path = rs.getString("path"),
        normalizedPath = rs.getString("normalized_path"),
        operationId = rs.getString("operation_id"),
        summary = rs.getString("summary"),
        description = rs.getString("description"),
        deprecated = rs.getBoolean("deprecated"),
        parameters = objectMapper.readTree(rs.getString("parameters")),
        requestBody = rs.getString("request_body")?.let(objectMapper::readTree),
        responses = objectMapper.readTree(rs.getString("responses")),
    )
}
