package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import com.servicegraph.catalog.model.ImportSummary
import com.servicegraph.catalog.revision.dto.CatalogRevisionComparisonResponse
import com.servicegraph.catalog.revision.dto.CatalogRevisionResponse
import com.servicegraph.catalog.revision.dto.ContractCompatibility
import com.servicegraph.catalog.revision.dto.ContractElementChange
import com.servicegraph.catalog.revision.dto.ContractFieldChange
import com.servicegraph.catalog.revision.dto.IntegrationChangeSummary
import com.servicegraph.catalog.revision.dto.IntegrationChangeStatus
import com.servicegraph.catalog.revision.dto.OpenApiDiffSummary
import com.servicegraph.catalog.revision.dto.OpenApiRevisionDiff
import com.servicegraph.catalog.revision.dto.OpenApiServiceContractDiff
import com.servicegraph.catalog.revision.dto.ParserCoverageResponse
import com.servicegraph.catalog.revision.dto.RevisionChangeSet
import com.servicegraph.catalog.revision.model.CoverageStatus
import com.servicegraph.catalog.revision.model.ManualCoverage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.Instant

class IntegrationReviewReportServiceTest {
    private val revisions = mock(CatalogRevisionService::class.java)
    private val coverage = mock(ManualCoverageService::class.java)
    private val mapper = ObjectMapper().findAndRegisterModules().registerKotlinModule()
    private val service = IntegrationReviewReportService(revisions, coverage, mapper)

    @Test
    fun `markdown and html are rendered by backend with complete version metadata and safe escaping`() {
        `when`(revisions.compare("catalog", "r1", "r2")).thenReturn(comparison())
        `when`(coverage.list("catalog", "r1", "r2")).thenReturn(
            listOf(
                ManualCoverage(
                    id = "coverage-1",
                    catalogId = "catalog",
                    fromRevisionId = "r1",
                    toRevisionId = "r2",
                    integrationIdentity = "orders|REST|payments",
                    status = CoverageStatus.MANUAL,
                    reference = "QA-42",
                    note = "<script>alert('x')</script>",
                    assessedById = "user-1",
                    assessedByName = "Reviewer",
                    assessedAt = Instant.parse("2026-08-15T10:15:30Z"),
                    version = 2,
                ),
            ),
        )

        val markdown = service.render("catalog", "r1", "r2", "markdown")
        val html = service.render("catalog", "r1", "r2", "html")

        assertThat(markdown.fileName).isEqualTo("integration-change-review-v1-v2.md")
        assertThat(markdown.content.toString(Charsets.UTF_8)).contains("Source hash", "hash-from", "hash-to", "QA-42")
        assertThat(html.content.toString(Charsets.UTF_8))
            .contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;")
            .doesNotContain("<script>alert('x')</script>")
    }

    @Test
    fun `all export formats redact OpenAPI examples sensitive keys and credential strings`() {
        val exampleSecret = "ordinary-example-must-not-leak"
        val keyedSecret = "keyed-must-not-leak"
        val bearerSecret = "bearer-must-not-leak"
        val diff = OpenApiRevisionDiff(
            available = true,
            message = null,
            fromCollectionId = "from-openapi",
            toCollectionId = "to-openapi",
            services = listOf(
                OpenApiServiceContractDiff(
                    serviceId = "orders",
                    beforeDocument = null,
                    afterDocument = null,
                    changes = listOf(
                        ContractElementChange(
                            elementType = "SCHEMA",
                            key = "Credential",
                            status = IntegrationChangeStatus.MODIFIED,
                            breaking = true,
                            compatibility = ContractCompatibility.BREAKING,
                            classificationReason = "openapi-diff: INCOMPATIBLE",
                            fieldChanges = listOf(
                                ContractFieldChange(
                                    pointer = "/components/schemas/Credential/example",
                                    beforeValue = mapper.nodeFactory.textNode(exampleSecret),
                                    afterValue = mapper.nodeFactory.textNode("another-ordinary-example-secret"),
                                    breaking = true,
                                    compatibility = ContractCompatibility.BREAKING,
                                    classificationReason = "openapi-diff: INCOMPATIBLE",
                                ),
                                ContractFieldChange(
                                    pointer = "/components/schemas/Credential/properties",
                                    beforeValue = mapper.readTree("{\"clientSecret\":\"$keyedSecret\"}"),
                                    afterValue = mapper.readTree("{\"clientSecret\":\"another-secret\"}"),
                                    breaking = true,
                                    compatibility = ContractCompatibility.BREAKING,
                                    classificationReason = "openapi-diff: INCOMPATIBLE",
                                ),
                                ContractFieldChange(
                                    pointer = "/components/schemas/Credential/description",
                                    beforeValue = mapper.nodeFactory.textNode("Bearer $bearerSecret"),
                                    afterValue = mapper.nodeFactory.textNode("Basic YWRtaW46cGFzcw=="),
                                    breaking = true,
                                    compatibility = ContractCompatibility.BREAKING,
                                    classificationReason = "openapi-diff: INCOMPATIBLE",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            summary = OpenApiDiffSummary(1, 0, 0, 1, 1, 0, 0),
        )
        `when`(revisions.compare("catalog", "r1", "r2")).thenReturn(comparison(diff))
        `when`(coverage.list("catalog", "r1", "r2")).thenReturn(emptyList())

        listOf("markdown", "html", "json").forEach { format ->
            val report = service.render("catalog", "r1", "r2", format).content.toString(Charsets.UTF_8)
            assertThat(report)
                .describedAs(format)
                .doesNotContain(
                    exampleSecret,
                    "another-ordinary-example-secret",
                    keyedSecret,
                    bearerSecret,
                    "YWRtaW46cGFzcw==",
                    "another-secret",
                )
                .contains("Credential", "BREAKING")
        }
    }

    private fun comparison(openApiDiff: OpenApiRevisionDiff = OpenApiRevisionDiff(false, "No snapshots", null, null, emptyList(), OpenApiDiffSummary())): CatalogRevisionComparisonResponse {
        val emptyChanges = RevisionChangeSet(emptyList(), emptyList(), emptyList())
        val parserCoverage = ParserCoverageResponse(0, 0, 0, 0, 0, 0, 0, 0, emptyMap(), emptyList())
        return CatalogRevisionComparisonResponse(
            fromRevision = revision("r1", 1, "hash-from", false),
            toRevision = revision("r2", 2, "hash-to", true),
            services = emptyChanges,
            relations = emptyChanges,
            integrationChanges = emptyList(),
            integrationSummary = IntegrationChangeSummary(0, 0, 0, 0, 0),
            fromParserCoverage = parserCoverage,
            toParserCoverage = parserCoverage,
            technicalObligations = emptyList(),
            openApiDiff = openApiDiff,
        )
    }

    private fun revision(id: String, number: Int, hash: String, active: Boolean) = CatalogRevisionResponse(
        id = id,
        catalogId = "catalog",
        number = number,
        sourceHash = hash,
        createdAt = Instant.parse("2026-08-15T10:15:30Z"),
        summary = ImportSummary(0, 0, 0, 0, 0, 0, 0),
        active = active,
    )
}
