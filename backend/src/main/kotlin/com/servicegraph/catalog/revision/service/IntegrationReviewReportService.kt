package com.servicegraph.catalog.revision.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.servicegraph.catalog.revision.dto.CatalogRevisionComparisonResponse
import com.servicegraph.catalog.revision.dto.ParserCoverageResponse
import com.servicegraph.catalog.revision.model.ManualCoverage
import com.servicegraph.parsing.security.YamlSecretRedactor
import org.springframework.stereotype.Service

data class RenderedIntegrationReview(
    val fileName: String,
    val contentType: String,
    val content: ByteArray,
)

private data class ReleaseReviewData(
    val comparison: CatalogRevisionComparisonResponse,
    val manualCoverage: List<ManualCoverage>,
)

@Service
class IntegrationReviewReportService(
    private val revisions: CatalogRevisionService,
    private val coverage: ManualCoverageService,
    private val mapper: ObjectMapper,
) {
    fun render(catalogId: String, from: String, to: String, requestedFormat: String): RenderedIntegrationReview {
        val data = ReleaseReviewData(
            comparison = revisions.compare(catalogId, from, to),
            manualCoverage = coverage.list(catalogId, from, to),
        )
        val suffix = "integration-change-review-v${data.comparison.fromRevision.number}-v${data.comparison.toRevision.number}"
        return when (requestedFormat.lowercase()) {
            "md", "markdown" -> RenderedIntegrationReview("$suffix.md", "text/markdown;charset=UTF-8", markdown(data).toByteArray())
            "html" -> RenderedIntegrationReview("$suffix.html", "text/html;charset=UTF-8", html(data).toByteArray())
            "json" -> RenderedIntegrationReview(
                "$suffix.json",
                "application/json",
                mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(sanitize(mapper.valueToTree(data))),
            )
            else -> throw IllegalArgumentException("Unsupported export format '$requestedFormat'; use markdown, html or json")
        }
    }

    private fun markdown(data: ReleaseReviewData): String = buildString {
        val comparison = data.comparison
        appendLine("# Integration Change Review")
        appendLine()
        appendLine("| Version | Created | Source hash |")
        appendLine("|---|---|---|")
        appendLine("| From v${comparison.fromRevision.number} | ${md(comparison.fromRevision.createdAt)} | ${md(comparison.fromRevision.sourceHash)} |")
        appendLine("| To v${comparison.toRevision.number} | ${md(comparison.toRevision.createdAt)} | ${md(comparison.toRevision.sourceHash)} |")
        appendLine()
        parserCoverage("Parser coverage · from v${comparison.fromRevision.number}", comparison.fromParserCoverage)
        parserCoverage("Parser coverage · to v${comparison.toRevision.number}", comparison.toParserCoverage)
        appendLine("## Integration changes")
        appendLine()
        comparison.integrationChanges.filter { it.status.name != "UNCHANGED" }.forEach { change ->
            val snapshot = change.after ?: change.before ?: return@forEach
            appendLine("### ${change.status} · ${md(snapshot.sourceServiceId)} → ${md(snapshot.targetServiceId)} · ${change.protocol}")
            appendLine("- Stable identity: ${md(change.stableIdentity)}")
            appendLine("- Relation: ${md(snapshot.relationId)}")
            appendLine("- Confidence: ${snapshot.confidence}")
            if (change.fieldChanges.isEmpty()) {
                appendLine("- Snapshot: ${md(json(snapshot))}")
            } else {
                appendLine("| Field | Before | After |")
                appendLine("|---|---|---|")
                change.fieldChanges.forEach { field ->
                    appendLine("| ${md(field.field)} | ${md(json(field.beforeValue))} | ${md(json(field.afterValue))} |")
                }
            }
            appendLine("- YAML provenance:")
            snapshot.evidence.forEach { source ->
                appendLine("  - ${md(source.relativeFilePath)} · ${md(source.yamlPath)} · ${md(source.extractor ?: "unknown extractor")}")
            }
            if (snapshot.diagnostics.isNotEmpty()) {
                appendLine("- Diagnostics:")
                snapshot.diagnostics.forEach { diagnostic ->
                    appendLine("  - ${md(diagnostic.code)} ${diagnostic.severity}: ${md(diagnostic.message)}")
                }
            }
            appendLine()
        }
        appendLine("## Technical obligations")
        comparison.technicalObligations.forEach { item ->
            appendLine("- **${item.severity} · ${md(item.title)}** — ${md(item.rationale)} (${md(item.integrationIdentity)})")
        }
        appendLine()
        appendLine("## Current manual coverage")
        appendLine("| Integration | Status | Reference | Note | Assessor | Assessed at | Version |")
        appendLine("|---|---|---|---|---|---|---|")
        data.manualCoverage.forEach { item ->
            appendLine("| ${md(item.integrationIdentity)} | ${item.status} | ${md(item.reference)} | ${md(item.note)} | ${md(item.assessedByName)} | ${item.assessedAt} | ${item.version} |")
        }
        appendLine()
        appendLine("## OpenAPI compatibility")
        val openApi = comparison.openApiDiff
        appendLine("- Available: ${openApi.available}")
        if (openApi.message != null) appendLine("- Note: ${md(openApi.message)}")
        appendLine("- Compared services: ${openApi.summary.servicesCompared}")
        appendLine("- BREAKING: ${openApi.summary.breakingChanges}; COMPATIBLE: ${openApi.summary.compatibleChanges}; UNKNOWN: ${openApi.summary.unknownChanges}")
        openApi.services.forEach { service ->
            appendLine("### OpenAPI · ${md(service.serviceId)}")
            appendLine("- Before document: ${md(service.beforeDocument?.hash)}")
            appendLine("- After document: ${md(service.afterDocument?.hash)}")
            service.changes.forEach { change ->
                appendLine("- **${change.compatibility} · ${change.status} · ${change.elementType}** ${md(change.key)} — ${md(change.classificationReason)}")
                change.fieldChanges.forEach { field ->
                    appendLine("  - ${md(field.pointer)}: ${md(json(field.beforeValue))} → ${md(json(field.afterValue))} · ${field.compatibility}")
                }
            }
        }
    }

    private fun StringBuilder.parserCoverage(title: String, report: ParserCoverageResponse) {
        appendLine("## $title")
        appendLine(
            "Files: ${report.configFiles}; services: ${report.recognizedServices}; REST: ${report.recognizedRestIntegrations}; " +
                "bindings: ${report.recognizedMessageBindings}; ignored: ${report.ignoredConfigFiles}; malformed: ${report.malformedYamlFiles}.",
        )
        appendLine("| File | Status | Selected | Service | REST | Bindings | Reason | Diagnostics |")
        appendLine("|---|---|---:|---|---:|---:|---|---|")
        report.files.forEach { file ->
            appendLine("| ${md(file.relativePath)} | ${file.status} | ${file.selectedForService} | ${md(file.serviceId)} | ${file.restIntegrations} | ${file.messageBindings} | ${md(file.reason)} | ${md(file.diagnostics.joinToString { it.code })} |")
        }
        appendLine()
    }

    private fun html(data: ReleaseReviewData): String {
        val body = escapeHtml(markdown(data))
        return """<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Integration Change Review</title>
<style>body{margin:0;background:#f5f7fb;color:#172033;font:15px/1.55 system-ui,sans-serif}main{max-width:1180px;margin:32px auto;background:#fff;border:1px solid #dce3ef;border-radius:16px;padding:32px;box-shadow:0 12px 36px #15213a12}pre{white-space:pre-wrap;overflow-wrap:anywhere;font:14px/1.6 ui-monospace,SFMono-Regular,Consolas,monospace;margin:0}@media(max-width:720px){main{margin:0;border:0;border-radius:0;padding:18px}}</style>
</head><body><main><pre>$body</pre></main></body></html>"""
    }

    private fun json(value: Any?): String = mapper.writeValueAsString(sanitize(mapper.valueToTree(value)))

    private fun sanitize(node: JsonNode): JsonNode = when (node) {
        is ObjectNode -> node.deepCopy<ObjectNode>().also { copy ->
            copy.fields().asSequence().toList().forEach { (key, value) ->
                if (YamlSecretRedactor.isSensitiveKey(key)) copy.put(key, YamlSecretRedactor.REDACTED_VALUE)
                else copy.set<JsonNode>(key, sanitize(value))
            }
        }
        is ArrayNode -> mapper.createArrayNode().also { result -> node.forEach { result.add(sanitize(it)) } }
        else -> node
    }

    private fun md(value: Any?): String = value?.toString()
        ?.replace("\\", "\\\\")
        ?.replace("|", "\\|")
        ?.replace("\r", " ")
        ?.replace("\n", " ")
        ?: "—"

    private fun escapeHtml(value: String) = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
