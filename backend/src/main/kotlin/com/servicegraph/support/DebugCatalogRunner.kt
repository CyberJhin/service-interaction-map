package com.servicegraph.support

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import com.servicegraph.parsing.service.CatalogParsingService
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component
import kotlin.io.path.Path

@Component
class DebugCatalogRunner(
    @Value("\${service-map.debug-catalog-path:}")
    private val debugCatalogPath: String,
    private val catalogParsingService: CatalogParsingService,
) : ApplicationRunner {
    private val mapper = ObjectMapper().registerKotlinModule()

    override fun run(args: ApplicationArguments) {
        if (debugCatalogPath.isBlank()) return
        val result = catalogParsingService.parse(Path(debugCatalogPath))
        println(mapper.writerWithDefaultPrettyPrinter().writeValueAsString(result))
    }
}
