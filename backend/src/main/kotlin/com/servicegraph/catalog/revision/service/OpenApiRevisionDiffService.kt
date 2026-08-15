package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.servicegraph.catalog.revision.dto.ContractCompatibility
import com.servicegraph.catalog.revision.dto.ContractElementChange
import com.servicegraph.catalog.revision.dto.ContractFieldChange
import com.servicegraph.catalog.revision.dto.IntegrationChangeStatus
import com.servicegraph.catalog.revision.dto.OpenApiDiffSummary
import com.servicegraph.catalog.revision.dto.OpenApiDocumentMetadata
import com.servicegraph.catalog.revision.dto.OpenApiRevisionDiff
import com.servicegraph.catalog.revision.dto.OpenApiServiceContractDiff
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import com.servicegraph.openapi.storage.OpenApiDocumentStorage
import org.openapitools.openapidiff.core.OpenApiCompare
import org.openapitools.openapidiff.core.model.ChangedOpenApi
import org.openapitools.openapidiff.core.model.DiffResult
import org.springframework.stereotype.Service

@Service
class OpenApiRevisionDiffService(
    private val repository: OpenApiCollectionRepository,
    private val mapper: ObjectMapper,
    private val storage: OpenApiDocumentStorage,
) {
    private val yamlMapper = ObjectMapper(YAMLFactory())

    fun compare(catalogId: String, fromRevisionId: String, toRevisionId: String): OpenApiRevisionDiff {
        val fromCollection = repository.latestCompleted(catalogId, fromRevisionId)
        val toCollection = repository.latestCompleted(catalogId, toRevisionId)
        if (fromCollection == null || toCollection == null) return unavailable(fromCollection?.id, toCollection?.id)

        val before = repository.serviceResults(fromCollection.id).associateBy { it.serviceId }
        val after = repository.serviceResults(toCollection.id).associateBy { it.serviceId }
        val services = (before.keys + after.keys).sorted().mapNotNull { serviceId ->
            val oldDocument = before[serviceId]?.documentHash?.let(repository::findDocument)
            val newDocument = after[serviceId]?.documentHash?.let(repository::findDocument)
            compareService(serviceId, oldDocument, newDocument)
        }
        val changes = services.flatMap(OpenApiServiceContractDiff::changes)
        return OpenApiRevisionDiff(
            available = true,
            message = null,
            fromCollectionId = fromCollection.id,
            toCollectionId = toCollection.id,
            services = services,
            summary = OpenApiDiffSummary(
                servicesCompared = services.size,
                elementsAdded = changes.count { it.status == IntegrationChangeStatus.ADDED },
                elementsRemoved = changes.count { it.status == IntegrationChangeStatus.REMOVED },
                elementsModified = changes.count { it.status == IntegrationChangeStatus.MODIFIED },
                breakingChanges = changes.count { it.compatibility == ContractCompatibility.BREAKING },
                compatibleChanges = changes.count { it.compatibility == ContractCompatibility.COMPATIBLE },
                unknownChanges = changes.count { it.compatibility == ContractCompatibility.UNKNOWN },
            ),
        )
    }

    private fun compareService(
        serviceId: String,
        beforeDocument: OpenApiDocument?,
        afterDocument: OpenApiDocument?,
    ): OpenApiServiceContractDiff? {
        if (beforeDocument == null && afterDocument == null) return null
        val beforeRaw = beforeDocument?.let(::readRaw)
        val afterRaw = afterDocument?.let(::readRaw)
        val beforeTree = beforeRaw?.let(::readTree)
        val afterTree = afterRaw?.let(::readTree)
        val libraryDiff = if (beforeRaw != null && afterRaw != null) runCatching {
            OpenApiCompare.fromContents(beforeRaw, afterRaw)
        } else null
        val libraryFailure = libraryDiff?.exceptionOrNull()?.message
        val changedOpenApi = libraryDiff?.getOrNull()

        val operationChanges = elementChanges(
            elementType = "OPERATION",
            before = operations(beforeTree),
            after = operations(afterTree),
        ) { key, status -> operationCompatibility(key, status, changedOpenApi, libraryFailure) }
        val schemaChanges = elementChanges(
            elementType = "SCHEMA",
            before = schemas(beforeTree),
            after = schemas(afterTree),
        ) { key, status -> schemaCompatibility(key, status, beforeTree, afterTree, libraryFailure) }

        return OpenApiServiceContractDiff(
            serviceId = serviceId,
            beforeDocument = beforeDocument?.metadata(),
            afterDocument = afterDocument?.metadata(),
            changes = operationChanges + schemaChanges,
        )
    }

    private fun elementChanges(
        elementType: String,
        before: Map<String, JsonNode>,
        after: Map<String, JsonNode>,
        classification: (String, IntegrationChangeStatus) -> Classification,
    ): List<ContractElementChange> = (before.keys + after.keys).sorted().mapNotNull { key ->
        val old = before[key]
        val new = after[key]
        val status = when {
            old == null -> IntegrationChangeStatus.ADDED
            new == null -> IntegrationChangeStatus.REMOVED
            old != new -> IntegrationChangeStatus.MODIFIED
            else -> return@mapNotNull null
        }
        val result = classification(key, status)
        val fields = mutableListOf<ContractFieldChange>()
        if (old != null && new != null) walk("", old, new, fields, result)
        ContractElementChange(
            elementType = elementType,
            key = key,
            status = status,
            breaking = result.compatibility == ContractCompatibility.BREAKING,
            compatibility = result.compatibility,
            classificationReason = result.reason,
            fieldChanges = fields,
        )
    }

    private fun operationCompatibility(
        key: String,
        status: IntegrationChangeStatus,
        diff: ChangedOpenApi?,
        failure: String?,
    ): Classification {
        if (diff == null) return unknown(failure)
        val endpointKey: (String, String) -> String = { method, path -> "${method.uppercase()} $path" }
        return when (status) {
            IntegrationChangeStatus.ADDED -> diff.newEndpoints
                .firstOrNull { endpointKey(it.method.name, it.pathUrl) == key }
                ?.let { compatible("openapi-diff: new endpoint") } ?: unknown("openapi-diff did not expose the added endpoint")
            IntegrationChangeStatus.REMOVED -> diff.missingEndpoints
                .firstOrNull { endpointKey(it.method.name, it.pathUrl) == key }
                ?.let { breaking("openapi-diff: missing endpoint") } ?: unknown("openapi-diff did not expose the removed endpoint")
            IntegrationChangeStatus.MODIFIED -> diff.changedOperations
                .firstOrNull { endpointKey(it.httpMethod.name, it.pathUrl) == key }
                ?.isChanged()?.toClassification() ?: unknown("openapi-diff could not classify the changed operation")
            IntegrationChangeStatus.UNCHANGED -> compatible("No contract change")
        }
    }

    private fun schemaCompatibility(
        key: String,
        status: IntegrationChangeStatus,
        before: JsonNode?,
        after: JsonNode?,
        priorFailure: String?,
    ): Classification {
        if (before == null || after == null) {
            return if (status == IntegrationChangeStatus.ADDED) compatible("openapi-diff: new schema")
            else unknown(priorFailure ?: "Schema exists in only one snapshot and has no operation context")
        }
        return runCatching {
            val oldIsolated = isolateSchema(before, after, key, useAfter = false)
            val newIsolated = isolateSchema(before, after, key, useAfter = true)
            OpenApiCompare.fromContents(mapper.writeValueAsString(oldIsolated), mapper.writeValueAsString(newIsolated))
                .isChanged().toClassification()
        }.getOrElse { unknown(it.message) }
    }

    private fun isolateSchema(before: JsonNode, after: JsonNode, key: String, useAfter: Boolean): ObjectNode {
        val base = (if (useAfter) after else before).deepCopy<ObjectNode>()
        val schemaReference = mapper.createObjectNode().put("\$ref", "#/components/schemas/$key")
        val paths = mapper.createObjectNode()
        val operation = paths.putObject("/__compatibility").putObject("post")
        operation.putObject("requestBody")
            .put("required", true)
            .putObject("content")
            .putObject("application/json")
            .set<JsonNode>("schema", schemaReference)
        val response = operation.putObject("responses").putObject("200")
        response.put("description", "Compatibility probe")
        base.set<ObjectNode>("paths", paths)
        val components = base.withObject("/components")
        val schemas = mapper.createObjectNode()
        val allNames = (schemas(before).keys + schemas(after).keys).sorted()
        allNames.forEach { name ->
            val node = if (name == key) {
                if (useAfter) schemas(after)[name] else schemas(before)[name]
            } else schemas(before)[name] ?: schemas(after)[name]
            if (node != null) schemas.set<JsonNode>(name, node)
        }
        components.set<ObjectNode>("schemas", schemas)
        return base
    }

    private fun walk(
        pointer: String,
        before: JsonNode,
        after: JsonNode,
        changes: MutableList<ContractFieldChange>,
        elementClassification: Classification,
    ) {
        if (before == after) return
        if (before.isObject && after.isObject) {
            (before.fieldNames().asSequence().toSet() + after.fieldNames().asSequence().toSet()).sorted()
                .forEach { name -> walk("$pointer/${escape(name)}", before.path(name), after.path(name), changes, elementClassification) }
            return
        }
        if (before.isArray && after.isArray) {
            (0 until maxOf(before.size(), after.size()))
                .forEach { index -> walk("$pointer/$index", before.path(index), after.path(index), changes, elementClassification) }
            return
        }
        val fieldClassification = if (isMetadata(pointer)) compatible("Metadata-only OpenAPI change") else elementClassification
        changes += ContractFieldChange(
            pointer = pointer.ifEmpty { "/" },
            beforeValue = before.takeUnless(JsonNode::isMissingNode),
            afterValue = after.takeUnless(JsonNode::isMissingNode),
            breaking = fieldClassification.compatibility == ContractCompatibility.BREAKING,
            compatibility = fieldClassification.compatibility,
            classificationReason = fieldClassification.reason,
        )
    }

    private fun operations(root: JsonNode?): Map<String, JsonNode> = buildMap {
        root?.path("paths")?.fields()?.forEach { (path, pathItem) ->
            pathItem.fields().forEach { (method, operation) ->
                if (method.lowercase() in HTTP_METHODS) put("${method.uppercase()} $path", operation)
            }
        }
    }

    private fun schemas(root: JsonNode?): Map<String, JsonNode> =
        root?.path("components")?.path("schemas")?.fields()?.asSequence()?.associate { it.key to it.value }.orEmpty()

    private fun readRaw(document: OpenApiDocument) = storage.read(document.storageKey).toString(Charsets.UTF_8)
    private fun readTree(raw: String): JsonNode = runCatching { mapper.readTree(raw) }.getOrElse { yamlMapper.readTree(raw) }
    private fun OpenApiDocument.metadata() = OpenApiDocumentMetadata(
        hash, specificationVersion, originalContentType, compressedSizeBytes, uncompressedSizeBytes,
    )
    private fun DiffResult.toClassification(): Classification = when (this) {
        DiffResult.INCOMPATIBLE -> breaking("openapi-diff 2.1.7: INCOMPATIBLE")
        DiffResult.UNKNOWN -> unknown("openapi-diff 2.1.7: UNKNOWN")
        else -> compatible("openapi-diff 2.1.7: ${name}")
    }
    private fun unavailable(from: String?, to: String?) = OpenApiRevisionDiff(
        false, "Для полного contract diff нужны завершённые OpenAPI-снимки обеих версий.",
        from, to, emptyList(), OpenApiDiffSummary(),
    )
    private fun isMetadata(pointer: String) = pointer.split('/').any {
        it in setOf("summary", "description", "operationId", "example", "examples") || it.startsWith("x-")
    }
    private fun breaking(reason: String) = Classification(ContractCompatibility.BREAKING, reason)
    private fun compatible(reason: String) = Classification(ContractCompatibility.COMPATIBLE, reason)
    private fun unknown(reason: String?) = Classification(ContractCompatibility.UNKNOWN, reason ?: "openapi-diff failed without details")
    private fun escape(value: String) = value.replace("~", "~0").replace("/", "~1")

    private data class Classification(val compatibility: ContractCompatibility, val reason: String)

    private companion object {
        val HTTP_METHODS = setOf("get", "put", "post", "delete", "options", "head", "patch", "trace")
    }
}
