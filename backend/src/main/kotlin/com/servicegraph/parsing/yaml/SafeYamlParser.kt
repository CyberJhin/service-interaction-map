package com.servicegraph.parsing.yaml

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import java.nio.file.Files
import java.nio.file.Path

class SafeYamlParser(
    private val maxYamlBytes: Long = 5L * 1024 * 1024,
) {
    private val mapper = ObjectMapper(
        YAMLFactory.builder()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .build(),
    ).registerKotlinModule().apply {
        factory.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
    }

    fun parse(path: Path): JsonNode {
        require(Files.isRegularFile(path)) { "YAML path is not a regular file: $path" }
        val size = Files.size(path)
        require(size <= maxYamlBytes) { "YAML file exceeds $maxYamlBytes bytes: $path" }
        Files.newInputStream(path).use { input ->
            return mapper.readTree(input) ?: mapper.createObjectNode()
        }
    }
}
