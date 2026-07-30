package com.servicegraph.catalog.graph.builder

import com.servicegraph.catalog.graph.model.RelationCandidate
import com.servicegraph.catalog.graph.model.RelationConfidence
import com.servicegraph.catalog.graph.model.ServiceRelation
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class RelationAggregator {
    fun aggregate(candidates: List<RelationCandidate>): List<ServiceRelation> =
        candidates.groupBy { it.sourceServiceId to it.targetServiceId }
            .map { (pair, items) ->
                ServiceRelation(
                    id = stableId(pair.first, pair.second),
                    sourceServiceId = pair.first,
                    targetServiceId = pair.second,
                    protocols = items.map { it.protocol }.toSortedSet(),
                    restDetails = items.mapNotNull { it.restDetail }
                        .sortedBy { it.integrationKey },
                    messagingDetails = items.mapNotNull { it.messagingDetail }
                        .sortedWith(compareBy({ it.destination }, { it.producerBinding }, { it.consumerBinding })),
                    confidence = items.minOf { it.confidence },
                    diagnostics = items.flatMap { it.diagnostics }.distinct(),
                )
            }.sortedBy { it.id }

    private fun stableId(source: String, target: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$source->$target".toByteArray(StandardCharsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }
        return "rel-$digest"
    }
}
