package com.servicegraph.catalog.graph.service

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import com.servicegraph.catalog.graph.builder.ServiceGraphBuilder
import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.GraphQuery
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.parsing.model.ServiceIdentity
import org.junit.jupiter.api.Test

class GraphQueryServiceTest {
    private val queryService = GraphQueryService()

    @Test
    fun `outgoing BFS assigns minimum levels and survives cycles`() {
        val graph = graph(
            relation("a", "b", RelationProtocol.REST),
            relation("b", "c", RelationProtocol.KAFKA),
            relation("c", "a", RelationProtocol.REST),
        )

        val view = queryService.query(graph, GraphQuery("a", 3, GraphDirection.OUTGOING))

        assertThat(view.nodes.associate { it.node.id to it.level })
            .isEqualTo(mapOf("a" to 0, "b" to 1, "c" to 2))
        assertThat(view.relations).hasSize(3)
    }

    @Test
    fun `incoming and both traverse the requested direction`() {
        val graph = graph(
            relation("a", "b", RelationProtocol.REST),
            relation("c", "b", RelationProtocol.KAFKA),
        )

        val incoming = queryService.query(graph, GraphQuery("b", 1, GraphDirection.INCOMING))
        val both = queryService.query(graph, GraphQuery("a", 2, GraphDirection.BOTH))

        assertThat(incoming.nodes.map { it.node.id }.toSet()).isEqualTo(setOf("a", "b", "c"))
        assertThat(both.nodes.map { it.node.id }.toSet()).isEqualTo(setOf("a", "b", "c"))
    }

    @Test
    fun `protocol filter depth and unresolved option are applied`() {
        val graph = graph(
            relation("a", "b", RelationProtocol.REST),
            relation("b", "c", RelationProtocol.KAFKA),
            relation("a", "unresolved:external", RelationProtocol.REST),
        )

        val restOnly = queryService.query(
            graph,
            GraphQuery(
                rootServiceId = "a",
                maxDepth = 2,
                direction = GraphDirection.OUTGOING,
                protocols = setOf(RelationProtocol.REST),
                includeUnresolved = false,
            ),
        )

        assertThat(restOnly.nodes.map { it.node.id }).isEqualTo(listOf("a", "b"))
        assertThat(restOnly.relations).hasSize(1)
    }

    @Test
    fun `self loops are hidden by default and can be included`() {
        val graph = graph(relation("a", "a", RelationProtocol.KAFKA))

        val hidden = queryService.query(graph, GraphQuery("a", 1))
        val visible = queryService.query(graph, GraphQuery("a", 1, includeSelfLoops = true))

        assertThat(hidden.relations).hasSize(0)
        assertThat(visible.relations).hasSize(1)
    }

    @Test
    fun `large graph warning is returned above 300 visible nodes`() {
        val relations = (1..300).map {
            relation("a", "external-$it", RelationProtocol.REST)
        }
        val graph = ServiceGraphBuilder().build(
            services = listOf(ServiceIdentity("a", "a", "a", setOf("a"), "a/config.yaml")),
            relations = relations,
        )

        val view = queryService.query(graph, GraphQuery("a", 1, GraphDirection.OUTGOING))

        assertThat(view.nodes).hasSize(301)
        assertThat(view.diagnostics.find { it.code == "GRAPH_TOO_LARGE" }).isNotNull()
    }

    @Test
    fun `BFS preserves forty reciprocal relations around twenty first-depth services`() {
        val root = "application-service"
        val neighbors = (1..20).map { "bidirectional-service-${it.toString().padStart(2, '0')}" }
        val relations = neighbors.flatMap { neighbor ->
            listOf(
                relation(root, neighbor, RelationProtocol.REST, RelationProtocol.RABBITMQ),
                relation(neighbor, root, RelationProtocol.REST, RelationProtocol.KAFKA),
            )
        }
        val graph = ServiceGraphBuilder().build(
            services = (listOf(root) + neighbors).map {
                ServiceIdentity(it, it, it, setOf(it), "$it/config.yaml")
            },
            relations = relations,
        )

        val both = queryService.query(graph, GraphQuery(root, 1, GraphDirection.BOTH))
        val rabbitOnly = queryService.query(
            graph,
            GraphQuery(root, 1, GraphDirection.BOTH, setOf(RelationProtocol.RABBITMQ)),
        )
        val kafkaOnly = queryService.query(
            graph,
            GraphQuery(root, 1, GraphDirection.BOTH, setOf(RelationProtocol.KAFKA)),
        )

        assertThat(both.nodes).hasSize(21)
        assertThat(both.nodes.count { it.level == 1 }).isEqualTo(20)
        assertThat(both.relations).hasSize(40)
        assertThat(both.relations.count { it.sourceServiceId == root }).isEqualTo(20)
        assertThat(both.relations.count { it.targetServiceId == root }).isEqualTo(20)
        assertThat(rabbitOnly.nodes).hasSize(21)
        assertThat(rabbitOnly.relations).hasSize(20)
        assertThat(kafkaOnly.nodes).hasSize(21)
        assertThat(kafkaOnly.relations).hasSize(20)
    }

    private fun graph(vararg relations: ServiceRelation) = ServiceGraphBuilder().build(
        services = listOf("a", "b", "c").map {
            ServiceIdentity(it, it, it, setOf(it), "$it/config.yaml")
        },
        relations = relations.toList(),
    )

    private fun relation(source: String, target: String, vararg protocols: RelationProtocol) =
        ServiceRelation(
            id = "$source-$target",
            sourceServiceId = source,
            targetServiceId = target,
            protocols = protocols.toSet(),
            restDetails = emptyList(),
            messagingDetails = emptyList(),
            confidence = RelationConfidence.HIGH,
            diagnostics = emptyList(),
        )
}
