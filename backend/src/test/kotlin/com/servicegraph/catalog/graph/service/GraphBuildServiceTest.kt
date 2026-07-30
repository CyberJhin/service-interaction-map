package com.servicegraph.catalog.graph.service

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.parsing.service.CatalogParsingService
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class GraphBuildServiceTest {
    private val parser = CatalogParsingService()
    private val builder = GraphBuildService()

    @Test
    fun `cyclic REST fixture builds a three relation graph`() {
        val graph = builder.build(parser.parse(Path("../fixtures/cyclic-catalog")))

        assertThat(graph.nodes).hasSize(3)
        assertThat(graph.relations).hasSize(3)
        assertThat(graph.diagnostics).hasSize(0)
    }

    @Test
    fun `ambiguous target is retained as diagnostic without relation`() {
        val graph = builder.build(parser.parse(Path("../fixtures/ambiguous-aliases")))

        assertThat(graph.relations).hasSize(0)
        assertThat(graph.diagnostics.find { it.code == "REST_TARGET_AMBIGUOUS" }).isNotNull()
    }

    @Test
    fun `explicit alias resolves ambiguous logical target`() {
        val graph = builder.build(
            parser.parse(Path("../fixtures/ambiguous-aliases")),
            aliases = mapOf("it-document" to "document-service"),
        )

        assertThat(graph.relations).hasSize(1)
        assertThat(graph.relations.values.single().targetServiceId).isEqualTo("document-service")
    }

    @Test
    fun `broker conflict fixture preserves both sides as external relations`() {
        val graph = builder.build(parser.parse(Path("../fixtures/broker-conflict")))

        assertThat(graph.relations).hasSize(2)
        assertThat(graph.nodes.values.count { it.id.startsWith("external:messaging:") }).isEqualTo(2)
        assertThat(graph.diagnostics.find { it.code == "BROKER_TYPE_CONFLICT" }).isNotNull()
    }

    @Test
    fun `basic fixture aggregates resolved REST and messaging relations`() {
        val graph = builder.build(parser.parse(Path("../fixtures/basic-catalog")))

        assertThat(graph.nodes.values.find { it.id == "unresolved:it-ecm-adapter" }).isNotNull()
        val doseRelation = graph.relations.values.find {
            it.sourceServiceId == "core-lc" && it.targetServiceId == "dose-adapter"
        }
        assertThat(doseRelation).isNotNull()
        assertThat(requireNotNull(doseRelation).restDetails).hasSize(1)
        assertThat(doseRelation.messagingDetails).hasSize(1)
    }

    @Test
    fun `real world stream properties build RabbitMQ and Kafka relations`() {
        val graph = builder.build(parser.parse(Path("../fixtures/real-world-stream-catalog")))

        assertThat(graph.nodes.keys).isEqualTo(
            setOf(
                "adapter-mdm",
                "message-hub",
                "external:messaging:rabbitmq:application.cmd.remove-relation.0",
            ),
        )
        assertThat(graph.relations).hasSize(2)
        val relation = graph.relations.values.single {
            it.sourceServiceId == "message-hub" && it.targetServiceId == "adapter-mdm"
        }
        assertThat(relation.sourceServiceId).isEqualTo("message-hub")
        assertThat(relation.targetServiceId).isEqualTo("adapter-mdm")
        assertThat(relation.protocols).contains(RelationProtocol.RABBITMQ)
        assertThat(relation.protocols).contains(RelationProtocol.KAFKA)
        assertThat(relation.messagingDetails.map { it.destination }.toSet()).isEqualTo(
            setOf(
                "client.cmd.clients-snapshot.0",
                "domain.evt",
                "vtb-integration-mdm-cs-organization-etalon",
            ),
        )
        assertThat(graph.nodes["external:messaging:rabbitmq:application.cmd.remove-relation.0"]?.displayName)
            .isEqualTo("application.cmd.remove-relation.0")
    }
}
