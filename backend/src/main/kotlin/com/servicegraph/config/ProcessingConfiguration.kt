package com.servicegraph.config

import com.servicegraph.catalog.graph.service.GraphBuildService
import com.servicegraph.catalog.graph.service.GraphQueryService
import com.servicegraph.parsing.archive.SafeZipExtractor
import com.servicegraph.parsing.service.CatalogParsingService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ProcessingConfiguration {
    @Bean
    fun safeZipExtractor() = SafeZipExtractor()

    @Bean
    fun catalogParsingService() = CatalogParsingService()

    @Bean
    fun graphBuildService() = GraphBuildService()

    @Bean
    fun graphQueryService() = GraphQueryService()
}
