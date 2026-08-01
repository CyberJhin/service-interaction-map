package com.servicegraph.catalog.savedmap.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.servicegraph.catalog.exception.CatalogNotFoundException
import com.servicegraph.catalog.savedmap.exception.SavedMapNotFoundException
import com.servicegraph.catalog.savedmap.exception.SavedMapVersionConflictException
import com.servicegraph.catalog.savedmap.model.SavedMap
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile

@Repository
@ConditionalOnProperty(name = ["service-map.persistence"], havingValue = "file", matchIfMissing = true)
class FileSavedMapRepository(
    private val objectMapper: ObjectMapper,
    @Value("\${service-map.data-dir:./data}") dataDirectory: String,
) : SavedMapRepository {
    private val catalogsRoot = Path(dataDirectory).toAbsolutePath().normalize().resolve("catalogs")

    @Synchronized
    override fun list(catalogId: String, ownerId: String?): List<SavedMap> {
        val directory = savedMapsDirectory(catalogId, create = false)
        if (!directory.exists()) return emptyList()
        return Files.list(directory).use { paths ->
            paths
                .filter { it.isRegularFile() && it.fileName.toString().endsWith(JSON_SUFFIX) }
                .map(::read)
                .filter { ownerId == null || it.ownerId == ownerId }
                .sorted(compareByDescending<SavedMap> { it.updatedAt }.thenBy { it.name })
                .toList()
        }
    }

    @Synchronized
    override fun find(catalogId: String, savedMapId: String, ownerId: String?): SavedMap =
        read(savedMapFile(catalogId, savedMapId, createDirectory = false)).also {
            if (ownerId != null && it.ownerId != ownerId) throw SavedMapNotFoundException(catalogId, savedMapId)
        }

    @Synchronized
    override fun create(savedMap: SavedMap): SavedMap {
        val destination = savedMapFile(savedMap.catalogId, savedMap.id, createDirectory = true)
        check(!destination.exists()) { "Saved map '${savedMap.id}' already exists" }
        atomicJson(destination, savedMap)
        return savedMap
    }

    @Synchronized
    override fun update(savedMap: SavedMap, expectedVersion: Long): SavedMap {
        val destination = savedMapFile(savedMap.catalogId, savedMap.id, createDirectory = false)
        val current = read(destination)
        if (current.version != expectedVersion) {
            throw SavedMapVersionConflictException(savedMap.id, expectedVersion, current.version)
        }
        val updated = savedMap.copy(version = current.version + 1)
        atomicJson(destination, updated)
        return updated
    }

    @Synchronized
    override fun delete(catalogId: String, savedMapId: String, ownerId: String?) {
        val destination = savedMapFile(catalogId, savedMapId, createDirectory = false)
        if (ownerId != null && read(destination).ownerId != ownerId) {
            throw SavedMapNotFoundException(catalogId, savedMapId)
        }
        if (!Files.deleteIfExists(destination)) throw SavedMapNotFoundException(catalogId, savedMapId)
    }

    private fun read(path: Path): SavedMap {
        if (!path.exists()) {
            val catalogId = path.parent?.parent?.fileName?.toString().orEmpty()
            val savedMapId = path.fileName.toString().removeSuffix(JSON_SUFFIX)
            throw SavedMapNotFoundException(catalogId, savedMapId)
        }
        return Files.newInputStream(path).use(objectMapper::readValue)
    }

    private fun savedMapFile(
        catalogId: String,
        savedMapId: String,
        createDirectory: Boolean,
    ): Path {
        require(SAVED_MAP_ID.matches(savedMapId)) { "Invalid saved map ID" }
        return savedMapsDirectory(catalogId, createDirectory).resolve("$savedMapId$JSON_SUFFIX")
    }

    private fun savedMapsDirectory(catalogId: String, create: Boolean): Path {
        require(CATALOG_ID.matches(catalogId)) { "Invalid catalog ID" }
        val catalogDirectory = catalogsRoot.resolve(catalogId).normalize()
        require(catalogDirectory.startsWith(catalogsRoot)) { "Invalid catalog path" }
        if (!catalogDirectory.exists()) throw CatalogNotFoundException(catalogId)
        val directory = catalogDirectory.resolve("saved-maps")
        if (create) Files.createDirectories(directory)
        return directory
    }

    private fun atomicJson(destination: Path, value: SavedMap) {
        val temporary = destination.resolveSibling("${destination.fileName}.tmp")
        Files.write(
            temporary,
            objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(value),
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE,
        )
        try {
            Files.move(
                temporary,
                destination,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        val CATALOG_ID = Regex("catalog-[0-9a-fA-F-]{36}")
        val SAVED_MAP_ID = Regex("map-[0-9a-fA-F-]{36}")
        const val JSON_SUFFIX = ".json"
    }
}
