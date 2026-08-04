package com.servicegraph.persistence

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.catalog.savedmap.repository.SavedMapRepository
import com.servicegraph.support.migration.LegacyFileMigrationRunner
import com.servicegraph.openapi.repository.OpenApiProfileRepository
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.model.OpenApiRelationMatch
import com.servicegraph.openapi.model.OpenApiRelationMatchStatus
import com.servicegraph.openapi.model.OpenApiOperationOverride
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.multipart
import org.springframework.test.web.servlet.post
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.utility.DockerImageName
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Testcontainers
@SpringBootTest(
    properties = [
        "service-map.persistence=postgres",
        "service-map.migrate-legacy-data=true",
        "spring.flyway.enabled=true",
    ],
)
@AutoConfigureMockMvc
class PostgresPersistenceIntegrationTest {
    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var jdbc: JdbcTemplate
    @Autowired lateinit var catalogRepository: CatalogRepository
    @Autowired lateinit var savedMapRepository: SavedMapRepository
    @Autowired lateinit var migrationRunner: LegacyFileMigrationRunner
    @Autowired lateinit var openApiProfiles: OpenApiProfileRepository
    @Autowired lateinit var openApiCollections: OpenApiCollectionRepository

    @Test
    fun `OpenAPI collection documents and parsed contracts survive PostgreSQL round trip`() {
        val uploaded = upload(catalogZip())
        val catalogId = uploaded["catalogId"].asText()
        val revisionId = uploaded["revisionId"].asText()
        val now = Instant.now()
        val collection = OpenApiCollection(
            id = "openapi-collection-${UUID.randomUUID()}",
            catalogId = catalogId,
            catalogRevisionId = revisionId,
            number = openApiCollections.nextCollectionNumber(catalogId, revisionId),
            status = OpenApiCollectionStatus.QUEUED,
            trigger = OpenApiCollectionTrigger.MANUAL,
            requestedById = null,
            requestedByName = "integration-test",
            settingsSnapshot = requireNotNull(openApiProfiles.find()),
            counts = OpenApiCollectionCounts(total = 2),
            createdAt = now,
        )
        openApiCollections.create(collection, listOf("orders-service", "billing-service"))

        val documentHash = "a".repeat(64)
        check(openApiCollections.saveDocument(OpenApiDocument(
            hash = documentHash,
            storageKey = "documents/aa/$documentHash.openapi.gz",
            specificationVersion = "3.0.3",
            originalContentType = "application/json",
            compressedSizeBytes = 120,
            uncompressedSizeBytes = 512,
            createdAt = now,
        )))
        val operation = OpenApiOperation(
            id = "openapi-operation-${UUID.randomUUID()}",
            documentHash = documentHash,
            httpMethod = "GET",
            path = "/orders/{id}",
            normalizedPath = "/orders/{}",
            operationId = "getOrder",
            summary = "Get order",
            description = null,
            deprecated = false,
            parameters = objectMapper.createArrayNode(),
            requestBody = null,
            responses = objectMapper.readTree("""{"200":{"description":"ok"}}"""),
        )
        val schema = OpenApiSchema(documentHash, "OrderDto", objectMapper.readTree("""{"type":"object"}"""))
        openApiCollections.saveContract(documentHash, listOf(operation), listOf(schema))

        check(openApiCollections.find(collection.id)?.catalogRevisionId == revisionId)
        check(openApiCollections.serviceResults(collection.id).map { it.serviceId } == listOf("billing-service", "orders-service"))
        check(openApiCollections.findDocument(documentHash)?.storageKey?.endsWith(".openapi.gz") == true)
        check(openApiCollections.operations(documentHash).single().operationId == "getOrder")
        check(openApiCollections.schemas(documentHash).single().name == "OrderDto")

        val match = OpenApiRelationMatch(
            id = "openapi-match-${UUID.randomUUID()}", collectionId = collection.id, catalogRevisionId = revisionId,
            relationId = "relation-test", restDetailKey = "config.yaml|integration.orders.path|order",
            targetServiceId = "orders-service", rawPath = "/orders/42", normalizedPath = "/orders/42",
            status = OpenApiRelationMatchStatus.MATCHED, candidateOperationIds = listOf(operation.id),
            selectedOperationId = operation.id, createdAt = now,
        )
        openApiCollections.replaceRelationMatches(collection.id, listOf(match))
        openApiCollections.saveOverride(OpenApiOperationOverride(
            catalogRevisionId = revisionId, collectionId = collection.id, relationId = match.relationId,
            restDetailKey = match.restDetailKey, selectedOperationId = operation.id, updatedById = null,
            updatedByName = "integration-test", createdAt = now, updatedAt = now,
        ))
        openApiCollections.recordAudit("OPERATION_OVERRIDE_UPDATED", collection.id, catalogId, null, "integration-test")
        check(openApiCollections.relationMatches(collection.id, match.relationId).single().selectedOperationId == operation.id)
        check(openApiCollections.findOverride(collection.id, match.relationId, match.restDetailKey)?.selectedOperationId == operation.id)
        check(jdbc.queryForObject("SELECT count(*) FROM openapi_audit_event WHERE collection_id = ?", Int::class.java, collection.id) == 1)
    }

