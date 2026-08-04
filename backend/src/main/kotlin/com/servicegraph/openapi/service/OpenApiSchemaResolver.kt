package com.servicegraph.openapi.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.dto.OpenApiContentSchemaResponse
import com.servicegraph.openapi.dto.OpenApiResponseSchemaResponse
import org.springframework.stereotype.Component

@Component
class OpenApiSchemaResolver(private val objectMapper: ObjectMapper) {
    fun requestBodies(operation: OpenApiOperation, schemas: List<OpenApiSchema>): List<OpenApiContentSchemaResponse> {
        val request = operation.requestBody ?: return emptyList()
        val content = request.path("content")
        if (content.isObject) return content.properties().asSequence().mapNotNull { (contentType, media) ->
            media.path("schema").takeUnless(JsonNode::isMissingNode)
                ?.let { OpenApiContentSchemaResponse(contentType, resolve(it, schemas)) }
        }.toList()
        val schema = request.path("schema").takeUnless(JsonNode::isMissingNode)
            ?: request.takeIf { it.has("type") || it.has("\$ref") }
        return schema?.let { listOf(OpenApiContentSchemaResponse("application/json", resolve(it, schemas))) }.orEmpty()
    }

    fun responseBodies(operation: OpenApiOperation, schemas: List<OpenApiSchema>): List<OpenApiResponseSchemaResponse> =
        operation.responses.properties().asSequence().flatMap { (status, response) ->
            val content = response.path("content")
            if (content.isObject) {
                content.properties().asSequence().mapNotNull { (contentType, media) ->
                    media.path("schema").takeUnless(JsonNode::isMissingNode)
                        ?.let { OpenApiResponseSchemaResponse(status, contentType, resolve(it, schemas)) }
                }
            } else {
                response.path("schema").takeUnless(JsonNode::isMissingNode)
                    ?.let { sequenceOf(OpenApiResponseSchemaResponse(status, "application/json", resolve(it, schemas))) }
                    ?: emptySequence()
            }
        }.toList()

    fun resolve(node: JsonNode, schemas: List<OpenApiSchema>): JsonNode {
        val byName = schemas.associate { it.name to it.schema }
        return resolveNode(node, byName, linkedSetOf())
    }

    private fun resolveNode(node: JsonNode, schemas: Map<String, JsonNode>, stack: LinkedHashSet<String>): JsonNode = when {
        node.isArray -> objectMapper.createArrayNode().also { array -> node.forEach { array.add(resolveNode(it, schemas, LinkedHashSet(stack))) } }
        node.isObject -> {
            val reference = node.path("\$ref").takeIf(JsonNode::isTextual)?.asText()
            if (reference != null) {
                val name = reference.substringAfterLast('/')
                if (name in stack) objectMapper.createObjectNode().put("\$ref", reference).put("recursive", true)
                else schemas[name]?.let { resolveNode(it, schemas, LinkedHashSet(stack).apply { add(name) }) }
                    ?: node.deepCopy<JsonNode>()
            } else {
                objectMapper.createObjectNode().also { result ->
                    node.properties().forEach { (key, value) -> result.set<JsonNode>(key, resolveNode(value, schemas, LinkedHashSet(stack))) }
                }
            }
        }
        else -> node.deepCopy<JsonNode>()
    }
}
