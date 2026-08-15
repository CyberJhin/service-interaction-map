package com.servicegraph.catalog.controller

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.multipart
import org.springframework.test.web.servlet.put
import org.springframework.test.web.servlet.options
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@SpringBootTest(properties = ["service-map.data-dir=build/test-data-api"])
@AutoConfigureMockMvc
class CatalogApiIntegrationTest {
    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Test
    fun `upload to graph details export and delete`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "catalog.zip", "application/zip", basicCatalogZip()))
            param("name", "API fixture")
        }.andExpect {
            status { isCreated() }
            jsonPath("$.status") { value("READY") }
            header { exists("X-Request-ID") }
        }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()

        mockMvc.get("/api/v1/catalogs/{id}/status", catalogId).andExpect {
            status { isOk() }
            jsonPath("$.summary.services") { value(2) }
            jsonPath("$.summary.yamlFiles") { value(2) }
            jsonPath("$.summary.relations") { value(1) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/services", catalogId) {
            param("query", "dose")
        }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].id") { value("dose-adapter") }
        }
        val source = mockMvc.get(
            "/api/v1/catalogs/{id}/services/{serviceId}/source",
            catalogId,
            "core-lc",
        ).andExpect {
            status { isOk() }
            jsonPath("$.serviceId") { value("core-lc") }
            jsonPath("$.relativeFilePath") { value("core-lc/config.yaml") }
            jsonPath("$.language") { value("yaml") }
            jsonPath("$.sizeBytes") { isNumber() }
            jsonPath("$.lineCount") { isNumber() }
            jsonPath("$.redacted") { value(true) }
        }.andReturn()
        check(json(source.response.contentAsString)["content"].asText().contains("\${DOSE_URL}"))
        check(!json(source.response.contentAsString)["content"].asText().contains("should-never-be-returned"))
        val graphResult = mockMvc.get("/api/v1/catalogs/{id}/graph", catalogId) {
            param("root", "core-lc")
            param("depth", "1")
            param("direction", "OUTGOING")
            param("protocols", "REST,KAFKA")
        }.andExpect {
            status { isOk() }
            jsonPath("$.nodes.length()") { value(2) }
            jsonPath("$.edges.length()") { value(1) }
            jsonPath("$.edges[0].protocols.length()") { value(2) }
        }.andReturn()
        val relationId = json(graphResult.response.contentAsString)["edges"][0]["id"].asText()

        mockMvc.get("/api/v1/catalogs/{id}/relations/{relationId}", catalogId, relationId).andExpect {
            status { isOk() }
            jsonPath("$.restDetails.length()") { value(1) }
            jsonPath("$.messagingDetails.length()") { value(1) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/graph/export.json", catalogId) {
            param("root", "core-lc")
        }.andExpect {
            status { isOk() }
            content { contentType("application/json") }
            jsonPath("$.query.depth") { value(1) }
        }
        mockMvc.get("/actuator/health").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("UP") }
        }
        mockMvc.get("/api-docs").andExpect {
            status { isOk() }
            jsonPath("$.info.title") { value("Service Interaction Map API") }
            jsonPath("$.paths['/api/v1/catalogs']") { exists() }
        }
        mockMvc.delete("/api/v1/catalogs/{id}", catalogId).andExpect {
            status { isNoContent() }
        }
        mockMvc.get("/api/v1/catalogs/{id}/status", catalogId).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("CATALOG_NOT_FOUND") }
        }
    }

    @Test
    fun `alias update rebuilds graph without uploading again`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "catalog.zip", "application/zip", aliasCatalogZip()))
        }.andExpect {
            status { isCreated() }
        }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()

        mockMvc.get("/api/v1/catalogs/{id}/diagnostics", catalogId) {
            param("code", "REST_TARGET_AMBIGUOUS")
        }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
        }
        mockMvc.put("/api/v1/catalogs/{id}/aliases/{logical}", catalogId, "it-document") {
            contentType = org.springframework.http.MediaType.APPLICATION_JSON
            content = """{"targetServiceId":"document-service"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.relations") { value(1) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/graph", catalogId) {
            param("root", "consumer")
            param("depth", "1")
        }.andExpect {
            status { isOk() }
            jsonPath("$.edges[0].target") { value("document-service") }
        }
    }

    @Test
    fun `archive traversal returns RFC 7807 response`() {
        val response = mockMvc.multipart("/api/v1/catalogs") {
            file(
                MockMultipartFile(
                    "file",
                    "bad.zip",
                    "application/zip",
                    zip(mapOf("../escaped.txt" to "bad")),
                ),
            )
        }.andExpect {
            status { isUnprocessableEntity() }
            jsonPath("$.code") { value("ZIP_PATH_TRAVERSAL") }
            content { contentType("application/problem+json") }
        }.andReturn()

        check(response.response.contentAsString.contains("service-map/errors/zip-path-traversal"))
    }

    @Test
    fun `archive without service configs is rejected`() {
        mockMvc.multipart("/api/v1/catalogs") {
            file(
                MockMultipartFile(
                    "file",
                    "empty-catalog.zip",
                    "application/zip",
                    zip(mapOf("README.md" to "No service configuration here")),
                ),
            )
        }.andExpect {
            status { isUnprocessableEntity() }
            jsonPath("$.code") { value("NO_CONFIG_FILES") }
        }
    }

    @Test
    fun `configured local origin receives CORS headers`() {
        mockMvc.options("/api/v1/catalogs/catalog-test/status") {
            header("Origin", "http://localhost:5173")
            header("Access-Control-Request-Method", "GET")
        }.andExpect {
            status { isOk() }
            header { string("Access-Control-Allow-Origin", "http://localhost:5173") }
            header { exists("Access-Control-Allow-Methods") }
        }
    }

    @Test
    fun `binding override rebuilds graph and persists settings`() {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "bindings.zip", "application/zip", overrideCatalogZip()))
        }.andExpect {
            status { isCreated() }
        }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()

        mockMvc.get("/api/v1/catalogs/{id}/graph", catalogId) {
            param("root", "producer")
            param("depth", "1")
        }.andExpect {
            status { isOk() }
            jsonPath("$.edges.length()") { value(0) }
        }
        mockMvc.put(
            "/api/v1/catalogs/{id}/services/{service}/bindings/{binding}/override",
            catalogId,
            "producer",
            "publish",
        ) {
            contentType = org.springframework.http.MediaType.APPLICATION_JSON
            content = """{"direction":"PRODUCER","broker":"KAFKA"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.relations") { value(1) }
            jsonPath("$.direction") { value("PRODUCER") }
            jsonPath("$.broker") { value("KAFKA") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/settings", catalogId).andExpect {
            status { isOk() }
            jsonPath("$.bindings[?(@.serviceId == 'producer')].overrideDirection") { value("PRODUCER") }
            jsonPath("$.bindings[?(@.serviceId == 'producer')].overrideBroker") { value("KAFKA") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/graph", catalogId) {
            param("root", "producer")
            param("depth", "1")
        }.andExpect {
            status { isOk() }
            jsonPath("$.edges.length()") { value(1) }
            jsonPath("$.edges[0].target") { value("consumer") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/diagnostics", catalogId).andExpect {
            status { isOk() }
            jsonPath("$[?(@.code == 'UNKNOWN_BINDING_DIRECTION')]") { isEmpty() }
            jsonPath("$[?(@.code == 'UNKNOWN_BINDER_TYPE')]") { isEmpty() }
        }
        mockMvc.delete(
            "/api/v1/catalogs/{id}/services/{service}/bindings/{binding}/override",
            catalogId,
            "producer",
            "publish",
        ).andExpect {
            status { isNoContent() }
        }
    }

    private fun basicCatalogZip() = zip(
        mapOf(
            "catalog/core-lc/config.yaml" to """
                spring:
                  datasource:
                    password: should-never-be-returned
                  application:
                    name: core-lc
                  cloud:
                    stream:
                      defaultBinder: kafka
                      bindings:
                        publish-out-0:
                          destination: shared.events
                integration:
                  it-dose-adapter:
                    base-url: ${'$'}{DOSE_URL}
            """.trimIndent(),
            "catalog/dose-adapter/config.yaml" to """
                spring:
                  application:
                    name: dose-adapter
                  cloud:
                    stream:
                      defaultBinder: kafka
                      bindings:
                        receive-in-0:
                          destination: shared.events
                          group: dose
            """.trimIndent(),
        ),
    )

    private fun aliasCatalogZip() = zip(
        mapOf(
            "consumer/config.yaml" to """
                spring:
                  application:
                    name: consumer
                integration:
                  it-document:
                    base-url: ${'$'}{DOCUMENT_URL}
            """.trimIndent(),
            "document-service/config.yaml" to "spring:\n  application:\n    name: document-service\n",
            "document-adapter/config.yaml" to "spring:\n  application:\n    name: document-adapter\n",
        ),
    )

    private fun overrideCatalogZip() = zip(
        mapOf(
            "producer/config.yaml" to """
                spring:
                  application:
                    name: producer
                  cloud:
                    stream:
                      bindings:
                        publish:
                          destination: override.events
            """.trimIndent(),
            "consumer/config.yaml" to """
                spring:
                  application:
                    name: consumer
                  cloud:
                    stream:
                      defaultBinder: kafka
                      bindings:
                        consume-in-0:
                          destination: override.events
                          group: consumer
            """.trimIndent(),
        ),
    )

    private fun zip(entries: Map<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output ->
            entries.forEach { (name, content) ->
                output.putNextEntry(ZipEntry(name))
                output.write(content.toByteArray())
                output.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun json(value: String): JsonNode = objectMapper.readTree(value)
}
