package com.servicegraph.catalog.savedmap.service

import com.servicegraph.catalog.access.service.CatalogAccessService
import com.servicegraph.catalog.savedmap.exception.SavedMapNotFoundException
import com.servicegraph.catalog.savedmap.model.SavedMap
import com.servicegraph.catalog.savedmap.model.SavedMapMembership
import com.servicegraph.catalog.savedmap.model.SavedMapRole
import com.servicegraph.catalog.savedmap.model.SavedMapVisibility
import com.servicegraph.catalog.savedmap.repository.SavedMapMembershipRepository
import com.servicegraph.identity.security.CurrentActorProvider
import com.servicegraph.identity.model.LocalUser
import com.servicegraph.identity.service.LocalUserService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class SavedMapAccessService(
    @Value("\${service-map.security.enabled:false}") private val securityEnabled: Boolean,
    private val actors: CurrentActorProvider,
    private val membershipsProvider: ObjectProvider<SavedMapMembershipRepository>,
    private val usersProvider: ObjectProvider<LocalUserService>,
    private val catalogAccess: CatalogAccessService,
) {
    fun visible(maps: List<SavedMap>): List<SavedMap> {
        if (!securityEnabled) return maps.map { it.copy(currentUserRole = SavedMapRole.OWNER) }
        val roles = repository().roles(requireNotNull(actors.current().id))
        return maps.mapNotNull { map ->
            val role = roles[map.id] ?: if (map.visibility == SavedMapVisibility.SHARED) SavedMapRole.VIEWER else null
            role?.let { map.copy(currentUserRole = it) }
        }
    }

    fun requireViewer(map: SavedMap) = requireRole(map, SavedMapRole.VIEWER)
    fun requireEditor(map: SavedMap) = requireRole(map, SavedMapRole.EDITOR)
    fun requireOwner(map: SavedMap) = requireRole(map, SavedMapRole.OWNER)

    fun grantOwner(map: SavedMap): SavedMap {
        if (!securityEnabled) return map.copy(currentUserRole = SavedMapRole.OWNER)
        val actor = actors.current()
        repository().upsert(map.id, requireNotNull(actor.id), SavedMapRole.OWNER, actor.id)
        return map.copy(currentUserRole = SavedMapRole.OWNER)
    }

    fun listMembers(map: SavedMap): List<SavedMapMembership> {
        requireOwner(map)
        if (!securityEnabled) return emptyList()
        return repository().list(map.id)
    }

    fun candidateUsers(map: SavedMap): List<LocalUser> {
        requireOwner(map)
        if (!securityEnabled) return emptyList()
        return catalogAccess.eligibleUsers(map.catalogId)
    }

    @Transactional
    fun setMember(map: SavedMap, username: String, role: SavedMapRole): SavedMapMembership {
        requireOwner(map)
        val actor = actors.current()
        val user = usersProvider.getObject().findByUsername(username)
        require(catalogAccess.roleForUser(map.catalogId, user) != null) {
            "User must have access to the catalog before receiving saved map access"
        }
        val existing = repository().role(map.id, user.id)
        if (existing == SavedMapRole.OWNER && role != SavedMapRole.OWNER && repository().ownerCount(map.id) <= 1) {
            throw IllegalArgumentException("Saved map must retain at least one owner")
        }
        repository().upsert(map.id, user.id, role, actor.id)
        return repository().list(map.id).first { it.userId == user.id }
    }

    @Transactional
    fun removeMember(map: SavedMap, userId: String) {
        requireOwner(map)
        if (repository().role(map.id, userId) == SavedMapRole.OWNER && repository().ownerCount(map.id) <= 1) {
            throw IllegalArgumentException("Saved map must retain at least one owner")
        }
        if (!repository().delete(map.id, userId)) {
            throw NoSuchElementException("Saved map member '$userId' was not found")
        }
    }

    private fun requireRole(map: SavedMap, required: SavedMapRole): SavedMap {
        if (!securityEnabled) return map.copy(currentUserRole = SavedMapRole.OWNER)
        val actual = repository().role(map.id, requireNotNull(actors.current().id))
            ?: if (map.visibility == SavedMapVisibility.SHARED) SavedMapRole.VIEWER else null
            ?: throw SavedMapNotFoundException(map.catalogId, map.id)
        if (actual.level < required.level) throw AccessDeniedException("Saved map role ${required.name} is required")
        return map.copy(currentUserRole = actual)
    }

    private fun repository(): SavedMapMembershipRepository = membershipsProvider.ifAvailable
        ?: error("Saved map membership persistence is unavailable")
}
