package com.servicegraph.catalog.graph.resolver

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import com.servicegraph.catalog.graph.model.ResolutionResult
import com.servicegraph.catalog.graph.model.ResolutionStrategy
import com.servicegraph.parsing.model.ServiceIdentity
import org.junit.jupiter.api.Test

class RestTargetResolverTest {
    private val resolver = RestTargetResolver()
    private val services = listOf(
        service("dose-adapter"),
        service("ecm-adapter"),
        service("document-adapter"),
        service("document-service"),
    )

    @Test
    fun `uses strict resolution strategy order`() {
        val exact = resolver.resolve("dose-adapter", services) as ResolutionResult.Resolved
        assertThat(exact.strategy).isEqualTo(ResolutionStrategy.EXACT_ID)

        val alias = resolver.resolve(
            "legacy-ecm",
            services,
            mapOf("legacy-ecm" to "ecm-adapter"),
        ) as ResolutionResult.Resolved
        assertThat(alias.targetServiceId).isEqualTo("ecm-adapter")
        assertThat(alias.strategy).isEqualTo(ResolutionStrategy.EXACT_ALIAS)

        val normalized = resolver.resolve("it-dose-adapter", services) as ResolutionResult.Resolved
        assertThat(normalized.targetServiceId).isEqualTo("dose-adapter")
        assertThat(normalized.strategy).isEqualTo(ResolutionStrategy.NORMALIZED)
    }

    @Test
    fun `does not pick one of equally scored candidates`() {
        val result = resolver.resolve("it-document", services)

        assertThat(result).isInstanceOf<ResolutionResult.Ambiguous>()
        assertThat((result as ResolutionResult.Ambiguous).candidates).hasSize(2)
    }

    @Test
    fun `returns unresolved logical name`() {
        val result = resolver.resolve("missing-target", services)

        assertThat(result).isEqualTo(ResolutionResult.Unresolved("missing-target"))
    }

    private fun service(id: String) = ServiceIdentity(id, id, id, setOf(id), "$id/config.yaml")
}