    @Test
    fun `OpenAPI profile sources routing and allowlist survive PostgreSQL round trip`() {
        val current = requireNotNull(openApiProfiles.find())
        val updated = current.copy(
            displayName = "DEV integration",
            allowedHosts = listOf("gateway.dev.company.local", "*.dev.company.local"),
            version = current.version + 1,
            updatedAt = java.time.Instant.now(),
        )

        check(openApiProfiles.update(updated, current.version))
        check(!openApiProfiles.update(updated.copy(version = updated.version + 1), current.version))

        val restored = requireNotNull(openApiProfiles.find())
        check(restored.displayName == "DEV integration")
        check(restored.allowedHosts == updated.allowedHosts)
        check(restored.sources == updated.sources)
        check(restored.routing.toSet() == updated.routing.toSet())
        check(restored.version == updated.version)
    }

    @Test
    fun `catalog revisions normalized graph and saved maps survive database round trips`() {
        val archive = catalogZip()
        val upload = upload(archive)
        val catalogId = upload["catalogId"].asText()
        val revisionId = upload["revisionId"].asText()

        val savedResponse = mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = org.springframework.http.MediaType.APPLICATION_JSON
            content = savedMapRequest()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.catalogRevisionId") { value(revisionId) }
        }.andReturn()
        val savedMapId = objectMapper.readTree(savedResponse.response.contentAsString)["id"].asText()

        check(jdbc.queryForObject("SELECT count(*) FROM catalog_service WHERE revision_id = ?", Int::class.java, revisionId) == 2)
        check(jdbc.queryForObject("SELECT count(*) FROM catalog_relation WHERE revision_id = ?", Int::class.java, revisionId) == 1)
        check(jdbc.queryForObject("SELECT count(*) FROM saved_map WHERE catalog_id = ?", Int::class.java, catalogId) == 1)

        val savedMap = savedMapRepository.find(catalogId, savedMapId)
        val updated = savedMapRepository.update(savedMap.copy(name = "Updated database map"), savedMap.version)
        assertThrows<com.servicegraph.catalog.savedmap.exception.SavedMapVersionConflictException> {
            savedMapRepository.update(savedMap.copy(name = "Stale update"), savedMap.version)
        }
        check(updated.version == savedMap.version + 1)

        val catalogBeforeDuplicate = catalogRepository.find(catalogId)
        assertThrows<org.springframework.dao.DataIntegrityViolationException> {
            catalogRepository.saveRevision(
                catalogBeforeDuplicate.copy(
                    name = "Must roll back",
                    currentRevisionId = "revision-${UUID.randomUUID()}",
                    currentRevisionNumber = 2,
                ),
                archive,
            )
        }
        check(catalogRepository.find(catalogId).name == "PostgreSQL test")
        check(jdbc.queryForObject("SELECT count(*) FROM catalog_service WHERE revision_id = ?", Int::class.java, revisionId) == 2)

