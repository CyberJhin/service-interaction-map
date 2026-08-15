package com.servicegraph.catalog.revision.service

import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ResolutionStrategy
import com.servicegraph.catalog.graph.model.RestRelationDetail
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.catalog.graph.model.ServiceNode
import com.servicegraph.catalog.graph.model.ServiceRelation
import com.servicegraph.catalog.revision.dto.IntegrationChangeStatus
import com.servicegraph.parsing.model.EndpointTemplate
import com.servicegraph.parsing.model.SourceRef
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class IntegrationChangeDetectorTest {
    private val detector = IntegrationChangeDetector()

    @Test
    fun `same declared rest integration with changed endpoint is modified with exact field evidence`() {
        val before = graph(endpoint = "/v1/orders")
        val after = graph(endpoint = "/v2/orders")

        val changes = detector.compare(before, after)
        val change = changes.single()

        assertThat(change.status).isEqualTo(IntegrationChangeStatus.MODIFIED)
        assertThat(change.fieldChanges.map { it.field }).containsExactly("endpointTemplates")
        assertThat(change.before?.evidence?.singleOrNull { it.yamlPath.endsWith("find-url") }?.extractor)
            .isEqualTo("RestIntegrationExtractor")
        assertThat(detector.obligations(changes).map { it.title })
            .contains("Проверить REST-вызовы и контракт")
    }

    @Test
    fun `removed and added identities are not guessed into a modification`() {
        val changes = detector.compare(graph("/v1/orders", "orders"), graph("/v1/payments", "payments"))

        assertThat(changes.map { it.status })
            .containsExactlyInAnyOrder(IntegrationChangeStatus.ADDED, IntegrationChangeStatus.REMOVED)
    }

    private fun graph(endpoint: String, key: String = "orders"): ServiceGraph {
        val source = SourceRef("client", "client/config.yaml", "integration.$key.base-url", extractor = "RestIntegrationExtractor")
        val endpointSource = SourceRef("client", "client/config.yaml", "integration.$key.find-url", extractor = "RestIntegrationExtractor")
        val relation = ServiceRelation(
            id = "client--server",
            sourceServiceId = "client",
            targetServiceId = "server",
            protocols = setOf(RelationProtocol.REST),
            restDetails = listOf(RestRelationDetail(
                integrationKey = key,
                baseUrlRaw = "http://server",
                endpointTemplates = listOf(EndpointTemplate("find-url", endpoint, endpointSource, endpoint)),
                resolutionStrategy = ResolutionStrategy.EXACT_ID,
                confidence = 100,
                source = source,
            )),
            messagingDetails = emptyList(),
            confidence = RelationConfidence.HIGH,
            diagnostics = emptyList(),
        )
        return ServiceGraph(
            nodes = mapOf(
                "client" to ServiceNode("client", "client", true, "client/config.yaml"),
                "server" to ServiceNode("server", "server", true, "server/config.yaml"),
            ),
            relations = mapOf(relation.id to relation),
            outgoing = mapOf("client" to setOf(relation.id)),
            incoming = mapOf("server" to setOf(relation.id)),
            diagnostics = emptyList(),
        )
    }
}
