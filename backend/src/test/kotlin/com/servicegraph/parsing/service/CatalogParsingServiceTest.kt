package com.servicegraph.parsing.service

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class CatalogParsingServiceTest {
    @Test
    fun `parses fixture catalog end to end`() {
        val result = CatalogParsingService().parse(Path("../fixtures/basic-catalog"))

        assertThat(result.services).hasSize(2)
        assertThat(result.restIntegrations).hasSize(2)
        assertThat(result.messageBindings).hasSize(4)
        assertThat(result.services.map { it.identity.canonicalId })
            .isEqualTo(listOf("core-lc", "dose-adapter"))
    }

    @Test
    fun `broken YAML does not abort healthy services`() {
        val result = CatalogParsingService().parse(Path("../fixtures/invalid-yaml"))

        assertThat(result.services).hasSize(1)
        assertThat(result.services.single().identity.canonicalId).isEqualTo("healthy-service")
        assertThat(result.diagnostics.find { it.code == "YAML_PARSE_ERROR" }).isNotNull()
    }

    @Test
    fun `duplicate declared names do not merge services from different directories`() {
        val result = CatalogParsingService().parse(Path("../fixtures/duplicate-service-ids"))

        assertThat(result.services).hasSize(2)
        assertThat(result.services.map { it.identity.canonicalId })
            .isEqualTo(listOf("first-service", "second-service"))
        assertThat(result.diagnostics.find { it.code == "DUPLICATE_SERVICE_ID" }).isNull()
    }

    @Test
    fun `shallowest config is selected and remaining files are diagnosed`() {
        val result = CatalogParsingService().parse(Path("../fixtures/multiple-config-files"))

        assertThat(result.services).hasSize(1)
        assertThat(result.services.single().identity.canonicalId).isEqualTo("nested-service")
        assertThat(result.diagnostics.find { it.code == "MULTIPLE_CONFIG_FILES" }).isNotNull()
    }

    @Test
    fun `non mapping YAML root is reported as unsupported`() {
        val result = CatalogParsingService().parse(Path("../fixtures/unsupported-yaml-shape"))

        assertThat(result.services).hasSize(0)
        assertThat(result.diagnostics.find { it.code == "UNSUPPORTED_YAML_SHAPE" }).isNotNull()
        assertThat(result.diagnostics.find { it.code == "YAML_PARSE_ERROR" }).isNull()
    }

    @Test
    fun `integration review fixture covers nested rest messaging unresolved and malformed inputs`() {
        val result = CatalogParsingService().parse(Path("../fixtures/integration-change-review/v1"))

        assertThat(result.services).hasSize(4)
        assertThat(result.restIntegrations).hasSize(3)
        assertThat(result.messageBindings).hasSize(4)
        assertThat(result.diagnostics.find { it.code == "YAML_PARSE_ERROR" }).isNotNull()
        assertThat(result.restIntegrations.find { it.integrationKey == "inventory-service" }
            ?.endpointTemplates?.map { it.propertyName })
            .isEqualTo(listOf("reserve-url", "cancel-url"))
    }
}
