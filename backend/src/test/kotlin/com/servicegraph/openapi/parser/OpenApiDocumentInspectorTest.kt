package com.servicegraph.openapi.parser

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Files
import java.nio.file.Path

class OpenApiDocumentInspectorTest {
    private val inspector = OpenApiDocumentInspector(ObjectMapper().findAndRegisterModules())

    @Test
    fun `inspects OpenAPI 3 JSON operations and schemas`() {
        val result = inspector.inspect(
            """
            {
              "openapi":"3.0.1",
              "paths":{
                "/orders/{id}":{"get":{"responses":{"200":{"description":"ok"}}},"parameters":[]},
                "/orders":{"post":{"responses":{"201":{"description":"created"}}}}
              },
              "components":{"schemas":{"OrderDto":{"type":"object"},"ErrorDto":{"type":"object"}}}
            }
            """.trimIndent().toByteArray(),
        )
        check(result.specificationVersion == "3.0.1")
        check(result.operationCount == 2)
        check(result.schemaCount == 2)
    }

    @Test
    fun `inspects Swagger 2 YAML`() {
        val result = inspector.inspect(
            """
            swagger: "2.0"
            paths:
              /billing:
                get:
                  responses:
                    "200":
                      description: ok
            definitions:
              BillingDto:
                type: object
            """.trimIndent().toByteArray(),
        )
        check(result.specificationVersion == "2.0")
        check(result.operationCount == 1)
        check(result.schemaCount == 1)
    }

    @Test
    fun `rejects JSON that is not an OpenAPI document`() {
        assertThrows<IllegalArgumentException> {
            inspector.inspect("""{"status":"ok"}""".toByteArray())
        }
    }

    @Test
    fun `contract parser extracts OpenAPI request responses parameters and composed schemas`() {
        val mapper = ObjectMapper().findAndRegisterModules()
        val parser = OpenApiContractParser(inspector, mapper)
        val parsed = parser.parse("a".repeat(64), """{
          "openapi":"3.1.0",
          "paths":{"/orders/{id}":{"parameters":[{"name":"id","in":"path","required":true,"schema":{"type":"string"}}],"post":{
            "operationId":"updateOrder","summary":"Update","requestBody":{"content":{"application/json":{"schema":{"${'$'}ref":"#/components/schemas/UpdateOrder"}}}},
            "responses":{"200":{"content":{"application/json":{"schema":{"type":"array","items":{"${'$'}ref":"#/components/schemas/Order"}}}}}}}}},
          "components":{"schemas":{"UpdateOrder":{"oneOf":[{"type":"object"},{"type":"null"}]},"Order":{"allOf":[{"type":"object"}]}}}
        }""".toByteArray())
        val operation = parsed.operations.single()
        check(operation.httpMethod == "POST")
        check(operation.normalizedPath == "/orders/{}")
        check(operation.parameters.size() == 1)
        check(operation.requestBody?.path("content")?.isObject == true)
        check(parsed.schemas.map { it.name }.toSet() == setOf("UpdateOrder", "Order"))
    }

    @Test
    fun `contract parser converts Swagger body and definitions`() {
        val mapper = ObjectMapper().findAndRegisterModules()
        val parser = OpenApiContractParser(inspector, mapper)
        val parsed = parser.parse("b".repeat(64), """
          swagger: "2.0"
          consumes:
            - application/xml
          produces:
            - application/json
            - application/problem+json
          paths:
            /billing:
              post:
                parameters:
                  - in: body
                    name: request
                    schema:
                      ${'$'}ref: '#/definitions/BillingRequest'
                responses:
                  '200':
                    schema:
                      ${'$'}ref: '#/definitions/BillingResponse'
          definitions:
            BillingRequest:
              type: object
            BillingResponse:
              type: object
        """.trimIndent().toByteArray())
        val operation = parsed.operations.single()
        check(operation.requestBody?.path("content")?.path("application/xml")?.path("schema")?.path("${'$'}ref")?.asText() == "#/definitions/BillingRequest")
        check(operation.responses.path("200").path("content").fieldNames().asSequence().toSet() == setOf("application/json", "application/problem+json"))
        check(parsed.schemas.size == 2)
    }

    @Test
    fun `parses both checkout demo OpenAPI snapshots`() {
        val mapper = ObjectMapper().findAndRegisterModules()
        val parser = OpenApiContractParser(inspector, mapper)
        val fixtures = Path.of("../fixtures/integration-change-review/demo-package")

        val before = parser.parse("c".repeat(64), Files.readAllBytes(fixtures.resolve("checkout-service-openapi-v1.yaml")))
        val after = parser.parse("d".repeat(64), Files.readAllBytes(fixtures.resolve("checkout-service-openapi-v2.yaml")))

        check(before.inspection.specificationVersion == "3.0.3")
        check(after.inspection.specificationVersion == "3.0.3")
        check(before.operations.size == 2)
        check(after.operations.size == 3)
        check(before.schemas.map { it.name }.toSet() == setOf("CheckoutRequest", "LineItem", "CheckoutResponse", "ErrorResponse"))
        check(after.schemas.map { it.name }.toSet() == setOf("CheckoutRequest", "LineItem", "CheckoutResponse", "OrderEvent", "ErrorResponse"))
    }
}
