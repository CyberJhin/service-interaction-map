package com.servicegraph.catalog.graph.builder

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.parsing.model.BindingDirection
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.RawMessageBinding
import com.servicegraph.parsing.model.SourceRef
import org.junit.jupiter.api.Test

class MessageRelationBuilderTest {
    private val builder = MessageRelationBuilder()

    @Test
    fun `one producer creates a relation for every consumer`() {
        val result = builder.build(
            listOf(
                binding("producer", "out", BindingDirection.PRODUCER),
                binding("consumer-a", "in-a", BindingDirection.CONSUMER),
                binding("consumer-b", "in-b", BindingDirection.CONSUMER),
            ),
        )

        assertThat(result.candidates).hasSize(2)
        assertThat(result.candidates.map { it.targetServiceId }.toSet())
            .isEqualTo(setOf("consumer-a", "consumer-b"))
        assertThat(result.candidates.all { it.protocol == RelationProtocol.KAFKA }).isEqualTo(true)
    }

    @Test
    fun `broker conflict keeps both bindings as external relations`() {
        val result = builder.build(
            listOf(
                binding("producer", "out", BindingDirection.PRODUCER, BrokerType.KAFKA),
                binding("consumer", "in", BindingDirection.CONSUMER, BrokerType.RABBITMQ),
            ),
        )

        assertThat(result.candidates).hasSize(2)
        assertThat(result.candidates.any {
            it.sourceServiceId == "producer" && it.targetServiceId.startsWith("external:messaging:kafka:")
        }).isEqualTo(true)
        assertThat(result.candidates.any {
            it.sourceServiceId.startsWith("external:messaging:rabbitmq:") && it.targetServiceId == "consumer"
        }).isEqualTo(true)
        assertThat(result.diagnostics.find { it.code == "BROKER_TYPE_CONFLICT" }).isNotNull()
    }

    @Test
    fun `missing sides and unknown direction are diagnosed`() {
        val result = builder.build(
            listOf(binding("service", "unknown", BindingDirection.UNKNOWN)),
        )

        assertThat(result.diagnostics.find { it.code == "UNKNOWN_BINDING_DIRECTION" }).isNotNull()
        assertThat(result.diagnostics.find { it.code == "DESTINATION_WITHOUT_PRODUCER" }).isNotNull()
        assertThat(result.diagnostics.find { it.code == "DESTINATION_WITHOUT_CONSUMER" }).isNotNull()
    }

    @Test
    fun `known broker is used when the other side is unknown with lower confidence`() {
        val result = builder.build(
            listOf(
                binding("producer", "out", BindingDirection.PRODUCER, BrokerType.KAFKA),
                binding("consumer", "in", BindingDirection.CONSUMER, BrokerType.UNKNOWN),
            ),
        )

        assertThat(result.candidates).hasSize(1)
        assertThat(result.candidates.single().protocol).isEqualTo(RelationProtocol.KAFKA)
        assertThat(result.candidates.single().confidence).isEqualTo(RelationConfidence.MEDIUM)
        assertThat(result.diagnostics.find { it.code == "UNKNOWN_BINDER_TYPE" }).isNotNull()
    }

    @Test
    fun `messaging protocol is used when both binding directions are known but broker is not`() {
        val result = builder.build(
            listOf(
                binding("producer", "out", BindingDirection.PRODUCER, BrokerType.UNKNOWN),
                binding("consumer", "in", BindingDirection.CONSUMER, BrokerType.UNKNOWN),
            ),
        )

        assertThat(result.candidates).hasSize(1)
        assertThat(result.candidates.single().protocol).isEqualTo(RelationProtocol.MESSAGING)
        assertThat(result.candidates.single().confidence).isEqualTo(RelationConfidence.MEDIUM)
        assertThat(result.diagnostics.find { it.code == "UNKNOWN_BINDER_TYPE" }).isNotNull()
    }

    @Test
    fun `external destination with unknown broker remains classified as messaging`() {
        val result = builder.build(
            listOf(binding("producer", "out", BindingDirection.PRODUCER, BrokerType.UNKNOWN)),
        )

        assertThat(result.candidates).hasSize(1)
        assertThat(result.candidates.single().protocol).isEqualTo(RelationProtocol.MESSAGING)
        assertThat(result.candidates.single().targetServiceId)
            .isEqualTo("external:messaging:unknown:shared.events")
    }

    @Test
    fun `self loop is preserved and diagnosed`() {
        val result = builder.build(
            listOf(
                binding("service", "out", BindingDirection.PRODUCER),
                binding("service", "in", BindingDirection.CONSUMER),
            ),
        )

        assertThat(result.candidates).hasSize(1)
        assertThat(result.candidates.single().sourceServiceId).isEqualTo("service")
        assertThat(result.candidates.single().targetServiceId).isEqualTo("service")
        assertThat(result.diagnostics.find { it.code == "SELF_RELATION" }).isNotNull()
    }

    @Test
    fun `consumer without imported producer is connected from external destination`() {
        val result = builder.build(
            listOf(binding("consumer", "in", BindingDirection.CONSUMER, BrokerType.RABBITMQ)),
        )

        assertThat(result.candidates).hasSize(1)
        val candidate = result.candidates.single()
        assertThat(candidate.sourceServiceId).isEqualTo("external:messaging:rabbitmq:shared.events")
        assertThat(candidate.targetServiceId).isEqualTo("consumer")
        assertThat(candidate.protocol).isEqualTo(RelationProtocol.RABBITMQ)
        assertThat(candidate.messagingDetail?.producerBinding).isEqualTo(null)
        assertThat(candidate.messagingDetail?.consumerBinding).isEqualTo("in")
    }

    @Test
    fun `producer without imported consumer is connected to external destination`() {
        val result = builder.build(
            listOf(binding("producer", "out", BindingDirection.PRODUCER, BrokerType.KAFKA)),
        )

        assertThat(result.candidates).hasSize(1)
        val candidate = result.candidates.single()
        assertThat(candidate.sourceServiceId).isEqualTo("producer")
        assertThat(candidate.targetServiceId).isEqualTo("external:messaging:kafka:shared.events")
        assertThat(candidate.protocol).isEqualTo(RelationProtocol.KAFKA)
        assertThat(candidate.messagingDetail?.producerBinding).isEqualTo("out")
        assertThat(candidate.messagingDetail?.consumerBinding).isEqualTo(null)
    }

    private fun binding(
        service: String,
        name: String,
        direction: BindingDirection,
        broker: BrokerType = BrokerType.KAFKA,
    ) = RawMessageBinding(
        ownerServiceId = service,
        bindingName = name,
        destination = "shared.events",
        direction = direction,
        directionEvidence = emptyList(),
        binderName = null,
        brokerType = broker,
        group = null,
        contentType = null,
        metadata = emptyMap(),
        source = SourceRef(service, "$service/config.yaml", "bindings.$name"),
    )
}
