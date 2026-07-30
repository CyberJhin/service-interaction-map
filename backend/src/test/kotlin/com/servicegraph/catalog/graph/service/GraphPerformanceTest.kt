package com.servicegraph.catalog.graph.service

import com.servicegraph.catalog.graph.builder.ServiceGraphBuilder
import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.GraphQuery
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.parsing.model.ServiceIdentity
import org.junit.jupiter.api.Assertions.assertTimeout
import org.junit.jupiter.api.Test
import java.time.Duration

class GraphPerformanceTest {
    @Test
    fun `querying 500 services and 2000 relations stays within MVP budget`() {
        val services = (0 until 500).map { index ->
            val id = "service-$index"
            ServiceIdentity(id, id, id, setOf(id), "$id/config.yaml")
        }
        val relations = (0 until 2_000).map { index ->
            val source = "service-${index % 500}"
            var targetIndex = (index * 37 + 1) % 500
            if (targetIndex == index % 500) targetIndex = (targetIndex + 1) % 500
            ServiceRelation(
                id = "relation-$index",
                sourceServiceId = source,
                targetServiceId = "service-$targetIndex",
                protocols = setOf(if (index % 2 == 0) RelationProtocol.REST else RelationProtocol.KAFKA),
                restDetails = emptyList(),
                messagingDetails = emptyList(),
                confidence = RelationConfidence.HIGH,
                diagnostics = emptyList(),
            )
        }
        val graph = ServiceGraphBuilder().build(services, relations)

        assertTimeout(Duration.ofMillis(300)) {
            GraphQueryService().query(
                graph,
                GraphQuery(
                    rootServiceId = "service-0",
                    maxDepth = 10,
                    direction = GraphDirection.BOTH,
                ),
            )
        }
    }
}
