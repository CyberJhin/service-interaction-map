package com.servicegraph.catalog.service

import com.servicegraph.catalog.exception.CatalogNotReadyException
import com.servicegraph.catalog.exception.UnknownAliasException
import com.servicegraph.catalog.exception.UnknownBindingException
import com.servicegraph.catalog.exception.UnknownServiceException
import com.servicegraph.catalog.dto.ServiceSourceResponse
import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.catalog.graph.model.BindingOverride
import com.servicegraph.catalog.graph.model.GraphDirection
import com.servicegraph.catalog.graph.model.GraphQuery
import com.servicegraph.catalog.graph.model.GraphView
import com.servicegraph.catalog.graph.model.RelationProtocol
import com.servicegraph.catalog.graph.model.ServiceGraph
import com.servicegraph.catalog.graph.service.GraphBuildService
import com.servicegraph.catalog.graph.service.GraphQueryService
import com.servicegraph.parsing.model.BindingDirection
import com.servicegraph.parsing.model.BrokerType
import com.servicegraph.parsing.model.DiagnosticSeverity
import com.servicegraph.parsing.security.YamlSecretRedactor
import org.springframework.stereotype.Service
import java.time.Instant

@Service
class CatalogService(
    private val repository: CatalogRepository,
    private val graphQueryService: GraphQueryService,
    private val graphBuildService: GraphBuildService,
    private val yamlSecretRedactor: YamlSecretRedactor,
) {
    fun get(catalogId: String): PersistedCatalog = repository.ensureLegacyRevision(catalogId)

    fun get(catalogId: String, revisionId: String?): PersistedCatalog =
        if (revisionId == null) get(catalogId) else repository.findRevision(catalogId, revisionId)

    fun revisions(catalogId: String) = repository.listRevisions(catalogId)

    fun serviceSource(catalogId: String, serviceId: String, revisionId: String? = null): ServiceSourceResponse {
        val catalog = get(catalogId, revisionId)
        val service = catalog.parsingResult?.services
            ?.find { it.identity.canonicalId == serviceId }
            ?: throw NoSuchElementException("Source configuration for service '$serviceId' was not found")
        val relativeFilePath = service.identity.sourceFile
        val bytes = repository.readSourceFile(catalogId, relativeFilePath, revisionId)
            ?: throw NoSuchElementException("Source configuration '$relativeFilePath' was not found in the archive")
        // Defense in depth for archives created before redacted-at-rest storage was introduced.
        val safeBytes = yamlSecretRedactor.redact(bytes).content
        val content = safeBytes.toString(Charsets.UTF_8)
        return ServiceSourceResponse(
            serviceId = serviceId,
            relativeFilePath = relativeFilePath,
            content = content,
            sizeBytes = safeBytes.size,
            lineCount = if (content.isEmpty()) 0 else content.count { it == '\n' } + 1,
            redacted = true,
        )
    }

    fun graph(
        catalogId: String,
        root: String,
        depth: Int,
        direction: GraphDirection,
        protocols: Set<RelationProtocol>,
        includeUnresolved: Boolean,
        includeSelfLoops: Boolean,
        search: String?,
        revisionId: String? = null,
    ): GraphView = graphQueryService.query(
        readyGraph(catalogId, revisionId),
        GraphQuery(
            rootServiceId = root,
            maxDepth = depth,
            direction = direction,
            protocols = protocols,
            includeUnresolved = includeUnresolved,
            includeSelfLoops = includeSelfLoops,
            search = search,
        ),
    )

    fun updateAlias(catalogId: String, logicalName: String, targetServiceId: String): PersistedCatalog {
        val catalog = repository.find(catalogId)
        val parsingResult = catalog.parsingResult ?: throw CatalogNotReadyException(catalogId)
        if (parsingResult.services.none { it.identity.canonicalId == targetServiceId }) {
            throw UnknownServiceException(targetServiceId)
        }
        val aliases = catalog.aliases + (logicalName to targetServiceId)
        return saveRebuilt(catalog, aliases, catalog.bindingOverrides)
    }

    fun deleteAlias(catalogId: String, logicalName: String): PersistedCatalog {
        val catalog = repository.find(catalogId)
        if (logicalName !in catalog.aliases) {
            throw UnknownAliasException(logicalName)
        }
        return saveRebuilt(catalog, catalog.aliases - logicalName, catalog.bindingOverrides)
    }

    fun updateBindingOverride(
        catalogId: String,
        serviceId: String,
        bindingName: String,
        direction: BindingDirection?,
        brokerType: BrokerType?,
    ): PersistedCatalog {
        if (direction == null && brokerType == null) {
            throw IllegalArgumentException("At least direction or broker must be provided")
        }
        val catalog = repository.find(catalogId)
        val parsingResult = catalog.parsingResult ?: throw CatalogNotReadyException(catalogId)
        val binding = parsingResult.messageBindings.find {
            it.ownerServiceId == serviceId && it.bindingName == bindingName
        } ?: throw UnknownBindingException(serviceId, bindingName)
        val serviceOverrides = catalog.bindingOverrides[serviceId].orEmpty() +
            (binding.bindingName to BindingOverride(direction, brokerType))
        val overrides = catalog.bindingOverrides + (serviceId to serviceOverrides)
        return saveRebuilt(catalog, catalog.aliases, overrides)
    }

    fun deleteBindingOverride(
        catalogId: String,
        serviceId: String,
        bindingName: String,
    ): PersistedCatalog {
        val catalog = repository.find(catalogId)
        val serviceOverrides = catalog.bindingOverrides[serviceId].orEmpty()
        if (bindingName !in serviceOverrides) throw UnknownBindingException(serviceId, bindingName)
        val remaining = serviceOverrides - bindingName
        val overrides = if (remaining.isEmpty()) {
            catalog.bindingOverrides - serviceId
        } else {
            catalog.bindingOverrides + (serviceId to remaining)
        }
        return saveRebuilt(catalog, catalog.aliases, overrides)
    }

    private fun saveRebuilt(
        catalog: PersistedCatalog,
        aliases: Map<String, String>,
        bindingOverrides: Map<String, Map<String, BindingOverride>>,
    ): PersistedCatalog {
        val parsingResult = catalog.parsingResult ?: throw CatalogNotReadyException(catalog.catalogId)
        val graph = graphBuildService.build(parsingResult, aliases, bindingOverrides)
        val updated = catalog.copy(
            aliases = aliases,
            bindingOverrides = bindingOverrides,
            graph = graph,
            updatedAt = Instant.now(),
            summary = catalog.summary?.copy(
                relations = graph.relations.size,
                warnings = graph.diagnostics.count { it.severity == DiagnosticSeverity.WARNING },
                errors = graph.diagnostics.count { it.severity == DiagnosticSeverity.ERROR },
            ),
        )
        repository.save(updated)
        return updated
    }

    fun delete(catalogId: String) = repository.delete(catalogId)

    fun readyGraph(catalogId: String, revisionId: String? = null): ServiceGraph =
        get(catalogId, revisionId).graph ?: throw CatalogNotReadyException(catalogId)
}
