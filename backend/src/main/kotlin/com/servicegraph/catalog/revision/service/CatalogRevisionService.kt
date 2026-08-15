package com.servicegraph.catalog.revision.service

import com.servicegraph.catalog.exception.CatalogImportException
import com.servicegraph.catalog.exception.DuplicateCatalogRevisionException
import com.servicegraph.catalog.graph.service.GraphBuildService
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.catalog.model.CatalogRevision
import com.servicegraph.catalog.model.CatalogStatus
import com.servicegraph.catalog.model.ImportSummary
import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.catalog.revision.dto.CatalogRevisionComparisonResponse
import com.servicegraph.catalog.revision.dto.IntegrationChangeStatus
import com.servicegraph.catalog.revision.dto.IntegrationChangeSummary
import com.servicegraph.catalog.revision.dto.ParserCoverageResponse
import com.servicegraph.catalog.revision.dto.RevisionChangeSet
import com.servicegraph.catalog.revision.dto.toResponse
import com.servicegraph.parsing.archive.SafeZipExtractor
import com.servicegraph.parsing.security.CatalogArchiveRedactor
import com.servicegraph.parsing.model.DiagnosticSeverity
import com.servicegraph.parsing.service.CatalogParsingService
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import com.servicegraph.openapi.service.OpenApiCollectionCoordinator

