package com.servicegraph.catalog.access.repository

import com.servicegraph.catalog.access.model.CatalogMembership
import com.servicegraph.catalog.access.model.CatalogRole

interface CatalogMembershipRepository {
    fun role(catalogId: String, userId: String): CatalogRole?
    fun roles(userId: String): Map<String, CatalogRole>
    fun list(catalogId: String): List<CatalogMembership>
    fun upsert(catalogId: String, userId: String, role: CatalogRole, grantedById: String?)
    fun delete(catalogId: String, userId: String): Boolean
    fun ownerCount(catalogId: String): Int
}
