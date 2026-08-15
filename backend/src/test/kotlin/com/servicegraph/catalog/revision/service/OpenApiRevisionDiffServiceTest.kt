package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.catalog.revision.dto.ContractCompatibility
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.repository.InMemoryOpenApiCollectionRepository
import com.servicegraph.openapi.storage.OpenApiDocumentStorage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class OpenApiRevisionDiffServiceTest {
    @TempDir lateinit var temp: Path
    private val mapper = ObjectMapper().findAndRegisterModules()
    private lateinit var repository: InMemoryOpenApiCollectionRepository
    private lateinit var storage: OpenApiDocumentStorage
    private lateinit var service: OpenApiRevisionDiffService

    @BeforeEach
    fun setUp() {
        repository = InMemoryOpenApiCollectionRepository()
        storage = OpenApiDocumentStorage(temp.toString())
        service = OpenApiRevisionDiffService(repository, mapper, storage)
    }

    @Test fun classifiesRemovedOperationAsBreaking() = assertBreaking(
        spec(paths = """"/orders":{"get":{"responses":{"200":{"description":"ok"}}}}"""),
        spec(paths = ""),
        "OPERATION",
    )

    @Test fun classifiesRemovedResponseAsBreaking() = assertBreaking(
        operationSpec(""""200":{"description":"ok"},"404":{"description":"missing"}"""),
        operationSpec(""""200":{"description":"ok"}"""),
        "responses",
    )

    @Test fun classifiesSchemaTypeChangeAsBreaking() = assertBreaking(
        schemaSpec("""{"type":"object","properties":{"id":{"type":"string"}}}"""),
        schemaSpec("""{"type":"object","properties":{"id":{"type":"integer"}}}"""),
        "type",
    )

    @Test fun classifiesRemovedEnumValueAsBreaking() = assertBreaking(
        schemaSpec("""{"type":"string","enum":["NEW","DONE"]}"""),
        schemaSpec("""{"type":"string","enum":["NEW"]}"""),
        "enum",
    )

    @Test fun classifiesAddedRequiredPropertyWhenRequiredAlreadyExistsAsBreaking() = assertBreaking(
        schemaSpec("""{"type":"object","required":["id"],"properties":{"id":{"type":"string"}}}"""),
        schemaSpec("""{"type":"object","required":["id","name"],"properties":{"id":{"type":"string"},"name":{"type":"string"}}}"""),
        "required",
    )

    @Test fun classifiesAddedRequiredParameterAsBreaking() = assertBreaking(
        operationWith(""""parameters":[]"""),
        operationWith(""""parameters":[{"name":"tenant","in":"query","required":true,"schema":{"type":"string"}}]"""),
        "parameters",
    )

    @Test
    fun classifiesAddedRequiredPathParameterAsBreakingWithSourcePointer() {
        snapshot("old", "revision-1", pathParameterSpec(null, null))
        snapshot("new", "revision-2", pathParameterSpec(required = true, operationOverrideRequired = null))

        val change = service.compare("catalog-1", "revision-1", "revision-2")
            .services.single().changes.single { it.elementType == "OPERATION" }

        assertThat(change.compatibility).describedAs(change.toString()).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(change.classificationReason).contains("openapi-diff")
        assertThat(change.fieldChanges).anyMatch {
            it.pointer.startsWith("/paths/~1orders/parameters/0") &&
                it.compatibility == ContractCompatibility.BREAKING
        }
    }

    @Test
    fun operationParameterOverridePreventsDuplicateAndFalseBreakingPathChange() {
        snapshot("old", "revision-1", pathParameterSpec(false, false))
        snapshot("new", "revision-2", pathParameterSpec(true, false))

        val diff = service.compare("catalog-1", "revision-1", "revision-2")

        assertThat(diff.services.single().changes.filter { it.elementType == "OPERATION" }).isEmpty()
        assertThat(diff.summary.breakingChanges).isZero()
    }

    @Test
    fun operationParameterOverrideAlsoAppliesToLocalParameterReference() {
        snapshot("old", "revision-1", referencedPathParameterSpec(false))
        snapshot("new", "revision-2", referencedPathParameterSpec(true))

        val diff = service.compare("catalog-1", "revision-1", "revision-2")

        assertThat(diff.services.single().changes.filter { it.elementType == "OPERATION" }).isEmpty()
        assertThat(diff.summary.breakingChanges).isZero()
    }

    @Test
    fun classifiesOpenApiPathParameterReferenceTargetChangeAsBreakingWithTargetPointer() {
        snapshot("old", "revision-1", referencedParameterSpec(false, ReferencePlacement.PATH))
        snapshot("new", "revision-2", referencedParameterSpec(true, ReferencePlacement.PATH))

        assertReferencedParameterBreaking("/components/parameters/Tenant/required")
    }

    @Test
    fun classifiesOpenApiOperationParameterReferenceTargetChangeAsBreakingWithTargetPointer() {
        snapshot("old", "revision-1", referencedParameterSpec(false, ReferencePlacement.OPERATION))
        snapshot("new", "revision-2", referencedParameterSpec(true, ReferencePlacement.OPERATION))

        assertReferencedParameterBreaking("/components/parameters/Tenant/required")
    }

    @Test
    fun inlinePathParameterIsOverriddenByOperationParameterReferenceWithoutDuplicate() {
        snapshot("old", "revision-1", referencedParameterSpec(false, ReferencePlacement.OPERATION, pathInlineRequired = false))
        snapshot("new", "revision-2", referencedParameterSpec(false, ReferencePlacement.OPERATION, pathInlineRequired = true))

        val diff = service.compare("catalog-1", "revision-1", "revision-2")

        assertThat(diff.services.single().changes.filter { it.elementType == "OPERATION" }).isEmpty()
        assertThat(diff.summary.breakingChanges).isZero()
    }

    @Test
    fun missingExternalAndCyclicParameterReferencesBecomeSafeUnknown() {
        listOf(
            missingParameterReferenceSpec() to "A local parameter reference cannot be resolved safely",
            externalParameterReferenceSpec() to "Remote OpenAPI references are not resolved during integration review",
            cyclicParameterReferenceSpec() to "A cyclic parameter reference cannot be resolved safely",
        ).forEachIndexed { index, (raw, reason) ->
            setUp()
            snapshot("old-$index", "revision-1", raw)
            snapshot("new-$index", "revision-2", raw)

            val diff = service.compare("catalog-1", "revision-1", "revision-2")

            assertUnknownSnapshot(diff, reason)
            assertThat(diff.toString()).doesNotContain("https://contracts.invalid", "Missing", "First", "Second")
        }
    }

    @Test
    fun globalSecuritySchemesHeadersAndReusableParametersNeverDisappearSilently() {
        val cases = listOf(
            Triple("security", globalSpec(""""security":[{"oauth":["read"]}]"""), globalSpec(""""security":[{"oauth":["write"]}]""")),
            Triple(
                "securityScheme:oauth",
                globalSpec(""""components":{"securitySchemes":{"oauth":{"type":"apiKey","in":"header","name":"X-Api-Key"}}}"""),
                globalSpec(""""components":{"securitySchemes":{"oauth":{"type":"apiKey","in":"query","name":"X-Api-Key"}}}"""),
            ),
            Triple(
                "header:Trace",
                globalSpec(""""components":{"headers":{"Trace":{"schema":{"type":"string"}}}}"""),
                globalSpec(""""components":{"headers":{"Trace":{"schema":{"type":"integer"}}}}"""),
            ),
            Triple(
                "parameter:Tenant",
                globalSpec(""""components":{"parameters":{"Tenant":{"name":"tenant","in":"query","required":false,"schema":{"type":"string"}}}}"""),
                globalSpec(""""components":{"parameters":{"Tenant":{"name":"tenant","in":"query","required":true,"schema":{"type":"string"}}}}"""),
            ),
        )

        cases.forEachIndexed { index, (key, before, after) ->
            setUp()
            snapshot("global-old-$index", "revision-1", before)
            snapshot("global-new-$index", "revision-2", after)

            val diff = service.compare("catalog-1", "revision-1", "revision-2")
            val change = diff.services.single().changes.single { it.elementType == "GLOBAL" && it.key == key }

            assertThat(change.compatibility).isEqualTo(ContractCompatibility.UNKNOWN)
            assertThat(change.classificationReason)
                .isEqualTo("openapi-diff does not expose a dedicated verdict for this global contract change")
            assertThat(change.fieldChanges).isNotEmpty
            assertThat(change.fieldChanges).allMatch { it.pointer.startsWith(globalPointer(key)) }
        }
    }

    @Test fun classifiesRequestBodyBecomingRequiredAsBreaking() = assertBreaking(
        operationWith(""""requestBody":{"required":false,"content":{"application/json":{"schema":{"type":"object"}}}}"""),
        operationWith(""""requestBody":{"required":true,"content":{"application/json":{"schema":{"type":"object"}}}}"""),
        "requestBody",
    )

    @Test fun classifiesResponseHeaderTypeChangeAsBreaking() = assertBreaking(
        operationSpec(""""200":{"description":"ok","headers":{"X-Trace":{"schema":{"type":"string"}}}}"""),
        operationSpec(""""200":{"description":"ok","headers":{"X-Trace":{"schema":{"type":"integer"}}}}"""),
        "headers",
    )

    @Test
    fun keepsMetadataOnlyChangesCompatible() {
        snapshot("old", "revision-1", operationWith(""""summary":"Before","operationId":"before""""))
        snapshot("new", "revision-2", operationWith(""""summary":"After","operationId":"after""""))
        val changes = service.compare("catalog-1", "revision-1", "revision-2").services.single().changes
        assertThat(changes).allMatch { it.compatibility == ContractCompatibility.COMPATIBLE }
        assertThat(changes.flatMap { it.fieldChanges }).allMatch { it.compatibility == ContractCompatibility.COMPATIBLE }
    }

    @Test
    fun reportsWhyContractDiffIsUnavailable() {
        val diff = service.compare("catalog-1", "missing-a", "missing-b")
        assertThat(diff.available).isFalse()
        assertThat(diff.message).contains("OpenAPI-снимки обеих версий")
    }

    @Test
    fun classifiesSwaggerDefinitionTypeChangeAsBreakingWithOriginalPointer() {
        snapshot("old", "revision-1", swaggerSchemaSpec("""{"type":"object","properties":{"id":{"type":"string"}}}"""))
        snapshot("new", "revision-2", swaggerSchemaSpec("""{"type":"object","properties":{"id":{"type":"integer"}}}"""))

        val change = service.compare("catalog-1", "revision-1", "revision-2")
            .services.single().changes.single { it.elementType == "SCHEMA" }

        assertThat(change.compatibility).describedAs(change.toString()).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(change.classificationReason).contains("openapi-diff")
        assertThat(change.fieldChanges).anyMatch {
            it.pointer == "/definitions/Order/properties/id/type" &&
                it.compatibility == ContractCompatibility.BREAKING
        }
    }

    @Test
    fun classifiesSwaggerEnumRemovalAsBreaking() {
        snapshot("old", "revision-1", swaggerSchemaSpec("""{"type":"string","enum":["NEW","DONE"]}"""))
        snapshot("new", "revision-2", swaggerSchemaSpec("""{"type":"string","enum":["NEW"]}"""))

        val change = service.compare("catalog-1", "revision-1", "revision-2")
            .services.single().changes.single { it.elementType == "SCHEMA" }

        assertThat(change.compatibility).describedAs(change.toString()).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(change.fieldChanges).anyMatch { it.pointer.startsWith("/definitions/Order/enum") }
    }

    @Test
    fun classifiesSwaggerResponseRemovalAsBreaking() {
        snapshot("old", "revision-1", swaggerOperationSpec(""""200":{"description":"ok"},"404":{"description":"missing"}"""))
        snapshot("new", "revision-2", swaggerOperationSpec(""""200":{"description":"ok"}"""))

        val change = service.compare("catalog-1", "revision-1", "revision-2")
            .services.single().changes.single { it.elementType == "OPERATION" }

        assertThat(change.compatibility).describedAs(change.toString()).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(change.fieldChanges).anyMatch {
            it.pointer.startsWith("/paths/~1orders/get/responses/404") &&
                it.compatibility == ContractCompatibility.BREAKING
        }
    }

    @Test
    fun classifiesSwaggerPathParameterReferenceTargetChangeAsBreaking() {
        snapshot("old", "revision-1", swaggerReferencedParameterSpec(false, ReferencePlacement.PATH))
        snapshot("new", "revision-2", swaggerReferencedParameterSpec(true, ReferencePlacement.PATH))

        assertReferencedParameterBreaking("/parameters/Tenant/required")
    }

    @Test
    fun classifiesSwaggerOperationParameterReferenceTargetChangeAsBreaking() {
        snapshot("old", "revision-1", swaggerReferencedParameterSpec(false, ReferencePlacement.OPERATION))
        snapshot("new", "revision-2", swaggerReferencedParameterSpec(true, ReferencePlacement.OPERATION))

        assertReferencedParameterBreaking("/parameters/Tenant/required")
    }

    @Test
    fun swaggerOperationOverrideSuppressesPathReferenceTargetChange() {
        snapshot("old", "revision-1", swaggerReferencedParameterSpec(false, ReferencePlacement.PATH, operationInlineRequired = false))
        snapshot("new", "revision-2", swaggerReferencedParameterSpec(true, ReferencePlacement.PATH, operationInlineRequired = false))

        val diff = service.compare("catalog-1", "revision-1", "revision-2")

        assertThat(diff.services.single().changes.filter { it.elementType == "OPERATION" }).isEmpty()
        assertThat(diff.summary.breakingChanges).isZero()
    }

    @Test
    fun reportsUnconvertibleSwaggerAsUnknownWithoutLeakingParserDetails() {
        snapshot("old", "revision-1", swaggerSchemaSpec("""{"type":"string"}"""))
        snapshot("new", "revision-2", """{"swagger":"2.0","info":{"title":"broken","version":"1"},"paths":[]}""")

        val diff = service.compare("catalog-1", "revision-1", "revision-2")
        val change = diff.services.single().changes.single()

        assertThat(diff.available).isTrue()
        assertThat(diff.summary.unknownChanges).isEqualTo(1)
        assertThat(change.elementType).isEqualTo("SNAPSHOT")
        assertThat(change.compatibility).isEqualTo(ContractCompatibility.UNKNOWN)
        assertThat(change.classificationReason).isEqualTo("Swagger 2.0 snapshot could not be normalized completely")
    }

    @Test
    fun corruptMissingAndMalformedSnapshotsBecomeUnknownInsteadOfThrowing() {
        val missingKey = collectionSnapshot("old", "revision-1", mapOf("orders-service" to operationSpec(""""200":{"description":"ok"}"""))).getValue("orders-service")
        collectionSnapshot("new", "revision-2", mapOf("orders-service" to operationSpec(""""200":{"description":"ok"}""")))
        Files.delete(temp.resolve(missingKey))

        val corrupt = service.compare("catalog-1", "revision-1", "revision-2")
        assertUnknownSnapshot(corrupt, "Stored OpenAPI snapshot cannot be read safely")

        setUp()
        snapshot("old", "revision-1", operationSpec(""""200":{"description":"ok"}"""))
        snapshot("new", "revision-2", "openapi: [malformed")
        val malformed = service.compare("catalog-1", "revision-1", "revision-2")
        assertUnknownSnapshot(malformed, "Stored OpenAPI snapshot is not valid JSON or YAML")
    }

    @Test
    fun oneMalformedServiceDoesNotHideValidServiceDiff() {
        collectionSnapshot("old", "revision-1", mapOf(
            "orders-service" to operationSpec(""""200":{"description":"ok"},"404":{"description":"missing"}"""),
            "billing-service" to operationSpec(""""200":{"description":"ok"}"""),
        ))
        collectionSnapshot("new", "revision-2", mapOf(
            "orders-service" to operationSpec(""""200":{"description":"ok"}"""),
            "billing-service" to "not: [valid",
        ))

        val diff = service.compare("catalog-1", "revision-1", "revision-2")

        assertThat(diff.services).hasSize(2)
        assertThat(diff.services.single { it.serviceId == "orders-service" }.changes)
            .anyMatch { it.compatibility == ContractCompatibility.BREAKING }
        assertThat(diff.services.single { it.serviceId == "billing-service" }.changes)
            .anyMatch { it.compatibility == ContractCompatibility.UNKNOWN }
    }

    private fun assertBreaking(before: String, after: String, evidence: String) {
        snapshot("old", "revision-1", before)
        snapshot("new", "revision-2", after)
        val diff = service.compare("catalog-1", "revision-1", "revision-2")
        assertThat(diff.available).isTrue()
        assertThat(diff.summary.breakingChanges).describedAs(diff.toString()).isGreaterThan(0)
        assertThat(diff.services.single().changes).anyMatch {
            it.compatibility == ContractCompatibility.BREAKING &&
                it.classificationReason?.contains("openapi-diff") == true
        }
        assertThat(diff.services.single().changes).anyMatch { change ->
            change.elementType.contains(evidence, ignoreCase = true) ||
                change.key.contains(evidence, ignoreCase = true) ||
                change.fieldChanges.any { it.pointer.contains(evidence, ignoreCase = true) }
        }
    }

    private fun assertReferencedParameterBreaking(pointer: String) {
        val diff = service.compare("catalog-1", "revision-1", "revision-2")
        val operation = diff.services.single().changes.single { it.elementType == "OPERATION" }
        assertThat(operation.compatibility).describedAs(diff.toString()).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(operation.classificationReason).contains("openapi-diff")
        val field = operation.fieldChanges.single()
        assertThat(field.pointer).isEqualTo(pointer)
        assertThat(field.compatibility).isEqualTo(ContractCompatibility.BREAKING)
        assertThat(field.beforeValue?.asBoolean()).isFalse()
        assertThat(field.afterValue?.asBoolean()).isTrue()
    }

    private fun snapshot(label: String, revisionId: String, raw: String) {
        collectionSnapshot(label, revisionId, mapOf("orders-service" to raw))
    }

    private fun collectionSnapshot(label: String, revisionId: String, documents: Map<String, String?>): Map<String, String> {
        val now = Instant.parse("2026-01-01T00:00:00Z")
        val collection = OpenApiCollection(
            id = "collection-$label", catalogId = "catalog-1", catalogRevisionId = revisionId, number = 1,
            status = OpenApiCollectionStatus.COMPLETED, trigger = OpenApiCollectionTrigger.MANUAL,
            requestedById = null, requestedByName = "tester", settingsSnapshot = profile(now),
            counts = OpenApiCollectionCounts(total = documents.size, processed = documents.size, success = documents.values.count { it != null }), createdAt = now, finishedAt = now,
        )
        repository.create(collection, documents.keys.toList())
        return buildMap {
            repository.serviceResults(collection.id).forEach { queued ->
                val raw = documents[queued.serviceId]
                if (raw == null) {
                    repository.saveServiceResult(queued.copy(status = OpenApiServiceResultStatus.NOT_FOUND, finishedAt = now))
                } else {
                    val stored = storage.store(raw.toByteArray())
                    put(queued.serviceId, stored.storageKey)
                    repository.saveDocument(OpenApiDocument(
                        stored.hash, stored.storageKey,
                        if (raw.contains("\"swagger\":\"2.0\"")) "2.0" else "3.0.3",
                        "application/json", stored.compressedSizeBytes, stored.uncompressedSizeBytes, now,
                    ))
                    repository.saveServiceResult(queued.copy(
                        status = OpenApiServiceResultStatus.SUCCESS, documentHash = stored.hash,
                        finishedAt = now, documentReceivedAt = now,
                    ))
                }
            }
        }
    }

    private fun spec(paths: String, schemas: String = "") =
        """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{$paths},"components":{"schemas":{$schemas}}}"""
    private fun globalSpec(fragment: String) =
        """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{},$fragment}"""
    private fun globalPointer(key: String) = when {
        key == "security" -> "/security"
        key.startsWith("securityScheme:") -> "/components/securitySchemes/"
        key.startsWith("header:") -> "/components/headers/"
        else -> "/components/parameters/"
    }
    private fun operationSpec(responses: String) = spec(""""/orders":{"get":{"responses":{$responses}}}""")
    private fun operationWith(fragment: String) = spec(""""/orders":{"post":{$fragment,"responses":{"200":{"description":"ok"}}}}""")
    private fun schemaSpec(schema: String) = spec("", """"Order":$schema""")
    private fun pathParameterSpec(required: Boolean?, operationOverrideRequired: Boolean?): String {
        val pathParameters = if (required == null) "" else """"parameters":[{"name":"tenant","in":"query","required":$required,"schema":{"type":"string"}}],"""
        val operationParameters = if (operationOverrideRequired == null) "" else """"parameters":[{"name":"tenant","in":"query","required":$operationOverrideRequired,"schema":{"type":"string"}}],"""
        return spec(""""/orders":{$pathParameters"get":{$operationParameters"responses":{"200":{"description":"ok"}}}}""")
    }
    private fun referencedPathParameterSpec(pathRequired: Boolean) =
        """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{"/orders":{"parameters":[{"${'$'}ref":"#/components/parameters/Tenant"}],"get":{"parameters":[{"name":"tenant","in":"query","required":false,"schema":{"type":"string"}}],"responses":{"200":{"description":"ok"}}}}},"components":{"parameters":{"Tenant":{"name":"tenant","in":"query","required":$pathRequired,"schema":{"type":"string"}}},"schemas":{}}}"""
    private fun referencedParameterSpec(
        required: Boolean,
        placement: ReferencePlacement,
        pathInlineRequired: Boolean? = null,
    ): String {
        val reference = """{"${'$'}ref":"#/components/parameters/Tenant"}"""
        val inline = pathInlineRequired?.let {
            """{"name":"tenant","in":"query","required":$it,"schema":{"type":"string"}}"""
        }
        val pathParameters = when {
            inline != null -> """"parameters":[$inline],"""
            placement == ReferencePlacement.PATH -> """"parameters":[$reference],"""
            else -> ""
        }
        val operationParameters = if (placement == ReferencePlacement.OPERATION) """"parameters":[$reference],""" else ""
        return """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{"/orders":{$pathParameters"get":{$operationParameters"responses":{"200":{"description":"ok"}}}}},"components":{"parameters":{"Tenant":{"name":"tenant","in":"query","required":$required,"schema":{"type":"string"}}},"schemas":{}}}"""
    }
    private fun missingParameterReferenceSpec() =
        """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{"/orders":{"parameters":[{"${'$'}ref":"#/components/parameters/Missing"}],"get":{"responses":{"200":{"description":"ok"}}}}},"components":{"parameters":{},"schemas":{}}}"""
    private fun externalParameterReferenceSpec() =
        """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{"/orders":{"get":{"parameters":[{"${'$'}ref":"https://contracts.invalid/parameters.json#/Tenant"}],"responses":{"200":{"description":"ok"}}}}},"components":{"schemas":{}}}"""
    private fun cyclicParameterReferenceSpec() =
        """{"openapi":"3.0.3","info":{"title":"test","version":"1"},"paths":{"/orders":{"get":{"parameters":[{"${'$'}ref":"#/components/parameters/First"}],"responses":{"200":{"description":"ok"}}}}},"components":{"parameters":{"First":{"${'$'}ref":"#/components/parameters/Second"},"Second":{"${'$'}ref":"#/components/parameters/First"}},"schemas":{}}}"""
    private fun swaggerSchemaSpec(schema: String) =
        """{"swagger":"2.0","info":{"title":"test","version":"1"},"produces":["application/json"],"paths":{"/orders":{"get":{"responses":{"200":{"description":"ok","schema":{"${'$'}ref":"#/definitions/Order"}}}}}},"definitions":{"Order":$schema}}"""
    private fun swaggerOperationSpec(responses: String) =
        """{"swagger":"2.0","info":{"title":"test","version":"1"},"produces":["application/json"],"paths":{"/orders":{"get":{"responses":{$responses}}}},"definitions":{}}"""
    private fun swaggerReferencedParameterSpec(
        required: Boolean,
        placement: ReferencePlacement,
        operationInlineRequired: Boolean? = null,
    ): String {
        val reference = """{"${'$'}ref":"#/parameters/Tenant"}"""
        val inline = operationInlineRequired?.let {
            """{"name":"tenant","in":"query","required":$it,"type":"string"}"""
        }
        val pathParameters = if (placement == ReferencePlacement.PATH) """"parameters":[$reference],""" else ""
        val operationParameters = when {
            inline != null -> """"parameters":[$inline],"""
            placement == ReferencePlacement.OPERATION -> """"parameters":[$reference],"""
            else -> ""
        }
        return """{"swagger":"2.0","info":{"title":"test","version":"1"},"produces":["application/json"],"paths":{"/orders":{$pathParameters"get":{$operationParameters"responses":{"200":{"description":"ok"}}}}},"parameters":{"Tenant":{"name":"tenant","in":"query","required":$required,"type":"string"}},"definitions":{}}"""
    }

    private enum class ReferencePlacement { PATH, OPERATION }

    private fun assertUnknownSnapshot(diff: com.servicegraph.catalog.revision.dto.OpenApiRevisionDiff, reason: String) {
        assertThat(diff.available).isTrue()
        assertThat(diff.summary.unknownChanges).isEqualTo(1)
        val change = diff.services.single().changes.single()
        assertThat(change.elementType).isEqualTo("SNAPSHOT")
        assertThat(change.compatibility).isEqualTo(ContractCompatibility.UNKNOWN)
        assertThat(change.classificationReason).isEqualTo(reason)
        assertThat(change.fieldChanges.single().pointer).isEqualTo("/")
        assertThat(change.toString()).doesNotContain(temp.toAbsolutePath().toString())
    }
    private fun profile(now: Instant) = OpenApiProfile(
        id = "dev", displayName = "DEV", active = false, prefixMatch = "ch-", maxParallelRequests = 1,
        connectTimeoutMs = 1000, readTimeoutMs = 1000, maxDocumentBytes = 1_000_000, maxRetries = 0,
        allowedHosts = emptyList(), version = 1, sources = emptyList(), routing = emptyList(),
        createdAt = now, updatedAt = now, updatedById = null,
    )
}
