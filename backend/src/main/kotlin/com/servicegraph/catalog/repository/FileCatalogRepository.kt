package com.servicegraph.catalog.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.readValue
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import com.servicegraph.catalog.exception.CatalogNotFoundException
import com.servicegraph.catalog.model.PersistedCatalog
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Repository
import java.io.BufferedInputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.zip.ZipInputStream
import kotlin.io.path.Path
import kotlin.io.path.exists

@Repository
class FileCatalogRepository(
    private val objectMapper: ObjectMapper,
    @Value("\${service-map.data-dir:./data}") dataDirectory: String,
) : CatalogRepository {
    private val catalogsRoot = Path(dataDirectory).toAbsolutePath().normalize().resolve("catalogs")
    private val yamlMapper = ObjectMapper(YAMLFactory()).registerKotlinModule()

    init {
        Files.createDirectories(catalogsRoot)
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

    override fun readSourceFile(catalogId: String, relativeFilePath: String): ByteArray? {
        val normalizedPath = relativeFilePath.replace('\\', '/')
        require(
            normalizedPath.isNotBlank() &&
                !normalizedPath.startsWith('/') &&
                normalizedPath.split('/').none { it.isBlank() || it == "." || it == ".." },
        ) { "Invalid source file path" }

        val archive = catalogDirectory(catalogId).resolve("source.zip")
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
        }
    }

    private fun catalogDirectory(catalogId: String): Path {
        require(CATALOG_ID.matches(catalogId)) { "Invalid catalog ID" }
        val directory = catalogsRoot.resolve(catalogId).normalize()
        require(directory.startsWith(catalogsRoot)) { "Invalid catalog path" }
        return directory
    }

    private fun deleteRecursively(directory: Path) {
        if (!directory.exists()) return
        Files.walk(directory).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }

    private companion object {
        val CATALOG_ID = Regex("catalog-[0-9a-fA-F-]{36}")
        const val MAX_SOURCE_FILE_BYTES = 5 * 1024 * 1024
    }
}
