package com.servicegraph.identity

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpSession
import org.springframework.mock.web.MockMultipartFile
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.request.RequestPostProcessor
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.multipart
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.utility.DockerImageName
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Testcontainers
@SpringBootTest(
    properties = [
        "service-map.persistence=postgres",
        "service-map.security.enabled=true",
        "service-map.migrate-legacy-data=false",
        "spring.flyway.enabled=true",
    ],
)
@AutoConfigureMockMvc
class LocalAccountSecurityIntegrationTest {
    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper

    @Test
    fun `first admin creates users and saved maps stay in their owner workspace`() {
        mockMvc.get("/api/v1/auth/session").andExpect {
            status { isOk() }
            cookie { exists("XSRF-TOKEN") }
            jsonPath("$.authenticated") { value(false) }
            jsonPath("$.setupRequired") { value(true) }
        }
        mockMvc.get("/api/v1/catalogs/catalog-00000000-0000-0000-0000-000000000000/status").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTHENTICATION_REQUIRED") }
        }
        mockMvc.post("/api/v1/auth/setup") {
            contentType = MediaType.APPLICATION_JSON
            content = adminSetup()
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("ACCESS_DENIED") }
        }

        val setup = mockMvc.post("/api/v1/auth/setup") {
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = adminSetup()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.authenticated") { value(true) }
            jsonPath("$.user.username") { value("admin") }
            jsonPath("$.user.role") { value("ADMIN") }
        }.andReturn()
        val adminSession = setup.request.session as MockHttpSession
        val adminId = json(setup.response.contentAsString)["user"]["id"].asText()

        mockMvc.post("/api/v1/auth/setup") {
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = adminSetup()
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("IDENTITY_CONFLICT") }
        }

        val analystCreated = mockMvc.post("/api/v1/users") {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"analyst","displayName":"Аналитик","password":"Strong workspace pass 2026!","role":"USER"}"""
        }.andExpect {
            status { isCreated() }
            jsonPath("$.username") { value("analyst") }
            jsonPath("$.role") { value("USER") }
        }.andReturn()
        val analystId = json(analystCreated.response.contentAsString)["id"].asText()

        val outsiderCreated = mockMvc.post("/api/v1/users") {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","displayName":"Внешний пользователь","password":"Unrelated secure pass 2026!","role":"USER"}"""
        }.andExpect { status { isCreated() } }.andReturn()
        val outsiderId = json(outsiderCreated.response.contentAsString)["id"].asText()

        val upload = mockMvc.multipart("/api/v1/catalogs") {
            with(reuseSession(adminSession))
            with(csrf())
            file(MockMultipartFile("file", "catalog.zip", "application/zip", catalogZip()))
        }.andExpect { status { isCreated() } }.andReturn()
        val catalogId = json(upload.response.contentAsString)["catalogId"].asText()
        mockMvc.get("/api/v1/catalogs/{id}/members/candidates", catalogId) {
            with(reuseSession(adminSession))
        }.andExpect {
            status { isOk() }
            jsonPath("$[*].username") { value(org.hamcrest.Matchers.containsInAnyOrder("admin", "analyst", "outsider")) }
        }

        val adminMap = mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = savedMapRequest("Admin workspace")
        }.andExpect {
            status { isCreated() }
            jsonPath("$.ownerName") { value("Администратор") }
            jsonPath("$.visibility") { value("PRIVATE") }
            jsonPath("$.currentUserRole") { value("OWNER") }
            jsonPath("$.createdByName") { value("Администратор") }
            jsonPath("$.updatedByName") { value("Администратор") }
        }.andReturn()
        val adminMapId = json(adminMap.response.contentAsString)["id"].asText()
        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}/members", catalogId, adminMapId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","role":"VIEWER"}"""
        }.andExpect { status { isBadRequest() } }

        val login = mockMvc.post("/api/v1/auth/login") {
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"analyst","password":"Strong workspace pass 2026!"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.user.displayName") { value("Аналитик") }
        }.andReturn()
        val analystSession = login.request.session as MockHttpSession

        mockMvc.get("/api/v1/users") { with(reuseSession(analystSession)) }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("ACCESS_DENIED") }
        }
        val openApiProfileResponse = mockMvc.get("/api/v1/admin/openapi/profile") {
            with(reuseSession(adminSession))
        }.andExpect {
            status { isOk() }
            jsonPath("$.displayName") { value("DEV") }
        }.andReturn()
        val openApiProfile = json(openApiProfileResponse.response.contentAsString)
            .deepCopy<com.fasterxml.jackson.databind.node.ObjectNode>()
            .apply { remove(listOf("id", "version", "updatedAt")) }
        val openApiUpdate = objectMapper.createObjectNode().apply {
            put("expectedVersion", 1)
            set<JsonNode>("profile", openApiProfile)
        }
        mockMvc.put("/api/v1/admin/openapi/profile") {
            with(reuseSession(analystSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = openApiUpdate.toString()
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("ACCESS_DENIED") }
        }
        mockMvc.get("/api/v1/catalogs") { with(reuseSession(analystSession)) }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(0) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/status", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            status { isForbidden() }
        }
        mockMvc.put("/api/v1/catalogs/{id}/members", catalogId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"analyst","role":"VIEWER"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.username") { value("analyst") }
            jsonPath("$.role") { value("VIEWER") }
        }
        mockMvc.get("/api/v1/users/{userId}/catalog-access", analystId) {
            with(reuseSession(adminSession))
        }.andExpect {
            status { isOk() }
            jsonPath("$[0].catalogId") { value(catalogId) }
            jsonPath("$[0].role") { value("VIEWER") }
            jsonPath("$[0].inherited") { value(false) }
        }
        mockMvc.get("/api/v1/catalogs") { with(reuseSession(analystSession)) }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].catalogId") { value(catalogId) }
            jsonPath("$[0].role") { value("VIEWER") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/status", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            status { isOk() }
            jsonPath("$.role") { value("VIEWER") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/members", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            status { isForbidden() }
        }
        mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            with(reuseSession(analystSession))
            with(csrf())
            file(MockMultipartFile("file", "revision.zip", "application/zip", catalogZip()))
        }.andExpect { status { isForbidden() } }
        mockMvc.put("/api/v1/catalogs/{id}/members", catalogId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"analyst","role":"EDITOR"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.role") { value("EDITOR") }
        }
        mockMvc.multipart("/api/v1/catalogs/{id}/revisions", catalogId) {
            with(reuseSession(analystSession))
            with(csrf())
            file(MockMultipartFile("file", "revision.zip", "application/zip", changedCatalogZip()))
        }.andExpect { status { isCreated() } }
        mockMvc.put("/api/v1/catalogs/{id}/members", catalogId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"analyst","role":"VIEWER"}"""
        }.andExpect { status { isOk() } }
        mockMvc.delete("/api/v1/catalogs/{id}/members/{userId}", catalogId, adminId) {
            with(reuseSession(adminSession))
            with(csrf())
        }.andExpect {
            status { isBadRequest() }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(0) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, adminMapId) {
            with(reuseSession(analystSession))
        }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("SAVED_MAP_NOT_FOUND") }
        }
        mockMvc.delete("/api/v1/catalogs/{id}/saved-maps/{mapId}/members/{userId}", catalogId, adminMapId, adminId) {
            with(reuseSession(adminSession))
            with(csrf())
        }.andExpect { status { isBadRequest() } }
        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}/members", catalogId, adminMapId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"analyst","role":"VIEWER"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.role") { value("VIEWER") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}/members/candidates", catalogId, adminMapId) {
            with(reuseSession(adminSession))
        }.andExpect {
            status { isOk() }
            jsonPath("$[*].username") { value(org.hamcrest.Matchers.containsInAnyOrder("admin", "analyst")) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].currentUserRole") { value("VIEWER") }
            jsonPath("$[0].visibility") { value("PRIVATE") }
        }
        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, adminMapId) {
            with(reuseSession(analystSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = savedMapUpdateRequest("Admin workspace", 1)
        }.andExpect { status { isForbidden() } }
        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}/visibility", catalogId, adminMapId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"visibility":"SHARED","version":1}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.visibility") { value("SHARED") }
            jsonPath("$.version") { value(2) }
        }.andReturn()
        mockMvc.delete("/api/v1/catalogs/{id}/saved-maps/{mapId}/members/{userId}", catalogId, adminMapId, analystId) {
            with(reuseSession(adminSession))
            with(csrf())
        }.andExpect { status { isNoContent() } }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            status { isOk() }
            jsonPath("$[0].currentUserRole") { value("VIEWER") }
            jsonPath("$[0].visibility") { value("SHARED") }
        }
        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}/members", catalogId, adminMapId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"analyst","role":"EDITOR"}"""
        }.andExpect { status { isOk() } }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}/members", catalogId, adminMapId) {
            with(reuseSession(analystSession))
        }.andExpect { status { isForbidden() } }
        val edited = mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}", catalogId, adminMapId) {
            with(reuseSession(analystSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = savedMapUpdateRequest("Совместное изменение", 2)
        }.andExpect {
            status { isOk() }
            jsonPath("$.currentUserRole") { value("EDITOR") }
            jsonPath("$.updatedByName") { value("Аналитик") }
            jsonPath("$.version") { value(3) }
        }.andReturn()
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}/history", catalogId, adminMapId) {
            with(reuseSession(analystSession))
        }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(3) }
            jsonPath("$[0].version") { value(3) }
            jsonPath("$[0].changeType") { value("UPDATED") }
            jsonPath("$[0].actorName") { value("Аналитик") }
            jsonPath("$[2].changeType") { value("CREATED") }
        }
        val notification = mockMvc.get("/api/v1/notifications") { with(reuseSession(adminSession)) }.andExpect {
            status { isOk() }
            jsonPath("$.unreadCount") { value(1) }
            jsonPath("$.items[0].type") { value("MAP_CHANGED") }
            jsonPath("$.items[0].savedMapId") { value(adminMapId) }
        }.andReturn()
        val notificationId = json(notification.response.contentAsString)["items"][0]["id"].asText()
        mockMvc.post("/api/v1/notifications/{notificationId}/read", notificationId) {
            with(reuseSession(adminSession))
            with(csrf())
        }.andExpect { status { isNoContent() } }
        mockMvc.get("/api/v1/notifications") { with(reuseSession(adminSession)) }.andExpect {
            jsonPath("$.unreadCount") { value(0) }
            jsonPath("$.items[0].readAt") { isNotEmpty() }
        }
        val restored = mockMvc.post("/api/v1/catalogs/{id}/saved-maps/{mapId}/restore", catalogId, adminMapId) {
            with(reuseSession(analystSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"sourceVersion":1,"expectedVersion":3}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.name") { value("Admin workspace") }
            jsonPath("$.version") { value(4) }
            jsonPath("$.visibility") { value("SHARED") }
        }.andReturn()
        mockMvc.get("/api/v1/notifications?unreadOnly=true") { with(reuseSession(adminSession)) }.andExpect {
            jsonPath("$.unreadCount") { value(1) }
            jsonPath("$.items.length()") { value(1) }
            jsonPath("$.items[0].type") { value("MAP_RESTORED") }
        }
        mockMvc.post("/api/v1/catalogs/{id}/saved-maps/{mapId}/restore", catalogId, adminMapId) {
            with(reuseSession(analystSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"sourceVersion":1,"expectedVersion":3}"""
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("SAVED_MAP_VERSION_CONFLICT") }
            jsonPath("$.expectedVersion") { value(3) }
            jsonPath("$.actualVersion") { value(4) }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps/{mapId}/activity", catalogId, adminMapId) {
            with(reuseSession(adminSession))
        }.andExpect {
            status { isOk() }
            jsonPath("$[0].action") { value("RESTORED") }
            jsonPath("$[0].details.sourceVersion") { value("1") }
            jsonPath("$[*].action") { value(org.hamcrest.Matchers.hasItem("MEMBER_GRANTED")) }
        }
        mockMvc.put("/api/v1/catalogs/{id}/saved-maps/{mapId}/visibility", catalogId, adminMapId) {
            with(reuseSession(adminSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"visibility":"PRIVATE","version":${json(restored.response.contentAsString)["version"].asLong()}}"""
        }.andExpect { status { isOk() } }
        mockMvc.delete("/api/v1/catalogs/{id}/saved-maps/{mapId}/members/{userId}", catalogId, adminMapId, analystId) {
            with(reuseSession(adminSession))
            with(csrf())
        }.andExpect { status { isNoContent() } }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            jsonPath("$.length()") { value(0) }
        }
        mockMvc.post("/api/v1/catalogs/{id}/saved-maps", catalogId) {
            with(reuseSession(analystSession))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = savedMapRequest("Analyst workspace")
        }.andExpect {
            status { isCreated() }
            jsonPath("$.ownerName") { value("Аналитик") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) { with(reuseSession(analystSession)) }.andExpect {
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].name") { value("Analyst workspace") }
        }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) { with(reuseSession(adminSession)) }.andExpect {
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].name") { value("Admin workspace") }
        }
        mockMvc.delete("/api/v1/catalogs/{id}", catalogId) {
            with(reuseSession(analystSession))
            with(csrf())
        }.andExpect { status { isForbidden() } }

        val outsiderLogin = mockMvc.post("/api/v1/auth/login") {
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","password":"Unrelated secure pass 2026!"}"""
        }.andExpect { status { isOk() } }.andReturn()
        val outsiderSession = outsiderLogin.request.session as MockHttpSession
        mockMvc.put("/api/v1/users/{userId}", outsiderId) {
            with(reuseSession(adminSession)); with(csrf()); contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","displayName":"Внешний администратор","role":"ADMIN","enabled":true}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.role") { value("ADMIN") }
        }
        mockMvc.get("/api/v1/users") { with(reuseSession(outsiderSession)) }.andExpect { status { isOk() } }
        mockMvc.get("/api/v1/users/{userId}/catalog-access", outsiderId) {
            with(reuseSession(adminSession))
        }.andExpect {
            jsonPath("$[0].role") { value("OWNER") }
            jsonPath("$[0].inherited") { value(true) }
        }
        mockMvc.put("/api/v1/users/{userId}", outsiderId) {
            with(reuseSession(adminSession)); with(csrf()); contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","displayName":"Внешний пользователь","role":"USER","enabled":false}"""
        }.andExpect { status { isOk() } }
        mockMvc.get("/api/v1/catalogs") { with(reuseSession(outsiderSession)) }.andExpect { status { isUnauthorized() } }
        mockMvc.put("/api/v1/users/{userId}", outsiderId) {
            with(reuseSession(adminSession)); with(csrf()); contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","displayName":"Внешний пользователь","role":"USER","enabled":true,"password":"Replacement secure pass 2026!"}"""
        }.andExpect { status { isOk() } }
        mockMvc.post("/api/v1/auth/login") {
            with(csrf()); contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","password":"Unrelated secure pass 2026!"}"""
        }.andExpect { status { isUnauthorized() } }
        mockMvc.post("/api/v1/auth/login") {
            with(csrf()); contentType = MediaType.APPLICATION_JSON
            content = """{"username":"outsider","password":"Replacement secure pass 2026!"}"""
        }.andExpect { status { isOk() } }
        mockMvc.delete("/api/v1/users/{userId}", adminId) {
            with(reuseSession(adminSession)); with(csrf())
        }.andExpect { status { isBadRequest() } }
        mockMvc.delete("/api/v1/users/{userId}", outsiderId) {
            with(reuseSession(adminSession)); with(csrf())
        }.andExpect { status { isNoContent() } }
        mockMvc.delete("/api/v1/users/{userId}", analystId) {
            with(reuseSession(adminSession)); with(csrf())
        }.andExpect { status { isNoContent() } }
        mockMvc.get("/api/v1/catalogs/{id}/saved-maps", catalogId) { with(reuseSession(adminSession)) }.andExpect {
            status { isOk() }
            jsonPath("$[*].name") { value(org.hamcrest.Matchers.containsInAnyOrder("Admin workspace", "Analyst workspace")) }
        }
        mockMvc.get("/api/v1/catalogs") { with(reuseSession(analystSession)) }.andExpect { status { isUnauthorized() } }
    }

    private fun adminSetup() =
        """{"username":"admin","displayName":"Администратор","password":"Strong setup pass 2026!"}"""

    private fun savedMapRequest(name: String) = """
        {"name":"$name","state":{"schemaVersion":1,"rootServiceIds":["orders-service"],"depth":1,
        "expandedServiceIds":[],"hiddenServiceIds":[],"protocols":["REST"],"direction":"BOTH",
        "layout":"RADIAL","viewport":{"x":0,"y":0,"zoom":1},"selectedElement":null}}
    """.trimIndent()

    private fun savedMapUpdateRequest(name: String, version: Long) = """
        {"name":"$name","version":$version,"state":{"schemaVersion":1,"rootServiceIds":["orders-service"],"depth":1,
        "expandedServiceIds":[],"hiddenServiceIds":[],"protocols":["REST"],"direction":"BOTH",
        "layout":"RADIAL","viewport":{"x":0,"y":0,"zoom":1},"selectedElement":null}}
    """.trimIndent()

    private fun catalogZip() = zip(
        mapOf(
            "orders-service/config.yaml" to "spring:\n  application:\n    name: orders-service\nintegration:\n  billing-service:\n    base-url: http://billing-service",
            "billing-service/config.yaml" to "spring:\n  application:\n    name: billing-service",
        ),
    )

    private fun changedCatalogZip() = zip(
        mapOf(
            "orders-service/config.yaml" to "spring:\n  application:\n    name: orders-service\nintegration:\n  billing-service:\n    base-url: http://billing-service\n  audit-service:\n    base-url: http://audit-service",
            "billing-service/config.yaml" to "spring:\n  application:\n    name: billing-service",
            "audit-service/config.yaml" to "spring:\n  application:\n    name: audit-service",
        ),
    )

    private fun zip(entries: Map<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output -> entries.forEach { (name, content) ->
            output.putNextEntry(ZipEntry(name)); output.write(content.toByteArray()); output.closeEntry()
        } }
        return bytes.toByteArray()
    }

    private fun json(value: String): JsonNode = objectMapper.readTree(value)

    private fun reuseSession(session: MockHttpSession) = RequestPostProcessor { request ->
        request.setSession(session)
        request
    }

    companion object {
        private val sourceRoot: Path = Files.createTempDirectory("service-map-auth-source-")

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
        }
    }
}
