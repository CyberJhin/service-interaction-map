package com.servicegraph.catalog.revision.service

import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.catalog.revision.dto.EndpointSnapshot
import com.servicegraph.catalog.revision.dto.FieldChange
import com.servicegraph.catalog.revision.dto.FieldValueType
import com.servicegraph.catalog.revision.dto.IntegrationChange
import com.servicegraph.catalog.revision.dto.IntegrationChangeStatus
import com.servicegraph.catalog.revision.dto.IntegrationSnapshot
import com.servicegraph.catalog.revision.dto.ObligationSeverity
import com.servicegraph.catalog.revision.dto.TechnicalObligation
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.SourceRef
import java.security.MessageDigest

class IntegrationChangeDetector {
    fun compare(before: ServiceGraph?, after: ServiceGraph?): List<IntegrationChange> {
        val beforeByIdentity = snapshots(before).groupBy(IntegrationSnapshot::stableIdentity)
        val afterByIdentity = snapshots(after).groupBy(IntegrationSnapshot::stableIdentity)
        return (beforeByIdentity.keys + afterByIdentity.keys).sorted().flatMap { identity ->
            val old = beforeByIdentity[identity].orEmpty()
            val new = afterByIdentity[identity].orEmpty()
            val ambiguous = old.size > 1 || new.size > 1
            (0 until maxOf(old.size, new.size)).map { index ->
                val beforeSnapshot = old.getOrNull(index)?.copy(identityAmbiguous = ambiguous)
                val afterSnapshot = new.getOrNull(index)?.copy(identityAmbiguous = ambiguous)
                val fieldChanges = fields(beforeSnapshot, afterSnapshot)
                IntegrationChange(
                    stableIdentity = identity + if (ambiguous) "#${index + 1}" else "",
                    status = when {
                        beforeSnapshot == null -> IntegrationChangeStatus.ADDED
                        afterSnapshot == null -> IntegrationChangeStatus.REMOVED
                        fieldChanges.isEmpty() -> IntegrationChangeStatus.UNCHANGED
                        else -> IntegrationChangeStatus.MODIFIED
                    },
                    protocol = afterSnapshot?.protocol ?: requireNotNull(beforeSnapshot).protocol,
                    before = beforeSnapshot,
                    after = afterSnapshot,
                    fieldChanges = fieldChanges,
                )
            }
        }
    }

    fun obligations(changes: List<IntegrationChange>): List<TechnicalObligation> = changes.flatMap { change ->
        when (change.status) {
            IntegrationChangeStatus.REMOVED -> listOf(obligation(
                change, "removed", ObligationSeverity.CRITICAL,
                "Проверить потребителей удалённой интеграции",
                "Связь исчезла из новой версии. Нужно подтвердить, что вызовы или подписчики больше не зависят от неё.",
            ))
            IntegrationChangeStatus.ADDED -> listOf(obligation(
                change, "added", ObligationSeverity.INFO,
                "Проверить доступность новой интеграции",
                "Добавлена новая зависимость; проверьте конфигурацию среды, доступы и наблюдаемость.",
            ))
            IntegrationChangeStatus.MODIFIED -> buildList {
                val fields = change.fieldChanges.map(FieldChange::field).toSet()
                if (fields.any { it in CRITICAL_MESSAGING_FIELDS }) add(obligation(
                    change, "routing", ObligationSeverity.CRITICAL,
                    "Проверить маршрутизацию сообщений",
                    "Изменились destination, binder, protocol или consumer group; возможна потеря либо дублирование сообщений.",
                ))
                if (fields.any { it in REST_CONTRACT_FIELDS }) add(obligation(
                    change, "rest", ObligationSeverity.WARNING,
                    "Проверить REST-вызовы и контракт",
                    "Изменился адрес или шаблон endpoint. Сопоставьте операцию с сохранённым OpenAPI-снимком.",
                ))
                if (change.after?.identityAmbiguous == true || change.after?.confidence?.name == "LOW") add(obligation(
                    change, "confidence", ObligationSeverity.WARNING,
                    "Подтвердить неоднозначное сопоставление вручную",
                    "Автоматическая идентичность или разрешение цели имеет низкую уверенность.",
                ))
            }
            IntegrationChangeStatus.UNCHANGED -> emptyList()
        }
    }

