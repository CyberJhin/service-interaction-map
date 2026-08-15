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
import io.swagger.parser.OpenAPIParser
import io.swagger.v3.core.util.Json
import io.swagger.v3.parser.core.models.ParseOptions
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
        val services = (before.keys + after.keys).sorted().map { serviceId ->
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
    ): OpenApiServiceContractDiff {
        val before = load(beforeDocument)
        val after = load(afterDocument)
        if (before is SnapshotState.Failed || after is SnapshotState.Failed) {
            return OpenApiServiceContractDiff(
                serviceId = serviceId,
                beforeDocument = beforeDocument?.metadata(),
                afterDocument = afterDocument?.metadata(),
                changes = listOf(snapshotFailure(before, after)),
            )
        }
        before as SnapshotState.Ready
        after as SnapshotState.Ready

        val libraryDiff = runCatching { OpenApiCompare.fromContents(before.canonicalRaw, after.canonicalRaw) }
        val libraryFailure = libraryDiff.exceptionOrNull()?.let { LIBRARY_FAILURE }
        val changedOpenApi = libraryDiff.getOrNull()
        val operationChanges = elementChanges(
            elementType = "OPERATION",
            before = operations(before.sourceTree),
            after = operations(after.sourceTree),
        ) { key, status -> operationCompatibility(key, status, changedOpenApi, libraryFailure) }
        val schemaChanges = elementChanges(
            elementType = "SCHEMA",
            before = schemas(before.sourceTree),
            after = schemas(after.sourceTree),
        ) { key, status -> schemaCompatibility(key, status, before.canonicalTree, after.canonicalTree, libraryFailure) }
        val changes = operationChanges + schemaChanges
        val visibleChanges = if (libraryFailure != null && changes.isEmpty()) {
            listOf(unknownElement("DOCUMENT", "OpenAPI document", libraryFailure))
        } else changes
        return OpenApiServiceContractDiff(
            serviceId = serviceId,
            beforeDocument = beforeDocument?.metadata(),
            afterDocument = afterDocument?.metadata(),
            changes = visibleChanges,
        )
    }

    private fun load(document: OpenApiDocument?): SnapshotState {
        if (document == null) return SnapshotState.Failed(null, SNAPSHOT_MISSING)
        val raw = runCatching { storage.read(document.storageKey).toString(Charsets.UTF_8) }
            .getOrElse { return SnapshotState.Failed(document, SNAPSHOT_UNREADABLE) }
        val sourceTree = runCatching { readTree(raw) }
            .getOrElse { return SnapshotState.Failed(document, SNAPSHOT_MALFORMED) }
        if (!sourceTree.isObject) return SnapshotState.Failed(document, SNAPSHOT_MALFORMED)

        val swaggerVersion = sourceTree.path("swagger").asText()
        val openApiVersion = sourceTree.path("openapi").asText()
        if (swaggerVersion == "2.0") {
            val converted = runCatching {
                val options = ParseOptions().apply { isResolve = false }
                OpenAPIParser().readContents(raw, null, options)
            }.getOrElse { return SnapshotState.Failed(document, SWAGGER_CONVERSION_FAILED) }
            if (converted.openAPI == null || !converted.messages.isNullOrEmpty()) {
                return SnapshotState.Failed(document, SWAGGER_CONVERSION_FAILED)
            }
            val canonicalRaw = runCatching { Json.mapper().writeValueAsString(converted.openAPI) }
                .getOrElse { return SnapshotState.Failed(document, SWAGGER_CONVERSION_FAILED) }
            val canonicalTree = runCatching { mapper.readTree(canonicalRaw) }
                .getOrElse { return SnapshotState.Failed(document, SWAGGER_CONVERSION_FAILED) }
            return SnapshotState.Ready(document, sourceTree, canonicalTree, canonicalRaw)
        }
        if (!openApiVersion.startsWith("3.")) return SnapshotState.Failed(document, SNAPSHOT_UNSUPPORTED)
        return SnapshotState.Ready(document, sourceTree, sourceTree, raw)
    }

    private fun snapshotFailure(before: SnapshotState, after: SnapshotState): ContractElementChange {
        val reason = listOfNotNull(
            (before as? SnapshotState.Failed)?.reason,
            (after as? SnapshotState.Failed)?.reason,
        ).distinct().joinToString("; ")
        return unknownElement("SNAPSHOT", "Stored OpenAPI snapshot", reason)
    }

    private fun unknownElement(elementType: String, key: String, reason: String) = ContractElementChange(
        elementType = elementType,
        key = key,
        status = IntegrationChangeStatus.MODIFIED,
        breaking = false,
        compatibility = ContractCompatibility.UNKNOWN,
        classificationReason = reason,
        fieldChanges = listOf(
            ContractFieldChange(
                pointer = "/",
                beforeValue = null,
                afterValue = null,
                breaking = false,
                compatibility = ContractCompatibility.UNKNOWN,
                classificationReason = reason,
            ),
        ),
    )

    private fun elementChanges(
        elementType: String,
        before: Map<String, ElementView>,
        after: Map<String, ElementView>,
        classification: (String, IntegrationChangeStatus) -> Classification,
    ): List<ContractElementChange> = (before.keys + after.keys).sorted().mapNotNull { key ->
        val old = before[key]
        val new = after[key]
        val status = when {
            old == null -> IntegrationChangeStatus.ADDED
            new == null -> IntegrationChangeStatus.REMOVED
            old.node != new.node -> IntegrationChangeStatus.MODIFIED
            else -> return@mapNotNull null
        }
        val result = classification(key, status)
        val fields = mutableListOf<ContractFieldChange>()
        if (old != null && new != null) walk("", old, new, old.node, new.node, fields, result)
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
        if (diff == null) return unknown(failure ?: LIBRARY_FAILURE)
        val endpointKey: (String, String) -> String = { method, path -> "${method.uppercase()} $path" }
        return when (status) {
            IntegrationChangeStatus.ADDED -> diff.newEndpoints
                .firstOrNull { endpointKey(it.method.name, it.pathUrl) == key }
                ?.let { compatible("openapi-diff: new endpoint") }
                ?: unknown("openapi-diff could not classify the added endpoint")
            IntegrationChangeStatus.REMOVED -> diff.missingEndpoints
                .firstOrNull { endpointKey(it.method.name, it.pathUrl) == key }
                ?.let { breaking("openapi-diff: missing endpoint") }
                ?: unknown("openapi-diff could not classify the removed endpoint")
            IntegrationChangeStatus.MODIFIED -> diff.changedOperations
                .firstOrNull { endpointKey(it.httpMethod.name, it.pathUrl) == key }
                ?.isChanged()?.toClassification()
                ?: unknown("openapi-diff could not classify the changed operation")
            IntegrationChangeStatus.UNCHANGED -> compatible("No contract change")
        }
    }

    private fun schemaCompatibility(
        key: String,
        status: IntegrationChangeStatus,
        before: JsonNode,
        after: JsonNode,
        priorFailure: String?,
    ): Classification {
        if (priorFailure != null) return unknown(priorFailure)
        return runCatching {
            val oldIsolated = isolateSchema(before, after, key, useAfter = false)
            val newIsolated = isolateSchema(before, after, key, useAfter = true)
            OpenApiCompare.fromContents(mapper.writeValueAsString(oldIsolated), mapper.writeValueAsString(newIsolated))
                .isChanged().toClassification()
        }.getOrElse { unknown(LIBRARY_FAILURE) }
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
        operation.putObject("responses").putObject("200").put("description", "Compatibility probe")
        base.set<ObjectNode>("paths", paths)
        val components = base.withObject("/components")
        val isolatedSchemas = mapper.createObjectNode()
        val allNames = (canonicalSchemas(before).keys + canonicalSchemas(after).keys).sorted()
        allNames.forEach { name ->
            val node = if (name == key) {
                if (useAfter) canonicalSchemas(after)[name] else canonicalSchemas(before)[name]
            } else canonicalSchemas(before)[name] ?: canonicalSchemas(after)[name]
            if (node != null) isolatedSchemas.set<JsonNode>(name, node)
        }
        components.set<ObjectNode>("schemas", isolatedSchemas)
        return base
    }

    private fun walk(
        pointer: String,
        beforeView: ElementView,
        afterView: ElementView,
        before: JsonNode,
        after: JsonNode,
        changes: MutableList<ContractFieldChange>,
        elementClassification: Classification,
    ) {
        if (before == after) return
        if (before.isObject && after.isObject) {
            (before.fieldNames().asSequence().toSet() + after.fieldNames().asSequence().toSet()).sorted()
                .forEach { name ->
                    walk("$pointer/${escape(name)}", beforeView, afterView, before.path(name), after.path(name), changes, elementClassification)
                }
            return
        }
        if ((before.isArray || before.isMissingNode) && (after.isArray || after.isMissingNode)) {
            (0 until maxOf(before.size(), after.size())).forEach { index ->
                walk("$pointer/$index", beforeView, afterView, before.path(index), after.path(index), changes, elementClassification)
            }
            return
        }
        val evidencePointer = when {
            before.isMissingNode -> afterView.resolve(pointer)
            after.isMissingNode -> beforeView.resolve(pointer)
            else -> afterView.resolve(pointer)
        }
        changes += ContractFieldChange(
            pointer = evidencePointer,
            beforeValue = before.takeUnless(JsonNode::isMissingNode),
            afterValue = after.takeUnless(JsonNode::isMissingNode),
            breaking = elementClassification.compatibility == ContractCompatibility.BREAKING,
            compatibility = elementClassification.compatibility,
            classificationReason = elementClassification.reason,
        )
    }

    private fun operations(root: JsonNode): Map<String, ElementView> = buildMap {
        root.path("paths").fields().forEach { (path, pathItem) ->
            val pathParameters = parameters(root, pathItem.path("parameters"), "/paths/${escape(path)}/parameters")
            pathItem.fields().forEach { (method, operation) ->
                if (method.lowercase() !in HTTP_METHODS || !operation.isObject) return@forEach
                val operationParameters = parameters(
                    root,
                    operation.path("parameters"),
                    "/paths/${escape(path)}/${escape(method)}/parameters",
                )
                val effective = linkedMapOf<String, LocatedParameter>()
                pathParameters.forEach { effective[it.identity] = it }
                operationParameters.forEach { effective[it.identity] = it }
                val projected = operation.deepCopy<ObjectNode>()
                if (effective.isNotEmpty() || operation.has("parameters") || pathItem.has("parameters")) {
                    val array = mapper.createArrayNode()
                    effective.values.forEach { array.add(it.node) }
                    projected.set<JsonNode>("parameters", array)
                }
                put(
                    "${method.uppercase()} $path",
                    ElementView(
                        node = projected,
                        pointerBase = "/paths/${escape(path)}/${escape(method)}",
                        parameterPointers = effective.values.map(LocatedParameter::pointer),
                    ),
                )
            }
        }
    }

    private fun parameters(root: JsonNode, node: JsonNode, pointerBase: String): List<LocatedParameter> =
        if (!node.isArray) emptyList() else node.mapIndexed { index, parameter ->
            val reference = parameter.path("\$ref").asText()
            val resolved = reference.takeIf { it.startsWith("#/") }
                ?.let { root.at(it.removePrefix("#")) }
                ?.takeUnless(JsonNode::isMissingNode)
                ?: parameter
            val name = resolved.path("name").asText()
            val location = resolved.path("in").asText()
            val identity = if (name.isNotBlank() && location.isNotBlank()) "$name|$location" else "ref:$reference"
            LocatedParameter(identity, parameter, "$pointerBase/$index")
        }

    private fun schemas(root: JsonNode): Map<String, ElementView> {
        val swagger2 = root.path("swagger").asText() == "2.0"
        val container = if (swagger2) root.path("definitions") else root.path("components").path("schemas")
        val base = if (swagger2) "/definitions" else "/components/schemas"
        return container.fields().asSequence().associate { (name, node) ->
            name to ElementView(node, "$base/${escape(name)}")
        }
    }

    private fun canonicalSchemas(root: JsonNode): Map<String, JsonNode> =
        root.path("components").path("schemas").fields().asSequence().associate { it.key to it.value }

    private fun readTree(raw: String): JsonNode = runCatching { mapper.readTree(raw) }
        .recoverCatching { yamlMapper.readTree(raw) }
        .getOrThrow()

    private fun OpenApiDocument.metadata() = OpenApiDocumentMetadata(
        hash, specificationVersion, originalContentType, compressedSizeBytes, uncompressedSizeBytes,
    )

    private fun DiffResult.toClassification(): Classification = when (this) {
        DiffResult.INCOMPATIBLE -> breaking("openapi-diff 2.1.7: INCOMPATIBLE")
        DiffResult.UNKNOWN -> unknown("openapi-diff 2.1.7: UNKNOWN")
        else -> compatible("openapi-diff 2.1.7: $name")
    }

    private fun unavailable(from: String?, to: String?) = OpenApiRevisionDiff(
        false,
        "Для полного contract diff нужны завершённые OpenAPI-снимки обеих версий.",
        from,
        to,
        emptyList(),
        OpenApiDiffSummary(),
    )

    private fun breaking(reason: String) = Classification(ContractCompatibility.BREAKING, reason)
    private fun compatible(reason: String) = Classification(ContractCompatibility.COMPATIBLE, reason)
    private fun unknown(reason: String) = Classification(ContractCompatibility.UNKNOWN, reason)
    private fun escape(value: String) = value.replace("~", "~0").replace("/", "~1")

    private sealed interface SnapshotState {
        data class Ready(
            val document: OpenApiDocument,
            val sourceTree: JsonNode,
            val canonicalTree: JsonNode,
            val canonicalRaw: String,
        ) : SnapshotState

        data class Failed(val document: OpenApiDocument?, val reason: String) : SnapshotState
    }

    private data class ElementView(
        val node: JsonNode,
        val pointerBase: String,
        val parameterPointers: List<String> = emptyList(),
    ) {
        fun resolve(relativePointer: String): String {
            val match = PARAMETER_POINTER.matchEntire(relativePointer)
            if (match != null) {
                val index = match.groupValues[1].toIntOrNull()
                val suffix = match.groupValues[2]
                if (index != null && index in parameterPointers.indices) return parameterPointers[index] + suffix
            }
            return pointerBase + relativePointer
        }

        private companion object {
            val PARAMETER_POINTER = Regex("^/parameters/(\\d+)(.*)$")
        }
    }

    private data class LocatedParameter(val identity: String, val node: JsonNode, val pointer: String)
    private data class Classification(val compatibility: ContractCompatibility, val reason: String)

    private companion object {
        val HTTP_METHODS = setOf("get", "put", "post", "delete", "options", "head", "patch", "trace")
        const val SNAPSHOT_MISSING = "OpenAPI snapshot is missing for one of the compared revisions"
        const val SNAPSHOT_UNREADABLE = "Stored OpenAPI snapshot cannot be read safely"
        const val SNAPSHOT_MALFORMED = "Stored OpenAPI snapshot is not valid JSON or YAML"
        const val SNAPSHOT_UNSUPPORTED = "Stored snapshot has an unsupported OpenAPI version"
        const val SWAGGER_CONVERSION_FAILED = "Swagger 2.0 snapshot could not be normalized completely"
        const val LIBRARY_FAILURE = "openapi-diff could not classify the stored snapshots safely"
    }
}
