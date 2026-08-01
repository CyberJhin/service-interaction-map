package com.servicegraph.support.migration

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.catalog.savedmap.model.SavedMap
import com.servicegraph.catalog.savedmap.repository.SavedMapRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

@Component
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "postgres")
class LegacyFileMigrationRunner(
    private val objectMapper: ObjectMapper,
    private val catalogRepository: CatalogRepository,
    private val savedMapRepository: SavedMapRepository,
    private val jdbc: JdbcTemplate,
    transactionManager: PlatformTransactionManager,
    @Value("\${service-map.legacy-data-dir:./data}") legacyDataDirectory: String,
    @Value("\${service-map.migrate-legacy-data:true}") private val migrationEnabled: Boolean,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)
    private val transaction = TransactionTemplate(transactionManager)
    private val catalogsRoot = Path(legacyDataDirectory).toAbsolutePath().normalize().resolve("catalogs")

    override fun run(args: ApplicationArguments) {
        if (!migrationEnabled) return
        if (!catalogsRoot.exists() || !catalogsRoot.isDirectory()) return
        val directories = Files.list(catalogsRoot).use { paths ->
            paths.filter { it.isDirectory() && CATALOG_ID.matches(it.fileName.toString()) }
                .sorted()
                .toList()
        }
        var migrated = 0
        directories.forEach { directory ->
            val catalogId = directory.fileName.toString()
            val alreadyMigrated = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM catalog WHERE id = ?)",
                Boolean::class.java,
                catalogId,
            ) == true
            if (!alreadyMigrated) {
                transaction.executeWithoutResult { migrateCatalog(directory) }
                migrated++
            }
        }
        if (migrated > 0) log.info("Migrated {} legacy file catalogs into PostgreSQL", migrated)
    }

    private fun migrateCatalog(directory: Path) {
        val rootFile = directory.resolve("normalized-catalog.json")
        if (!rootFile.isRegularFile()) {
            log.warn("Skipping legacy directory without normalized-catalog.json: {}", directory)
            return
        }
        val rootCatalog = Files.newInputStream(rootFile).use { objectMapper.readValue<PersistedCatalog>(it) }
        val activeSource = directory.resolve("source.zip")
        if (activeSource.isRegularFile()) {
            Files.newInputStream(activeSource).use { catalogRepository.storeSource(rootCatalog.catalogId, it) }
        } else {
            catalogRepository.create(rootCatalog.catalogId)
        }

        val revisionSnapshots = revisionSnapshots(directory)
        if (revisionSnapshots.isEmpty()) {
            val source = activeSource.takeIf { it.isRegularFile() }?.let(Files::readAllBytes) ?: ByteArray(0)
            val revisionId = rootCatalog.currentRevisionId
                ?: "revision-${rootCatalog.catalogId.removePrefix("catalog-")}"
            catalogRepository.saveRevision(
                rootCatalog.copy(currentRevisionId = revisionId, currentRevisionNumber = 1),
                source,
            )
        } else {
            revisionSnapshots.forEach { (snapshot, source) -> catalogRepository.saveRevision(snapshot, source) }
            catalogRepository.save(rootCatalog)
        }

        val savedMapsDirectory = directory.resolve("saved-maps")
        if (savedMapsDirectory.isDirectory()) {
            Files.list(savedMapsDirectory).use { paths ->
                paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".json") }
                    .sorted()
                    .forEach { file ->
                        val savedMap = Files.newInputStream(file).use { objectMapper.readValue<SavedMap>(it) }
                        savedMapRepository.create(savedMap)
                    }
            }
        }
        jdbc.update(
            "INSERT INTO legacy_migration(catalog_id, source_path) VALUES (?, ?)",
            rootCatalog.catalogId,
            directory.toString(),
        )
    }

    private fun revisionSnapshots(directory: Path): List<Pair<PersistedCatalog, ByteArray>> {
        val revisions = directory.resolve("revisions")
        if (!revisions.isDirectory()) return emptyList()
        return Files.list(revisions).use { paths ->
            paths.filter { it.isDirectory() }
                .map { revisionDirectory ->
                    val snapshotFile = revisionDirectory.resolve("normalized-catalog.json")
                    val sourceFile = revisionDirectory.resolve("source.zip")
                    require(snapshotFile.isRegularFile()) { "Missing revision snapshot: $snapshotFile" }
                    require(sourceFile.isRegularFile()) { "Missing revision source: $sourceFile" }
                    val snapshot = Files.newInputStream(snapshotFile).use {
                        objectMapper.readValue<PersistedCatalog>(it)
                    }
                    snapshot to Files.readAllBytes(sourceFile)
                }
                .sorted(compareBy { it.first.currentRevisionNumber })
                .toList()
        }
    }

    private companion object {
        val CATALOG_ID = Regex("catalog-[0-9a-fA-F-]{36}")
    }
}
