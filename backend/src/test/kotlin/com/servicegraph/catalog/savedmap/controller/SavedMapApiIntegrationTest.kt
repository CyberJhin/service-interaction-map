package com.servicegraph.catalog.savedmap.controller

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.multipart
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.Path

@SpringBootTest(properties = ["service-map.data-dir=build/test-data-saved-maps"])
@AutoConfigureMockMvc
class SavedMapApiIntegrationTest {
    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Test
    fun `saved map lifecycle persists state and rejects stale updates`() {
        val catalogId = uploadCatalog()
        val createResult = mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = MediaType.APPLICATION_JSON
            content = createRequest()
        }.andExpect {
            status { isCreated() }
            header { exists("Location") }
            jsonPath("$.name") { value("Core flow") }
            jsonPath("$.version") { value(1) }
            jsonPath("$.nodeCount") { value(2) }
            jsonPath("$.edgeCount") { value(1) }
            jsonPath("$.state.rootServiceIds[0]") { value("core-lc") }
            jsonPath("$.state.viewport.x") { value(0.0) }
            jsonPath("$.state.viewport.y") { value(0.0) }
            jsonPath("$.state.viewport.zoom") { value(1.0) }
        }.andReturn()
        val savedMapId = json(createResult.response.contentAsString)["id"].asText()

