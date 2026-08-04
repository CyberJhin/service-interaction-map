package com.servicegraph.openapi.exception

class OpenApiProfileNotFoundException(profileId: String) :
    RuntimeException("OpenAPI profile '$profileId' was not found")

class OpenApiProfileVersionConflictException(
    val expectedVersion: Long,
    val actualVersion: Long,
) : RuntimeException("OpenAPI profile changed: expected version $expectedVersion, actual version $actualVersion")

class OpenApiUrlRejectedException(message: String) : IllegalArgumentException(message)
