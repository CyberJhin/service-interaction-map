package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.TextNode

/**
 * Last-mile protection for release-review values. Raw OpenAPI remains untouched
 * for semantic comparison; only report projections pass through this layer.
 */
class IntegrationReviewValueSanitizer(private val mapper: ObjectMapper) {
    fun sanitize(value: Any?): JsonNode = sanitizeNode(mapper.valueToTree(value))

    fun safeText(value: String): String {
        var result = value
        CREDENTIAL_PATTERNS.forEach { pattern -> result = pattern.replace(result, REDACTED_CREDENTIAL) }
        return result
    }

    private fun sanitizeNode(node: JsonNode, inheritedSensitive: Boolean = false): JsonNode = when {
        inheritedSensitive -> placeholder(node)
        node is ObjectNode -> sanitizeObject(node)
        node is ArrayNode -> mapper.createArrayNode().also { result ->
            node.forEach { result.add(sanitizeNode(it)) }
        }
        node.isTextual -> TextNode.valueOf(safeText(node.asText()))
        else -> node.deepCopy()
    }

    private fun sanitizeObject(node: ObjectNode): ObjectNode {
        val result = mapper.createObjectNode()
        val pointerSensitive = node.path("pointer").takeIf(JsonNode::isTextual)
            ?.asText()?.let(::isSensitivePointer) == true
        node.fields().forEach { (key, value) ->
            val sensitive = isSensitiveSegment(key) ||
                key.lowercase() in VALUE_ONLY_OPENAPI_FIELDS ||
                (pointerSensitive && key in setOf("beforeValue", "afterValue"))
            result.set<JsonNode>(key, sanitizeNode(value, sensitive))
        }
        return result
    }

    private fun isSensitivePointer(pointer: String): Boolean = pointer
        .split('/')
        .filter(String::isNotBlank)
        .map { it.replace("~1", "/").replace("~0", "~") }
        .any { isSensitiveSegment(it) || it.lowercase() in VALUE_ONLY_OPENAPI_FIELDS }

    private fun isSensitiveSegment(value: String): Boolean {
        val normalized = value.lowercase().filter(Char::isLetterOrDigit)
        return normalized in SENSITIVE_KEYS || SENSITIVE_SUFFIXES.any(normalized::endsWith)
    }

    private fun placeholder(node: JsonNode): JsonNode {
        val type = when {
            node.isTextual -> "string"
            node.isNumber -> "number"
            node.isBoolean -> "boolean"
            node.isArray -> "array"
            node.isObject -> "object"
            node.isNull -> "null"
            else -> "value"
        }
        return TextNode.valueOf("[REDACTED $type]")
    }

    companion object {
        const val REDACTED_CREDENTIAL = "[REDACTED CREDENTIAL]"

        private val VALUE_ONLY_OPENAPI_FIELDS = setOf("example", "examples", "default")
        private val SENSITIVE_KEYS = setOf(
            "password", "passwd", "pwd", "secret", "token", "apikey", "authorization",
            "auth", "bearertoken", "credentials", "credential", "cookie", "setcookie",
            "privatekey", "clientsecret", "accesstoken", "refreshtoken", "idtoken",
        )
        private val SENSITIVE_SUFFIXES = setOf(
            "password", "passwd", "secret", "token", "apikey", "authorization",
            "credentials", "credential", "cookie", "privatekey", "clientsecret",
            "accesstoken", "refreshtoken", "idtoken",
        )
        private val CREDENTIAL_PATTERNS = listOf(
            Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/\-=]+"""),
            Regex("""(?i)\bBasic\s+[A-Za-z0-9+/=]+"""),
            Regex("""\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b"""),
            Regex("""(?s)-----BEGIN(?: [A-Z0-9]+)* PRIVATE KEY-----.*?-----END(?: [A-Z0-9]+)* PRIVATE KEY-----"""),
        )
    }
}
