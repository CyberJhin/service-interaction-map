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
            before = before.operations,
            after = after.operations,
        ) { key, status -> operationCompatibility(key, status, changedOpenApi, libraryFailure) }
        val schemaChanges = elementChanges(
            elementType = "SCHEMA",
            before = schemas(before.sourceTree),
            after = schemas(after.sourceTree),
        ) { key, status -> schemaCompatibility(key, status, before.canonicalTree, after.canonicalTree, libraryFailure) }
        val operationEvidence = operationChanges.flatMap { change -> change.fieldChanges.map { it.pointer } }.toSet()
        val globalChanges = elementChanges(
            elementType = "GLOBAL",
            before = globals(before.sourceTree),
            after = globals(after.sourceTree),
        ) { _, _ -> unknown(libraryFailure ?: GLOBAL_CHANGE_UNCLASSIFIED) }.filterNot { change ->
            change.key.startsWith("parameter:") && change.fieldChanges.isNotEmpty() &&
                change.fieldChanges.all { it.pointer in operationEvidence }
        }
        val changes = operationChanges + schemaChanges + globalChanges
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
        if (containsRemoteReference(sourceTree)) {
            return SnapshotState.Failed(document, REMOTE_REFERENCE_UNSUPPORTED)
        }
        val operationProjection = operations(sourceTree)
        if (operationProjection.failure != null) {
            return SnapshotState.Failed(document, operationProjection.failure)
        }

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
            return SnapshotState.Ready(document, sourceTree, canonicalTree, canonicalRaw, operationProjection.operations)
        }
        if (!openApiVersion.startsWith("3.")) return SnapshotState.Failed(document, SNAPSHOT_UNSUPPORTED)
        return SnapshotState.Ready(document, sourceTree, sourceTree, raw, operationProjection.operations)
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
            val result = OpenApiCompare.fromContents(
                mapper.writeValueAsString(oldIsolated),
                mapper.writeValueAsString(newIsolated),
            ).isChanged()
            if (result == DiffResult.NO_CHANGES && status == IntegrationChangeStatus.MODIFIED) {
                unknown(SCHEMA_CHANGE_UNCLASSIFIED)
            } else {
                result.toClassification()
            }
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

    private fun operations(root: JsonNode): OperationProjection {
        val issues = mutableListOf<String>()
        val result = buildMap {
            root.path("paths").fields().forEach { (path, pathItem) ->
                val pathParameters = parameters(
                    root,
                    pathItem.path("parameters"),
                    "/paths/${escape(path)}/parameters",
                    issues,
                )
                pathItem.fields().forEach { (method, operation) ->
                    if (method.lowercase() !in HTTP_METHODS || !operation.isObject) return@forEach
                    val operationParameters = parameters(
                        root,
                        operation.path("parameters"),
                        "/paths/${escape(path)}/${escape(method)}/parameters",
                        issues,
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
                            parameterPointers = effective.values.map(LocatedParameter::targetPointer),
                        ),
                    )
                }
            }
        }
        return OperationProjection(result, issues.firstOrNull())
    }

    private fun parameters(
        root: JsonNode,
        node: JsonNode,
        pointerBase: String,
        issues: MutableList<String>,
    ): List<LocatedParameter> {
        if (!node.isArray) return emptyList()
        return node.mapIndexedNotNull { index, parameter ->
            val usagePointer = "$pointerBase/$index"
            when (val resolution = resolveParameter(root, parameter, usagePointer)) {
                is ParameterResolution.Failed -> {
                    issues += resolution.reason
                    null
                }
                is ParameterResolution.Ready -> {
                    val name = resolution.node.path("name").asText()
                    val location = resolution.node.path("in").asText()
                    if (name.isBlank() || location.isBlank()) {
                        issues += PARAMETER_REFERENCE_UNRESOLVED
                        null
                    } else {
                        LocatedParameter(
                            identity = "$name|$location",
                            node = resolution.node,
                            usagePointer = usagePointer,
                            targetPointer = resolution.targetPointer,
                        )
                    }
                }
            }
        }
    }

    private fun resolveParameter(root: JsonNode, parameter: JsonNode, usagePointer: String): ParameterResolution {
        var current = parameter
        var targetPointer = usagePointer
        val visited = mutableSetOf<String>()
        while (current.has("\$ref")) {
            val reference = current.path("\$ref").asText()
            if (!reference.startsWith("#/")) return ParameterResolution.Failed(REMOTE_REFERENCE_UNSUPPORTED)
            val pointer = reference.removePrefix("#")
            if (!visited.add(pointer)) return ParameterResolution.Failed(PARAMETER_REFERENCE_CYCLIC)
            val resolved = root.at(pointer)
            if (resolved.isMissingNode || !resolved.isObject) {
                return ParameterResolution.Failed(PARAMETER_REFERENCE_UNRESOLVED)
            }
            current = resolved
            targetPointer = pointer
        }
        return ParameterResolution.Ready(current, targetPointer)
    }

    private fun containsRemoteReference(node: JsonNode): Boolean = when {
        node.isObject -> node.fields().asSequence().any { (name, value) ->
            (name == "\$ref" && value.isTextual && !value.asText().startsWith("#/")) || containsRemoteReference(value)
        }
        node.isArray -> node.any(::containsRemoteReference)
        else -> false
    }

    private fun globals(root: JsonNode): Map<String, ElementView> = buildMap {
        if (root.has("security")) put("security", ElementView(root.path("security"), "/security"))
        val swagger2 = root.path("swagger").asText() == "2.0"
        if (swagger2) {
            globalContainer(root.path("securityDefinitions"), "securityScheme", "/securityDefinitions", this)
            globalContainer(root.path("parameters"), "parameter", "/parameters", this)
            globalContainer(root.path("responses"), "response", "/responses", this)
        } else {
            val components = root.path("components")
            globalContainer(components.path("securitySchemes"), "securityScheme", "/components/securitySchemes", this)
            globalContainer(components.path("headers"), "header", "/components/headers", this)
            globalContainer(components.path("parameters"), "parameter", "/components/parameters", this)
        }
    }

    private fun globalContainer(
        container: JsonNode,
        kind: String,
        pointerBase: String,
        target: MutableMap<String, ElementView>,
    ) {
        container.fields().forEach { (name, node) ->
            target["$kind:$name"] = ElementView(node, "$pointerBase/${escape(name)}")
        }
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
            val operations: Map<String, ElementView>,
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

    private sealed interface ParameterResolution {
        data class Ready(val node: JsonNode, val targetPointer: String) : ParameterResolution
        data class Failed(val reason: String) : ParameterResolution
    }

    private data class OperationProjection(val operations: Map<String, ElementView>, val failure: String?)
    private data class LocatedParameter(
        val identity: String,
        val node: JsonNode,
        val usagePointer: String,
        val targetPointer: String,
    )
    private data class Classification(val compatibility: ContractCompatibility, val reason: String)

    private companion object {
        val HTTP_METHODS = setOf("get", "put", "post", "delete", "options", "head", "patch", "trace")
        const val SNAPSHOT_MISSING = "OpenAPI snapshot is missing for one of the compared revisions"
        const val SNAPSHOT_UNREADABLE = "Stored OpenAPI snapshot cannot be read safely"
        const val SNAPSHOT_MALFORMED = "Stored OpenAPI snapshot is not valid JSON or YAML"
        const val SNAPSHOT_UNSUPPORTED = "Stored snapshot has an unsupported OpenAPI version"
        const val SWAGGER_CONVERSION_FAILED = "Swagger 2.0 snapshot could not be normalized completely"
        const val LIBRARY_FAILURE = "openapi-diff could not classify the stored snapshots safely"
        const val REMOTE_REFERENCE_UNSUPPORTED = "Remote OpenAPI references are not resolved during integration review"
        const val PARAMETER_REFERENCE_UNRESOLVED = "A local parameter reference cannot be resolved safely"
        const val PARAMETER_REFERENCE_CYCLIC = "A cyclic parameter reference cannot be resolved safely"
        const val GLOBAL_CHANGE_UNCLASSIFIED = "openapi-diff does not expose a dedicated verdict for this global contract change"
        const val SCHEMA_CHANGE_UNCLASSIFIED = "openapi-diff did not expose a semantic verdict for this structural schema change"
    }
}
