package com.servicegraph.identity.repository

import com.servicegraph.identity.model.LocalUser

interface LocalUserRepository {
    fun lockInitialSetup()
    fun count(): Int
    fun adminCount(): Int
    fun findByUsername(username: String): LocalUser?
    fun findById(id: String): LocalUser?
    fun list(): List<LocalUser>
    fun create(user: LocalUser): LocalUser
    fun update(user: LocalUser): LocalUser
    fun deleteAndTransferOwnership(userId: String, replacementUserId: String): Boolean
    fun claimLegacySavedMaps(user: LocalUser)
    fun claimLegacyCatalogs(user: LocalUser)
}
