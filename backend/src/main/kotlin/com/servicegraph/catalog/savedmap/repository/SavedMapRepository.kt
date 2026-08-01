package com.servicegraph.catalog.savedmap.repository

import com.servicegraph.catalog.savedmap.model.SavedMap

interface SavedMapRepository {
    fun list(catalogId: String, ownerId: String? = null): List<SavedMap>

    fun find(catalogId: String, savedMapId: String, ownerId: String? = null): SavedMap

    fun create(savedMap: SavedMap): SavedMap

    fun update(savedMap: SavedMap, expectedVersion: Long): SavedMap

    fun delete(catalogId: String, savedMapId: String, ownerId: String? = null)
}
