package com.servicegraph.parsing.resolver

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class ServiceIdentityResolverTest {
    private val resolver = ServiceIdentityResolver()
    private val mapper = ObjectMapper(YAMLFactory())

    @Test
    fun `directory name has priority and declared name remains an alias`() {
        val root = Path("catalog")
        val config = root.resolve("Some_Service/config.yaml")
        val tree = mapper.readTree("spring:\n  application:\n    name: ' Core__LC  '\n")

        val identity = resolver.resolve(config, root, tree)

        assertThat(identity.canonicalId).isEqualTo("some-service")
        assertThat(identity.directoryName).isEqualTo("Some_Service")
        assertThat(identity.aliases).contains("some-service")
        assertThat(identity.aliases).contains("core-lc")
        assertThat(identity.sourceFile).isEqualTo("Some_Service/config.yaml")
    }

    @Test
    fun `directory name is used when application name is missing`() {
        val root = Path("catalog")
        val config = root.resolve("ECM_Adapter/config.yml")

        val identity = resolver.resolve(config, root, mapper.readTree("{}"))

        assertThat(identity.canonicalId).isEqualTo("ecm-adapter")
    }

    @Test
    fun `placeholder application name is ignored in favor of top-level directory`() {
        val root = Path("catalog")
        val config = root.resolve("legal-entity-adapter/profile/config.yml")
        val tree = mapper.readTree("spring:\n  application:\n    name: '\${SERVICE_NAME}'\n")

        val identity = resolver.resolve(config, root, tree)

        assertThat(identity.canonicalId).isEqualTo("legal-entity-adapter")
        assertThat(identity.directoryName).isEqualTo("legal-entity-adapter")
        assertThat(identity.aliases).isEqualTo(setOf("legal-entity-adapter"))
    }
}
