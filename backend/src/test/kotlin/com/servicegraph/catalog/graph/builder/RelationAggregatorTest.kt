package com.servicegraph.catalog.graph.builder

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import com.servicegraph.catalog.graph.model.MessagingRelationDetail
import com.servicegraph.catalog.graph.model.RelationCandidate
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.RestRelationDetail
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.SourceRef
import org.junit.jupiter.api.Test

class RelationAggregatorTest {
    @Test
    fun `aggregates technical interactions into one stable service relation`() {
        val source = SourceRef("a", "a/config.yaml", "integration.b")
        val candidates = listOf(
            RelationCandidate(
                "a",
                "b",
                RelationProtocol.REST,
                restDetail = RestRelationDetail("b", "\${B_URL}", emptyList(), null, 100, source),
                confidence = RelationConfidence.HIGH,
            ),
            RelationCandidate(
                "a",
                "b",
                RelationProtocol.KAFKA,
                messagingDetail = MessagingRelationDetail(
                    "events",
                    "out",
                    "in",
                    BrokerType.KAFKA,
                    source,
                    source.copy(serviceId = "b"),
                ),
                confidence = RelationConfidence.HIGH,
            ),
        )

        val first = RelationAggregator().aggregate(candidates)
        val second = RelationAggregator().aggregate(candidates.reversed())

        assertThat(first).hasSize(1)
        assertThat(first.single().protocols).isEqualTo(setOf(RelationProtocol.REST, RelationProtocol.KAFKA))
        assertThat(first.single().restDetails).hasSize(1)
        assertThat(first.single().messagingDetails).hasSize(1)
        assertThat(first.single().id).isEqualTo(second.single().id)
    }

    @Test
    fun `keeps reciprocal directions as separate relations`() {
        val candidates = listOf(
            RelationCandidate(
                "a",
                "b",
                RelationProtocol.REST,
                confidence = RelationConfidence.HIGH,
            ),
            RelationCandidate(
                "b",
                "a",
                RelationProtocol.RABBITMQ,
                confidence = RelationConfidence.HIGH,
            ),
        )

        val relations = RelationAggregator().aggregate(candidates)

        assertThat(relations).hasSize(2)
        assertThat(relations.map { it.sourceServiceId to it.targetServiceId }.toSet())
            .isEqualTo(setOf("a" to "b", "b" to "a"))
        assertThat(relations.map { it.id }.toSet().size).isEqualTo(2)
    }

    @Test
    fun `aggregates eighty candidates into forty lossless reciprocal relations`() {
        val root = "application-service"
        val neighbors = (1..20).map { "bidirectional-service-${it.toString().padStart(2, '0')}" }
        val candidates = neighbors.flatMap { neighbor ->
            listOf(
                RelationCandidate(root, neighbor, RelationProtocol.REST, confidence = RelationConfidence.HIGH),
                RelationCandidate(root, neighbor, RelationProtocol.RABBITMQ, confidence = RelationConfidence.HIGH),
                RelationCandidate(neighbor, root, RelationProtocol.REST, confidence = RelationConfidence.HIGH),
                RelationCandidate(neighbor, root, RelationProtocol.KAFKA, confidence = RelationConfidence.HIGH),
            )
        }

        val relations = RelationAggregator().aggregate(candidates)
        val outgoing = relations.filter { it.sourceServiceId == root }
        val incoming = relations.filter { it.targetServiceId == root }

        assertThat(relations).hasSize(40)
        assertThat(relations.map { it.id }.toSet().size).isEqualTo(40)
        assertThat(outgoing).hasSize(20)
        assertThat(incoming).hasSize(20)
        assertThat(outgoing.map { it.protocols }.toSet())
            .isEqualTo(setOf(setOf(RelationProtocol.REST, RelationProtocol.RABBITMQ)))
        assertThat(incoming.map { it.protocols }.toSet())
            .isEqualTo(setOf(setOf(RelationProtocol.REST, RelationProtocol.KAFKA)))
    }
}
