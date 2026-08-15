package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.repository.InMemoryOpenApiCollectionRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant

class OpenApiRevisionDiffServiceTest {
    private val mapper = ObjectMapper().findAndRegisterModules()
    private val repository = InMemoryOpenApiCollectionRepository()
    private val service = OpenApiRevisionDiffService(repository, mapper)

    @Test
    fun `compares exact operation response headers and schemas and classifies breaking fields`() {
        snapshot("old", "revision-1", """{"200":{"headers":{"X-Trace":{"schema":{"type":"string"}}}}}""", "string")
        snapshot("new", "revision-2", """{"200":{"description":"ok"}}""", "integer")

        val diff = service.compare("catalog-1", "revision-1", "revision-2")

        assertThat(diff.available).isTrue()
        assertThat(diff.summary.servicesCompared).isEqualTo(1)
        assertThat(diff.summary.breakingChanges).isGreaterThanOrEqualTo(2)
        val pointers = diff.services.single().changes.flatMap { it.fieldChanges }.associateBy { it.pointer }
        assertThat(pointers).containsKey("/responses/200/headers")
        assertThat(pointers.getValue("/responses/200/headers").breaking).isTrue()
        assertThat(pointers).containsKey("/type")
        assertThat(pointers.getValue("/type").classificationReason).isEqualTo("Изменился тип")
    }

    @Test
    fun `reports why contract diff is unavailable`() {
        val diff = service.compare("catalog-1", "missing-a", "missing-b")
        assertThat(diff.available).isFalse()
        assertThat(diff.message).contains("OpenAPI-снимки обеих версий")
    }

    private fun snapshot(hash: String, revisionId: String, responses: String, schemaType: String) {
        val now = Instant.parse("2026-01-01T00:00:00Z")
        val collection = OpenApiCollection(
            id = "collection-$hash", catalogId = "catalog-1", catalogRevisionId = revisionId, number = 1,
            status = OpenApiCollectionStatus.COMPLETED, trigger = OpenApiCollectionTrigger.MANUAL,
            requestedById = null, requestedByName = "tester", settingsSnapshot = profile(now),
            counts = OpenApiCollectionCounts(total = 1, processed = 1, success = 1), createdAt = now, finishedAt = now,
        )
        repository.create(collection, listOf("orders-service"))
        val queued = repository.serviceResults(collection.id).single()
        repository.saveServiceResult(queued.copy(
            status = OpenApiServiceResultStatus.SUCCESS, documentHash = hash,
            operationCount = 1, schemaCount = 1, finishedAt = now, documentReceivedAt = now,
        ))
        repository.saveDocument(OpenApiDocument(hash, "$hash.gz", "3.0.3", "application/json", 100, 200, now))
        repository.saveContract(hash, listOf(OpenApiOperation(
            id = "operation-$hash", documentHash = hash, httpMethod = "GET", path = "/orders/{id}",
            normalizedPath = "/orders/{}", operationId = "getOrder", summary = "Get order", description = null,
            deprecated = false, parameters = mapper.readTree("[]"), requestBody = null, responses = mapper.readTree(responses),
        )), listOf(OpenApiSchema(hash, "Order", mapper.readTree("""{"type":"$schemaType","properties":{"id":{"type":"string"}}}"""))))
    }

    private fun profile(now: Instant) = OpenApiProfile(
        id = "dev", displayName = "DEV", active = false, prefixMatch = "ch-", maxParallelRequests = 1,
        connectTimeoutMs = 1000, readTimeoutMs = 1000, maxDocumentBytes = 1_000_000, maxRetries = 0,
        allowedHosts = emptyList(), version = 1, sources = emptyList(), routing = emptyList(),
        createdAt = now, updatedAt = now, updatedById = null,
    )
}
