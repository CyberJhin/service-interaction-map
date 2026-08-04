package com.servicegraph.openapi.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.repository.InMemoryOpenApiCollectionRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

class OpenApiRelationMatcherTest {
    private val mapper = ObjectMapper().findAndRegisterModules()
    private val matcher = OpenApiRelationMatcher(InMemoryOpenApiCollectionRepository(), mock(CatalogRepository::class.java))

    @Test
    fun `normalization removes query resolves placeholders and keeps context path`() {
        val normalized = OpenApiRelationMatcher.normalizeRequestPath(
            "https://gateway.dev/billing",
            "\${integration.billing.base-url}/api/orders/\${orderId}?expand=true",
        )
        check(normalized == "/billing/api/orders/{}") { "Unexpected normalized path: $normalized" }
    }

    @Test
    fun `longest suffix path wins and concrete identifier matches OpenAPI variable`() {
        val operations = listOf(
            operation("short", "GET", "/{id}"),
            operation("order", "GET", "/api/orders/{id}"),
        )
        val candidates = matcher.bestCandidates("/billing/api/orders/42", operations)
        check(candidates.single().id == "order")
    }

    @Test
    fun `same documented path with several methods remains explicitly ambiguous`() {
        val candidates = matcher.bestCandidates(
            "/api/orders/42",
            listOf(operation("get", "GET", "/api/orders/{id}"), operation("delete", "DELETE", "/api/orders/{id}")),
        )
        check(candidates.map { it.httpMethod } == listOf("DELETE", "GET"))
    }

    @Test
    fun `schema resolver expands refs nested arrays composition and recursive models`() {
        val schemas = listOf(
            OpenApiSchema("hash", "Order", mapper.readTree("""{
              "type":"object","required":["id"],"properties":{
                "id":{"type":"string","format":"uuid"},
                "items":{"type":"array","items":{"${'$'}ref":"#/components/schemas/Item"}}
              }}""")),
            OpenApiSchema("hash", "Item", mapper.readTree("""{
              "allOf":[{"type":"object","properties":{"status":{"type":"string","enum":["NEW","DONE"]}}},
              {"type":"object","properties":{"parent":{"${'$'}ref":"#/components/schemas/Order"}}}]}
            """)),
        )
        val resolved = OpenApiSchemaResolver(mapper).resolve(mapper.readTree("""{"${'$'}ref":"#/components/schemas/Order"}"""), schemas)
        check(resolved.path("properties").path("items").path("items").path("allOf").isArray)
        check(resolved.toString().contains("\"recursive\":true"))
        check(resolved.toString().contains("NEW"))
    }

    private fun operation(id: String, method: String, path: String) = OpenApiOperation(
        id = id,
        documentHash = "hash",
        httpMethod = method,
        path = path,
        normalizedPath = com.servicegraph.openapi.parser.OpenApiContractParser.normalizeOpenApiPath(path),
        operationId = null,
        summary = null,
        description = null,
        deprecated = false,
        parameters = mapper.createArrayNode(),
        requestBody = null,
        responses = mapper.createObjectNode(),
    )
}
