package com.servicegraph.catalog.revision.dto

import com.fasterxml.jackson.databind.JsonNode

data class OpenApiRevisionDiff(
    val available: Boolean,
    val message: String?,
    val fromCollectionId: String?,
    val toCollectionId: String?,
    val services: List<OpenApiServiceContractDiff>,
    val summary: OpenApiDiffSummary,
)

data class OpenApiDiffSummary(
    val servicesCompared: Int = 0,
    val elementsAdded: Int = 0,
    val elementsRemoved: Int = 0,
    val elementsModified: Int = 0,
    val breakingChanges: Int = 0,
)

data class OpenApiDocumentMetadata(
    val hash: String,
    val specificationVersion: String,
    val originalContentType: String?,
    val compressedSizeBytes: Long,
    val uncompressedSizeBytes: Long,
)

data class OpenApiServiceContractDiff(
    val serviceId: String,
    val beforeDocument: OpenApiDocumentMetadata?,
    val afterDocument: OpenApiDocumentMetadata?,
    val changes: List<ContractElementChange>,
)

data class ContractElementChange(
    val elementType: String,
    val key: String,
    val status: IntegrationChangeStatus,
    val breaking: Boolean,
    val fieldChanges: List<ContractFieldChange>,
)

data class ContractFieldChange(
    val pointer: String,
    val beforeValue: JsonNode?,
    val afterValue: JsonNode?,
    val breaking: Boolean,
    val classificationReason: String?,
)
