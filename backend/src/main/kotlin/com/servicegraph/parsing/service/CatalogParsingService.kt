package com.servicegraph.parsing.service

import com.servicegraph.parsing.extractor.RestIntegrationExtractor
import com.servicegraph.parsing.extractor.StreamBindingExtractor
import com.servicegraph.parsing.model.CatalogParsingResult
import com.servicegraph.parsing.model.Diagnostic
import com.servicegraph.parsing.model.DiagnosticSeverity
import com.servicegraph.parsing.model.ParsedServiceConfig
import com.servicegraph.parsing.model.SourceRef
import com.servicegraph.parsing.resolver.ServiceIdentityResolver
import com.servicegraph.parsing.yaml.SafeYamlParser
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory

class CatalogParsingService(
    private val yamlParser: SafeYamlParser = SafeYamlParser(),
    private val identityResolver: ServiceIdentityResolver = ServiceIdentityResolver(),
    private val restExtractor: RestIntegrationExtractor = RestIntegrationExtractor(),
    private val streamExtractor: StreamBindingExtractor = StreamBindingExtractor(),
) {
    fun parse(root: Path): CatalogParsingResult {
        require(root.isDirectory()) { "Catalog root must be a directory: $root" }
        val diagnostics = mutableListOf<Diagnostic>()
        val selectedFiles = selectConfigFiles(root, diagnostics)
        val services = selectedFiles.mapNotNull { config ->
            runCatching {
                val tree = yamlParser.parse(config)
                require(tree.isObject) { "Root YAML value must be a mapping" }
                require(tree.path("service-map-redaction-error").asText() != "malformed-yaml") {
                    "Malformed YAML was omitted during secure redaction"
                }
                ParsedServiceConfig(identityResolver.resolve(config, root, tree), tree)
            }.getOrElse { error ->
                diagnostics += Diagnostic(
                    code = if (error is IllegalArgumentException && error.message?.contains("Root YAML") == true) {
                        "UNSUPPORTED_YAML_SHAPE"
                    } else {
                        "YAML_PARSE_ERROR"
                    },
                    severity = DiagnosticSeverity.ERROR,
                    message = error.message ?: "Unable to parse YAML",
                    source = fileSource(root, config),
                )
                null
            }
        }

        services.forEach { service ->
            if (
                service.identity.declaredName != null &&
                identityResolver.normalize(service.identity.directoryName) != service.identity.canonicalId
            ) {
                diagnostics += Diagnostic(
                    code = "SERVICE_NAME_MISMATCH",
                    severity = DiagnosticSeverity.WARNING,
                    message = "Declared service name differs from its directory name",
                    serviceId = service.identity.canonicalId,
                    source = SourceRef(
                        serviceId = service.identity.canonicalId,
                        relativeFilePath = service.identity.sourceFile,
                        yamlPath = "spring.application.name",
                    ),
                )
            }
        }

        services.groupBy { it.identity.canonicalId }
            .filterValues { it.size > 1 }
            .forEach { (serviceId, duplicates) ->
                diagnostics += Diagnostic(
                    code = "DUPLICATE_SERVICE_ID",
                    severity = DiagnosticSeverity.ERROR,
                    message = "Multiple service configurations resolve to '$serviceId'",
                    serviceId = serviceId,
                    source = SourceRef(serviceId, duplicates.first().identity.sourceFile, ""),
                    context = mapOf("files" to duplicates.map { it.identity.sourceFile }),
                )
            }

        val restIntegrations = services.flatMap(restExtractor::extract)
        val messageBindings = services.flatMap(streamExtractor::extract)
        messageBindings.filter { it.direction.name == "UNKNOWN" }.forEach { binding ->
            diagnostics += Diagnostic(
                code = "UNKNOWN_BINDING_DIRECTION",
                severity = DiagnosticSeverity.WARNING,
                message = "Unable to infer direction for binding '${binding.bindingName}'",
                serviceId = binding.ownerServiceId,
                source = binding.source,
                context = mapOf(
                    "bindingName" to binding.bindingName,
                    "destination" to binding.destination,
                ),
            )
        }
        messageBindings.filter { it.brokerType.name == "UNKNOWN" }.forEach { binding ->
            diagnostics += Diagnostic(
                code = "UNKNOWN_BINDER_TYPE",
                severity = DiagnosticSeverity.WARNING,
                message = "Unable to infer broker type for binding '${binding.bindingName}'",
                serviceId = binding.ownerServiceId,
                source = binding.source,
                context = mapOf(
                    "bindingName" to binding.bindingName,
                    "binderName" to binding.binderName,
                    "destination" to binding.destination,
                ),
            )
        }

        return CatalogParsingResult(
            services = services,
            restIntegrations = restIntegrations,
            messageBindings = messageBindings,
            diagnostics = diagnostics,
        )
    }

    private fun configFiles(root: Path): List<Path> =
        Files.walk(root).use { paths ->
            paths.filter(Files::isRegularFile)
                .filter {
                    val fileName = it.fileName.toString()
                    fileName == "config.yaml" || fileName == "config.yml"
                }
                .sorted()
                .toList()
        }

    private fun selectConfigFiles(
        root: Path,
        diagnostics: MutableList<Diagnostic>,
    ): List<Path> {
        return configFiles(root)
            .groupBy { root.relativize(it).getName(0).toString() }
            .flatMap { (serviceDirectory, files) ->
                val selected = files.minWith(
                    compareBy<Path> { root.relativize(it).nameCount }
                        .thenBy { it.toString() },
                )
                if (files.size > 1) {
                    diagnostics += Diagnostic(
                        code = "MULTIPLE_CONFIG_FILES",
                        severity = DiagnosticSeverity.WARNING,
                        message = "Multiple config files found for '$serviceDirectory'; shallowest file selected",
                        source = fileSource(root, selected),
                        context = mapOf(
                            "selected" to root.relativize(selected).toString().replace('\\', '/'),
                            "ignored" to files.filterNot { it == selected }
                                .map { root.relativize(it).toString().replace('\\', '/') },
                        ),
                    )
                }
                listOf(selected)
            }
            .sorted()
    }

    private fun fileSource(root: Path, config: Path) = SourceRef(
        serviceId = "",
        relativeFilePath = root.relativize(config).toString().replace('\\', '/'),
        yamlPath = "",
    )
}
