package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class IntegrationReviewValueSanitizerTest {
    private val mapper = ObjectMapper()
    private val sanitizer = IntegrationReviewValueSanitizer(mapper)

    @Test
    fun `redacts pointer values sensitive object keys and credential patterns`() {
        val source = mapper.readTree(
            """
            {
              "pointer": "/components/schemas/Auth/example",
              "beforeValue": "Bearer bearer-must-not-leak",
              "afterValue": {"password": "password-must-not-leak"},
              "safe": "eyJabcdefghijk.abcdefghijk.abcdefghijk",
              "certificate": "-----BEGIN PRIVATE KEY-----private-must-not-leak-----END PRIVATE KEY-----"
            }
            """.trimIndent(),
        )

        val sanitized = sanitizer.sanitize(source).toString()

        assertThat(sanitized)
            .doesNotContain("bearer-must-not-leak", "password-must-not-leak", "eyJabcdefghijk", "private-must-not-leak")
            .contains("/components/schemas/Auth/example", "REDACTED")
    }
}
