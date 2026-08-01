package com.servicegraph.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfiguration(
    @Value("\${service-map.cors.allowed-origins:http://localhost:5173}")
    allowedOrigins: String,
) : WebMvcConfigurer {
    private val origins = allowedOrigins.split(',')
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()

    override fun addCorsMappings(registry: CorsRegistry) {
        if (origins.isEmpty()) return
        registry.addMapping("/api/**")
            .allowedOrigins(*origins.toTypedArray())
            .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
            .allowedHeaders("Content-Type", "Accept", "X-Request-ID", "X-XSRF-TOKEN")
            .exposedHeaders("X-Request-ID", "Location")
            .allowCredentials(true)
            .maxAge(3600)
    }
}
