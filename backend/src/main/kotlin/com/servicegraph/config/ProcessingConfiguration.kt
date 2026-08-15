package com.servicegraph.config

import com.servicegraph.catalog.graph.service.GraphBuildService
import com.servicegraph.catalog.graph.service.GraphQueryService
import com.servicegraph.catalog.revision.service.IntegrationChangeDetector
import com.servicegraph.parsing.archive.SafeZipExtractor
import com.servicegraph.parsing.security.CatalogArchiveRedactor
import com.servicegraph.parsing.security.YamlSecretRedactor
import com.servicegraph.parsing.service.CatalogParsingService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

@Configuration
class ProcessingConfiguration {
    @Bean("openApiCollectionTaskExecutor")
    fun openApiCollectionTaskExecutor(): TaskExecutor = ThreadPoolTaskExecutor().apply {
        corePoolSize = 1
        maxPoolSize = 4
        queueCapacity = 100
        setThreadNamePrefix("openapi-collection-")
        setWaitForTasksToCompleteOnShutdown(false)
        initialize()
    }

    @Bean
    fun safeZipExtractor() = SafeZipExtractor()

    @Bean
    fun yamlSecretRedactor() = YamlSecretRedactor()

    @Bean
    fun catalogArchiveRedactor(yamlSecretRedactor: YamlSecretRedactor) =
        CatalogArchiveRedactor(yamlSecretRedactor)

    @Bean
    fun catalogParsingService() = CatalogParsingService()

    @Bean
    fun graphBuildService() = GraphBuildService()

    @Bean
    fun graphQueryService() = GraphQueryService()

    @Bean
    fun integrationChangeDetector() = IntegrationChangeDetector()
}
