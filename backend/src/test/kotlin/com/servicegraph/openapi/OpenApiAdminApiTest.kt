package com.servicegraph.openapi

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.springframework.test.annotation.DirtiesContext

@SpringBootTest(
    properties = [
        "service-map.persistence=file",
        "service-map.security.enabled=false",
        "service-map.data-dir=./build/test-openapi-admin",
    ],
)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class OpenApiAdminApiTest {
    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper

    @Test
    fun `profile preview routing update and optimistic conflict work`() {
        val initial = mockMvc.get("/api/v1/admin/openapi/profile")
            .andExpect {
                status { isOk() }
                jsonPath("$.id") { value("dev") }
                jsonPath("$.version") { value(1) }
            }.andReturn().response.contentAsString
        val profile = objectMapper.readTree(initial)

        mockMvc.post("/api/v1/admin/openapi/preview") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"serviceId":"CH-order-service"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.matchedRule") { value("PREFIX") }
            jsonPath("$.urls[0].sourceId") { value("individual-host") }
            jsonPath("$.urls[0].url") { value("http://CH-order-service.dev.company.local/CH-order-service/v3/api-docs") }
            jsonPath("$.urls[1].sourceId") { value("common-gateway") }
        }

        mockMvc.post("/api/v1/admin/openapi/preview") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"serviceId":"billing-service"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.matchedRule") { value("DEFAULT") }
            jsonPath("$.urls[0].sourceId") { value("common-gateway") }
        }

        val update = objectMapper.createObjectNode().apply {
            put("expectedVersion", profile["version"].asLong())
            set<com.fasterxml.jackson.databind.JsonNode>("profile", profile.deepCopy<com.fasterxml.jackson.databind.node.ObjectNode>().apply {
                remove(listOf("id", "version", "updatedAt"))
                put("prefixMatch", "core-")
                putArray("allowedHosts").add("api.dev.company.local").add("*.dev.company.local")
                (withArray("sources")[0] as com.fasterxml.jackson.databind.node.ObjectNode)
                    .put("urlTemplate", "https://api.dev.company.local/{serviceId}/v3/api-docs")
                withArray("sources").addObject()
                    .put("id", "custom-docs")
                    .put("displayName", "Дополнительный URL")
                    .put("kind", "CUSTOM")
                    .put("urlTemplate", "https://api.dev.company.local/docs/{serviceId}/openapi.json")
                    .put("enabled", true)
                withArray("routing").addObject().put("group", "PREFIX").put("sourceId", "custom-docs").put("priority", 3)
                withArray("routing").addObject().put("group", "DEFAULT").put("sourceId", "custom-docs").put("priority", 3)
            })
        }
        mockMvc.put("/api/v1/admin/openapi/profile") {
            contentType = MediaType.APPLICATION_JSON
            content = update.toString()
        }.andExpect {
            status { isOk() }
            jsonPath("$.version") { value(2) }
            jsonPath("$.prefixMatch") { value("core-") }
            jsonPath("$.sources[2].kind") { value("CUSTOM") }
        }

        mockMvc.post("/api/v1/admin/openapi/preview") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"serviceId":"billing-service"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.urls[2].sourceId") { value("custom-docs") }
            jsonPath("$.urls[2].url") { value("https://api.dev.company.local/docs/billing-service/openapi.json") }
        }

        mockMvc.put("/api/v1/admin/openapi/profile") {
            contentType = MediaType.APPLICATION_JSON
            content = update.toString()
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("OPENAPI_PROFILE_VERSION_CONFLICT") }
            jsonPath("$.actualVersion") { value(2) }
        }
    }

    @Test
    fun `draft preview rejects hosts outside allowlist`() {
        val profile = objectMapper.readTree(
            mockMvc.get("/api/v1/admin/openapi/profile").andReturn().response.contentAsString,
        ).deepCopy<com.fasterxml.jackson.databind.node.ObjectNode>().apply {
            remove(listOf("id", "version", "updatedAt"))
            (withArray("sources")[0] as com.fasterxml.jackson.databind.node.ObjectNode)
                .put("urlTemplate", "http://127.0.0.1/{serviceId}/v3/api-docs")
        }
        val body = objectMapper.createObjectNode().apply {
            put("serviceId", "order-service")
            set<com.fasterxml.jackson.databind.JsonNode>("profile", profile)
        }
        mockMvc.post("/api/v1/admin/openapi/preview") {
            contentType = MediaType.APPLICATION_JSON
            content = body.toString()
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
    }
}
