package com.servicegraph.catalog.repository

import com.servicegraph.catalog.model.PersistedCatalog
import java.io.InputStream
import java.nio.file.Path

interface CatalogRepository {
    fun create(catalogId: String): Path

    fun storeSource(catalogId: String, input: InputStream): Path

    fun save(catalog: PersistedCatalog)

    fun find(catalogId: String): PersistedCatalog

    fun readSourceFile(catalogId: String, relativeFilePath: String): ByteArray?

    fun delete(catalogId: String)

    fun workingDirectory(catalogId: String): Path
}