        val savedMapsDirectory = Path("build/test-data-saved-maps/catalogs/$catalogId/saved-maps")
        check(Files.exists(savedMapsDirectory.resolve("$savedMapId.json")))
        check(Files.list(savedMapsDirectory).use { files ->
            files.noneMatch { it.fileName.toString().endsWith(".tmp") }
        })

        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            param("query", "core")
        }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].id") { value(savedMapId) }
        }

        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, savedMapId).andExpect {
            status { isOk() }
            jsonPath("$.description") { value("Primary integration view") }
        }

        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, savedMapId) {
            contentType = MediaType.APPLICATION_JSON
            content = updateRequest(version = 1)
        }.andExpect {
            status { isOk() }
            jsonPath("$.name") { value("Core flow updated") }
            jsonPath("$.version") { value(2) }
            jsonPath("$.nodeCount") { value(1) }
            jsonPath("$.edgeCount") { value(0) }
            jsonPath("$.state.hiddenServiceIds[0]") { value("dose-adapter") }
        }

        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, savedMapId) {
            contentType = MediaType.APPLICATION_JSON
            content = updateRequest(version = 1)
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("SAVED_MAP_VERSION_CONFLICT") }
        }

        val copyResult = mockMvc.post(
            "/api/v1/catalogs/{id}/saved-maps/{mapId}/copies",
            catalogId,
            savedMapId,
        ) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"name":"Core flow copy"}"""
        }.andExpect {
            status { isCreated() }
            jsonPath("$.name") { value("Core flow copy") }
            jsonPath("$.version") { value(1) }
            jsonPath("$.state.hiddenServiceIds[0]") { value("dose-adapter") }
        }.andReturn()
        val copyId = json(copyResult.response.contentAsString)["id"].asText()
        check(copyId != savedMapId)

        mockMvc.delete("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, savedMapId).andExpect {
            status { isNoContent() }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, savedMapId).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("SAVED_MAP_NOT_FOUND") }
        }
    }

    @Test
    fun `saved map validates graph-aware state`() {
        val catalogId = uploadCatalog()

        mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = MediaType.APPLICATION_JSON
            content = createRequest().replace("core-lc", "missing-service")
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }

        mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = MediaType.APPLICATION_JSON
            content = createRequest().replace("\"zoom\":0.75", "\"zoom\":9")
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.detail") { value("Viewport zoom must be between 0.05 and 3.0") }
        }
    }

    @Test
    fun `saved map normalizes conflicting visibility and strips control characters`() {
        val catalogId = uploadCatalog()
        val request = createRequest()
            .replace("\"name\":\"  Core flow  \"", "\"name\":\"  Core\\u0001 flow  \"")
            .replace("\"description\":\"Primary integration view\"", "\"description\":\"Primary\\u0001 integration view\"")
            .replace("\"expandedServiceIds\":[]", "\"expandedServiceIds\":[\"dose-adapter\"]")
            .replace("\"hiddenServiceIds\":[]", "\"hiddenServiceIds\":[\"dose-adapter\"]")

        mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = MediaType.APPLICATION_JSON
            content = request
        }.andExpect {
            status { isCreated() }
            jsonPath("$.name") { value("Core flow") }
            jsonPath("$.description") { value("Primary integration view") }
            jsonPath("$.state.expandedServiceIds.length()") { value(0) }
            jsonPath("$.state.hiddenServiceIds[0]") { value("dose-adapter") }
            jsonPath("$.nodeCount") { value(1) }
            jsonPath("$.edgeCount") { value(0) }
        }
    }

    @Test
    fun `saved map rejects oversized state`() {
        val catalogId = uploadCatalog()
        val oversizedRequest = createRequest().replace(
            "\"selectedElement\":null",
            "\"selectedElement\":\"${"x".repeat(270 * 1024)}\"",
        )

        mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            contentType = MediaType.APPLICATION_JSON
            content = oversizedRequest
        }.andExpect {
            status { isPayloadTooLarge() }
            jsonPath("$.code") { value("SAVED_MAP_STATE_TOO_LARGE") }
        }
    }

    @Test
    fun `saved map deserialization errors use the common problem contract`() {
        val catalogId = uploadCatalog()

        listOf(
            createRequest().replace("\"direction\":\"BOTH\"", "\"direction\":\"SIDEWAYS\""),
            """{"name":"Missing state"}""",
            """{"name":"Broken","state": }""",
        ).forEach { request ->
            mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
                contentType = MediaType.APPLICATION_JSON
                content = request
            }.andExpect {
                status { isBadRequest() }
                content { contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON) }
                jsonPath("$.code") { value("INVALID_REQUEST") }
                jsonPath("$.detail") { value("Request body is malformed or contains unsupported values") }
            }
        }
    }

    private fun uploadCatalog(): String {
        val upload = mockMvc.multipart("/api/v1/catalogs") {
            file(MockMultipartFile("file", "saved-map.zip", "application/zip", catalogZip()))
            param("name", "Saved map fixture")
        }.andExpect {
            status { isCreated() }
        }.andReturn()
        return json(upload.response.contentAsString)["catalogId"].asText()
    }

    private fun createRequest() = """
        {
          "name":"  Core flow  ",
          "description":"Primary integration view",
          "state":{
            "schemaVersion":1,
            "rootServiceIds":["core-lc"],
            "depth":1,
            "expandedServiceIds":[],
            "hiddenServiceIds":[],
            "protocols":["REST","KAFKA"],
            "direction":"BOTH",
            "layout":"RADIAL",
            "viewport":{"x":120.5,"y":80.0,"zoom":0.75},
            "selectedElement":null
          }
        }
    """.trimIndent()

    private fun updateRequest(version: Long) = """
        {
          "name":"Core flow updated",
          "description":null,
          "version":$version,
          "state":{
            "schemaVersion":1,
            "rootServiceIds":["core-lc"],
            "depth":1,
            "expandedServiceIds":[],
            "hiddenServiceIds":["dose-adapter"],
            "protocols":["REST","KAFKA"],
            "direction":"BOTH",
            "layout":"LAYERED",
            "viewport":{"x":0,"y":0,"zoom":1},
            "selectedElement":null
          }
        }
    """.trimIndent()

    private fun catalogZip(): ByteArray = zip(
        mapOf(
            "core-lc/config.yaml" to """
                spring:
                  application:
                    name: core-lc
                integration:
                  dose-adapter:
                    base-url: ${'$'}{DOSE_URL}
            """.trimIndent(),
            "dose-adapter/config.yaml" to """
                spring:
                  application:
                    name: dose-adapter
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
