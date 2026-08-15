package com.servicegraph.catalog.revision.controller

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.multipart
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@SpringBootTest(properties = [
    "service-map.data-dir=build/test-data-revisions",
    "service-map.source-storage-dir=build/test-data-revisions/source",
    "service-map.openapi.storage-dir=build/test-data-revisions/openapi",
])
@AutoConfigureMockMvc
class CatalogRevisionApiIntegrationTest {
    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var openApiCollections: OpenApiCollectionRepository

    @Test
    fun `new archive creates immutable revision comparison and migration copy`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "v1.zip", "application/zip", revisionZip("dose-adapter")))
        }.andExpect { status { isCreated() } }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()
        val revision1 = json(upload.response.contentAsString)["revisionId"].asText()

        val saved = mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = MediaType.APPLICATION_JSON
            content = savedMapRequest("dose-adapter")
        }.andExpect {
            status { isCreated() }
            jsonPath("$.catalogRevisionId") { value(revision1) }
        }.andReturn()
        val savedMapId = json(saved.response.contentAsString)["id"].asText()

        val revisionUpload = mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            file(MockMultipartFile("file", "v2.zip", "application/zip", revisionZip("warehouse-service")))
        }.andExpect {
            status { isCreated() }
            jsonPath("$.number") { value(2) }
            jsonPath("$.active") { value(true) }
        }.andReturn()
        val revision2 = json(revisionUpload.response.contentAsString)["id"].asText()

        mockMvc.get("/api/v1/catalogs/{id}/revisions", catalogId).andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(2) }
            jsonPath("$[0].id") { value(revision2) }
            jsonPath("$[1].id") { value(revision1) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/revisions/compare", catalogId) {
            param("from", revision1)
            param("to", revision2)
        }.andExpect {
            status { isOk() }
            jsonPath("$.services.added[0]") { value("warehouse-service") }
            jsonPath("$.services.removed[0]") { value("dose-adapter") }
            jsonPath("$.relations.added.length()") { value(1) }
            jsonPath("$.relations.removed.length()") { value(1) }
            jsonPath("$.relations.added[0]") { value("core-lc → warehouse-service · REST") }
            jsonPath("$.relations.removed[0]") { value("core-lc → dose-adapter · REST") }
            jsonPath("$.integrationSummary.added") { value(1) }
            jsonPath("$.integrationSummary.removed") { value(1) }
            jsonPath("$.integrationChanges[?(@.status == 'ADDED')].after.targetServiceId") { value("warehouse-service") }
            jsonPath("$.toParserCoverage.recognizedRestIntegrations") { value(1) }
            jsonPath("$.technicalObligations.length()") { value(2) }
        }

        mockMvc.get("/api/v1/catalogs/{id}/graph", catalogId) {
            param("root", "core-lc")
            param("revisionId", revision1)
        }.andExpect { jsonPath("$.nodes[1].id") { value("dose-adapter") } }
        mockMvc.get("/api/v1/catalogs/{id}/graph", catalogId) {
            param("root", "core-lc")
        }.andExpect { jsonPath("$.nodes[1].id") { value("warehouse-service") } }

        mockMvc.post("/api/v1/catalogs/{id}/saved-maps/{mapId}/migration-preview", catalogId, savedMapId) {
            contentType = MediaType.APPLICATION_JSON
            content = "{}"
        }.andExpect {
            status { isOk() }
            jsonPath("$.canMigrate") { value(true) }
            jsonPath("$.targetRevisionId") { value(revision2) }
            jsonPath("$.removedHiddenServiceIds[0]") { value("dose-adapter") }
        }

        mockMvc.post("/api/v1/catalogs/{id}/saved-maps/{mapId}/migration-copies", catalogId, savedMapId) {
            contentType = MediaType.APPLICATION_JSON
            content = "{}"
        }.andExpect {
            status { isCreated() }
            jsonPath("$.catalogRevisionId") { value(revision2) }
            jsonPath("$.state.hiddenServiceIds.length()") { value(0) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, savedMapId).andExpect {
            jsonPath("$.catalogRevisionId") { value(revision1) }
            jsonPath("$.state.hiddenServiceIds[0]") { value("dose-adapter") }
        }
    }

    @Test
    fun `identical archive does not create another revision`() {
        val archive = revisionZip("dose-adapter")
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "v1.zip", "application/zip", archive))
        }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()
        mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            file(MockMultipartFile("file", "same.zip", "application/zip", archive))
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("DUPLICATE_CATALOG_REVISION") }
        }
    }

    @Test
    fun `failed revision import keeps the current revision active`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "v1.zip", "application/zip", revisionZip("dose-adapter")))
        }.andReturn()
        val body = json(upload.response.contentAsString)
        val catalogId = body["catalogId"].asText()
        val revision1 = body["revisionId"].asText()
        mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            file(MockMultipartFile("file", "broken.zip", "application/zip", "not-a-zip".toByteArray()))
        }.andExpect { status { isUnprocessableEntity() } }
        mockMvc.get("/api/v1/catalogs/{id}/revisions", catalogId).andExpect {
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].id") { value(revision1) }
            jsonPath("$[0].active") { value(true) }
        }
    }

    @Test
    fun `migration is blocked when the root service disappeared`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "v1.zip", "application/zip", revisionZip("dose-adapter")))
        }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()
        val saved = mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = MediaType.APPLICATION_JSON
            content = savedMapRequest("dose-adapter")
        }.andReturn()
        val mapId = json(saved.response.contentAsString)["id"].asText()
        mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            file(MockMultipartFile("file", "v2.zip", "application/zip", zip(mapOf(
                "warehouse-service/config.yaml" to "spring:\n  application:\n    name: warehouse-service",
            ))))
        }.andExpect { status { isCreated() } }

        mockMvc.post("/api/v1/catalogs/{id}/saved-maps/{mapId}/migration-preview", catalogId, mapId) {
            contentType = MediaType.APPLICATION_JSON
            content = "{}"
        }.andExpect {
            status { isOk() }
            jsonPath("$.canMigrate") { value(false) }
            jsonPath("$.missingRootServiceIds[0]") { value("core-lc") }
        }
        mockMvc.post("/api/v1/catalogs/{id}/saved-maps/{mapId}/migration-copies", catalogId, mapId) {
            contentType = MediaType.APPLICATION_JSON
            content = "{}"
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
    }

    @Test
    fun `real review fixtures cover parser diff openapi history and safe exports`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "review-v1.zip", "application/zip", fixtureZip("v1")))
        }.andExpect { status { isCreated() } }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()
        val revision1 = json(upload.response.contentAsString)["revisionId"].asText()

        mockMvc.get("/api/v1/catalogs/{id}/services/checkout-service/source", catalogId) {
            param("revisionId", revision1)
        }.andExpect {
            status { isOk() }
            jsonPath("$.redacted") { value(true) }
            jsonPath("$.content") { value(org.hamcrest.Matchers.containsString("***REDACTED***")) }
            jsonPath("$.content") { value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("must-be-redacted"))) }
        }

        val revision2Result = mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            file(MockMultipartFile("file", "review-v2.zip", "application/zip", fixtureZip("v2")))
        }.andExpect { status { isCreated() } }.andReturn()
        val revision2 = json(revision2Result.response.contentAsString)["id"].asText()

        val initialComparison = mockMvc.get("/api/v1/catalogs/{id}/revisions/compare", catalogId) {
            param("from", revision1)
            param("to", revision2)
        }.andExpect {
            status { isOk() }
            jsonPath("$.fromParserCoverage.files[?(@.status == 'MALFORMED')].relativePath") { value("broken-service/config.yaml") }
            jsonPath("$.integrationChanges[?(@.protocol == 'REST')].length()") { org.hamcrest.Matchers.greaterThan(0) }
            jsonPath("$.integrationChanges[?(@.protocol == 'KAFKA')].length()") { org.hamcrest.Matchers.greaterThan(0) }
            jsonPath("$.integrationChanges[?(@.protocol == 'RABBITMQ')].length()") { org.hamcrest.Matchers.greaterThan(0) }
        }.andReturn()
        val identity = json(initialComparison.response.contentAsString)["integrationChanges"]
            .first { it["status"].asText() != "UNCHANGED" }["stableIdentity"].asText()

        val firstCoverage = mockMvc.put("/api/v1/catalogs/{id}/revisions/compare/coverage", catalogId) {
            param("from", revision1)
            param("to", revision2)
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(mapOf("integrationIdentity" to identity, "status" to "MANUAL", "reference" to "QA-1", "note" to "first"))
        }.andExpect { status { isOk() }; jsonPath("$.version") { value(1) } }.andReturn()
        val coverageId = json(firstCoverage.response.contentAsString)["id"].asText()
        mockMvc.put("/api/v1/catalogs/{id}/revisions/compare/coverage", catalogId) {
            param("from", revision1)
            param("to", revision2)
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(mapOf("integrationIdentity" to identity, "status" to "AUTOMATED", "reference" to "CI-2", "note" to "second"))
        }.andExpect { status { isOk() }; jsonPath("$.version") { value(2) } }
        mockMvc.get("/api/v1/catalogs/{id}/revisions/compare/coverage/{coverageId}/history", catalogId, coverageId)
            .andExpect {
                status { isOk() }
                jsonPath("$[0].previous.status") { value("MANUAL") }
                jsonPath("$[0].current.status") { value("AUTOMATED") }
                jsonPath("$[0].current.reference") { value("CI-2") }
            }

        uploadOpenApi(catalogId, revision1, "openapi-v1.json", openApi("string", false))
        uploadOpenApi(catalogId, revision2, "openapi-v2.json", openApi("integer", true))
        mockMvc.get("/api/v1/catalogs/{id}/revisions/compare", catalogId) {
            param("from", revision1)
            param("to", revision2)
        }.andExpect {
            status { isOk() }
            jsonPath("$.openApiDiff.available") { value(true) }
            jsonPath("$.openApiDiff.summary.breakingChanges") { org.hamcrest.Matchers.greaterThan(0) }
            jsonPath("$.openApiDiff.services[0].changes[0].compatibility") { value("BREAKING") }
        }

        listOf("markdown", "html").forEach { format ->
            val exported = mockMvc.get("/api/v1/catalogs/{id}/revisions/compare/export", catalogId) {
                param("from", revision1)
                param("to", revision2)
                param("format", format)
            }.andExpect { status { isOk() } }.andReturn().response.contentAsString
            assert(!exported.contains("must-be-redacted"))
            assert(!exported.contains("changed-but-still-redacted"))
            assert(exported.contains("Integration Change Review"))
            assert(exported.contains("OpenAPI compatibility"))
        }
    }

    @Test
    fun `corrupt OpenAPI snapshot returns partial unknown from compare and every export`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "v1.zip", "application/zip", revisionZip("orders-service")))
        }.andExpect { status { isCreated() } }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()
        val revision1 = json(upload.response.contentAsString)["revisionId"].asText()
        val revision2Result = mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            file(MockMultipartFile("file", "v2.zip", "application/zip", revisionZip("billing-service")))
        }.andExpect { status { isCreated() } }.andReturn()
        val revision2 = json(revision2Result.response.contentAsString)["id"].asText()
        val nonce = java.util.UUID.randomUUID().toString()

        uploadOpenApi(catalogId, revision1, "before-$nonce.json", openApi("string", false).replace("Checkout", "Checkout-$nonce"), "core-lc")
        uploadOpenApi(catalogId, revision2, "after-$nonce.json", openApi("integer", true).replace("Checkout", "Checkout-$nonce"), "core-lc")

        val oldCollection = requireNotNull(openApiCollections.latestCompleted(catalogId, revision1))
        val result = requireNotNull(openApiCollections.serviceResult(oldCollection.id, "core-lc"))
        val document = requireNotNull(result.documentHash?.let(openApiCollections::findDocument))
        val storageRoot = Path.of("build/test-data-revisions/openapi").toAbsolutePath().normalize()
        val corruptFile = storageRoot.resolve(document.storageKey).normalize()
        require(corruptFile.startsWith(storageRoot))
        Files.writeString(corruptFile, "not-a-gzip-snapshot")

        val comparison = mockMvc.get("/api/v1/catalogs/{id}/revisions/compare", catalogId) {
            param("from", revision1)
            param("to", revision2)
        }.andExpect { status { isOk() } }.andReturn()
        val openApiDiff = json(comparison.response.contentAsString)["openApiDiff"]
        val service = openApiDiff["services"].first { it["serviceId"].asText() == "core-lc" }
        val unknown = service["changes"].single { it["elementType"].asText() == "SNAPSHOT" }
        assert(openApiDiff["available"].asBoolean())
        assert(openApiDiff["summary"]["unknownChanges"].asInt() >= 1)
        assert(unknown["compatibility"].asText() == "UNKNOWN")
        assert(unknown["classificationReason"].asText() == "Stored OpenAPI snapshot cannot be read safely")
        assert(service["beforeDocument"]["hash"].asText() == document.hash)
        assert(!comparison.response.contentAsString.contains(corruptFile.toString()))

        listOf("markdown", "html", "json").forEach { format ->
            val exported = mockMvc.get("/api/v1/catalogs/{id}/revisions/compare/export", catalogId) {
                param("from", revision1)
                param("to", revision2)
                param("format", format)
            }.andExpect { status { isOk() } }.andReturn().response.contentAsString
            assert(exported.contains("UNKNOWN"))
            assert(exported.contains("Stored OpenAPI snapshot cannot be read safely"))
            assert(!exported.contains(corruptFile.toString()))
            assert(!exported.contains("not-a-gzip-snapshot"))
        }
    }

    private fun savedMapRequest(hidden: String) = """
        {"name":"Revision map","state":{"schemaVersion":1,"rootServiceIds":["core-lc"],"depth":1,
        "expandedServiceIds":[],"hiddenServiceIds":["$hidden"],"protocols":["REST"],"direction":"BOTH",
        "layout":"RADIAL","viewport":{"x":0,"y":0,"zoom":1},"selectedElement":null}}
    """.trimIndent()

    private fun revisionZip(target: String): ByteArray = zip(mapOf(
        "core-lc/config.yaml" to "spring:\n  application:\n    name: core-lc\nintegration:\n  $target:\n    base-url: http://$target",
        "$target/config.yaml" to "spring:\n  application:\n    name: $target",
    ))

    private fun zip(entries: Map<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output -> entries.forEach { (name, content) ->
            output.putNextEntry(ZipEntry(name)); output.write(content.toByteArray()); output.closeEntry()
        } }
        return bytes.toByteArray()
    }

    private fun fixtureZip(version: String): ByteArray {
        val root = Path.of("../fixtures/integration-change-review", version)
        val entries = Files.walk(root).use { paths ->
            paths.filter { file -> Files.isRegularFile(file) }.toList().associate { file ->
                root.relativize(file).toString().replace('\\', '/') to Files.readString(file)
            }
        }
        return zip(entries)
    }

    private fun uploadOpenApi(catalogId: String, revisionId: String, fileName: String, content: String, serviceId: String = "checkout-service") {
        mockMvc.multipart("/api/v1/catalogs/{id}/revisions/{revisionId}/openapi-snapshots", catalogId, revisionId) {
            param("serviceId", serviceId)
            file(MockMultipartFile("file", fileName, "application/json", content.toByteArray()))
        }.andExpect { status { isOk() } }
    }

    private fun openApi(idType: String, requiredName: Boolean): String {
        val required = if (requiredName) "\"required\":[\"name\"]," else ""
        return """
            {"openapi":"3.0.3","info":{"title":"Checkout","version":"1"},"paths":{"/orders/{id}":{"get":{"parameters":[{"name":"id","in":"path","required":true,"schema":{"type":"$idType"}}],"responses":{"200":{"description":"ok","content":{"application/json":{"schema":{"${'$'}ref":"#/components/schemas/Order"}}}}}}}},"components":{"schemas":{"Order":{"type":"object",${required}"properties":{"name":{"type":"string"}}}}}}
        """.trimIndent()
    }

    private fun json(value: String): JsonNode = objectMapper.readTree(value)
}
