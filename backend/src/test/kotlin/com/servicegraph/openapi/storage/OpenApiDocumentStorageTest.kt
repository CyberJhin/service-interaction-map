package com.servicegraph.openapi.storage

import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class OpenApiDocumentStorageTest {
    @Test
    fun `concurrent writes of identical document reuse one valid gzip object`() {
        val root = Files.createTempDirectory("openapi-storage-concurrency-")
        val storage = OpenApiDocumentStorage(root.toString())
        val document = """{"openapi":"3.0.1","paths":{}}""".toByteArray()
        val executor = Executors.newFixedThreadPool(16)
        try {
            val results = (1..64).map { executor.submit<StoredOpenApiDocument> { storage.store(document) } }
                .map { it.get(10, TimeUnit.SECONDS) }
            check(results.map { it.hash }.distinct().size == 1)
            check(results.map { it.storageKey }.distinct().size == 1)
            check(results.count { it.created } == 1)
            check(storage.read(results.first().storageKey).contentEquals(document))
            val files = Files.walk(root).use { paths -> paths.filter(Files::isRegularFile).count() }
            check(files == 1L)
        } finally {
            executor.shutdownNow()
        }
    }
}
