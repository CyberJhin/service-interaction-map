package com.servicegraph.catalog.access.service

import com.servicegraph.catalog.access.dto.CatalogSummaryResponse
import com.servicegraph.catalog.access.dto.UserCatalogAccessResponse
import com.servicegraph.catalog.access.model.CatalogMembership
import com.servicegraph.catalog.access.model.CatalogRole
import com.servicegraph.catalog.access.repository.CatalogMembershipRepository
import com.servicegraph.catalog.repository.CatalogRepository
import com.servicegraph.identity.model.UserRole
import com.servicegraph.identity.model.LocalUser
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.identity.service.LocalUserService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class CatalogAccessService(
    @Value("\${service-map.security.enabled:false}") private val securityEnabled: Boolean,
    private val actors: CurrentActorProvider,
    private val membershipsProvider: ObjectProvider<CatalogMembershipRepository>,
    private val catalogs: CatalogRepository,
    private val usersProvider: ObjectProvider<LocalUserService>,
) {
    fun listCatalogs(): List<CatalogSummaryResponse> {
        val actor = actors.current()
        val roles = if (!securityEnabled || actor.role == UserRole.ADMIN) emptyMap() else repository().roles(requireNotNull(actor.id))
        return catalogs.list().mapNotNull { catalog ->
            val role = if (!securityEnabled || actor.role == UserRole.ADMIN) CatalogRole.OWNER else roles[catalog.catalogId]
            role?.let {
                CatalogSummaryResponse(
                    catalog.catalogId,
                    catalog.name,
                    catalog.status,
                    catalog.summary,
                    catalog.currentRevisionNumber,
                    catalog.updatedAt,
                    it,
                )
            }
        }
    }

    fun role(catalogId: String): CatalogRole {
        catalogs.find(catalogId)
        val actor = actors.current()
        if (!securityEnabled || actor.role == UserRole.ADMIN) return CatalogRole.OWNER
        return repository().role(catalogId, requireNotNull(actor.id))
            ?: throw AccessDeniedException("Catalog access is denied")
    }

    fun requireViewer(catalogId: String) = requireRole(catalogId, CatalogRole.VIEWER)
    fun requireEditor(catalogId: String) = requireRole(catalogId, CatalogRole.EDITOR)
    fun requireOwner(catalogId: String) = requireRole(catalogId, CatalogRole.OWNER)

    fun roleForUser(catalogId: String, user: LocalUser): CatalogRole? {
        catalogs.find(catalogId)
        if (!securityEnabled || user.role == UserRole.ADMIN) return CatalogRole.OWNER
        return repository().role(catalogId, user.id)
    }

    fun grantOwner(catalogId: String) {
        if (!securityEnabled) return
        val actor = actors.current()
        repository().upsert(catalogId, requireNotNull(actor.id), CatalogRole.OWNER, actor.id)
    }

    fun listMembers(catalogId: String): List<CatalogMembership> {
        requireOwner(catalogId)
        if (!securityEnabled) return emptyList()
        return repository().list(catalogId)
    }

    fun candidateUsers(catalogId: String): List<LocalUser> {
        requireOwner(catalogId)
        if (!securityEnabled) return emptyList()
        return usersProvider.getObject().list().filter { it.enabled }
    }

    fun eligibleUsers(catalogId: String): List<LocalUser> {
        catalogs.find(catalogId)
        if (!securityEnabled) return emptyList()
        val explicitUserIds = repository().list(catalogId).mapTo(mutableSetOf()) { it.userId }
        return usersProvider.getObject().list().filter {
            it.enabled && (it.role == UserRole.ADMIN || it.id in explicitUserIds)
        }
    }

    fun accessForUser(userId: String): List<UserCatalogAccessResponse> {
        val user = usersProvider.getObject().find(userId)
        val explicitRoles = repository().roles(userId)
        return catalogs.list().map { catalog ->
            UserCatalogAccessResponse(
                catalogId = catalog.catalogId,
                name = catalog.name,
                role = if (user.role == UserRole.ADMIN) CatalogRole.OWNER else explicitRoles[catalog.catalogId],
                inherited = user.role == UserRole.ADMIN,
            )
        }
    }

    @Transactional
    fun setMember(catalogId: String, username: String, role: CatalogRole): CatalogMembership {
        requireOwner(catalogId)
        val actor = actors.current()
        val user = usersProvider.getObject().findByUsername(username)
        val existing = repository().role(catalogId, user.id)
        if (existing == CatalogRole.OWNER && role != CatalogRole.OWNER && repository().ownerCount(catalogId) <= 1) {
            throw IllegalArgumentException("Catalog must retain at least one owner")
        }
        repository().upsert(catalogId, user.id, role, actor.id)
        return repository().list(catalogId).first { it.userId == user.id }
    }

    @Transactional
    fun removeMember(catalogId: String, userId: String) {
        requireOwner(catalogId)
        if (repository().role(catalogId, userId) == CatalogRole.OWNER && repository().ownerCount(catalogId) <= 1) {
            throw IllegalArgumentException("Catalog must retain at least one owner")
        }
        if (!repository().delete(catalogId, userId)) throw NoSuchElementException("Catalog member '$userId' was not found")
    }

    private fun requireRole(catalogId: String, required: CatalogRole): CatalogRole {
        val actual = role(catalogId)
        if (actual.level < required.level) throw AccessDeniedException("Catalog role ${required.name} is required")
        return actual
    }

    private fun repository(): CatalogMembershipRepository = membershipsProvider.ifAvailable
        ?: error("Catalog membership persistence is unavailable")
}
