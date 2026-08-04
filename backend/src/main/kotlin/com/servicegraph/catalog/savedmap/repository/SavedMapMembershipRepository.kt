package com.servicegraph.catalog.savedmap.repository

import com.servicegraph.catalog.savedmap.model.SavedMapMembership
import com.servicegraph.catalog.savedmap.model.SavedMapRole

interface SavedMapMembershipRepository {
    fun role(savedMapId: String, userId: String): SavedMapRole?
    fun roles(userId: String): Map<String, SavedMapRole>
    fun list(savedMapId: String): List<SavedMapMembership>
    fun upsert(savedMapId: String, userId: String, role: SavedMapRole, grantedById: String?)
    fun delete(savedMapId: String, userId: String): Boolean
    fun ownerCount(savedMapId: String): Int
}