        mockMvc.get("/api/v1/catalogs/{id}/graph", catalogId) {
            param("root", "orders-service")
        }.andExpect {
            status { isOk() }
            jsonPath("$.nodes.length()") { value(2) }
            jsonPath("$.edges[0].target") { value("billing-service") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/services/{serviceId}/source", catalogId, "orders-service")
            .andExpect {
                status { isOk() }
                jsonPath("$.content") { value(org.hamcrest.Matchers.containsString("billing-service")) }
            }
    }

    @Test
    fun `legacy JSON catalog is imported once without modifying its source files`() {
        val archive = catalogZip()
        val upload = upload(archive)
        val catalogId = upload["catalogId"].asText()
        val catalog = catalogRepository.find(catalogId)
        val revisionId = requireNotNull(catalog.currentRevisionId)

        val saved = mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = org.springframework.http.MediaType.APPLICATION_JSON
            content = savedMapRequest()
        }.andReturn()
        val mapId = objectMapper.readTree(saved.response.contentAsString)["id"].asText()
        val savedMap = savedMapRepository.find(catalogId, mapId)

        catalogRepository.delete(catalogId)
        val catalogDirectory = legacyRoot.resolve("catalogs").resolve(catalogId)
        val revisionDirectory = catalogDirectory.resolve("revisions").resolve(revisionId)
        Files.createDirectories(revisionDirectory)
        objectMapper.writerWithDefaultPrettyPrinter()
            .writeValue(catalogDirectory.resolve("normalized-catalog.json").toFile(), catalog)
        objectMapper.writerWithDefaultPrettyPrinter()
            .writeValue(revisionDirectory.resolve("normalized-catalog.json").toFile(), catalog)
        Files.write(catalogDirectory.resolve("source.zip"), archive)
        Files.write(revisionDirectory.resolve("source.zip"), archive)
        Files.createDirectories(catalogDirectory.resolve("saved-maps"))
        objectMapper.writerWithDefaultPrettyPrinter()
            .writeValue(catalogDirectory.resolve("saved-maps/$mapId.json").toFile(), savedMap)

        migrationRunner.run(DefaultApplicationArguments(*emptyArray<String>()))
        migrationRunner.run(DefaultApplicationArguments(*emptyArray<String>()))

        check(catalogRepository.find(catalogId).currentRevisionId == revisionId)
        check(savedMapRepository.find(catalogId, mapId).name == "Database map")
        check(jdbc.queryForObject("SELECT count(*) FROM legacy_migration WHERE catalog_id = ?", Int::class.java, catalogId) == 1)
        check(Files.exists(catalogDirectory.resolve("normalized-catalog.json")))
    }

    private fun upload(archive: ByteArray): JsonNode {
        val result = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "catalog.zip", "application/zip", archive))
            param("name", "PostgreSQL test")
        }.andExpect { status { isCreated() } }.andReturn()
        return objectMapper.readTree(result.response.contentAsString)
    }

    private fun savedMapRequest() = """
        {"name":"Database map","state":{"schemaVersion":1,"rootServiceIds":["orders-service"],"depth":1,
        "expandedServiceIds":[],"hiddenServiceIds":[],"protocols":["REST"],"direction":"BOTH",
        "layout":"RADIAL","viewport":{"x":0,"y":0,"zoom":1},"selectedElement":null}}
    """.trimIndent()

    private fun catalogZip(): ByteArray = zip(
        mapOf(
            "orders-service/config.yaml" to """
                spring:
                  application:
                    name: orders-service
                integration:
                  billing-service:
                    base-url: http://billing-service
            """.trimIndent(),
            "billing-service/config.yaml" to "spring:\n  application:\n    name: billing-service",
        ),
    )

    private fun zip(entries: Map<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output -> entries.forEach { (name, content) ->
            output.putNextEntry(ZipEntry(name))
            output.write(content.toByteArray())
            output.closeEntry()
        } }
        return bytes.toByteArray()
    }

    companion object {
        private val sourceRoot: Path = Files.createTempDirectory("service-map-postgres-source-")
        private val legacyRoot: Path = Files.createTempDirectory("service-map-postgres-legacy-")

        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer<Nothing>(DockerImageName.parse("postgres:16-alpine"))

        @DynamicPropertySource
        @JvmStatic
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgres::getJdbcUrl)
            registry.add("spring.datasource.username", postgres::getUsername)
            registry.add("spring.datasource.password", postgres::getPassword)
            registry.add("service-map.source-storage-dir") { sourceRoot.toString() }
            registry.add("service-map.legacy-data-dir") { legacyRoot.toString() }
        }
    }
}
