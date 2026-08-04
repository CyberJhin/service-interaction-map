package com.servicegraph.catalog.repository

import com.servicegraph.catalog.exception.CatalogNotFoundException
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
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

@Component
class CatalogSourceStorage(
    @Value("\${service-map.source-storage-dir:./storage}") directory: String,
) {
    private val root = Path(directory).toAbsolutePath().normalize().resolve("catalogs")

    init {
        Files.createDirectories(root)
    }

    fun createCatalog(catalogId: String): Path = catalogDirectory(catalogId).also(Files::createDirectories)

    fun storeActive(catalogId: String, input: InputStream): Path =
        atomicCopy(input, createCatalog(catalogId).resolve("source.zip"))

    fun storeRevision(catalogId: String, revisionId: String, content: ByteArray): String {
        val destination = revisionDirectory(catalogId, revisionId).resolve("source.zip")
        Files.createDirectories(destination.parent)
        check(!destination.exists()) { "Catalog revision source '$revisionId' already exists" }
        atomicBytes(destination, content)
        return root.relativize(destination).toString().replace('\\', '/')
    }

    fun deleteRevision(catalogId: String, revisionId: String) {
        val directory = revisionDirectory(catalogId, revisionId)
        if (!directory.exists()) return
        Files.walk(directory).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }

    fun activeSource(catalogId: String): ByteArray? {
        val path = catalogDirectory(catalogId).resolve("source.zip")
        return path.takeIf { it.exists() }?.let(Files::readAllBytes)
    }

    fun readSourceFile(catalogId: String, revisionId: String, relativeFilePath: String): ByteArray? {
        return readSourceFile("$catalogId/revisions/$revisionId/source.zip", relativeFilePath)
    }

    fun readSourceFile(storageKey: String, relativeFilePath: String): ByteArray? {
        validateRelativePath(relativeFilePath)
        validateRelativePath(storageKey)
        val archive = root.resolve(storageKey.replace('/', java.io.File.separatorChar)).normalize()
        require(archive.startsWith(root)) { "Invalid source storage key" }
        if (!archive.exists()) throw CatalogNotFoundException(storageKey)
        val normalizedPath = relativeFilePath.replace('\\', '/')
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

    fun workingDirectory(catalogId: String): Path = createCatalog(catalogId).resolve(".processing")

    fun deleteCatalog(catalogId: String) {
        val directory = catalogDirectory(catalogId)
        if (!directory.exists()) return
        Files.walk(directory).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }

    private fun catalogDirectory(catalogId: String): Path {
        require(CATALOG_ID.matches(catalogId)) { "Invalid catalog ID" }
        return root.resolve(catalogId).normalize().also {
            require(it.startsWith(root)) { "Invalid catalog path" }
        }
    }

    private fun revisionDirectory(catalogId: String, revisionId: String): Path {
        require(REVISION_ID.matches(revisionId)) { "Invalid revision ID" }
        val revisions = catalogDirectory(catalogId).resolve("revisions")
        return revisions.resolve(revisionId).normalize().also {
            require(it.startsWith(revisions)) { "Invalid revision path" }
        }
    }

    private fun validateRelativePath(path: String) {
        val normalized = path.replace('\\', '/')
        require(
            normalized.isNotBlank() && !normalized.startsWith('/') &&
                normalized.split('/').none { it.isBlank() || it == "." || it == ".." },
        ) { "Invalid source file path" }
    }

    private fun atomicCopy(input: InputStream, destination: Path): Path {
        val temporary = destination.resolveSibling("${destination.fileName}.tmp")
        input.use { Files.copy(it, temporary, StandardCopyOption.REPLACE_EXISTING) }
        atomicMove(temporary, destination)
        return destination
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
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        val CATALOG_ID = Regex("catalog-[0-9a-fA-F-]{36}")
        val REVISION_ID = Regex("revision-[0-9a-fA-F-]{36}")
        const val MAX_SOURCE_FILE_BYTES = 5 * 1024 * 1024
    }
}
