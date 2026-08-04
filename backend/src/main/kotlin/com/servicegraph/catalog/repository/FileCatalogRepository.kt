package com.servicegraph.catalog.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.readValue
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import com.servicegraph.catalog.exception.CatalogNotFoundException
import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.model.CatalogRevision
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository
import java.io.BufferedInputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.zip.ZipInputStream
import kotlin.io.path.Path
import kotlin.io.path.exists

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "file", matchIfMissing = true)
class FileCatalogRepository(
    private val objectMapper: ObjectMapper,
    @Value("\${service-map.data-dir:./data}") dataDirectory: String,
) : CatalogRepository {
    private val catalogsRoot = Path(dataDirectory).toAbsolutePath().normalize().resolve("catalogs")
    private val yamlMapper = ObjectMapper(YAMLFactory()).registerKotlinModule()

    init {
        Files.createDirectories(catalogsRoot)
    }

    override fun list(): List<PersistedCatalog> = Files.list(catalogsRoot).use { paths ->
        paths.filter(Files::isDirectory)
            .map { it.resolve("normalized-catalog.json") }
            .filter { it.exists() }
            .map { file -> Files.newInputStream(file).use { objectMapper.readValue<PersistedCatalog>(it) } }
            .sorted(compareByDescending<PersistedCatalog> { it.updatedAt })
            .toList()
    }

    override fun create(catalogId: String): Path {
        val directory = catalogDirectory(catalogId)
        Files.createDirectory(directory)
        return directory
    }

    override fun storeSource(catalogId: String, input: InputStream): Path {
        val destination = catalogDirectory(catalogId).resolve("source.zip")
        val temporary = destination.resolveSibling("source.zip.tmp")
        input.use {
            Files.copy(it, temporary, StandardCopyOption.REPLACE_EXISTING)
        }
        atomicMove(temporary, destination)
        return destination
    }

    @Synchronized
    override fun saveRevision(catalog: PersistedCatalog, source: ByteArray) {
        val revisionId = requireNotNull(catalog.currentRevisionId) { "Catalog revision ID is required" }
        require(REVISION_ID.matches(revisionId)) { "Invalid revision ID" }
        val directory = revisionDirectory(catalog.catalogId, revisionId)
        check(!directory.exists()) { "Catalog revision '$revisionId' already exists" }
        val temporaryDirectory = directory.resolveSibling("$revisionId.tmp")
        deleteRecursively(temporaryDirectory)
        Files.createDirectories(temporaryDirectory)
        try {
            atomicJson(temporaryDirectory.resolve("normalized-catalog.json"), catalog)
            atomicBytes(temporaryDirectory.resolve("source.zip"), source)
            atomicMove(temporaryDirectory, directory)
            storeSource(catalog.catalogId, source.inputStream())
            save(catalog)
        } catch (error: Exception) {
            deleteRecursively(temporaryDirectory)
            if (runCatching { find(catalog.catalogId).currentRevisionId }.getOrNull() != revisionId) {
                deleteRecursively(directory)
            }
            throw error
        }
    }

    @Synchronized
    override fun ensureLegacyRevision(catalogId: String): PersistedCatalog {
        val catalog = find(catalogId)
        if (catalog.currentRevisionId != null) return catalog
        val revisionId = "revision-${catalogId.removePrefix("catalog-")}"
        val archive = catalogDirectory(catalogId).resolve("source.zip")
        val source = if (archive.exists()) Files.readAllBytes(archive) else ByteArray(0)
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
        val directory = revisionsDirectory(catalogId)
        return Files.list(directory).use { paths ->
            paths.filter(Files::isDirectory)
                .map { revisionPath ->
                    val snapshot = Files.newInputStream(revisionPath.resolve("normalized-catalog.json")).use {
                        objectMapper.readValue<PersistedCatalog>(it)
                    }
                    CatalogRevision(
                        id = requireNotNull(snapshot.currentRevisionId),
                        catalogId = snapshot.catalogId,
                        number = snapshot.currentRevisionNumber,
                        sourceHash = snapshot.sourceHash.orEmpty(),
                        createdAt = snapshot.updatedAt,
                        summary = requireNotNull(snapshot.summary),
                        active = snapshot.currentRevisionId == current.currentRevisionId,
                    )
                }
                .sorted(compareByDescending<CatalogRevision> { it.number })
                .toList()
        }
    }

    override fun findRevision(catalogId: String, revisionId: String): PersistedCatalog {
        ensureLegacyRevision(catalogId)
        require(REVISION_ID.matches(revisionId)) { "Invalid revision ID" }
        val file = revisionDirectory(catalogId, revisionId).resolve("normalized-catalog.json")
        if (!file.exists()) throw CatalogNotFoundException("$catalogId/$revisionId")
        return Files.newInputStream(file).use(objectMapper::readValue)
    }

    override fun save(catalog: PersistedCatalog) {
        val directory = catalogDirectory(catalog.catalogId)
        check(directory.exists()) { "Catalog directory does not exist: ${catalog.catalogId}" }
        atomicJson(directory.resolve("normalized-catalog.json"), catalog)
        atomicJson(directory.resolve("diagnostics.json"), catalog.graph?.diagnostics.orEmpty())
        atomicBytes(
            directory.resolve("aliases.yaml"),
            yamlMapper.writeValueAsBytes(mapOf("aliases" to catalog.aliases)),
        )
        val overrides = directory.resolve("overrides.yaml")
        atomicBytes(overrides, yamlMapper.writeValueAsBytes(mapOf("binding-overrides" to catalog.bindingOverrides)))
    }

    override fun find(catalogId: String): PersistedCatalog {
        val file = catalogDirectory(catalogId).resolve("normalized-catalog.json")
        if (!file.exists()) throw CatalogNotFoundException(catalogId)
        return Files.newInputStream(file).use(objectMapper::readValue)
    }

    override fun readSourceFile(catalogId: String, relativeFilePath: String, revisionId: String?): ByteArray? {
        val normalizedPath = relativeFilePath.replace('\\', '/')
        require(
            normalizedPath.isNotBlank() &&
                !normalizedPath.startsWith('/') &&
                normalizedPath.split('/').none { it.isBlank() || it == "." || it == ".." },
        ) { "Invalid source file path" }

        val effectiveRevisionId = revisionId ?: find(catalogId).currentRevisionId
        val archive = effectiveRevisionId?.let {
            require(REVISION_ID.matches(it)) { "Invalid revision ID" }
            revisionDirectory(catalogId, it).resolve("source.zip")
        } ?: catalogDirectory(catalogId).resolve("source.zip")
        if (!archive.exists()) throw CatalogNotFoundException(catalogId)
        var suffixMatch: ByteArray? = null
        var suffixMatches = 0

        ZipInputStream(BufferedInputStream(Files.newInputStream(archive))).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val entryName = entry.name.replace('\\', '/')
                if (!entry.isDirectory && (entryName == normalizedPath || entryName.endsWith("/$normalizedPath"))) {
                    val content = zip.readNBytes(MAX_SOURCE_FILE_BYTES + 1)
                    require(content.size <= MAX_SOURCE_FILE_BYTES) {
                        "Source configuration exceeds $MAX_SOURCE_FILE_BYTES bytes"
                    }
                    if (entryName == normalizedPath) return content
                    suffixMatch = content
                    suffixMatches++
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        check(suffixMatches <= 1) { "Source configuration path is ambiguous: $normalizedPath" }
        return suffixMatch
    }

    override fun delete(catalogId: String) {
        val directory = catalogDirectory(catalogId)
        if (!directory.exists()) throw CatalogNotFoundException(catalogId)
        deleteRecursively(directory)
    }

    override fun workingDirectory(catalogId: String): Path =
        catalogDirectory(catalogId).resolve(".processing")

    private fun atomicJson(destination: Path, value: Any) {
        atomicBytes(destination, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(value))
    }

    private fun atomicBytes(destination: Path, content: ByteArray) {
        val temporary = destination.resolveSibling("${destination.fileName}.tmp")
        Files.write(
            temporary,
            content,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE,
        )
        atomicMove(temporary, destination)
    }

    private fun atomicMove(source: Path, destination: Path) {
        try {
            Files.move(
                source,
                destination,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
        } catch (error: AccessDeniedException) {
            if (!isWindows()) throw error
            replaceMoveWithRetry(source, destination, error)
        }
    }

    private fun replaceMoveWithRetry(source: Path, destination: Path, initialError: AccessDeniedException) {
        var lastError: AccessDeniedException = initialError
        repeat(WINDOWS_MOVE_ATTEMPTS) { attempt ->
            try {
                Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
                return
            } catch (error: AccessDeniedException) {
                lastError = error
                Thread.sleep(WINDOWS_MOVE_RETRY_MILLIS * (attempt + 1))
            }
        }
        throw lastError
    }

    private fun isWindows(): Boolean = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)

    private fun catalogDirectory(catalogId: String): Path {
        require(CATALOG_ID.matches(catalogId)) { "Invalid catalog ID" }
        val directory = catalogsRoot.resolve(catalogId).normalize()
        require(directory.startsWith(catalogsRoot)) { "Invalid catalog path" }
        return directory
    }

    private fun revisionsDirectory(catalogId: String): Path =
        catalogDirectory(catalogId).resolve("revisions").also(Files::createDirectories)

    private fun revisionDirectory(catalogId: String, revisionId: String): Path {
        val root = revisionsDirectory(catalogId)
        val directory = root.resolve(revisionId).normalize()
        require(directory.startsWith(root)) { "Invalid revision path" }
        return directory
    }

    private fun sha256(content: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(content)
        .joinToString("") { "%02x".format(it) }

    private fun deleteRecursively(directory: Path) {
        if (!directory.exists()) return
        Files.walk(directory).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }

    private companion object {
        val CATALOG_ID = Regex("catalog-[0-9a-fA-F-]{36}")
        val REVISION_ID = Regex("revision-[0-9a-fA-F-]{36}")
        const val MAX_SOURCE_FILE_BYTES = 5 * 1024 * 1024
        const val WINDOWS_MOVE_ATTEMPTS = 5
        const val WINDOWS_MOVE_RETRY_MILLIS = 20L
    }
}
