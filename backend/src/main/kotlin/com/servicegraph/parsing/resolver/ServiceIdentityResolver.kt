package com.servicegraph.parsing.resolver

import com.fasterxml.jackson.databind.JsonNode
import com.servicegraph.parsing.model.ServiceIdentity
import java.nio.file.Path

class ServiceIdentityResolver {
    fun resolve(configPath: Path, root: Path, tree: JsonNode): ServiceIdentity {
        val relativePath = root.relativize(configPath)
        val directoryName = if (relativePath.nameCount > 1) {
            relativePath.getName(0).toString()
        } else {
            ""
        }
        val declaredName = tree.at("/spring/application/name")
            .takeUnless(JsonNode::isMissingNode)
            ?.takeIf(JsonNode::isTextual)
            ?.asText()
            ?.trim()
            ?.takeIf(String::isNotEmpty)
        val canonicalId = normalize(directoryName.ifEmpty {
            declaredName ?: configPath.fileName.toString().substringBeforeLast('.')
        })
        return ServiceIdentity(
            canonicalId = canonicalId,
            directoryName = directoryName,
            declaredName = declaredName,
            aliases = setOfNotNull(
                normalize(directoryName).takeIf(String::isNotEmpty),
                declaredName
                    ?.takeUnless(PLACEHOLDER::containsMatchIn)
                    ?.let(::normalize),
            ),
            sourceFile = root.relativize(configPath).toString().replace('\\', '/'),
        )
    }

    fun normalize(value: String): String = value
        .trim()
        .lowercase()
        .replace(Regex("[_\\s]+"), "-")
        .replace(Regex("-+"), "-")
        .trim('-')

    private companion object {
        val PLACEHOLDER = Regex("\\$\\{[^}]+}")
    }
}
