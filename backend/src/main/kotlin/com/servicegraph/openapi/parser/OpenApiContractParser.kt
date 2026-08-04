package com.servicegraph.openapi.parser

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiSchema
import org.springframework.stereotype.Component
import java.security.MessageDigest

data class ParsedOpenApiContract(
    val inspection: OpenApiInspection,
    val operations: List<OpenApiOperation>,
    val schemas: List<OpenApiSchema>,
)

@Component
class OpenApiContractParser(
    private val inspector: OpenApiDocumentInspector,
    private val objectMapper: ObjectMapper,
) {
    private val methods = setOf("get", "put", "post", "delete", "options", "head", "patch", "trace")

    fun parse(documentHash: String, content: ByteArray): ParsedOpenApiContract {
        val inspection = inspector.inspect(content)
        val root = inspection.document
        val swagger = inspection.specificationVersion == "2.0"
        val operations = root.path("paths").properties().asSequence().flatMap { (path, pathItem) ->
            val commonParameters = pathItem.path("parameters").takeIf(JsonNode::isArray)
            pathItem.properties().asSequence()
                .filter { (method, operation) -> method.lowercase() in methods && operation.isObject }
                .map { (method, operation) ->
                    val parameters = mergeParameters(commonParameters, operation.path("parameters"))
                    OpenApiOperation(
                        id = operationId(documentHash, method, path),
                        documentHash = documentHash,
                        httpMethod = method.uppercase(),
                        path = path,
                        normalizedPath = normalizeOpenApiPath(path),
                        operationId = operation.path("operationId").takeIf(JsonNode::isTextual)?.asText(),
                        summary = operation.path("summary").takeIf(JsonNode::isTextual)?.asText(),
                        description = operation.path("description").takeIf(JsonNode::isTextual)?.asText(),
                        deprecated = operation.path("deprecated").asBoolean(false),
                        parameters = parameters,
                        requestBody = if (swagger) swaggerRequest(parameters, operation, root) else operation.path("requestBody").takeUnless(JsonNode::isMissingNode),
                        responses = if (swagger) swaggerResponses(operation.path("responses"), operation, root)
                            else operation.path("responses").takeIf(JsonNode::isObject) ?: objectMapper.createObjectNode(),
                    )
                }
        }.toList()
        val schemaRoot = if (swagger) root.path("definitions") else root.path("components").path("schemas")
        val schemas = if (schemaRoot.isObject) {
            schemaRoot.properties().asSequence().map { (name, schema) -> OpenApiSchema(documentHash, name, schema) }.toList()
        } else {
            emptyList()
        }
        return ParsedOpenApiContract(inspection, operations, schemas)
    }

    private fun mergeParameters(common: JsonNode?, operation: JsonNode): JsonNode {
        val result = objectMapper.createArrayNode()
        common?.forEach(result::add)
        if (operation.isArray) operation.forEach(result::add)
        return result
    }

    private fun swaggerRequest(parameters: JsonNode, operation: JsonNode, root: JsonNode): JsonNode? {
        val schema = parameters.firstOrNull {
            it.path("in").asText().equals("body", ignoreCase = true)
        }?.path("schema")?.takeUnless(JsonNode::isMissingNode) ?: return null
        return objectMapper.createObjectNode().also { request ->
            val content = request.putObject("content")
            mediaTypes(operation, root, "consumes").forEach { content.putObject(it).set<JsonNode>("schema", schema) }
        }
    }

    private fun swaggerResponses(responses: JsonNode, operation: JsonNode, root: JsonNode): JsonNode {
        if (!responses.isObject) return objectMapper.createObjectNode()
        val mediaTypes = mediaTypes(operation, root, "produces")
        return objectMapper.createObjectNode().also { result ->
            responses.properties().forEach { (status, response) ->
                val converted = response.deepCopy<com.fasterxml.jackson.databind.node.ObjectNode>()
                response.path("schema").takeUnless(JsonNode::isMissingNode)?.let { schema ->
                    converted.remove("schema")
                    val content = converted.putObject("content")
                    mediaTypes.forEach { content.putObject(it).set<JsonNode>("schema", schema) }
                }
                result.set<JsonNode>(status, converted)
            }
        }
    }

    private fun mediaTypes(operation: JsonNode, root: JsonNode, field: String): List<String> {
        val values = operation.path(field).takeIf(JsonNode::isArray) ?: root.path(field).takeIf(JsonNode::isArray)
        return values?.mapNotNull { it.takeIf(JsonNode::isTextual)?.asText()?.trim()?.takeIf(String::isNotBlank) }
            ?.distinct().orEmpty().ifEmpty { listOf("application/json") }
    }

    private fun operationId(hash: String, method: String, path: String): String {
        val operationHash = MessageDigest.getInstance("SHA-256")
            .digest("${method.uppercase()} $path".toByteArray())
            .joinToString("") { "%02x".format(it) }
        return "operation-${hash.take(12)}-${operationHash.take(24)}"
    }

    companion object {
        fun normalizeOpenApiPath(path: String): String {
            val withoutQuery = path.substringBefore('?').trim().ifBlank { "/" }
            val withLeadingSlash = if (withoutQuery.startsWith('/')) withoutQuery else "/$withoutQuery"
            val normalizedVariables = withLeadingSlash
                .replace(Regex("\\$\\{[^}/]+}"), "{}")
                .replace(Regex("\\{[^}/]+}"), "{}")
                .replace(Regex("/{2,}"), "/")
            return if (normalizedVariables.length > 1) normalizedVariables.removeSuffix("/") else normalizedVariables
        }
    }
}
