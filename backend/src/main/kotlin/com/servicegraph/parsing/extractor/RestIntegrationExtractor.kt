package com.servicegraph.parsing.extractor

import com.fasterxml.jackson.databind.JsonNode
import com.servicegraph.parsing.model.EndpointTemplate
import com.servicegraph.parsing.model.ParsedServiceConfig
import com.servicegraph.parsing.model.RawRestIntegration
import com.servicegraph.parsing.model.SourceRef

class RestIntegrationExtractor(
    private val allowUrlFallback: Boolean = false,
) {
    fun extract(config: ParsedServiceConfig): List<RawRestIntegration> {
        val integrationRoot = config.tree.path("integration")
        if (!integrationRoot.isObject) return emptyList()

        return integrationRoot.properties().asSequence().mapNotNull { (integrationKey, node) ->
            extractOne(config, integrationKey, node)
        }.toList()
    }

    private fun extractOne(
        config: ParsedServiceConfig,
        integrationKey: String,
        node: JsonNode,
    ): RawRestIntegration? {
        if (!node.isObject) return null
        val baseUrlKey = sequenceOf("base-url", "baseUrl")
            .plus(if (allowUrlFallback) sequenceOf("url") else emptySequence())
            .firstOrNull { node.path(it).isValueNode && !node.path(it).isNull }
            ?: return null
        val ownerId = config.identity.canonicalId
        val basePath = "integration.$integrationKey"
        val endpoints = collectEndpoints(config, node, basePath, baseUrlKey)

        return RawRestIntegration(
            ownerServiceId = ownerId,
            integrationKey = integrationKey,
            baseUrlRaw = node.path(baseUrlKey).asText(),
            endpointTemplates = endpoints,
            source = source(config, "$basePath.$baseUrlKey"),
        )
    }

    private fun collectEndpoints(
        config: ParsedServiceConfig,
        root: JsonNode,
        basePath: String,
        rootBaseUrlKey: String,
    ): List<EndpointTemplate> {
        val scalarValues = linkedMapOf<String, String>()
        fun visit(node: JsonNode, relativePath: String) {
            if (!node.isObject) return
            node.properties().forEach { (name, value) ->
                val propertyPath = relativePath.takeIf(String::isNotEmpty)?.let { "$it.$name" } ?: name
                when {
                    value.isObject -> visit(value, propertyPath)
                    value.isValueNode && !value.isNull -> scalarValues[propertyPath] = value.asText()
                }
            }
        }
        visit(root, "")
        val integrationKey = basePath.removePrefix("integration.")
        return scalarValues.mapNotNull { (propertyPath, rawValue) ->
            val leafName = propertyPath.substringAfterLast('.')
            if (propertyPath == rootBaseUrlKey || isBaseUrl(leafName) || !looksLikeEndpoint(leafName, rawValue)) return@mapNotNull null
            EndpointTemplate(
                propertyName = propertyPath,
                rawValue = rawValue,
                source = source(config, "$basePath.$propertyPath"),
                resolvedValue = resolveLocalReferences(rawValue, integrationKey, scalarValues),
            )
        }
    }

    private fun resolveLocalReferences(value: String, integrationKey: String, scalarValues: Map<String, String>): String {
        val prefix = "integration.$integrationKey."
        var resolved = value
        repeat(8) {
            var changed = false
            resolved = placeholder.replace(resolved) { match ->
                val reference = match.groupValues[1]
                val replacement = reference.removePrefix(prefix).takeIf { reference.startsWith(prefix) }?.let(scalarValues::get)
                if (replacement != null) {
                    changed = true
                    replacement
                } else match.value
            }
            if (!changed) return resolved
        }
        return resolved
    }

    private fun isBaseUrl(propertyName: String) = propertyName.equals("base-url", true) || propertyName.equals("baseUrl", true)

    private fun looksLikeEndpoint(propertyName: String, value: String): Boolean =
        value.startsWith("http://") ||
            value.startsWith("https://") ||
            value.contains("\${integration.") ||
            value.startsWith("/") ||
            (value.startsWith("\${") && propertyName.lowercase().let { it.endsWith("url") || it.endsWith("uri") })

    companion object {
        private val placeholder = Regex("\\$\\{([^}]+)}")
    }

    private fun source(config: ParsedServiceConfig, yamlPath: String) = SourceRef(
        serviceId = config.identity.canonicalId,
        relativeFilePath = config.identity.sourceFile,
        yamlPath = yamlPath,
        extractor = "RestIntegrationExtractor",
    )
}
