package com.servicegraph.parsing.security

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class YamlSecretRedactorTest {
    private val redactor = YamlSecretRedactor()
    private val mapper = ObjectMapper(YAMLFactory())

    @Test
    fun `redacts nested separator variants placeholders and values inside lists`() {
        val source = """
            database:
              password: plain-text
              user: app
            clients:
              - name: primary
                api-key: ${'$'}{API_KEY}
              - client_secret: another-secret
            tls:
              privateKey: pem-value
            safe:
              token-endpoint: https://identity/token
        """.trimIndent().toByteArray()

        val result = redactor.redact(source)
        val tree = mapper.readTree(result.content)

        assertThat(result.safelyParsed).isTrue()
        assertThat(result.redactedValues).isEqualTo(4)
        assertThat(tree.at("/database/password").asText()).isEqualTo(YamlSecretRedactor.REDACTED_VALUE)
        assertThat(tree.at("/clients/0/api-key").asText()).isEqualTo(YamlSecretRedactor.REDACTED_VALUE)
        assertThat(tree.at("/clients/1/client_secret").asText()).isEqualTo(YamlSecretRedactor.REDACTED_VALUE)
        assertThat(tree.at("/tls/privateKey").asText()).isEqualTo(YamlSecretRedactor.REDACTED_VALUE)
        assertThat(tree.at("/database/user").asText()).isEqualTo("app")
        assertThat(tree.at("/safe/token-endpoint").asText()).isEqualTo("https://identity/token")
        assertThat(result.content.toString(Charsets.UTF_8)).doesNotContain("plain-text", "API_KEY", "another-secret", "pem-value")
    }

    @Test
    fun `malformed yaml is omitted instead of returned raw`() {
        val result = redactor.redact("password: exposed\ninvalid: [".toByteArray())

        assertThat(result.safelyParsed).isFalse()
        assertThat(result.content.toString(Charsets.UTF_8))
            .isEqualTo(YamlSecretRedactor.MALFORMED_YAML_PLACEHOLDER)
            .doesNotContain("exposed")
    }
}
