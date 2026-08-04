package com.servicegraph.openapi.service

import com.servicegraph.identity.model.UserRole
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.openapi.dto.OpenApiProfileDraftRequest
import com.servicegraph.openapi.dto.OpenApiProfileResponse
import com.servicegraph.openapi.dto.OpenApiUrlPreviewItemResponse
import com.servicegraph.openapi.dto.OpenApiUrlPreviewResponse
import com.servicegraph.openapi.dto.PreviewOpenApiProfileRequest
import com.servicegraph.openapi.dto.UpdateOpenApiProfileRequest
import com.servicegraph.openapi.dto.toResponse
import com.servicegraph.openapi.exception.OpenApiProfileNotFoundException
import com.servicegraph.openapi.exception.OpenApiProfileVersionConflictException
import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiRoutingGroup
import com.servicegraph.openapi.model.OpenApiRoutingRule
import com.servicegraph.openapi.model.OpenApiSource
import com.servicegraph.openapi.repository.OpenApiProfileRepository
import com.servicegraph.openapi.security.OpenApiUrlPolicy
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class OpenApiProfileService(
    private val repository: OpenApiProfileRepository,
    private val actors: CurrentActorProvider,
    private val urlPolicy: OpenApiUrlPolicy,
) {
    fun get(profileId: String = "dev"): OpenApiProfileResponse {
        requireAdmin()
        return find(profileId).toResponse()
    }

    @Transactional
    fun update(request: UpdateOpenApiProfileRequest, profileId: String = "dev"): OpenApiProfileResponse {
        val actor = requireAdmin()
        val current = find(profileId)
        if (request.expectedVersion != current.version) {
            throw OpenApiProfileVersionConflictException(request.expectedVersion, current.version)
        }
        val updated = fromDraft(request.profile, current).copy(
            version = current.version + 1,
            updatedAt = Instant.now(),
            updatedById = actor.id,
        )
        validate(updated)
        if (!repository.update(updated, current.version)) {
            val actual = find(profileId).version
            throw OpenApiProfileVersionConflictException(current.version, actual)
        }
        repository.recordAudit(
            action = "PROFILE_UPDATED",
            profileId = profileId,
            actorId = actor.id,
            actorName = actor.displayName,
            details = mapOf("oldVersion" to current.version, "newVersion" to updated.version),
        )
        return updated.toResponse()
    }

    fun preview(request: PreviewOpenApiProfileRequest, profileId: String = "dev"): OpenApiUrlPreviewResponse {
        requireAdmin()
        val current = find(profileId)
        val profile = request.profile?.let { fromDraft(it, current) } ?: current
        validate(profile)
        val group = if (request.serviceId.startsWith(profile.prefixMatch, ignoreCase = true)) {
            OpenApiRoutingGroup.PREFIX
        } else {
            OpenApiRoutingGroup.DEFAULT
        }
        val byId = profile.sources.associateBy { it.id }
        val items = profile.routing.asSequence()
            .filter { it.group == group }
            .sortedBy { it.priority }
            .mapNotNull { rule -> byId[rule.sourceId]?.takeIf { it.enabled }?.let { rule to it } }
            .mapIndexed { index, (rule, source) ->
                OpenApiUrlPreviewItemResponse(
                    order = index + 1,
                    sourceId = source.id,
                    sourceName = source.displayName,
                    sourceKind = source.kind,
                    url = urlPolicy.buildUrl(source.urlTemplate, request.serviceId, profile.allowedHosts).toString(),
                )
            }
            .toList()
        return OpenApiUrlPreviewResponse(request.serviceId, group, profile.prefixMatch, items)
    }

    fun currentProfile(): OpenApiProfile = find("dev")

    fun effectiveProfile(draft: OpenApiProfileDraftRequest?): OpenApiProfile {
        requireAdmin()
        val current = find("dev")
        return draft?.let { fromDraft(it, current).also(::validate) } ?: current
    }

    private fun fromDraft(draft: OpenApiProfileDraftRequest, current: OpenApiProfile): OpenApiProfile {
        val sources = draft.sources.map { source ->
            OpenApiSource(
                id = source.id?.trim()?.takeIf(String::isNotEmpty)
                    ?: "source-${UUID.randomUUID().toString().take(36)}",
                displayName = source.displayName.trim(),
                kind = source.kind,
                urlTemplate = source.urlTemplate.trim(),
                enabled = source.enabled,
            )
        }
        return current.copy(
            displayName = draft.displayName.trim(),
            active = draft.active,
            prefixMatch = draft.prefixMatch.trim(),
            maxParallelRequests = draft.maxParallelRequests,
            connectTimeoutMs = draft.connectTimeoutMs,
            readTimeoutMs = draft.readTimeoutMs,
            maxDocumentBytes = draft.maxDocumentBytes,
            maxRetries = draft.maxRetries,
            allowedHosts = urlPolicy.validateAllowedHosts(draft.allowedHosts),
            sources = sources,
            routing = draft.routing.map { OpenApiRoutingRule(it.group, it.sourceId.trim(), it.priority) },
        )
    }

    private fun validate(profile: OpenApiProfile) {
        require(profile.prefixMatch.length <= 100) { "Prefix rule is too long" }
        require(profile.sources.map { it.id }.distinct().size == profile.sources.size) { "Source IDs must be unique" }
        profile.sources.forEach { source ->
            require(Regex("^[a-z0-9][a-z0-9-]{0,47}$").matches(source.id)) { "Invalid source ID '${source.id}'" }
            urlPolicy.buildUrl(source.urlTemplate, "order-service", profile.allowedHosts)
        }
        val sourceIds = profile.sources.mapTo(mutableSetOf()) { it.id }
        require(profile.routing.all { it.sourceId in sourceIds }) { "Routing references an unknown source" }
        OpenApiRoutingGroup.entries.forEach { group ->
            val rules = profile.routing.filter { it.group == group }
            require(rules.isNotEmpty()) { "Routing group $group must not be empty" }
            require(rules.map { it.sourceId }.distinct().size == rules.size) { "Routing group $group contains duplicate sources" }
            require(rules.map { it.priority }.distinct().size == rules.size) { "Routing group $group contains duplicate priorities" }
        }
        if (profile.active) {
            require(profile.sources.any { it.enabled }) { "Active profile must contain an enabled source" }
        }
    }

    private fun find(profileId: String): OpenApiProfile = repository.find(profileId)
        ?: throw OpenApiProfileNotFoundException(profileId)

    private fun requireAdmin() = actors.current().also {
        if (it.role != UserRole.ADMIN) throw AccessDeniedException("System administrator role is required")
    }
}
