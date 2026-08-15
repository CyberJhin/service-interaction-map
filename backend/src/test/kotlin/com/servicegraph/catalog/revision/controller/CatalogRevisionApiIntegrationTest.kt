package com.servicegraph.catalog.revision.controller

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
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
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@SpringBootTest(properties = ["service-map.data-dir=build/test-data-revisions"])
@AutoConfigureMockMvc
class CatalogRevisionApiIntegrationTest {
    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper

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

    private fun json(value: String): JsonNode = objectMapper.readTree(value)
}
