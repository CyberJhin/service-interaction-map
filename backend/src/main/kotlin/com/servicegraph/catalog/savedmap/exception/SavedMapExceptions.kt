package com.servicegraph.catalog.savedmap.exception

class SavedMapNotFoundException(
    val catalogId: String,
    val savedMapId: String,
) : RuntimeException("Saved map '$savedMapId' was not found in catalog '$catalogId'")

class SavedMapVersionConflictException(
    val savedMapId: String,
    val expectedVersion: Long,
    val actualVersion: Long,
) : RuntimeException(
    "Saved map '$savedMapId' has version $actualVersion, expected $expectedVersion",
)

class SavedMapStateTooLargeException(
    val actualBytes: Int,
    val maximumBytes: Int,
) : RuntimeException(
    "Saved map state is $actualBytes bytes, maximum allowed size is $maximumBytes bytes",
)