@Service
class CatalogRevisionService(
    private val repository: CatalogRepository,
    private val zipExtractor: SafeZipExtractor,
    private val parsingService: CatalogParsingService,
    private val graphBuildService: GraphBuildService,
    private val openApiCollections: OpenApiCollectionCoordinator,
    private val archiveRedactor: CatalogArchiveRedactor,
    private val integrationChangeDetector: IntegrationChangeDetector,
    private val openApiDiffService: OpenApiRevisionDiffService,
) {
    fun list(catalogId: String): List<CatalogRevision> = repository.listRevisions(catalogId)

    fun current(catalogId: String): CatalogRevision = list(catalogId).first { it.active }

    @Synchronized
    fun import(catalogId: String, file: MultipartFile): CatalogRevision {
        if (file.isEmpty) throw CatalogImportException("EMPTY_FILE", "Uploaded ZIP is empty")
        val existing = repository.ensureLegacyRevision(catalogId)
        val uploadedSource = file.bytes
        val hash = sha256(uploadedSource)
        val source = archiveRedactor.redact(uploadedSource).content
        val revisions = repository.listRevisions(catalogId)
        if (revisions.any { it.sourceHash == hash }) throw DuplicateCatalogRevisionException(hash)

        val revisionId = "revision-${UUID.randomUUID()}"
        val number = (revisions.maxOfOrNull { it.number } ?: 0) + 1
        val workDirectory = repository.workingDirectory(catalogId)
        zipExtractor.cleanup(workDirectory)
        val extractionDirectory = workDirectory.resolve("extracted")
        try {
            Files.createDirectories(workDirectory)
            val archive = workDirectory.resolve("source.zip")
            Files.write(archive, source)
            zipExtractor.extract(archive, extractionDirectory)
            val parsingResult = parsingService.parse(resolveCatalogRoot(extractionDirectory))
            val yamlFiles = (
                parsingResult.services.map { it.identity.sourceFile } +
                    parsingResult.diagnostics.mapNotNull { it.source?.relativeFilePath }
                ).distinct().size
            if (yamlFiles == 0) throw CatalogImportException("NO_CONFIG_FILES", "No config.yaml or config.yml files were found")
            val graph = graphBuildService.build(parsingResult)
            val summary = ImportSummary(
                services = parsingResult.services.size,
                yamlFiles = yamlFiles,
                restIntegrations = parsingResult.restIntegrations.size,
                messageBindings = parsingResult.messageBindings.size,
                relations = graph.relations.size,
                warnings = graph.diagnostics.count { it.severity == DiagnosticSeverity.WARNING },
                errors = graph.diagnostics.count { it.severity == DiagnosticSeverity.ERROR },
            )
            val now = Instant.now()
            val revision = existing.copy(
                status = CatalogStatus.READY,
                progress = 100,
                updatedAt = now,
                summary = summary,
                parsingResult = parsingResult,
                graph = graph,
                aliases = emptyMap(),
                bindingOverrides = emptyMap(),
                failureCode = null,
                failureDetail = null,
                currentRevisionId = revisionId,
                currentRevisionNumber = number,
                sourceHash = hash,
            )
            repository.saveRevision(revision, source)
            openApiCollections.startAutomatic(revision)
            return repository.listRevisions(catalogId).first { it.id == revisionId }
        } finally {
            zipExtractor.cleanup(workDirectory)
        }
    }

    fun compare(catalogId: String, fromRevisionId: String, toRevisionId: String): CatalogRevisionComparisonResponse {
        val revisions = list(catalogId)
        val fromMeta = revisions.first { it.id == fromRevisionId }
        val toMeta = revisions.first { it.id == toRevisionId }
        val from = repository.findRevision(catalogId, fromRevisionId)
        val to = repository.findRevision(catalogId, toRevisionId)
        val fromServices = from.parsingResult?.services.orEmpty().associateBy { it.identity.canonicalId }
        val toServices = to.parsingResult?.services.orEmpty().associateBy { it.identity.canonicalId }
        val fromRelations = from.graph?.relations.orEmpty()
        val toRelations = to.graph?.relations.orEmpty()
        val integrationChanges = integrationChangeDetector.compare(from.graph, to.graph)
        return CatalogRevisionComparisonResponse(
            fromRevision = fromMeta.toResponse(),
            toRevision = toMeta.toResponse(),
            services = changes(fromServices, toServices),
            relations = relationChanges(fromRelations, toRelations),
            integrationChanges = integrationChanges,
            integrationSummary = IntegrationChangeSummary(
                added = integrationChanges.count { it.status == IntegrationChangeStatus.ADDED },
                removed = integrationChanges.count { it.status == IntegrationChangeStatus.REMOVED },
                modified = integrationChanges.count { it.status == IntegrationChangeStatus.MODIFIED },
                unchanged = integrationChanges.count { it.status == IntegrationChangeStatus.UNCHANGED },
                ambiguous = integrationChanges.count { it.before?.identityAmbiguous == true || it.after?.identityAmbiguous == true },
            ),
            fromParserCoverage = parserCoverage(from),
            toParserCoverage = parserCoverage(to),
            technicalObligations = integrationChangeDetector.obligations(integrationChanges),
            openApiDiff = openApiDiffService.compare(catalogId, fromRevisionId, toRevisionId),
        )
    }

    private fun parserCoverage(catalog: PersistedCatalog): ParserCoverageResponse {
        val parsing = catalog.parsingResult
        val diagnostics = catalog.graph?.diagnostics ?: parsing?.diagnostics.orEmpty()
        val counts = diagnostics.groupingBy { it.code }.eachCount().toSortedMap()
        val files = parsing?.fileCoverage.orEmpty()
        return ParserCoverageResponse(
            configFiles = if (files.isEmpty()) catalog.summary?.yamlFiles ?: 0 else files.size,
            recognizedServices = parsing?.services?.size ?: 0,
            recognizedRestIntegrations = parsing?.restIntegrations?.size ?: 0,
            recognizedMessageBindings = parsing?.messageBindings?.size ?: 0,
            ignoredConfigFiles = files.count { it.status.name == "IGNORED" },
            malformedYamlFiles = files.count { it.status.name == "MALFORMED" },
            unresolvedItems = diagnostics.count {
                it.code.contains("UNRESOLVED") || it.code.startsWith("UNKNOWN_")
            },
            ambiguousItems = diagnostics.count { it.code.contains("AMBIGUOUS") },
            diagnosticsByCode = counts,
            files = files,
        )
    }

    private fun <T> changes(before: Map<String, T>, after: Map<String, T>) = RevisionChangeSet(
        added = (after.keys - before.keys).sorted(),
        removed = (before.keys - after.keys).sorted(),
        changed = (before.keys intersect after.keys).filter { before[it] != after[it] }.sorted(),
    )

    private fun relationChanges(
        before: Map<String, ServiceRelation>,
        after: Map<String, ServiceRelation>,
    ) = RevisionChangeSet(
        added = (after.keys - before.keys).mapNotNull(after::get).map(::relationLabel).sorted(),
        removed = (before.keys - after.keys).mapNotNull(before::get).map(::relationLabel).sorted(),
        changed = (before.keys intersect after.keys)
            .filter { before[it] != after[it] }
            .mapNotNull(after::get)
            .map(::relationLabel)
            .sorted(),
    )

    private fun relationLabel(relation: ServiceRelation): String =
        "${relation.sourceServiceId} → ${relation.targetServiceId} · ${relation.protocols.sortedBy { it.name }.joinToString(" + ") { it.name }}"

    private fun resolveCatalogRoot(extractionRoot: java.nio.file.Path): java.nio.file.Path {
        var current = extractionRoot
        while (true) {
            val children = Files.list(current).use { it.toList() }
            val hasDirectConfig = children.any {
                Files.isRegularFile(it) && (it.fileName.toString() == "config.yaml" || it.fileName.toString() == "config.yml")
            }
            val directories = children.filter(Files::isDirectory)
            val regularFiles = children.filter(Files::isRegularFile)
            if (!hasDirectConfig && regularFiles.isEmpty() && directories.size == 1) current = directories.single() else return current
        }
    }

    private fun sha256(content: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(content)
        .joinToString("") { "%02x".format(it) }
}
