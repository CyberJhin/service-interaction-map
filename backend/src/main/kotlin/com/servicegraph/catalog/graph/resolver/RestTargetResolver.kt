package com.servicegraph.catalog.graph.resolver

import com.servicegraph.catalog.graph.model.ResolutionCandidate
import com.servicegraph.catalog.graph.model.ResolutionResult
import com.servicegraph.catalog.graph.model.ResolutionStrategy
import com.servicegraph.parsing.model.ServiceIdentity
import com.servicegraph.parsing.resolver.ServiceIdentityResolver

class RestTargetResolver(
    removablePrefixes: List<String> = listOf("it-", "int-", "integration-"),
    private val similarityThreshold: Int = 50,
) {
    private val identityNormalizer = ServiceIdentityResolver()
    private val prefixes = removablePrefixes.map {
        it.trim().lowercase()
            .replace(Regex("[_\\s]+"), "-")
            .replace(Regex("-+"), "-")
    }

    fun resolve(
        logicalName: String,
        services: List<ServiceIdentity>,
        aliases: Map<String, String> = emptyMap(),
    ): ResolutionResult {
        val logical = normalize(logicalName)

        uniqueMatch(
            services.filter { it.canonicalId == logical },
            ResolutionStrategy.EXACT_ID,
            100,
        )?.let { return it }

        aliases.entries.firstOrNull { normalize(it.key) == logical }?.let { alias ->
            val target = normalize(alias.value)
            val matches = services.filter {
                it.canonicalId == target || it.aliases.any { value -> normalize(value) == target }
            }
            uniqueMatch(matches, ResolutionStrategy.EXACT_ALIAS, 100)?.let { return it }
        }

        val serviceAliasMatches = services.filter { identity ->
            identity.aliases.any { normalize(it) == logical }
        }
        uniqueMatch(serviceAliasMatches, ResolutionStrategy.EXACT_ALIAS, 95)?.let { return it }

        val withoutPrefix = prefixes.fold(logical) { value, prefix ->
            if (value.startsWith(prefix)) value.removePrefix(prefix) else value
        }
        if (withoutPrefix != logical) {
            val normalizedMatches = services.filter { identity ->
                identity.canonicalId == withoutPrefix ||
                    identity.aliases.any { normalize(it) == withoutPrefix }
            }
            uniqueMatch(normalizedMatches, ResolutionStrategy.NORMALIZED, 90)?.let { return it }
        }

        val scored = services.map { identity ->
            ResolutionCandidate(
                targetServiceId = identity.canonicalId,
                strategy = ResolutionStrategy.TOKEN_SIMILARITY,
                confidence = similarity(logical, identity.canonicalId),
            )
        }.filter { it.confidence >= similarityThreshold }
        if (scored.isEmpty()) return ResolutionResult.Unresolved(logicalName)
        val bestScore = scored.maxOf { it.confidence }
        val best = scored.filter { it.confidence == bestScore }.sortedBy { it.targetServiceId }
        return if (best.size == 1) {
            best.single().let {
                ResolutionResult.Resolved(it.targetServiceId, it.strategy, it.confidence)
            }
        } else {
            ResolutionResult.Ambiguous(best)
        }
    }

    private fun uniqueMatch(
        matches: List<ServiceIdentity>,
        strategy: ResolutionStrategy,
        confidence: Int,
    ): ResolutionResult? = when {
        matches.isEmpty() -> null
        matches.size == 1 -> ResolutionResult.Resolved(
            matches.single().canonicalId,
            strategy,
            confidence,
        )
        else -> ResolutionResult.Ambiguous(
            matches.map {
                ResolutionCandidate(it.canonicalId, strategy, confidence)
            }.distinctBy { it.targetServiceId }.sortedBy { it.targetServiceId },
        )
    }

    private fun similarity(left: String, right: String): Int {
        val leftTokens = tokens(left)
        val rightTokens = tokens(right)
        if (leftTokens.isEmpty() || rightTokens.isEmpty()) return 0
        val intersection = leftTokens.intersect(rightTokens).size
        return intersection * 100 / maxOf(leftTokens.size, rightTokens.size)
    }

    private fun tokens(value: String): Set<String> =
        normalize(value).split('-').filter(String::isNotBlank).toSet()

    private fun normalize(value: String) = identityNormalizer.normalize(value)
}
