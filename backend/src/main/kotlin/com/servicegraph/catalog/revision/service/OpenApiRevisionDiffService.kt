package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.MissingNode
import com.servicegraph.catalog.revision.dto.ContractElementChange
import com.servicegraph.catalog.revision.dto.ContractFieldChange
import com.servicegraph.catalog.revision.dto.IntegrationChangeStatus
import com.servicegraph.catalog.revision.dto.OpenApiDiffSummary
import com.servicegraph.catalog.revision.dto.OpenApiDocumentMetadata
import com.servicegraph.catalog.revision.dto.OpenApiRevisionDiff
import com.servicegraph.catalog.revision.dto.OpenApiServiceContractDiff
import com.servicegraph.openapi.model.OpenApiOperation
import com.servicegraph.openapi.model.OpenApiSchema
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import org.springframework.stereotype.Service

@Service
class OpenApiRevisionDiffService(
    private val repository: OpenApiCollectionRepository,
    private val mapper: ObjectMapper,
) {
    fun compare(catalogId: String, fromRevisionId: String, toRevisionId: String): OpenApiRevisionDiff {
        val fromCollection = repository.latestCompleted(catalogId, fromRevisionId)
        val toCollection = repository.latestCompleted(catalogId, toRevisionId)
        if (fromCollection == null || toCollection == null) return OpenApiRevisionDiff(
            available = false,
            message = "Для полного contract diff нужны завершённые OpenAPI-снимки обеих версий.",
            fromCollectionId = fromCollection?.id,
            toCollectionId = toCollection?.id,
            services = emptyList(),
            summary = OpenApiDiffSummary(),
        )
        val fromResults = repository.serviceResults(fromCollection.id).associateBy { it.serviceId }
        val toResults = repository.serviceResults(toCollection.id).associateBy { it.serviceId }
        val services = (fromResults.keys + toResults.keys).sorted().mapNotNull { serviceId ->
            val beforeDocument = fromResults[serviceId]?.documentHash?.let(repository::findDocument)
            val afterDocument = toResults[serviceId]?.documentHash?.let(repository::findDocument)
            if (beforeDocument == null && afterDocument == null) return@mapNotNull null
            val operationChanges = elementChanges(
                "OPERATION",
                beforeDocument?.let { repository.operations(it.hash).associateBy(::operationKey) }.orEmpty(),
                afterDocument?.let { repository.operations(it.hash).associateBy(::operationKey) }.orEmpty(),
            ) { operationNode(it) }
            val schemaChanges = elementChanges(
                "SCHEMA",
                beforeDocument?.let { repository.schemas(it.hash).associateBy(OpenApiSchema::name) }.orEmpty(),
                afterDocument?.let { repository.schemas(it.hash).associateBy(OpenApiSchema::name) }.orEmpty(),
            ) { it.schema }
            OpenApiServiceContractDiff(
                serviceId = serviceId,
                beforeDocument = beforeDocument?.let { OpenApiDocumentMetadata(it.hash, it.specificationVersion, it.originalContentType, it.compressedSizeBytes, it.uncompressedSizeBytes) },
                afterDocument = afterDocument?.let { OpenApiDocumentMetadata(it.hash, it.specificationVersion, it.originalContentType, it.compressedSizeBytes, it.uncompressedSizeBytes) },
                changes = operationChanges + schemaChanges,
            )
        }
        val allChanges = services.flatMap(OpenApiServiceContractDiff::changes)
        return OpenApiRevisionDiff(
            available = true,
            message = null,
            fromCollectionId = fromCollection.id,
            toCollectionId = toCollection.id,
            services = services,
            summary = OpenApiDiffSummary(
                servicesCompared = services.size,
                elementsAdded = allChanges.count { it.status == IntegrationChangeStatus.ADDED },
                elementsRemoved = allChanges.count { it.status == IntegrationChangeStatus.REMOVED },
                elementsModified = allChanges.count { it.status == IntegrationChangeStatus.MODIFIED },
                breakingChanges = allChanges.count(ContractElementChange::breaking),
            ),
        )
    }

    private fun <T> elementChanges(
        elementType: String,
        before: Map<String, T>,
        after: Map<String, T>,
        node: (T) -> JsonNode,
    ): List<ContractElementChange> = (before.keys + after.keys).sorted().mapNotNull { key ->
        val old = before[key]?.let(node)
        val new = after[key]?.let(node)
        when {
            old == null -> ContractElementChange(elementType, key, IntegrationChangeStatus.ADDED, false, emptyList())
            new == null -> ContractElementChange(elementType, key, IntegrationChangeStatus.REMOVED, true, emptyList())
            old != new -> {
                val fields = mutableListOf<ContractFieldChange>()
                walk("", old, new, fields)
                ContractElementChange(elementType, key, IntegrationChangeStatus.MODIFIED, fields.any { it.breaking }, fields)
            }
            else -> null
        }
    }

    private fun walk(pointer: String, before: JsonNode, after: JsonNode, changes: MutableList<ContractFieldChange>) {
        if (before == after) return
        if (before.isObject && after.isObject) {
            val names = (before.fieldNames().asSequence().toSet() + after.fieldNames().asSequence().toSet()).sorted()
            names.forEach { name ->
                val old = before.path(name)
                val new = after.path(name)
                walk("$pointer/${escape(name)}", old, new, changes)
            }
            return
        }
        if (before.isArray && after.isArray) {
            val max = maxOf(before.size(), after.size())
            (0 until max).forEach { index -> walk("$pointer/$index", before.path(index), after.path(index), changes) }
            return
        }
        val old = before.takeUnless(JsonNode::isMissingNode)
        val new = after.takeUnless(JsonNode::isMissingNode)
        val classification = classify(pointer, old, new)
        changes += ContractFieldChange(pointer.ifEmpty { "/" }, old, new, classification.first, classification.second)
    }

    private fun classify(pointer: String, before: JsonNode?, after: JsonNode?): Pair<Boolean, String?> = when {
        after == null && pointer.contains("/responses/") -> true to "Удалён вариант ответа"
        after == null && pointer.contains("/parameters/") -> true to "Удалён параметр операции"
        after == null && pointer.contains("/properties/") -> true to "Удалено поле схемы"
        before == null && pointer.endsWith("/required") -> true to "Добавлено обязательное ограничение"
        pointer.endsWith("/required") && before != after -> true to "Изменился набор обязательных полей"
        pointer.endsWith("/type") && before != after -> true to "Изменился тип"
        pointer.contains("/enum/") && after == null -> true to "Удалено допустимое значение enum"
        pointer.endsWith("/requestBody/required") && after?.asBoolean() == true -> true to "Тело запроса стало обязательным"
        pointer.endsWith("/deprecated") && after?.asBoolean() == true -> false to "Операция помечена deprecated"
        else -> false to null
    }

    private fun operationNode(value: OpenApiOperation): JsonNode = mapper.valueToTree(mapOf(
        "method" to value.httpMethod,
        "path" to value.path,
        "operationId" to value.operationId,
        "summary" to value.summary,
        "description" to value.description,
        "deprecated" to value.deprecated,
        "parameters" to value.parameters,
        "requestBody" to (value.requestBody ?: MissingNode.getInstance()),
        "responses" to value.responses,
    ))

    private fun operationKey(operation: OpenApiOperation) = "${operation.httpMethod.uppercase()} ${operation.path}"
    private fun escape(value: String) = value.replace("~", "~0").replace("/", "~1")
}
