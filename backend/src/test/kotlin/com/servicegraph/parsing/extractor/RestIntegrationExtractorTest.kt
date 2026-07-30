package com.servicegraph.parsing.extractor

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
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

    private fun config(tree: com.fasterxml.jackson.databind.JsonNode) = ParsedServiceConfig(
        ServiceIdentity("core-lc", "core-lc", "core-lc", setOf("core-lc"), "core-lc/config.yaml"),
        tree,
    )
}
