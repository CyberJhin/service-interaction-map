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
        val endpoints = node.properties().asSequence()
            .filter { (name, value) ->
                name != baseUrlKey && value.isValueNode && !value.isNull && looksLikeEndpoint(value.asText())
            }
            .map { (name, value) ->
                EndpointTemplate(
                    propertyName = name,
                    rawValue = value.asText(),
                    source = source(config, "$basePath.$name"),
                )
            }.toList()

        return RawRestIntegration(
            ownerServiceId = ownerId,
            integrationKey = integrationKey,
            baseUrlRaw = node.path(baseUrlKey).asText(),
            endpointTemplates = endpoints,
            source = source(config, "$basePath.$baseUrlKey"),
        )
    }

    private fun looksLikeEndpoint(value: String): Boolean =
        value.startsWith("http://") ||
            value.startsWith("https://") ||
            value.contains("\${integration.") ||
            value.startsWith("/")

    private fun source(config: ParsedServiceConfig, yamlPath: String) = SourceRef(
        serviceId = config.identity.canonicalId,
        relativeFilePath = config.identity.sourceFile,
        yamlPath = yamlPath,
    )
}
