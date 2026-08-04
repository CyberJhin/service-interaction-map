package com.servicegraph.openapi.service

import com.servicegraph.catalog.graph.model.RestRelationDetail
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiRelationMatch
import com.servicegraph.openapi.model.OpenApiRelationMatchStatus
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.parser.OpenApiContractParser
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import org.springframework.stereotype.Service
import java.net.URI
import java.time.Instant
import java.util.UUID

@Service
class OpenApiRelationMatcher(
    private val repository: OpenApiCollectionRepository,
    private val catalogs: CatalogRepository,
) {
    fun match(collectionId: String): List<OpenApiRelationMatch> {
        val collection = repository.find(collectionId) ?: return emptyList()
        val graph = catalogs.findRevision(collection.catalogId, collection.catalogRevisionId).graph ?: return emptyList()
        val matches = graph.relations.values.flatMap { relation ->
            relation.restDetails.flatMap { detail ->
                val endpoints = detail.endpointTemplates.ifEmpty {
                    listOf(com.servicegraph.parsing.model.EndpointTemplate("base-url", detail.baseUrlRaw, detail.source))
                }
                endpoints.map { endpoint ->
                    val key = restDetailKey(detail, endpoint.propertyName)
                    createMatch(
                        collectionId = collectionId,
                        revisionId = collection.catalogRevisionId,
                        relationId = relation.id,
                        restDetailKey = key,
                        targetServiceId = relation.targetServiceId,
                        baseUrl = detail.baseUrlRaw,
                        rawPath = endpoint.rawValue,
                        pathForMatching = endpoint.resolvedValue ?: endpoint.rawValue,
                    )
                }
            }
        }
        repository.replaceRelationMatches(collectionId, matches)
        return matches
    }

    fun restDetailKey(detail: RestRelationDetail, propertyName: String): String =
        "${detail.source.relativeFilePath}|${detail.source.yamlPath}|$propertyName"

    private fun createMatch(
        collectionId: String,
        revisionId: String,
        relationId: String,
        restDetailKey: String,
        targetServiceId: String,
        baseUrl: String,
        rawPath: String,
        pathForMatching: String = rawPath,
    ): OpenApiRelationMatch {
        val normalized = normalizeRequestPath(baseUrl, pathForMatching)
        val result = repository.serviceResult(collectionId, targetServiceId)
        val operations = result?.documentHash?.takeIf { result.status == OpenApiServiceResultStatus.SUCCESS }
            ?.let(repository::operations).orEmpty()
        val candidates = bestCandidates(normalized, operations)
        val status = when {
            result?.status != OpenApiServiceResultStatus.SUCCESS || result.documentHash == null -> OpenApiRelationMatchStatus.DOCUMENT_UNAVAILABLE
            candidates.isEmpty() -> OpenApiRelationMatchStatus.PATH_NOT_FOUND
            candidates.size == 1 -> OpenApiRelationMatchStatus.MATCHED
            else -> OpenApiRelationMatchStatus.AMBIGUOUS_HTTP_METHOD
        }
        return OpenApiRelationMatch(
            id = "openapi-match-${UUID.randomUUID()}",
            collectionId = collectionId,
            catalogRevisionId = revisionId,
            relationId = relationId,
            restDetailKey = restDetailKey,
            targetServiceId = targetServiceId,
            rawPath = rawPath,
            normalizedPath = normalized,
            status = status,
            candidateOperationIds = candidates.map { it.id },
            selectedOperationId = candidates.singleOrNull()?.id,
            createdAt = Instant.now(),
        )
    }

    internal fun bestCandidates(actualPath: String, operations: List<OpenApiOperation>): List<OpenApiOperation> {
        val scored = operations.mapNotNull { operation ->
            pathScore(actualPath, operation.normalizedPath)?.let { it to operation }
        }
        val bestScore = scored.maxOfOrNull { it.first } ?: return emptyList()
        return scored.filter { it.first == bestScore }.map { it.second }.sortedBy { it.httpMethod }
    }

    private fun pathScore(actualPath: String, documentedPath: String): Int? {
        val actual = segments(actualPath)
        val documented = segments(documentedPath)
        if (documented.size > actual.size) return null
        val offset = actual.size - documented.size
        if (documented.indices.any { index ->
                val expected = documented[index]
                expected != "{}" && actual[offset + index] != "{}" && !expected.equals(actual[offset + index], ignoreCase = true)
            }) return null
        return documented.size * 10 + if (offset == 0) 1 else 0
    }

    private fun segments(path: String): List<String> = path.trim('/').split('/').filter(String::isNotBlank)

    companion object {
        private val placeholder = Regex("\\$\\{[^}]+}")

        fun normalizeRequestPath(baseUrl: String, endpoint: String): String {
            val endpointPath = extractPath(endpoint, preservePathVariables = true)
            val basePath = extractPath(baseUrl, preservePathVariables = false)
            val combined = when {
                endpoint.trim().startsWith("http://", true) || endpoint.trim().startsWith("https://", true) -> endpointPath
                endpoint.contains(placeholder) -> basePath.trimEnd('/') + "/" + endpointPath.trimStart('/')
                endpointPath == basePath -> endpointPath
                else -> basePath.trimEnd('/') + "/" + endpointPath.trimStart('/')
            }
            return OpenApiContractParser.normalizeOpenApiPath(combined.ifBlank { "/" })
        }

        private fun extractPath(value: String, preservePathVariables: Boolean): String {
            val withoutVariables = placeholder.replace(value) { match ->
                val baseReference = match.range.first == 0 && match.value.contains("base", ignoreCase = true)
                if (preservePathVariables && !baseReference) "{}" else ""
            }
            val absolute = runCatching { URI.create(withoutVariables) }.getOrNull()?.takeIf { it.isAbsolute }
            return (absolute?.rawPath ?: withoutVariables.substringBefore('?').substringBefore('#')).ifBlank { "/" }
        }
    }
}
