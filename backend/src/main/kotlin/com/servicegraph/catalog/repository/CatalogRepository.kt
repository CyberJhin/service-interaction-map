package com.servicegraph.catalog.repository

import com.servicegraph.catalog.model.PersistedCatalog
import com.servicegraph.catalog.model.CatalogRevision
import java.io.InputStream
import java.nio.file.Path

interface CatalogRepository {
    fun list(): List<PersistedCatalog>

    fun create(catalogId: String): Path

    fun storeSource(catalogId: String, input: InputStream): Path

    fun saveRevision(catalog: PersistedCatalog, source: ByteArray)

    fun ensureLegacyRevision(catalogId: String): PersistedCatalog

    fun listRevisions(catalogId: String): List<CatalogRevision>

    fun findRevision(catalogId: String, revisionId: String): PersistedCatalog

    fun save(catalog: PersistedCatalog)

    fun find(catalogId: String): PersistedCatalog

    fun readSourceFile(catalogId: String, relativeFilePath: String, revisionId: String? = null): ByteArray?

    fun delete(catalogId: String)

    fun workingDirectory(catalogId: String): Path
}