    private fun snapshots(graph: ServiceGraph?): List<IntegrationSnapshot> = graph?.relations?.values.orEmpty()
        .sortedBy(ServiceRelation::id)
        .flatMap { relation ->
            relation.restDetails.map { detail ->
                val identity = listOf(
                    relation.sourceServiceId, "REST", detail.integrationKey,
                    detail.source.relativeFilePath, detail.source.yamlPath,
                ).joinToString("|")
                IntegrationSnapshot(
                    stableIdentity = identity,
                    relationId = relation.id,
                    sourceServiceId = relation.sourceServiceId,
                    targetServiceId = relation.targetServiceId,
                    externalTarget = graph?.nodes?.get(relation.targetServiceId)?.sourceFile == null,
                    protocol = RelationProtocol.REST,
                    confidence = relation.confidence,
                    integrationKey = detail.integrationKey,
                    baseUrlRaw = detail.baseUrlRaw,
                    endpointTemplates = detail.endpointTemplates.map {
                        EndpointSnapshot(it.propertyName, it.rawValue, it.resolvedValue, it.source)
                    }.sortedBy(EndpointSnapshot::propertyName),
                    resolutionStrategy = detail.resolutionStrategy?.name,
                    evidence = listOf(detail.source) + detail.endpointTemplates.map { it.source },
                    diagnostics = relation.diagnostics,
                )
            } + relation.messagingDetails.map { detail ->
                val producer = detail.producerSource
                val consumer = detail.consumerSource
                val identity = listOf(
                    relation.sourceServiceId, "MESSAGING",
                    producer?.relativeFilePath, producer?.yamlPath, "PRODUCER",
                    relation.targetServiceId, consumer?.relativeFilePath, consumer?.yamlPath, "CONSUMER",
                ).joinToString("|")
                IntegrationSnapshot(
                    stableIdentity = identity,
                    relationId = relation.id,
                    sourceServiceId = relation.sourceServiceId,
                    targetServiceId = relation.targetServiceId,
                    externalTarget = graph?.nodes?.get(relation.targetServiceId)?.sourceFile == null,
                    protocol = detail.brokerType.toProtocol(),
                    confidence = relation.confidence,
                    destination = detail.destination,
                    producerBinding = detail.producerBinding,
                    consumerBinding = detail.consumerBinding,
                    producerGroup = detail.producerGroup,
                    consumerGroup = detail.consumerGroup,
                    producerBinder = detail.producerBinder,
                    consumerBinder = detail.consumerBinder,
                    evidence = listOfNotNull(producer, consumer),
                    diagnostics = relation.diagnostics,
                )
            }
        }

    private fun fields(before: IntegrationSnapshot?, after: IntegrationSnapshot?): List<FieldChange> {
        if (before == null || after == null) return emptyList()
        return buildList {
            compare("sourceServiceId", FieldValueType.STRING, before.sourceServiceId, after.sourceServiceId, this)
            compare("targetServiceId", FieldValueType.STRING, before.targetServiceId, after.targetServiceId, this)
            compare("externalTarget", FieldValueType.BOOLEAN, before.externalTarget, after.externalTarget, this)
            compare("protocol", FieldValueType.ENUM, before.protocol, after.protocol, this)
            compare("confidence", FieldValueType.ENUM, before.confidence, after.confidence, this)
            compare("baseUrlRaw", FieldValueType.STRING, before.baseUrlRaw, after.baseUrlRaw, this)
            compare("endpointTemplates", FieldValueType.STRING_LIST, before.endpointTemplates, after.endpointTemplates, this)
            compare("resolutionStrategy", FieldValueType.ENUM, before.resolutionStrategy, after.resolutionStrategy, this)
            compare("destination", FieldValueType.STRING, before.destination, after.destination, this)
            compare("producerBinding", FieldValueType.STRING, before.producerBinding, after.producerBinding, this)
            compare("consumerBinding", FieldValueType.STRING, before.consumerBinding, after.consumerBinding, this)
            compare("producerGroup", FieldValueType.STRING, before.producerGroup, after.producerGroup, this)
            compare("consumerGroup", FieldValueType.STRING, before.consumerGroup, after.consumerGroup, this)
            compare("producerBinder", FieldValueType.STRING, before.producerBinder, after.producerBinder, this)
            compare("consumerBinder", FieldValueType.STRING, before.consumerBinder, after.consumerBinder, this)
            compare("evidence", FieldValueType.EVIDENCE, before.evidence.canonicalEvidence(), after.evidence.canonicalEvidence(), this)
            compare("diagnostics", FieldValueType.DIAGNOSTICS, before.diagnostics.canonicalDiagnostics(), after.diagnostics.canonicalDiagnostics(), this)
        }
    }

    private fun compare(field: String, type: FieldValueType, before: Any?, after: Any?, target: MutableList<FieldChange>) {
        if (before != after) target += FieldChange(field, type, before, after)
    }

    private fun List<SourceRef>.canonicalEvidence() = sortedWith(compareBy(SourceRef::relativeFilePath, SourceRef::yamlPath))
    private fun List<Diagnostic>.canonicalDiagnostics() = sortedWith(compareBy(Diagnostic::code, Diagnostic::message))

    private fun BrokerType.toProtocol() = when (this) {
        BrokerType.KAFKA -> RelationProtocol.KAFKA
        BrokerType.RABBITMQ -> RelationProtocol.RABBITMQ
        BrokerType.UNKNOWN -> RelationProtocol.MESSAGING
    }

    private fun obligation(
        change: IntegrationChange,
        suffix: String,
        severity: ObligationSeverity,
        title: String,
        rationale: String,
    ) = TechnicalObligation(
        id = sha256("${change.stableIdentity}|$suffix").take(16),
        severity = severity,
        title = title,
        rationale = rationale,
        integrationIdentity = change.stableIdentity,
    )

    private fun sha256(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        val CRITICAL_MESSAGING_FIELDS = setOf(
            "destination", "protocol", "producerGroup", "consumerGroup", "producerBinder", "consumerBinder",
        )
        val REST_CONTRACT_FIELDS = setOf("baseUrlRaw", "endpointTemplates", "targetServiceId")
    }
}
