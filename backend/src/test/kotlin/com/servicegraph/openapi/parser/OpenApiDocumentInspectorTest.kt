package com.servicegraph.openapi.parser

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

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
}
