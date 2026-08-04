package com.servicegraph.parsing.extractor

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.containsExactlyInAnyOrder
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.servicegraph.parsing.model.ParsedServiceConfig
import com.servicegraph.parsing.model.ServiceIdentity
import org.junit.jupiter.api.Test

class RestIntegrationExtractorTest {
    private val mapper = ObjectMapper(YAMLFactory())

    @Test
    fun `extracts base url endpoints and preserves placeholders`() {
        val tree = mapper.readTree(
            """
            integration:
              it-ecm-adapter:
                base-url: ${'$'}{ECM_URL}
                save-file: ${'$'}{integration.it-ecm-adapter.base-url}/uploads
                retries: 3
              ignored:
                host: localhost
            """.trimIndent(),
        )

        val result = RestIntegrationExtractor().extract(config(tree))

        assertThat(result).hasSize(1)
        assertThat(result.single().baseUrlRaw).isEqualTo("\${ECM_URL}")
        assertThat(result.single().endpointTemplates).hasSize(1)
        assertThat(result.single().endpointTemplates.single().rawValue)
            .isEqualTo("\${integration.it-ecm-adapter.base-url}/uploads")
    }

    @Test
    fun `extracts endpoint urls recursively from nested integration groups`() {
        val tree = mapper.readTree(
            """
            integration:
              core-applications:
                base-url: ${'$'}{INTNEW_CORE_APPLICATIONS_BASE_URL}
                application:
                  create-url: ${'$'}{integration.core-applications.base-url}/applications
                  delete-url: ${'$'}{integration.core-applications.base-url}/applications/{applicationId}
                secured-obligation:
                  create-url: ${'$'}{integration.core-applications.base-url}/applications/{applicationId}/secured-obligations
                beneficiary:
                  create-url: ${'$'}{integration.core-applications.base-url}/beneficiaries
                procurement:
                  base-url: ${'$'}{integration.core-applications.base-url}/applications/{applicationId}
                  create-url: ${'$'}{integration.core-applications.procurement.base-url}/procurement
            """.trimIndent(),
        )

        val integration = RestIntegrationExtractor().extract(config(tree)).single()

        assertThat(integration.endpointTemplates.map { it.propertyName }).containsExactlyInAnyOrder(
            "application.create-url",
            "application.delete-url",
            "secured-obligation.create-url",
            "beneficiary.create-url",
            "procurement.create-url",
        )
        assertThat(integration.endpointTemplates.first { it.propertyName == "beneficiary.create-url" }.source.yamlPath)
            .isEqualTo("integration.core-applications.beneficiary.create-url")
        assertThat(integration.endpointTemplates.first { it.propertyName == "procurement.create-url" }.resolvedValue)
            .isEqualTo("\${INTNEW_CORE_APPLICATIONS_BASE_URL}/applications/{applicationId}/procurement")
    }

    private fun config(tree: com.fasterxml.jackson.databind.JsonNode) = ParsedServiceConfig(
        ServiceIdentity("core-lc", "core-lc", "core-lc", setOf("core-lc"), "core-lc/config.yaml"),
        tree,
    )
}
