package com.servicegraph

import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.info.Info
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@OpenAPIDefinition(
    info = Info(
        title = "Service Interaction Map API",
        version = "1.0",
        description = "Import YAML service catalogs and query normalized interaction graphs",
    ),
)
@SpringBootApplication
class ServiceInteractionMapApplication

fun main(args: Array<String>) {
    runApplication<ServiceInteractionMapApplication>(*args)
}
