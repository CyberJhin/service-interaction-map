package com.servicegraph.openapi.parser

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import org.springframework.stereotype.Component

data class OpenApiInspection(
    val specificationVersion: String,
    val operationCount: Int,
    val schemaCount: Int,
    val document: JsonNode,
)

@Component
class OpenApiDocumentInspector(
    private val jsonMapper: ObjectMapper,
) {
    private val yamlMapper = ObjectMapper(YAMLFactory()).findAndRegisterModules()
    private val methods = setOf("get", "put", "post", "delete", "options", "head", "patch", "trace")

    fun inspect(content: ByteArray): OpenApiInspection {
        require(content.isNotEmpty()) { "OpenAPI document is empty" }
        val document = parse(content)
        require(document.isObject) { "OpenAPI document root must be an object" }
        val version = when {
            document.path("openapi").isTextual && document.path("openapi").asText().startsWith("3.") ->
                document.path("openapi").asText()
            document.path("swagger").asText() == "2.0" -> "2.0"
            else -> throw IllegalArgumentException("Only OpenAPI 3.x and Swagger 2.0 documents are supported")
        }
        val paths = document.path("paths")
        require(paths.isObject) { "OpenAPI document must contain an object named paths" }
        val operationCount = paths.properties().asSequence().sumOf { (_, pathItem) ->
            if (!pathItem.isObject) 0 else pathItem.properties().asSequence().count { (name, value) ->
                name.lowercase() in methods && value.isObject
            }
        }
        val schemas = if (version == "2.0") document.path("definitions") else document.path("components").path("schemas")
        val schemaCount = if (schemas.isObject) schemas.size() else 0
        return OpenApiInspection(version, operationCount, schemaCount, document)
    }

    private fun parse(content: ByteArray): JsonNode = runCatching { jsonMapper.readTree(content) }
        .recoverCatching { yamlMapper.readTree(content) }
        .getOrElse { throw IllegalArgumentException("Response is not valid OpenAPI JSON or YAML", it) }
}
