package com.servicegraph.parsing.extractor

import com.fasterxml.jackson.databind.JsonNode
import com.servicegraph.parsing.model.BindingDirection
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.ParsedServiceConfig
import com.servicegraph.parsing.model.RawMessageBinding
import com.servicegraph.parsing.model.SourceRef

class StreamBindingExtractor {
    fun extract(config: ParsedServiceConfig): List<RawMessageBinding> {
        val stream = config.tree.at("/spring/cloud/stream")
        val bindings = stream.path("bindings")
        if (!bindings.isObject) return emptyList()

        val binderRegistry = binderRegistry(stream.path("binders"))
        val defaultBinder = stream.firstText("defaultBinder", "default-binder")
        val onlyBinder = binderRegistry.entries.singleOrNull()
        val aliases = bindingAliases(config.tree.at("/spring/cloud/function/bindings")) +
            bindingAliases(stream.at("/function/bindings"))
        val inputBindings = stream.bindingNames("inputBindings", "input-bindings")
        val outputBindings = stream.bindingNames("outputBindings", "output-bindings")

        return bindings.properties().asSequence().flatMap { (bindingName, node) ->
            val destinations = node.path("destination").textOrNull()
                ?.split(',')
                ?.map(String::trim)
                ?.filter(String::isNotEmpty)
                ?.distinct()
                .orEmpty()
            if (destinations.isEmpty()) return@flatMap emptySequence()
            val group = node.path("group").textOrNull()
            val (direction, evidence) = inferDirection(
                bindingName = bindingName,
                aliases = aliases,
                group = group,
                inputBindings = inputBindings,
                outputBindings = outputBindings,
            )
            val binderName = node.path("binder").textOrNull()
            val brokerType = inferBrokerType(
                binderName = binderName,
                bindingNode = node,
                defaultBinder = defaultBinder,
                onlyBinder = onlyBinder,
                binderRegistry = binderRegistry,
            )
            destinations.asSequence().map { destination ->
                RawMessageBinding(
                    ownerServiceId = config.identity.canonicalId,
                    bindingName = bindingName,
                    destination = destination,
                    direction = direction,
                    directionEvidence = evidence,
                    binderName = binderName,
                    brokerType = brokerType,
                    group = group,
                    contentType = node.firstText("content-type", "contentType"),
                    metadata = node.properties().asSequence()
                        .filter { it.key !in CORE_FIELDS }
                        .associate { it.key to it.value.deepCopy() },
                    source = SourceRef(
                        serviceId = config.identity.canonicalId,
                        relativeFilePath = config.identity.sourceFile,
                        yamlPath = "spring.cloud.stream.bindings.$bindingName",
                        extractor = "StreamBindingExtractor",
                    ),
                )
            }
        }.toList()
    }

    private fun inferDirection(
        bindingName: String,
        aliases: Map<String, String>,
        group: String?,
        inputBindings: Set<String>,
        outputBindings: Set<String>,
    ): Pair<BindingDirection, List<String>> {
        val functionName = aliases.entries.firstOrNull { it.value == bindingName }?.key ?: bindingName
        return when {
            IN_SUFFIX.containsMatchIn(functionName) ->
                BindingDirection.CONSUMER to listOf("binding name has -in-N suffix")
            OUT_SUFFIX.containsMatchIn(functionName) ->
                BindingDirection.PRODUCER to listOf("binding name has -out-N suffix")
            bindingName in inputBindings || functionName in inputBindings ->
                BindingDirection.CONSUMER to listOf("binding is declared in input-bindings")
            bindingName in outputBindings || functionName in outputBindings ->
                BindingDirection.PRODUCER to listOf("binding is declared in output-bindings")
            group != null ->
                BindingDirection.CONSUMER to listOf("group is present; inferred consumer")
            else -> BindingDirection.UNKNOWN to emptyList()
        }
    }

    private fun inferBrokerType(
        binderName: String?,
        bindingNode: JsonNode,
        defaultBinder: String?,
        onlyBinder: Map.Entry<String, BrokerType>?,
        binderRegistry: Map<String, BrokerType>,
    ): BrokerType {
        binderName?.let { return binderRegistry[it] ?: brokerType(it) }
        if (bindingNode.has("consumer") || bindingNode.has("producer")) {
            val extended = bindingNode.path("consumer").path("binder").textOrNull()
                ?: bindingNode.path("producer").path("binder").textOrNull()
            extended?.let { return binderRegistry[it] ?: brokerType(it) }
        }
        defaultBinder?.let { return binderRegistry[it] ?: brokerType(it) }
        return onlyBinder?.value ?: BrokerType.UNKNOWN
    }

    private fun binderRegistry(node: JsonNode): Map<String, BrokerType> {
        if (!node.isObject) return emptyMap()
        return node.properties().asSequence().associate { (name, config) ->
            name to brokerType(config.path("type").asText(name))
        }
    }

    private fun bindingAliases(node: JsonNode): Map<String, String> {
        if (!node.isObject) return emptyMap()
        return node.properties().asSequence()
            .filter { it.value.isTextual }
            .associate { it.key to it.value.asText() }
    }

    private fun JsonNode.bindingNames(vararg propertyNames: String): Set<String> =
        firstText(*propertyNames)
            ?.split(BINDING_LIST_SEPARATOR)
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toSet()
            .orEmpty()

    private fun JsonNode.firstText(vararg propertyNames: String): String? =
        propertyNames.firstNotNullOfOrNull { path(it).textOrNull() }

    private fun brokerType(value: String): BrokerType = when {
        value.contains("rabbit", ignoreCase = true) -> BrokerType.RABBITMQ
        value.contains("kafka", ignoreCase = true) -> BrokerType.KAFKA
        else -> BrokerType.UNKNOWN
    }

    private fun JsonNode.textOrNull(): String? =
        takeIf { isTextual }?.asText()?.trim()?.takeIf(String::isNotEmpty)

    private companion object {
        val IN_SUFFIX = Regex("-in-\\d+$")
        val OUT_SUFFIX = Regex("-out-\\d+$")
        val BINDING_LIST_SEPARATOR = Regex("[;,]")
        val CORE_FIELDS = setOf(
            "destination",
            "group",
            "binder",
            "content-type",
            "contentType",
        )
    }
}
