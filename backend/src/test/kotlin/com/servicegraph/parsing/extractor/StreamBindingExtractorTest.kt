package com.servicegraph.parsing.extractor

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.servicegraph.parsing.model.BindingDirection
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.ParsedServiceConfig
import com.servicegraph.parsing.model.ServiceIdentity
import org.junit.jupiter.api.Test

class StreamBindingExtractorTest {
    private val mapper = ObjectMapper(YAMLFactory())
    private val extractor = StreamBindingExtractor()

    @Test
    fun `detects suffix directions aliases and binder registry`() {
        val tree = mapper.readTree(
            """
            spring:
              cloud:
                stream:
                  defaultBinder: kafka-main
                  binders:
                    kafka-main:
                      type: kafka
                    broker-two:
                      type: rabbit
                  function:
                    bindings:
                      send-in-0: customInput
                  bindings:
                    customInput:
                      destination: inbound.events
                      group: app
                    publish-out-1:
                      destination: outbound.events
                    legacy:
                      destination: legacy.events
                      binder: broker-two
            """.trimIndent(),
        )

        val result = extractor.extract(config(tree))

        assertThat(result).hasSize(3)
        assertThat(result.first { it.bindingName == "customInput" }.direction)
            .isEqualTo(BindingDirection.CONSUMER)
        assertThat(result.first { it.bindingName == "publish-out-1" }.direction)
            .isEqualTo(BindingDirection.PRODUCER)
        assertThat(result.first { it.bindingName == "publish-out-1" }.brokerType)
            .isEqualTo(BrokerType.KAFKA)
        assertThat(result.first { it.bindingName == "legacy" }.brokerType)
            .isEqualTo(BrokerType.RABBITMQ)
        assertThat(result.first { it.bindingName == "legacy" }.direction)
            .isEqualTo(BindingDirection.UNKNOWN)
    }

    @Test
    fun `group alone infers consumer but absence of group does not infer producer`() {
        val tree = mapper.readTree(
            """
            spring:
              cloud:
                stream:
                  bindings:
                    grouped:
                      destination: input
                      group: workers
                    ungrouped:
                      destination: unknown
            """.trimIndent(),
        )

        val result = extractor.extract(config(tree))

        assertThat(result.first { it.bindingName == "grouped" }.direction)
            .isEqualTo(BindingDirection.CONSUMER)
        assertThat(result.first { it.bindingName == "ungrouped" }.direction)
            .isEqualTo(BindingDirection.UNKNOWN)
    }

    @Test
    fun `supports kebab case defaults explicit binding lists and comma separated destinations`() {
        val tree = mapper.readTree(
            """
            spring:
              cloud:
                stream:
                  binders:
                    rabbit_binder:
                      type: rabbit
                    input-legal-entity-kafka:
                      type: kafka
                  default-binder: rabbit_binder
                  input-bindings: customKafkaInput
                  output-bindings: relationsEventProducer;clientsSnapshotTakenEventProducer
                  bindings:
                    commonMessageConsumer-in-0:
                      destination: "client.cmd.clients-snapshot.0, domain.evt, application.cmd.remove-relation.0"
                      group: adapter.mdm
                    customKafkaInput:
                      binder: input-legal-entity-kafka
                      destination: vtb-integration-mdm-cs-organization-etalon
                    relationsEventProducer:
                      destination: client.evt.organization-related-clients.0
            """.trimIndent(),
        )

        val result = extractor.extract(config(tree))

        assertThat(result).hasSize(5)
        assertThat(result.filter { it.bindingName == "commonMessageConsumer-in-0" }.map { it.destination })
            .isEqualTo(
                listOf(
                    "client.cmd.clients-snapshot.0",
                    "domain.evt",
                    "application.cmd.remove-relation.0",
                ),
            )
        assertThat(result.first { it.bindingName == "commonMessageConsumer-in-0" }.brokerType)
            .isEqualTo(BrokerType.RABBITMQ)
        assertThat(result.first { it.bindingName == "customKafkaInput" }.direction)
            .isEqualTo(BindingDirection.CONSUMER)
        assertThat(result.first { it.bindingName == "customKafkaInput" }.brokerType)
            .isEqualTo(BrokerType.KAFKA)
        assertThat(result.first { it.bindingName == "relationsEventProducer" }.direction)
            .isEqualTo(BindingDirection.PRODUCER)
    }

    private fun config(tree: com.fasterxml.jackson.databind.JsonNode) = ParsedServiceConfig(
        ServiceIdentity("core-lc", "core-lc", "core-lc", setOf("core-lc"), "core-lc/config.yaml"),
        tree,
    )
}
