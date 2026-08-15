package com.servicegraph.catalog.service

import com.servicegraph.catalog.exception.CatalogImportException
import com.servicegraph.catalog.model.CatalogStatus
import com.servicegraph.catalog.model.ImportSummary
import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.catalog.graph.service.GraphBuildService
import com.servicegraph.parsing.archive.InvalidArchiveException
import com.servicegraph.parsing.archive.SafeZipExtractor
import com.servicegraph.parsing.security.CatalogArchiveRedactor
import com.servicegraph.parsing.model.DiagnosticSeverity
import com.servicegraph.parsing.service.CatalogParsingService
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.nio.file.Files
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.security.MessageDigest
import com.servicegraph.openapi.service.OpenApiCollectionCoordinator

@Service
class CatalogImportService(
    private val repository: CatalogRepository,
    private val zipExtractor: SafeZipExtractor,
    private val parsingService: CatalogParsingService,
    private val graphBuildService: GraphBuildService,
    private val openApiCollections: OpenApiCollectionCoordinator,
    private val archiveRedactor: CatalogArchiveRedactor,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun import(file: MultipartFile, name: String?): PersistedCatalog {
        if (file.isEmpty) throw CatalogImportException("EMPTY_FILE", "Uploaded ZIP is empty")
        val uploadedBytes = file.bytes
        val sourceBytes = archiveRedactor.redact(uploadedBytes).content
        val catalogId = "catalog-${UUID.randomUUID()}"
        val revisionId = "revision-${UUID.randomUUID()}"
        val now = Instant.now()
        repository.create(catalogId)
        var record = PersistedCatalog(
            catalogId = catalogId,
            name = name?.trim()?.takeIf(String::isNotEmpty),
            status = CatalogStatus.PROCESSING,
            progress = 0,
            createdAt = now,
            updatedAt = now,
            summary = null,
            parsingResult = null,
            graph = null,
            currentRevisionId = revisionId,
            currentRevisionNumber = 1,
            sourceHash = sha256(uploadedBytes),
        )
        repository.save(record)
        val started = Instant.now()
        val workDirectory = repository.workingDirectory(catalogId)
        MDC.put("catalogId", catalogId)

        try {
            val source = repository.storeSource(catalogId, sourceBytes.inputStream())
            zipExtractor.extract(source, workDirectory)
            val parsingResult = parsingService.parse(resolveCatalogRoot(workDirectory))
            val yamlFiles = (
                parsingResult.services.map { it.identity.sourceFile } +
                    parsingResult.diagnostics.mapNotNull { it.source?.relativeFilePath }
                ).distinct().size
            if (yamlFiles == 0) {
                throw CatalogImportException("NO_CONFIG_FILES", "No config.yaml or config.yml files were found")
            }
            val graph = graphBuildService.build(parsingResult)
            val diagnostics = graph.diagnostics
            val summary = ImportSummary(
                services = parsingResult.services.size,
                yamlFiles = yamlFiles,
                restIntegrations = parsingResult.restIntegrations.size,
                messageBindings = parsingResult.messageBindings.size,
                relations = graph.relations.size,
                warnings = diagnostics.count { it.severity == DiagnosticSeverity.WARNING },
                errors = diagnostics.count { it.severity == DiagnosticSeverity.ERROR },
            )
            record = record.copy(
                status = CatalogStatus.READY,
                progress = 100,
                updatedAt = Instant.now(),
                summary = summary,
                parsingResult = parsingResult,
                graph = graph,
            )
            repository.saveRevision(record, sourceBytes)
            openApiCollections.startAutomatic(record)
            log.info(
                "Catalog {} imported in {} ms: services={}, relations={}, diagnostics={}",
                catalogId,
                Duration.between(started, Instant.now()).toMillis(),
                summary.services,
                summary.relations,
                diagnostics.size,
            )
            return record
        } catch (error: Exception) {
            val code = when (error) {
                is InvalidArchiveException -> error.code
                is CatalogImportException -> error.code
                else -> "CATALOG_IMPORT_FAILED"
            }
            repository.save(
                record.copy(
                    status = CatalogStatus.FAILED,
                    updatedAt = Instant.now(),
                    failureCode = code,
                    failureDetail = error.message,
                ),
            )
            throw error
        } finally {
            zipExtractor.cleanup(workDirectory)
            MDC.remove("catalogId")
        }
    }

    private fun sha256(content: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(content)
        .joinToString("") { "%02x".format(it) }

    private fun resolveCatalogRoot(extractionRoot: java.nio.file.Path): java.nio.file.Path {
        var current = extractionRoot
        while (true) {
            val children = Files.list(current).use { it.toList() }
            val hasDirectConfig = children.any {
                Files.isRegularFile(it) && (it.fileName.toString() == "config.yaml" || it.fileName.toString() == "config.yml")
            }
            val directories = children.filter(Files::isDirectory)
            val regularFiles = children.filter(Files::isRegularFile)
            if (!hasDirectConfig && regularFiles.isEmpty() && directories.size == 1) {
                current = directories.single()
            } else {
                return current
            }
        }
    }
}
