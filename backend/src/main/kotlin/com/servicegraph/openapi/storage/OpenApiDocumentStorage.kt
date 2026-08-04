package com.servicegraph.openapi.storage

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.io.path.exists

data class StoredOpenApiDocument(
    val hash: String,
    val storageKey: String,
    val compressedSizeBytes: Long,
    val uncompressedSizeBytes: Long,
    val created: Boolean,
)

@Component
class OpenApiDocumentStorage(
    @Value("\${service-map.openapi.storage-dir:./storage/openapi}") storageDirectory: String,
) {
    private val root = Path.of(storageDirectory).toAbsolutePath().normalize()
    private val hashLocks = Array(64) { Any() }

    fun store(content: ByteArray): StoredOpenApiDocument {
        val hash = sha256(content)
        val lock = hashLocks[Math.floorMod(hash.hashCode(), hashLocks.size)]
        return synchronized(lock) { storeLocked(content, hash) }
    }

    private fun storeLocked(content: ByteArray, hash: String): StoredOpenApiDocument {
        val storageKey = "documents/${hash.take(2)}/$hash.openapi.gz"
        val target = resolve(storageKey)
        Files.createDirectories(target.parent)
        var created = false
        if (!target.exists()) {
            val temporary = target.resolveSibling(".${target.fileName}.${UUID.randomUUID()}.tmp")
            try {
                GZIPOutputStream(Files.newOutputStream(temporary)).use { it.write(content) }
                try {
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE)
                    created = true
                } catch (_: java.nio.file.FileAlreadyExistsException) {
                    // Another collection stored the same hash concurrently.
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    if (!target.exists()) {
                        Files.move(temporary, target)
                        created = true
                    }
                }
            } finally {
                Files.deleteIfExists(temporary)
            }
        }
        return StoredOpenApiDocument(hash, storageKey, Files.size(target), content.size.toLong(), created)
    }

    fun read(storageKey: String): ByteArray = GZIPInputStream(Files.newInputStream(resolve(storageKey))).use {
        it.readAllBytes()
    }

    private fun resolve(storageKey: String): Path {
        val resolved = root.resolve(storageKey).normalize()
        require(resolved.startsWith(root)) { "OpenAPI storage path escapes its root" }
        return resolved
    }

    private fun sha256(content: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(content)
        .joinToString("") { "%02x".format(it) }
}
