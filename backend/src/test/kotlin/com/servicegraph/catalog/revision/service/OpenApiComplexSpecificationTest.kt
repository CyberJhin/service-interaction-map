package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.JsonNode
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
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.spy
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.Properties

class OpenApiComplexSpecificationTest {
    @TempDir lateinit var temp: Path
    private val mapper = ObjectMapper().findAndRegisterModules()
    private val fixtures = Path.of("../fixtures/integration-change-review/openapi-matrix")
    private lateinit var repository: InMemoryOpenApiCollectionRepository
    private lateinit var storage: OpenApiDocumentStorage
    private lateinit var service: OpenApiRevisionDiffService

    @BeforeEach
    fun setUp() {
        repository = InMemoryOpenApiCollectionRepository()
        storage = OpenApiDocumentStorage(temp.toString())
        service = OpenApiRevisionDiffService(repository, mapper, storage)
    }

    @Test
    fun fixtureMatrixClassifiesComplexOpenApiSchemasWithoutSilentOmission() {
        val cases = mapper.readTree(fixtures.resolve("schema-cases.json").toFile()).path("cases")

        cases.forEachIndexed { index, case ->
            setUp()
            snapshot("matrix-before-$index", "revision-1", matrixSpec(case.path("version").asText(), case.path("beforeSchemas")))
            snapshot("matrix-after-$index", "revision-2", matrixSpec(case.path("version").asText(), case.path("afterSchemas")))

            val diff = service.compare("catalog-1", "revision-1", "revision-2")
            val schemaName = case.path("changedSchema").asText()
            val change = diff.services.single().changes.single { it.elementType == "SCHEMA" && it.key == schemaName }
            val expected = ContractCompatibility.valueOf(case.path("expected").asText())

            assertThat(change.compatibility).describedAs("${case.path("name").asText()}: $diff").isEqualTo(expected)
            if (expected == ContractCompatibility.UNKNOWN) {
                assertThat(change.classificationReason)
                    .isEqualTo("openapi-diff did not expose a semantic verdict for this structural schema change")
            } else {
                assertThat(change.classificationReason).contains("openapi-diff")
            }
            assertThat(change.fieldChanges).isNotEmpty
            assertThat(change.fieldChanges).allMatch { it.pointer.startsWith("/components/schemas/$schemaName") }
        }
    }

    @Test
    fun complexSwaggerFixtureIsConvertedAndClassifiedByOpenApiDiff() {
        snapshot("swagger-before", "revision-1", Files.readString(fixtures.resolve("swagger-complex-before.json")))
        snapshot("swagger-after", "revision-2", Files.readString(fixtures.resolve("swagger-complex-after.json")))

        val diff = service.compare("catalog-1", "revision-1", "revision-2")
        val operation = diff.services.single().changes.single { it.elementType == "OPERATION" }
        val order = diff.services.single().changes.single { it.elementType == "SCHEMA" && it.key == "Order" }

        assertThat(operation.compatibility).describedAs(diff.toString()).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(operation.fieldChanges).anyMatch { it.pointer.startsWith("/paths/~1orders~1{id}/post/responses/200/headers/X-Rate") }
        assertThat(order.compatibility).describedAs(diff.toString()).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(order.fieldChanges).anyMatch { it.pointer.startsWith("/definitions/Order/allOf/1/properties/state/enum") }
    }

    @Test
    fun largeFixtureDrivenSpecificationProducesDeterministicBoundedDiff() {
        val settings = Properties().apply {
            Files.newInputStream(fixtures.resolve("large-spec.properties")).use(::load)
        }
        val operations = settings.getProperty("operations").toInt()
        val schemas = settings.getProperty("schemas").toInt()
        val properties = settings.getProperty("propertiesPerSchema").toInt()
        snapshot("large-before", "revision-1", largeSpec(operations, schemas, properties, changed = false))
        snapshot("large-after", "revision-2", largeSpec(operations, schemas, properties, changed = true))
        val observedStorage = spy(storage)
        service = OpenApiRevisionDiffService(repository, mapper, observedStorage)

        val first = service.compare("catalog-1", "revision-1", "revision-2")
        verify(observedStorage, times(2)).read(anyString())
        val second = service.compare("catalog-1", "revision-1", "revision-2")
        verify(observedStorage, times(4)).read(anyString())

        assertThat(mapper.writeValueAsString(first)).isEqualTo(mapper.writeValueAsString(second))
        assertThat(first.services.single().changes.filter { it.elementType == "OPERATION" }).isEmpty()
        val schemaChanges = first.services.single().changes.filter { it.elementType == "SCHEMA" }
        assertThat(schemaChanges).hasSize(1)
        assertThat(schemaChanges.single().key).isEqualTo("Schema0")
        assertThat(schemaChanges.single().compatibility).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(schemaChanges.single().fieldChanges).hasSize(1)
    }

