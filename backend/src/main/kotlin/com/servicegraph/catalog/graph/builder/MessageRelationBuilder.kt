package com.servicegraph.catalog.graph.builder

import com.servicegraph.catalog.graph.model.MessagingRelationDetail
import com.servicegraph.catalog.graph.model.RelationCandidate
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.parsing.model.BindingDirection
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.DiagnosticSeverity
import com.servicegraph.parsing.model.RawMessageBinding

data class DestinationIndexEntry(
    val normalizedDestination: String,
    val producers: List<RawMessageBinding>,
    val consumers: List<RawMessageBinding>,
    val unknown: List<RawMessageBinding>,
)

class MessageRelationBuilder {
    fun build(bindings: List<RawMessageBinding>): CandidateBuildResult {
        val candidates = mutableListOf<RelationCandidate>()
        val diagnostics = mutableListOf<Diagnostic>()

        destinationIndex(bindings).forEach { entry ->
            entry.unknown.forEach { binding ->
                diagnostics += diagnostic(
                    code = "UNKNOWN_BINDING_DIRECTION",
                    message = "Direction is unknown for '${binding.bindingName}'",
                    binding = binding,
                    context = mapOf("destination" to entry.normalizedDestination),
                )
            }
            if (entry.producers.isEmpty() && entry.consumers.isEmpty()) {
                diagnostics += destinationDiagnostic(
                    "DESTINATION_WITHOUT_PRODUCER",
                    "Destination '${entry.normalizedDestination}' has no producer in the imported catalog",
                    entry,
                )
                diagnostics += destinationDiagnostic(
                    "DESTINATION_WITHOUT_CONSUMER",
                    "Destination '${entry.normalizedDestination}' has no consumer in the imported catalog",
                    entry,
                )
            }
            entry.producers.forEach { producer ->
                entry.consumers.forEach { consumer ->
                    val broker = compatibleBroker(producer.brokerType, consumer.brokerType)
                    if (broker == null) {
                        diagnostics += Diagnostic(
                            code = "BROKER_TYPE_CONFLICT",
                            severity = DiagnosticSeverity.ERROR,
                            message = "Producer and consumer use different brokers for '${entry.normalizedDestination}'",
                            serviceId = producer.ownerServiceId,
                            source = producer.source,
                            context = mapOf(
                                "producerBroker" to producer.brokerType,
                                "consumerBroker" to consumer.brokerType,
                                "consumerServiceId" to consumer.ownerServiceId,
                            ),
                        )
                    } else {
                        val relationDiagnostics = mutableListOf<Diagnostic>()
                        if (producer.brokerType == BrokerType.UNKNOWN || consumer.brokerType == BrokerType.UNKNOWN) {
                            relationDiagnostics += Diagnostic(
                                code = "UNKNOWN_BINDER_TYPE",
                                severity = DiagnosticSeverity.WARNING,
                                message = "One side of '${entry.normalizedDestination}' has unknown broker type",
                                serviceId = producer.ownerServiceId,
                                source = producer.source,
                            )
                            diagnostics += relationDiagnostics
                        }
                        if (producer.ownerServiceId == consumer.ownerServiceId) {
                            val selfDiagnostic = Diagnostic(
                                code = "SELF_RELATION",
                                severity = DiagnosticSeverity.INFO,
                                message = "Service produces and consumes '${entry.normalizedDestination}'",
                                serviceId = producer.ownerServiceId,
                                source = producer.source,
                            )
                            relationDiagnostics += selfDiagnostic
                            diagnostics += selfDiagnostic
                        }
                        candidates += RelationCandidate(
                            sourceServiceId = producer.ownerServiceId,
                            targetServiceId = consumer.ownerServiceId,
                            protocol = protocol(broker),
                            messagingDetail = MessagingRelationDetail(
                                destination = entry.normalizedDestination,
                                producerBinding = producer.bindingName,
                                consumerBinding = consumer.bindingName,
                                brokerType = broker,
                                producerSource = producer.source,
                                consumerSource = consumer.source,
                                producerGroup = producer.group,
                                consumerGroup = consumer.group,
                                producerBinder = producer.binderName,
                                consumerBinder = consumer.binderName,
                            ),
                            confidence = if (
                                producer.brokerType == BrokerType.UNKNOWN ||
                                consumer.brokerType == BrokerType.UNKNOWN
                            ) RelationConfidence.MEDIUM else RelationConfidence.HIGH,
                            diagnostics = relationDiagnostics,
                        )
                    }
                }
            }
            entry.producers
                .filter { producer ->
                    entry.consumers.none { consumer ->
                        compatibleBroker(producer.brokerType, consumer.brokerType) != null
                    }
                }
                .forEach { producer ->
                    val diagnostic = diagnostic(
                        code = "DESTINATION_WITHOUT_CONSUMER",
                        message = "Destination '${entry.normalizedDestination}' has no consumer in the imported catalog",
                        binding = producer,
                        context = mapOf("destination" to entry.normalizedDestination),
                    )
                    diagnostics += diagnostic
                    candidates += externalConsumer(entry.normalizedDestination, producer, diagnostic)
                }
            entry.consumers
                .filter { consumer ->
                    entry.producers.none { producer ->
                        compatibleBroker(producer.brokerType, consumer.brokerType) != null
                    }
                }
                .forEach { consumer ->
                    val diagnostic = diagnostic(
                        code = "DESTINATION_WITHOUT_PRODUCER",
                        message = "Destination '${entry.normalizedDestination}' has no producer in the imported catalog",
                        binding = consumer,
                        context = mapOf("destination" to entry.normalizedDestination),
                    )
                    diagnostics += diagnostic
                    candidates += externalProducer(entry.normalizedDestination, consumer, diagnostic)
                }
        }
        return CandidateBuildResult(candidates, diagnostics.distinct())
    }

