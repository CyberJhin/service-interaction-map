package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.catalog.revision.dto.ContractCompatibility
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.repository.InMemoryOpenApiCollectionRepository
import com.servicegraph.openapi.storage.OpenApiDocumentStorage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant

class OpenApiRevisionDiffServiceTest {
    @TempDir lateinit var temp: Path
    private val mapper = ObjectMapper().findAndRegisterModules()
    private lateinit var repository: InMemoryOpenApiCollectionRepository
    private lateinit var storage: OpenApiDocumentStorage
    private lateinit var service: OpenApiRevisionDiffService

    @BeforeEach
    fun setUp() {
        repository = InMemoryOpenApiCollectionRepository()
        storage = OpenApiDocumentStorage(temp.toString())
        service = OpenApiRevisionDiffService(repository, mapper, storage)
    }

    @Test fun classifiesRemovedOperationAsBreaking() = assertBreaking(
        spec(paths = """"/orders":{"get":{"responses":{"200":{"description":"ok"}}}}"""),
        spec(paths = ""),
        "OPERATION",
    )

    @Test fun classifiesRemovedResponseAsBreaking() = assertBreaking(
        operationSpec(""""200":{"description":"ok"},"404":{"description":"missing"}"""),
        operationSpec(""""200":{"description":"ok"}"""),
        "responses",
    )

    @Test fun classifiesSchemaTypeChangeAsBreaking() = assertBreaking(
        schemaSpec("""{"type":"object","properties":{"id":{"type":"string"}}}"""),
        schemaSpec("""{"type":"object","properties":{"id":{"type":"integer"}}}"""),
        "type",
    )

    @Test fun classifiesRemovedEnumValueAsBreaking() = assertBreaking(
        schemaSpec("""{"type":"string","enum":["NEW","DONE"]}"""),
        schemaSpec("""{"type":"string","enum":["NEW"]}"""),
        "enum",
    )

    @Test fun classifiesAddedRequiredPropertyWhenRequiredAlreadyExistsAsBreaking() = assertBreaking(
        schemaSpec("""{"type":"object","required":["id"],"properties":{"id":{"type":"string"}}}"""),
        schemaSpec("""{"type":"object","required":["id","name"],"properties":{"id":{"type":"string"},"name":{"type":"string"}}}"""),
        "required",
    )

    @Test fun classifiesAddedRequiredParameterAsBreaking() = assertBreaking(
        operationWith(""""parameters":[]"""),
        operationWith(""""parameters":[{"name":"tenant","in":"query","required":true,"schema":{"type":"string"}}]"""),
        "parameters",
    )

    @Test fun classifiesRequestBodyBecomingRequiredAsBreaking() = assertBreaking(
        operationWith(""""requestBody":{"required":false,"content":{"application/json":{"schema":{"type":"object"}}}}"""),
        operationWith(""""requestBody":{"required":true,"content":{"application/json":{"schema":{"type":"object"}}}}"""),
        "requestBody",
    )

    @Test fun classifiesResponseHeaderTypeChangeAsBreaking() = assertBreaking(
        operationSpec(""""200":{"description":"ok","headers":{"X-Trace":{"schema":{"type":"string"}}}}"""),
        operationSpec(""""200":{"description":"ok","headers":{"X-Trace":{"schema":{"type":"integer"}}}}"""),
        "headers",
    )

    @Test
    fun keepsMetadataOnlyChangesCompatible() {
        snapshot("old", "revision-1", operationWith(""""summary":"Before","operationId":"before""""))
        snapshot("new", "revision-2", operationWith(""""summary":"After","operationId":"after""""))
        val changes = service.compare("catalog-1", "revision-1", "revision-2").services.single().changes
        assertThat(changes).allMatch { it.compatibility == ContractCompatibility.COMPATIBLE }
        assertThat(changes.flatMap { it.fieldChanges }).allMatch { it.compatibility == ContractCompatibility.COMPATIBLE }
    }

    @Test
    fun reportsWhyContractDiffIsUnavailable() {
        val diff = service.compare("catalog-1", "missing-a", "missing-b")
        assertThat(diff.available).isFalse()
        assertThat(diff.message).contains("OpenAPI-снимки обеих версий")
    }

    private fun assertBreaking(before: String, after: String, evidence: String) {
        snapshot("old", "revision-1", before)
        snapshot("new", "revision-2", after)
        val diff = service.compare("catalog-1", "revision-1", "revision-2")
        assertThat(diff.available).isTrue()
        assertThat(diff.summary.breakingChanges).describedAs(diff.toString()).isGreaterThan(0)
        assertThat(diff.services.single().changes).anyMatch { it.compatibility == ContractCompatibility.BREAKING }
        assertThat(diff.services.single().changes.joinToString()).containsIgnoringCase(evidence)
    }

    private fun snapshot(label: String, revisionId: String, raw: String) {
        val now = Instant.parse("2026-01-01T00:00:00Z")
        val collection = OpenApiCollection(
            id = "collection-$label", catalogId = "catalog-1", catalogRevisionId = revisionId, number = 1,
            status = OpenApiCollectionStatus.COMPLETED, trigger = OpenApiCollectionTrigger.MANUAL,
            requestedById = null, requestedByName = "tester", settingsSnapshot = profile(now),
            counts = OpenApiCollectionCounts(total = 1, processed = 1, success = 1), createdAt = now, finishedAt = now,
        )
        repository.create(collection, listOf("orders-service"))
        val stored = storage.store(raw.toByteArray())
        repository.saveDocument(OpenApiDocument(
            stored.hash, stored.storageKey, "3.0.3", "application/json",
            stored.compressedSizeBytes, stored.uncompressedSizeBytes, now,
        ))
        val queued = repository.serviceResults(collection.id).single()
        repository.saveServiceResult(queued.copy(
            status = OpenApiServiceResultStatus.SUCCESS, documentHash = stored.hash,
            finishedAt = now, documentReceivedAt = now,
        ))
    }

    private fun spec(paths: String, schemas: String = "") =
        """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{$paths},"components":{"schemas":{$schemas}}}"""
    private fun operationSpec(responses: String) = spec(""""/orders":{"get":{"responses":{$responses}}}""")
    private fun operationWith(fragment: String) = spec(""""/orders":{"post":{$fragment,"responses":{"200":{"description":"ok"}}}}""")
    private fun schemaSpec(schema: String) = spec("", """"Order":$schema""")
    private fun profile(now: Instant) = OpenApiProfile(
        id = "dev", displayName = "DEV", active = false, prefixMatch = "ch-", maxParallelRequests = 1,
        connectTimeoutMs = 1000, readTimeoutMs = 1000, maxDocumentBytes = 1_000_000, maxRetries = 0,
        allowedHosts = emptyList(), version = 1, sources = emptyList(), routing = emptyList(),
        createdAt = now, updatedAt = now, updatedById = null,
    )
}
