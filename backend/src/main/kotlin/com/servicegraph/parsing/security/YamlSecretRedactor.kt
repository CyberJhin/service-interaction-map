package com.servicegraph.parsing.security

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator
import com.fasterxml.jackson.module.kotlin.registerKotlinModule

data class RedactedYaml(
    val content: ByteArray,
    val redactedValues: Int,
    val safelyParsed: Boolean,
)

/**
 * Produces a YAML document that is safe to persist or return to a browser.
 * If malformed YAML cannot be inspected reliably, its complete content is omitted.
 */
class YamlSecretRedactor {
    private val mapper = ObjectMapper(
        YAMLFactory.builder()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .build(),
    ).registerKotlinModule()

    fun redact(content: ByteArray): RedactedYaml = runCatching {
        val root = mapper.readTree(content) ?: mapper.createObjectNode()
        val count = redactNode(root)
        RedactedYaml(mapper.writeValueAsBytes(root), count, true)
    }.getOrElse {
        RedactedYaml(MALFORMED_YAML_PLACEHOLDER.toByteArray(), 0, false)
    }

    private fun redactNode(node: JsonNode): Int = when (node) {
        is ObjectNode -> {
            var count = 0
            val fields = node.fields().asSequence().toList()
            fields.forEach { (name, value) ->
                if (isSensitiveKey(name)) {
                    node.put(name, REDACTED_VALUE)
                    count++
                } else {
                    count += redactNode(value)
                }
            }
            count
        }
        is ArrayNode -> node.sumOf(::redactNode)
        else -> 0
    }

    companion object {
        const val REDACTED_VALUE = "***REDACTED***"
        const val MALFORMED_YAML_PLACEHOLDER =
            "# Content omitted: malformed YAML could not be safely inspected for secrets.\n" +
                "service-map-redaction-error: malformed-yaml\n"

        fun isSensitiveKey(key: String): Boolean {
            val normalized = key.lowercase().filter(Char::isLetterOrDigit)
            return normalized in SENSITIVE_KEYS || SENSITIVE_SUFFIXES.any(normalized::endsWith)
        }

        private val SENSITIVE_KEYS = setOf(
            "password", "passwd", "pwd", "secret", "token", "apikey", "credential",
            "credentials", "privatekey", "clientsecret", "accesstoken", "refreshtoken",
            "authtoken", "bearertoken",
        )
        private val SENSITIVE_SUFFIXES = setOf(
            "password", "passwd", "secret", "apikey", "privatekey", "clientsecret",
            "accesstoken", "refreshtoken", "authtoken", "bearertoken", "credentials",
        )
    }
}