    private fun matrixSpec(version: String, schemas: JsonNode): String {
        val root = mapper.createObjectNode()
        root.put("openapi", version)
        root.putObject("info").put("title", "Matrix").put("version", "1")
        val operation = root.putObject("paths").putObject("/matrix").putObject("post")
        operation.putObject("requestBody").put("required", true).putObject("content")
            .putObject("application/json").set<JsonNode>("schema", mapper.createObjectNode().put("\$ref", "#/components/schemas/Root"))
        operation.putObject("responses").putObject("200").put("description", "ok")
        root.putObject("components").set<JsonNode>("schemas", schemas)
        return mapper.writeValueAsString(root)
    }

    private fun largeSpec(operationCount: Int, schemaCount: Int, propertyCount: Int, changed: Boolean): String {
        val root = mapper.createObjectNode()
        root.put("openapi", "3.0.3")
        root.putObject("info").put("title", "Large deterministic fixture").put("version", "1")
        val paths = root.putObject("paths")
        repeat(operationCount) { index ->
            val pathItem = paths.putObject("/resources/$index")
            pathItem.putArray("parameters").addObject().put("\$ref", "#/components/parameters/Tenant")
            val operation = pathItem.putObject("get")
            operation.putArray("parameters").addObject()
                .put("name", "tenant").put("in", "query").put("required", false)
                .set<JsonNode>("schema", mapper.createObjectNode().put("type", "string"))
            operation.putObject("responses").putObject("200").put("description", "ok")
                .putObject("content").putObject("application/json")
                .set<JsonNode>("schema", mapper.createObjectNode().put("\$ref", "#/components/schemas/Schema${index % schemaCount}"))
        }
        val components = root.putObject("components")
        components.putObject("parameters").putObject("Tenant")
            .put("name", "tenant").put("in", "query").put("required", false)
            .set<JsonNode>("schema", mapper.createObjectNode().put("type", "string"))
        val schemas = components.putObject("schemas")
        repeat(schemaCount) { schemaIndex ->
            val schema = schemas.putObject("Schema$schemaIndex").put("type", "object")
            val properties = schema.putObject("properties")
            repeat(propertyCount) { propertyIndex ->
                val type = if (changed && schemaIndex == 0 && propertyIndex == 0) "integer" else "string"
                properties.putObject("field$propertyIndex").put("type", type)
            }
            properties.set<JsonNode>(
                "next",
                mapper.createObjectNode().put("\$ref", "#/components/schemas/Schema${(schemaIndex + 1) % schemaCount}"),
            )
        }
        return mapper.writeValueAsString(root)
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
        val queued = repository.serviceResults(collection.id).single()
        val stored = storage.store(raw.toByteArray())
        repository.saveDocument(
            OpenApiDocument(
                stored.hash,
                stored.storageKey,
                if (raw.contains("\"swagger\": \"2.0\"") || raw.contains("\"swagger\":\"2.0\"")) "2.0" else "3.x",
                "application/json",
                stored.compressedSizeBytes,
                stored.uncompressedSizeBytes,
                now,
            ),
        )
        repository.saveServiceResult(
            queued.copy(
                status = OpenApiServiceResultStatus.SUCCESS,
                documentHash = stored.hash,
                finishedAt = now,
                documentReceivedAt = now,
            ),
        )
    }

    private fun profile(now: Instant) = OpenApiProfile(
        id = "dev", displayName = "DEV", active = false, prefixMatch = "ch-", maxParallelRequests = 1,
        connectTimeoutMs = 1000, readTimeoutMs = 1000, maxDocumentBytes = 10_000_000, maxRetries = 0,
        allowedHosts = emptyList(), version = 1, sources = emptyList(), routing = emptyList(),
        createdAt = now, updatedAt = now, updatedById = null,
    )
}
