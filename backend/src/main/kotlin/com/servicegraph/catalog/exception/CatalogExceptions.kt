package com.servicegraph.catalog.exception

class CatalogNotFoundException(
    val catalogId: String,
) : RuntimeException("Catalog '$catalogId' was not found")

class CatalogNotReadyException(catalogId: String) :
    RuntimeException("Catalog '$catalogId' is not ready")

class CatalogImportException(
    val code: String,
    message: String,
) : RuntimeException(message)

class DuplicateCatalogRevisionException(sourceHash: String) :
    RuntimeException("An identical catalog revision already exists (SHA-256: $sourceHash)")

class UnknownServiceException(serviceId: String) :
    RuntimeException("Service '$serviceId' was not found")

class UnknownBindingException(serviceId: String, bindingName: String) :
    RuntimeException("Binding '$bindingName' was not found for service '$serviceId'")

class UnknownAliasException(logicalName: String) :
    RuntimeException("Alias '$logicalName' was not found")