    fun destinationIndex(bindings: List<RawMessageBinding>): List<DestinationIndexEntry> =
        bindings.groupBy { it.destination.trim() }
            .toSortedMap()
            .map { (destination, items) ->
                DestinationIndexEntry(
                    normalizedDestination = destination,
                    producers = items.filter { it.direction == BindingDirection.PRODUCER },
                    consumers = items.filter { it.direction == BindingDirection.CONSUMER },
                    unknown = items.filter { it.direction == BindingDirection.UNKNOWN },
                )
            }

    private fun compatibleBroker(left: BrokerType, right: BrokerType): BrokerType? = when {
        left == BrokerType.UNKNOWN -> right
        right == BrokerType.UNKNOWN -> left
        left == right -> left
        else -> null
    }

    private fun protocol(broker: BrokerType): RelationProtocol = when (broker) {
        BrokerType.KAFKA -> RelationProtocol.KAFKA
        BrokerType.RABBITMQ -> RelationProtocol.RABBITMQ
        BrokerType.UNKNOWN -> RelationProtocol.MESSAGING
    }

    private fun externalConsumer(
        destination: String,
        producer: RawMessageBinding,
        diagnostic: Diagnostic,
    ) = RelationCandidate(
        sourceServiceId = producer.ownerServiceId,
        targetServiceId = externalNodeId(destination, producer.brokerType),
        protocol = protocol(producer.brokerType),
        messagingDetail = MessagingRelationDetail(
            destination = destination,
            producerBinding = producer.bindingName,
            consumerBinding = null,
            brokerType = producer.brokerType,
            producerSource = producer.source,
            consumerSource = null,
            producerGroup = producer.group,
            producerBinder = producer.binderName,
        ),
        confidence = confidence(producer.brokerType),
        diagnostics = listOf(diagnostic),
    )

    private fun externalProducer(
        destination: String,
        consumer: RawMessageBinding,
        diagnostic: Diagnostic,
    ) = RelationCandidate(
        sourceServiceId = externalNodeId(destination, consumer.brokerType),
        targetServiceId = consumer.ownerServiceId,
        protocol = protocol(consumer.brokerType),
        messagingDetail = MessagingRelationDetail(
            destination = destination,
            producerBinding = null,
            consumerBinding = consumer.bindingName,
            brokerType = consumer.brokerType,
            producerSource = null,
            consumerSource = consumer.source,
            consumerGroup = consumer.group,
            consumerBinder = consumer.binderName,
        ),
        confidence = confidence(consumer.brokerType),
        diagnostics = listOf(diagnostic),
    )

    private fun externalNodeId(destination: String, broker: BrokerType): String =
        "external:messaging:${broker.name.lowercase()}:$destination"

    private fun confidence(broker: BrokerType): RelationConfidence =
        if (broker == BrokerType.UNKNOWN) RelationConfidence.MEDIUM else RelationConfidence.HIGH

    private fun diagnostic(
        code: String,
        message: String,
        binding: RawMessageBinding,
        context: Map<String, Any?> = emptyMap(),
    ) = Diagnostic(
        code = code,
        severity = DiagnosticSeverity.WARNING,
        message = message,
        serviceId = binding.ownerServiceId,
        source = binding.source,
        context = context,
    )

    private fun destinationDiagnostic(
        code: String,
        message: String,
        entry: DestinationIndexEntry,
    ): Diagnostic {
        val binding = (entry.producers + entry.consumers + entry.unknown).first()
        return diagnostic(
            code,
            message,
            binding,
            mapOf("destination" to entry.normalizedDestination),
        )
    }
}
